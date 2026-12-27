package com.sky.hr.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Period;
import java.util.*;

/**
 * 排班约束引擎纯逻辑（H2）：一周排班 -> 违规清单 + 人手覆盖率。
 *
 * 规则（level：ERROR=违法/不可发布，WARN=需确认）：
 * - BREAK_INSUFFICIENT ERROR：劳动>6h休憩<45分 / >8h休憩<60分（労基法34条）
 * - MINOR_NIGHT ERROR：未满18岁排入深夜22-5（労基法61条）
 * - SHIFT_OVERLAP ERROR：同一员工同日班次时间重叠
 * - WEEKLY_HOLIDAY ERROR：周一至周日7天全出勤、无週休日（労基法35条）
 * - NIGHT_WORK WARN：含深夜时段标记（健康管理/割増确认）
 * - CONSECUTIVE_DAYS WARN：连续出勤>6天
 * - OVERTIME_36_MONTH WARN / OVERTIME_36_YEAR ERROR：36協定月45h/年360h演示上限
 * - DAYOFF_CONFLICT WARN：排班落在希望休申请日
 * - COVERAGE_SHORTAGE WARN：某日某小时在岗人数低于所需（employeeId=null）
 *
 * 入参 shifts 应包含目标周之外的上下文（服务层传该店全部班次），
 * 连续出勤/36協定才能跨周跨月判定；覆盖率与週休日只看目标周。
 * endTime<=startTime 视为跨午夜班（次日结束），如 17:00-01:00。
 */
public final class ShiftConstraintEngine {
    private ShiftConstraintEngine() {}

    /** 班次输入（start/end 为 HH:mm，end<=start 跨午夜）。 */
    public record ShiftInput(long id, long employeeId, LocalDate date,
                             String startTime, String endTime, int breakMinutes, String status) {
        public LocalDateTime startAt() {
            return LocalDateTime.of(date, LocalTime.parse(startTime));
        }
        public LocalDateTime endAt() {
            LocalDateTime end = LocalDateTime.of(date, LocalTime.parse(endTime));
            return end.isAfter(startAt()) ? end : end.plusDays(1);
        }
        /** 在岗时长（含休憩）分钟。 */
        public int spanMinutes() {
            return (int) java.time.Duration.between(startAt(), endAt()).toMinutes();
        }
        /** 实际劳动分钟（扣休憩）。 */
        public int workMinutes() {
            return Math.max(0, spanMinutes() - breakMinutes);
        }
        /** 深夜在岗分钟（休憩时段未知，演示按在岗时段计，偏保守）。 */
        public int nightMinutes(RuleParams p) {
            return WorkTimeCalculator.nightMinutesOf(
                    new WorkTimeCalculator.Interval(startAt(), endAt()), p);
        }
    }

    /** 员工输入（年龄判定用出生日）。 */
    public record EmployeeInput(long id, String name, LocalDate birthDate, String employmentType) {}

    /** 希望休输入。 */
    public record DayoffInput(long employeeId, LocalDate date) {}

    /** 违规项（与 API violations 字段同构）。 */
    public record Violation(Long employeeId, String date, String rule, String level, String message) {}

    /** 覆盖率行（与 API coverage 字段同构）。 */
    public record Coverage(String date, int hour, int required, int assigned) {}

    public record Result(List<Violation> violations, List<Coverage> coverage) {
        public boolean hasError() {
            return violations.stream().anyMatch(v -> "ERROR".equals(v.level()));
        }
    }

