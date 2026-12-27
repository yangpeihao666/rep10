package com.sky.hr.domain;

import com.sky.hr.common.BizException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 工时分类纯逻辑（H1/H3 共用）：打卡区间 -> 通常/残業/深夜/休日 分钟数。
 *
 * 口径（演示，日本労基法简化）：
 * - 1日法定8h：超分=残業；法定休日（周日）全部分=休日劳动，不再分通常/残業；
 * - 深夜22-5分是"叠加标记"：无论落在通常/残業/休日哪一类，都另计 nightMinutes 供+0.25割増；
 * - 週40h超分在月次集计时由通常再分类为残業（classifyMonth）；
 * - 跨午夜班次按打卡实际时刻逐分钟判定，深夜窗跨日自然覆盖。
 * 逐分钟迭代（单日最多1440分）换实现简单与边界正确，集计规模下性能足够。
 */
public final class WorkTimeCalculator {
    private WorkTimeCalculator() {}

    /** 劳动区间 [start, end)，已扣除休憩。 */
    public record Interval(LocalDateTime start, LocalDateTime end) {
        public long minutes() {
            return java.time.Duration.between(start, end).toMinutes();
        }
    }

    /** 单日输入：日期 + 劳动区间（扣休憩后）+ 是否法定休日。 */
    public record DayInput(LocalDate date, List<Interval> intervals, boolean holiday) {}

    /** 单日分类结果（分钟）。nightMinutes 与其余三类重叠（叠加标记）。 */
    public record DayResult(LocalDate date, int regularMinutes, int overtimeMinutes,
                            int nightMinutes, int holidayMinutes, int totalMinutes) {}

    /** 月次集计结果（分钟），含週残業再分类后口径。 */
    public record MonthResult(int regularMinutes, int overtimeMinutes, int nightMinutes,
                              int holidayMinutes, int totalMinutes, int workDays) {}

    /** 打卡点（type=CLOCK_IN/CLOCK_OUT/BREAK_START/BREAK_END）。 */
    public record Punch(String type, LocalDateTime time) {}

    /**
     * 打卡序列 -> 劳动区间，并校验顺序合法性（打卡接口与集计共用同一口径）：
     * CLOCK_IN 开班、BREAK_START/END 在班内成对、CLOCK_OUT 收班；未收班的区间不计入
     * （集计时以已闭合区间为准，未打下班卡由考勤异常/修正流程处理）。
     * 顺序非法抛 BizException（打卡接口直接转前端提示）。
     */
    public static List<Interval> intervalsFromPunches(List<Punch> punches) {
        List<Punch> sorted = new ArrayList<>(punches);
        sorted.sort(Comparator.comparing(Punch::time));
        List<Interval> out = new ArrayList<>();
        LocalDateTime workStart = null;   // 当前劳动段起点（上班或休憩结束）
        boolean onBreak = false;
        boolean clockedIn = false;
        for (Punch p : sorted) {
            switch (p.type()) {
                case "CLOCK_IN" -> {
                    if (clockedIn) throw new BizException("已打上班卡，不能重复打卡");
                    clockedIn = true;
                    workStart = p.time();
                }
                case "BREAK_START" -> {
                    if (!clockedIn || onBreak) throw new BizException("当前不在工作中，不能开始休憩");
                    out.add(new Interval(workStart, p.time()));
                    onBreak = true;
                    workStart = null;
                }
                case "BREAK_END" -> {
                    if (!onBreak) throw new BizException("未在休憩中，不能结束休憩");
                    onBreak = false;
                    workStart = p.time();
                }
                case "CLOCK_OUT" -> {
                    if (!clockedIn) throw new BizException("未打上班卡，不能打下班卡");
                    if (onBreak) throw new BizException("休憩中不能打下班卡，请先结束休憩");
                    out.add(new Interval(workStart, p.time()));
                    clockedIn = false;
                    workStart = null;
                }
                default -> throw new BizException("不支持的打卡类型：" + p.type());
            }
        }
        // 去掉零/负区间（同分钟连打等异常数据不产生负工时）
        out.removeIf(i -> i.minutes() <= 0);
        return out;
    }

    /** 由打卡序列推导当前状态（今日考勤 status）：NOT_STARTED/WORKING/ON_BREAK/FINISHED。 */
    public static String statusFromPunches(List<Punch> punches) {
        if (punches == null || punches.isEmpty()) return "NOT_STARTED";
        List<Punch> sorted = new ArrayList<>(punches);
        sorted.sort(Comparator.comparing(Punch::time));
        String last = sorted.get(sorted.size() - 1).type();
        return switch (last) {
            case "CLOCK_IN", "BREAK_END" -> "WORKING";
            case "BREAK_START" -> "ON_BREAK";
            case "CLOCK_OUT" -> "FINISHED";
            default -> "NOT_STARTED";
        };
    }

    /** 是否深夜时刻 [22:00,05:00)（参数化起止小时）。 */
    public static boolean isNight(LocalTime t, RuleParams p) {
        int h = t.getHour();
        return h >= p.nightStartHour || h < p.nightEndHour;
    }

    /** 区间内深夜分钟数（逐分钟判定，跨午夜自然正确）。 */
    public static int nightMinutesOf(Interval interval, RuleParams p) {
        int night = 0;
        LocalDateTime cur = interval.start();
        while (cur.isBefore(interval.end())) {
            if (isNight(cur.toLocalTime(), p)) night++;
            cur = cur.plusMinutes(1);
        }
        return night;
    }

    /** 单日分类：休日全计休日；平日8h内通常、超分残業；深夜另计叠加。 */
    public static DayResult classifyDay(DayInput day, RuleParams p) {
        int total = 0;
        int night = 0;
        for (Interval i : day.intervals()) {
            total += (int) i.minutes();
            night += nightMinutesOf(i, p);
        }
        if (day.holiday()) {
            return new DayResult(day.date(), 0, 0, night, total, total);
        }
        int regular = Math.min(total, p.dailyRegularMinutes);
        int overtime = Math.max(0, total - p.dailyRegularMinutes);
        return new DayResult(day.date(), regular, overtime, night, 0, total);
    }

    /**
     * 月次集计：逐日分类后按周（周一起）把週通常超40h部分再分类为残業。
     * 休日分钟不进週通常（法定休日劳动单独割増，不与週残業重复计）。
     * 跨月周按传入天数集计（演示简化：月结以当月天数为界，边界周可能少计週残業）。
     */
    public static MonthResult classifyMonth(List<DayInput> days, RuleParams p) {
        List<DayResult> results = new ArrayList<>();
        for (DayInput d : days) results.add(classifyDay(d, p));
        // 週再分类：按周一分组，週通常超限部分从通常挪到残業
        java.util.Map<LocalDate, Integer> weekRegular = new java.util.HashMap<>();
        for (DayResult r : results) {
            LocalDate monday = r.date().minusDays(r.date().getDayOfWeek().getValue() - 1L);
            weekRegular.merge(monday, r.regularMinutes(), Integer::sum);
        }
        int weeklyOvertime = 0;
        for (int reg : weekRegular.values()) {
            weeklyOvertime += Math.max(0, reg - p.weeklyRegularMinutes);
        }
        int regular = 0, overtime = 0, night = 0, holiday = 0, total = 0, workDays = 0;
        for (DayResult r : results) {
            regular += r.regularMinutes();
            overtime += r.overtimeMinutes();
            night += r.nightMinutes();
            holiday += r.holidayMinutes();
            total += r.totalMinutes();
            if (r.totalMinutes() > 0) workDays++;
        }
        regular -= weeklyOvertime;
        overtime += weeklyOvertime;
        return new MonthResult(regular, overtime, night, holiday, total, workDays);
    }

    /** 日期是否法定休日（演示：周日；节假日历未接入，见设计说明遗留）。 */
    public static boolean isHoliday(LocalDate date, RuleParams p) {
        return date.getDayOfWeek().getValue() == p.holidayDayOfWeek;
    }
}