    public static Result validate(List<ShiftInput> shifts,
                                  Map<Long, EmployeeInput> employees,
                                  List<DayoffInput> dayoffs,
                                  LocalDate weekStart,
                                  RuleParams p) {
        List<Violation> violations = new ArrayList<>();
        LocalDate weekEnd = weekStart.plusDays(6);
        List<ShiftInput> weekShifts = new ArrayList<>();
        Map<Long, List<ShiftInput>> byEmployee = new HashMap<>();
        for (ShiftInput s : shifts) {
            byEmployee.computeIfAbsent(s.employeeId(), k -> new ArrayList<>()).add(s);
            if (!s.date().isBefore(weekStart) && !s.date().isAfter(weekEnd)) weekShifts.add(s);
        }

        // ---- 单班规则（仅目标周班次报告，避免历史违规反复刷屏） ----
        for (ShiftInput s : weekShifts) {
            EmployeeInput emp = employees.get(s.employeeId());
            String name = emp == null ? ("员工" + s.employeeId()) : emp.name();
            int work = s.workMinutes();
            int requiredBreak = work > p.breakThreshold2Minutes ? p.breakRequired2Minutes
                    : work > p.breakThreshold1Minutes ? p.breakRequired1Minutes : 0;
            if (s.breakMinutes() < requiredBreak) {
                violations.add(new Violation(s.employeeId(), s.date().toString(),
                        "BREAK_INSUFFICIENT", "ERROR",
                        name + " 劳动" + work + "分须休憩" + requiredBreak + "分，当前" + s.breakMinutes() + "分"));
            }
            int night = s.nightMinutes(p);
            if (night > 0) {
                int age = emp == null || emp.birthDate() == null ? 99
                        : Period.between(emp.birthDate(), s.date()).getYears();
                if (age < p.minorAge) {
                    violations.add(new Violation(s.employeeId(), s.date().toString(),
                            "MINOR_NIGHT", "ERROR",
                            name + " 未满" + p.minorAge + "岁（" + age + "岁）禁止深夜劳动22-5"));
                } else {
                    violations.add(new Violation(s.employeeId(), s.date().toString(),
                            "NIGHT_WORK", "WARN",
                            name + " 含深夜时段" + night + "分（深夜割増+健康管理确认）"));
                }
            }
        }

        // ---- 同员工同日重叠 ----
        for (Map.Entry<Long, List<ShiftInput>> e : byEmployee.entrySet()) {
            List<ShiftInput> list = new ArrayList<>(e.getValue());
            list.sort(Comparator.comparing(ShiftInput::startAt));
            for (int i = 1; i < list.size(); i++) {
                ShiftInput prev = list.get(i - 1);
                ShiftInput cur = list.get(i);
                if (cur.date().isBefore(weekStart) || cur.date().isAfter(weekEnd)) continue;
                if (cur.startAt().isBefore(prev.endAt())) {
                    violations.add(new Violation(cur.employeeId(), cur.date().toString(),
                            "SHIFT_OVERLAP", "ERROR",
                            nameOf(employees, cur.employeeId()) + " 班次时间重叠（"
                                    + prev.startTime() + "-" + prev.endTime() + " 与 "
                                    + cur.startTime() + "-" + cur.endTime() + "）"));
                }
            }
        }

        // ---- 连续出勤 / 週休日 / 36協定（用全部上下文班次） ----
        for (Map.Entry<Long, List<ShiftInput>> e : byEmployee.entrySet()) {
            long empId = e.getKey();
            Set<LocalDate> workDates = new TreeSet<>();
            for (ShiftInput s : e.getValue()) workDates.add(s.date());

            // 连续出勤：与目标周有交集的连续段，长度>阈值在段内目标周日期报告一次
            LocalDate runStart = null;
            LocalDate prev = null;
            List<LocalDate[]> runs = new ArrayList<>();
            for (LocalDate d : workDates) {
                if (prev == null || !d.equals(prev.plusDays(1))) {
                    if (runStart != null) runs.add(new LocalDate[]{runStart, prev});
                    runStart = d;
                }
                prev = d;
            }
            if (runStart != null) runs.add(new LocalDate[]{runStart, prev});
            for (LocalDate[] run : runs) {
                long len = java.time.temporal.ChronoUnit.DAYS.between(run[0], run[1]) + 1;
                boolean intersectsWeek = !run[1].isBefore(weekStart) && !run[0].isAfter(weekEnd);
                if (len > p.consecutiveWarnDays && intersectsWeek) {
                    LocalDate report = run[0].isBefore(weekStart) ? weekStart : run[0];
                    violations.add(new Violation(empId, report.toString(),
                            "CONSECUTIVE_DAYS", "WARN",
                            nameOf(employees, empId) + " 连续出勤" + len + "天（"
                                    + run[0] + "～" + run[1] + "），超过" + p.consecutiveWarnDays + "天"));
                }
            }

            // 週休日：目标周7天全出勤
            boolean allWeek = true;
            for (int i = 0; i < 7; i++) {
                if (!workDates.contains(weekStart.plusDays(i))) { allWeek = false; break; }
            }
            if (allWeek) {
                violations.add(new Violation(empId, weekStart.toString(),
                        "WEEKLY_HOLIDAY", "ERROR",
                        nameOf(employees, empId) + " 本周7天全出勤，无週休日"));
            }

            // 36協定：按班次预估残業（日8h超分）汇总月/年
            Map<String, Integer> monthOvertime = new HashMap<>();
            Map<Integer, Integer> yearOvertime = new HashMap<>();
            for (ShiftInput s : e.getValue()) {
                int ot = Math.max(0, s.workMinutes() - p.dailyRegularMinutes);
                if (ot == 0) continue;
                monthOvertime.merge(s.date().toString().substring(0, 7), ot, Integer::sum);
                yearOvertime.merge(s.date().getYear(), ot, Integer::sum);
            }
            String weekMonth = weekStart.toString().substring(0, 7);
            int mOt = monthOvertime.getOrDefault(weekMonth, 0);
            if (mOt > p.monthlyOvertimeLimitMinutes) {
                violations.add(new Violation(empId, weekStart.toString(),
                        "OVERTIME_36_MONTH", "WARN",
                        nameOf(employees, empId) + " " + weekMonth + " 预估残業"
                                + (mOt / 60) + "h" + (mOt % 60) + "分，超过36協定月上限"
                                + (p.monthlyOvertimeLimitMinutes / 60) + "h"));
            }
            int yOt = yearOvertime.getOrDefault(weekStart.getYear(), 0);
            if (yOt > p.yearlyOvertimeLimitMinutes) {
                violations.add(new Violation(empId, weekStart.toString(),
                        "OVERTIME_36_YEAR", "ERROR",
                        nameOf(employees, empId) + " " + weekStart.getYear() + "年 预估残業"
                                + (yOt / 60) + "h，超过36協定年上限"
                                + (p.yearlyOvertimeLimitMinutes / 60) + "h"));
            }
        }

        // ---- 希望休冲突 ----
        if (dayoffs != null) {
            Set<String> dayoffKeys = new HashSet<>();
            for (DayoffInput d : dayoffs) dayoffKeys.add(d.employeeId() + "@" + d.date());
            for (ShiftInput s : weekShifts) {
                if (dayoffKeys.contains(s.employeeId() + "@" + s.date())) {
                    violations.add(new Violation(s.employeeId(), s.date().toString(),
                            "DAYOFF_CONFLICT", "WARN",
                            nameOf(employees, s.employeeId()) + " " + s.date() + " 已申请希望休仍被排班"));
                }
            }
        }

        // ---- 人手覆盖率（目标周逐日逐小时） ----
        List<Coverage> coverage = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            LocalDate date = weekStart.plusDays(d);
            for (int hour = p.openHour; hour < p.closeHour; hour++) {
                int required = p.requiredByHour.getOrDefault(hour, 0);
                LocalDateTime hourStart = LocalDateTime.of(date, LocalTime.of(hour, 0));
                LocalDateTime hourEnd = hourStart.plusHours(1);
                int assigned = 0;
                for (ShiftInput s : weekShifts) {
                    // 班次覆盖该小时的任一分钟即计在岗（跨午夜班次 endAt 已处理）
                    if (s.startAt().isBefore(hourEnd) && s.endAt().isAfter(hourStart)) assigned++;
                }
                coverage.add(new Coverage(date.toString(), hour, required, assigned));
                if (assigned < required) {
                    violations.add(new Violation(null, date.toString(),
                            "COVERAGE_SHORTAGE", "WARN",
                            date + " " + hour + "时 在岗" + assigned + "人，低于所需" + required + "人"));
                }
            }
        }

        violations.sort(Comparator
                .comparing(Violation::date)
                .thenComparing(v -> "ERROR".equals(v.level()) ? 0 : 1)
                .thenComparing(Violation::rule));
        return new Result(violations, coverage);
    }

    private static String nameOf(Map<Long, EmployeeInput> employees, long id) {
        EmployeeInput e = employees.get(id);
        return e == null ? ("员工" + id) : e.name();
    }
}
