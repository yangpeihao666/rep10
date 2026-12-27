package com.sky.hr.service;

import com.sky.hr.common.*;
import com.sky.hr.config.HrProperties;
import com.sky.hr.domain.RuleParams;
import com.sky.hr.domain.WorkTimeCalculator;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 考勤（H1）：打卡/今日状态/月报（迟到·早退·缺勤·工时）/修正申请审批/月结锁定与解锁申请。
 * 月结关闭动作本身在 PayrollService.closeMonth（算工资+锁定+发事件原子完成），
 * 本类提供锁定判定供打卡/修正/排班/工资共用：锁定月份禁止一切考勤变更。
 */
@Service
public class AttendanceService {
    private static final Set<String> PUNCH_TYPES =
            Set.of("CLOCK_IN", "CLOCK_OUT", "BREAK_START", "BREAK_END");
    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final HrMapper mapper;
    private final HrProperties properties;
    public AttendanceService(HrMapper mapper, HrProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }

    // ---------- 锁定判定 ----------
    public boolean isLocked(YearMonth month) {
        Map<String, Object> row = mapper.monthCloseByMonth(month.toString());
        return row != null && R.int0(row, "locked") == 1;
    }

    public void assertNotLocked(YearMonth month, String action) {
        if (isLocked(month)) {
            throw new BizException(month + " 已月结锁定，不能" + action + "（须先申请解锁）");
        }
    }

    // ---------- 今日考勤 / 打卡 ----------
    public Map<String, Object> today(Long employeeId) {
        CurrentUser user = CurrentUser.get();
        long empId = resolveEmployeeId(user, employeeId);
        Map<String, Object> emp = requireEmployee(empId);
        ScopeGuard.assertEmployee(user, emp);
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> punches = punchesOf(empId, today);
        List<Map<String, Object>> views = new ArrayList<>();
        for (Map<String, Object> p : punches) {
            views.add(R.of("type", R.str(p, "punchType"),
                    "time", LocalDateTime.parse(R.str(p, "punchTime"), ServiceSupport.TS).format(HMS)));
        }
        return R.of("employeeId", empId, "date", today.toString(), "punches", views,
                "status", WorkTimeCalculator.statusFromPunches(toPunches(punches)));
    }

    /**
     * 打卡：范围隔离（员工本人/店长本店/人事不限）+ 月结锁定 + 顺序校验。
     * 跨午夜收班：今日无上班卡而昨日未收班时，下班/休憩结束卡归属昨日班次日。
     */
    @Transactional
    public Map<String, Object> punch(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        long empId = resolveEmployeeId(user, R.idOf(body, "employeeId"));
        Map<String, Object> emp = requireEmployee(empId);
        ScopeGuard.assertEmployee(user, emp);
        String type = R.requireText(body, "type", "打卡类型");
        if (!PUNCH_TYPES.contains(type)) throw new BizException("不支持的打卡类型：" + type);

        LocalDate today = LocalDate.now();
        LocalDate punchDate = today;
        List<Map<String, Object>> existing = punchesOf(empId, today);
        String status = WorkTimeCalculator.statusFromPunches(toPunches(existing));
        if ("NOT_STARTED".equals(status) && !"CLOCK_IN".equals(type)) {
            // 可能是跨午夜班收班：查昨日未闭合状态
            List<Map<String, Object>> yesterday = punchesOf(empId, today.minusDays(1));
            String yStatus = WorkTimeCalculator.statusFromPunches(toPunches(yesterday));
            if ("WORKING".equals(yStatus) || "ON_BREAK".equals(yStatus)) {
                punchDate = today.minusDays(1);
                existing = yesterday;
                status = yStatus;
            }
        }
        assertNotLocked(YearMonth.from(punchDate), "打卡");
        assertTransition(status, type);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Map<String, Object> row = R.of("id", mapper.nextId(), "employeeId", empId,
                "punchDate", punchDate.toString(), "punchType", type,
                "punchTime", now.format(ServiceSupport.TS), "source", "PUNCH");
        mapper.insertPunch(row);
        List<Map<String, Object>> after = punchesOf(empId, punchDate);
        return R.of("employeeId", empId, "date", punchDate.toString(), "type", type,
                "time", now.format(HMS),
                "status", WorkTimeCalculator.statusFromPunches(toPunches(after)));
    }

    /** 打卡状态机：NOT_STARTED->上班 / WORKING->休憩开始|下班 / ON_BREAK->休憩结束 / FINISHED->不可再打。 */
    static void assertTransition(String status, String type) {
        boolean ok = switch (status) {
            case "NOT_STARTED" -> "CLOCK_IN".equals(type);
            case "WORKING" -> "BREAK_START".equals(type) || "CLOCK_OUT".equals(type);
            case "ON_BREAK" -> "BREAK_END".equals(type);
            default -> false; // FINISHED
        };
        if (!ok) {
            throw new BizException("当前考勤状态 " + status + " 不能打 " + type);
        }
    }

    // ---------- 月报 ----------
    /**
     * 月度考勤汇总（按门店）：出勤天数/迟到/早退/缺勤/总工时/残業/锁定标记。
     * 迟到早退以已发布排班为基准（无排班日不判定）；缺勤=已发布排班日（不晚于今日）无上班卡。
     */
    public List<Map<String, Object>> monthly(String storeCode, String month) {
        CurrentUser user = CurrentUser.get();
        String scopeStore = ScopeGuard.resolveStore(user, storeCode);
        YearMonth ym = ServiceSupport.parseMonth(month);
        RuleParams params = ServiceSupport.ruleParams(properties);
        boolean locked = isLocked(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> emp : mapper.listEmployee()) {
            if (!ScopeGuard.canSeeEmployee(user, emp)) continue;
            if (scopeStore != null && !scopeStore.equals(R.str(emp, "storeCode"))) continue;
            long empId = R.lng(emp, "id");
            WorkTimeCalculator.MonthResult work =
                    WorkTimeCalculator.classifyMonth(dayInputs(empId, ym, params), params);
            int late = 0, early = 0, absence = 0;
            Map<LocalDate, List<Map<String, Object>>> punchesByDate = punchesByDate(empId, ym);
            for (Map<String, Object> shift : publishedShiftsOf(empId, ym)) {
                LocalDate date = LocalDate.parse(R.str(shift, "shiftDate"));
                List<Map<String, Object>> dayPunches = punchesByDate.getOrDefault(date, List.of());
                LocalDateTime clockIn = firstPunchTime(dayPunches, "CLOCK_IN");
                LocalDateTime clockOut = firstPunchTime(dayPunches, "CLOCK_OUT");
                if (clockIn == null) {
                    if (!date.isAfter(LocalDate.now())) absence++;
                    continue;
                }
                LocalDateTime shiftStart = LocalDateTime.of(date, LocalTime.parse(R.str(shift, "startTime")));
                LocalDateTime shiftEnd = LocalDateTime.of(date, LocalTime.parse(R.str(shift, "endTime")));
                if (!shiftEnd.isAfter(shiftStart)) shiftEnd = shiftEnd.plusDays(1);
                if (clockIn.isAfter(shiftStart)) late++;
                if (clockOut != null && clockOut.isBefore(shiftEnd)) early++;
            }
            out.add(R.of("employeeId", empId, "name", R.str(emp, "name"),
                    "workDays", work.workDays(), "lateCount", late, "earlyLeaveCount", early,
                    "absenceDays", absence, "totalMinutes", work.totalMinutes(),
                    "overtimeMinutes", work.overtimeMinutes(), "locked", locked));
        }
        return out;
    }

    // ---------- 修正申请 ----------
    public Map<String, Object> createCorrection(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        long empId = resolveEmployeeId(user, R.idOf(body, "employeeId"));
        ScopeGuard.assertEmployee(user, requireEmployee(empId));
        LocalDate date = ServiceSupport.parseDate(R.str(body, "date"), "修正日期");
        String type = R.requireText(body, "requestedType", "修正打卡类型");
        if (!PUNCH_TYPES.contains(type)) throw new BizException("不支持的打卡类型：" + type);
        String requestedTime = R.requireText(body, "requestedTime", "修正时刻");
        parseRequestedTime(date, requestedTime); // 格式校验
        assertNotLocked(YearMonth.from(date), "申请考勤修正");
        Map<String, Object> row = R.of("id", mapper.nextId(), "employeeId", empId,
                "corrDate", date.toString(), "requestedType", type, "requestedTime", requestedTime,
                "reason", R.str(body, "reason"), "status", "PENDING", "approver", null,
                "createdAt", ServiceSupport.nowTs());
        mapper.insertCorrection(row);
        return correctionView(mapper.correctionById(R.lng(row, "id")));
    }

    public List<Map<String, Object>> listCorrections(String status) {
        CurrentUser user = CurrentUser.get();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : mapper.listCorrection()) {
            if (status != null && !status.trim().isEmpty()
                    && !status.trim().equals(R.str(row, "status"))) continue;
            Map<String, Object> emp = mapper.employeeById(R.lng(row, "employeeId"));
            if (emp == null || !ScopeGuard.canSeeEmployee(user, emp)) continue;
            out.add(correctionView(row));
        }
        return out;
    }

    /** 审批通过：把修正时刻落为打卡（同日同类型已有则改时刻，无则新增，source=CORRECTION）。 */
    @Transactional
    public Map<String, Object> approveCorrection(long id) {
        return decideCorrection(id, true);
    }

    @Transactional
    public Map<String, Object> rejectCorrection(long id) {
        return decideCorrection(id, false);
    }

    private Map<String, Object> decideCorrection(long id, boolean approve) {
        CurrentUser user = CurrentUser.get();
        Map<String, Object> row = mapper.correctionById(id);
        if (row == null) throw new BizException("修正申请不存在");
        ScopeGuard.assertEmployee(user, requireEmployee(R.lng(row, "employeeId")));
        if (user.isEmployee()) throw new BizException("员工不能审批考勤修正");
        if (!"PENDING".equals(R.str(row, "status"))) throw new BizException("修正申请已处理，不能重复审批");
        LocalDate date = LocalDate.parse(R.str(row, "corrDate"));
        if (approve) {
            assertNotLocked(YearMonth.from(date), "审批考勤修正");
            LocalDateTime time = parseRequestedTime(date, R.str(row, "requestedTime"));
            Map<String, Object> existing = null;
            for (Map<String, Object> p : punchesOf(R.lng(row, "employeeId"), date)) {
                if (R.str(row, "requestedType").equals(R.str(p, "punchType"))) existing = p;
            }
            if (existing != null) {
                Map<String, Object> upd = new LinkedHashMap<>(existing);
                upd.put("punchTime", time.format(ServiceSupport.TS));
                upd.put("source", "CORRECTION");
                mapper.updatePunch(upd);
            } else {
                mapper.insertPunch(R.of("id", mapper.nextId(),
                        "employeeId", R.lng(row, "employeeId"), "punchDate", date.toString(),
                        "punchType", R.str(row, "requestedType"),
                        "punchTime", time.format(ServiceSupport.TS), "source", "CORRECTION"));
            }
        }
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("status", approve ? "APPROVED" : "REJECTED");
        upd.put("approver", user.getUsername());
        mapper.updateCorrection(upd);
        return correctionView(mapper.correctionById(id));
    }

    // ---------- 解锁申请/批准（简化流程） ----------
    /** 申请解锁已月结月份（店长/人事）：置 unlockStatus=PENDING，待人事批准。 */
    @Transactional
    public Map<String, Object> unlockRequest(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        if (user.isEmployee()) throw new BizException("员工不能申请月结解锁");
        YearMonth month = ServiceSupport.parseMonth(R.str(body, "month"));
        Map<String, Object> row = mapper.monthCloseByMonth(month.toString());
        if (row == null || R.int0(row, "locked") != 1) {
            throw new BizException(month + " 未月结锁定，无需申请解锁");
        }
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("unlockStatus", "PENDING");
        upd.put("unlockRequestedBy", user.getUsername());
        mapper.updateMonthClose(upd);
        return monthCloseView(mapper.monthCloseByMonth(month.toString()));
    }

    /** 人事批准解锁：解除锁定（工资重算/修正审批恢复；再次月结会重发事件，eventId 幂等防重复）。 */
    @Transactional
    public Map<String, Object> unlockApprove(Map<String, Object> body) {
        YearMonth month = ServiceSupport.parseMonth(R.str(body, "month"));
        Map<String, Object> row = mapper.monthCloseByMonth(month.toString());
        if (row == null || R.int0(row, "locked") != 1) {
            throw new BizException(month + " 未月结锁定，无需解锁");
        }
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("locked", 0);
        upd.put("unlockStatus", "APPROVED");
        mapper.updateMonthClose(upd);
        return monthCloseView(mapper.monthCloseByMonth(month.toString()));
    }

    public Map<String, Object> monthCloseView(Map<String, Object> row) {
        return R.of("month", R.str(row, "month"), "locked", R.int0(row, "locked") == 1,
                "unlockStatus", R.str(row, "unlockStatus"),
                "closedBy", R.str(row, "closedBy"), "closedAt", R.str(row, "closedAt"),
                "unlockRequestedBy", R.str(row, "unlockRequestedBy"));
    }

    // ---------- 共用取数（工资集计复用） ----------
    /** 员工某月逐日劳动区间（打卡分组；单日序列异常跳过该日，待修正流程处理）。 */
    public List<WorkTimeCalculator.DayInput> dayInputs(long employeeId, YearMonth month, RuleParams params) {
        List<WorkTimeCalculator.DayInput> days = new ArrayList<>();
        for (Map.Entry<LocalDate, List<Map<String, Object>>> e : punchesByDate(employeeId, month).entrySet()) {
            try {
                List<WorkTimeCalculator.Interval> intervals =
                        WorkTimeCalculator.intervalsFromPunches(toPunches(e.getValue()));
                if (!intervals.isEmpty()) {
                    days.add(new WorkTimeCalculator.DayInput(e.getKey(), intervals,
                            WorkTimeCalculator.isHoliday(e.getKey(), params)));
                }
            } catch (BizException ignore) {
                // 打卡序列异常日不计工时（月报/工资同口径），修正审批后重算恢复
            }
        }
        days.sort(Comparator.comparing(WorkTimeCalculator.DayInput::date));
        return days;
    }

    Map<LocalDate, List<Map<String, Object>>> punchesByDate(long employeeId, YearMonth month) {
        Map<LocalDate, List<Map<String, Object>>> byDate = new TreeMap<>();
        for (Map<String, Object> p : mapper.listPunch()) {
            if (R.lng(p, "employeeId") != employeeId) continue;
            LocalDate date = LocalDate.parse(R.str(p, "punchDate"));
            if (!YearMonth.from(date).equals(month)) continue;
            byDate.computeIfAbsent(date, k -> new ArrayList<>()).add(p);
        }
        return byDate;
    }

    List<Map<String, Object>> punchesOf(long employeeId, LocalDate date) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : mapper.listPunch()) {
            if (R.lng(p, "employeeId") == employeeId && date.toString().equals(R.str(p, "punchDate"))) {
                out.add(p);
            }
        }
        out.sort(Comparator.comparing(p -> R.str(p, "punchTime")));
        return out;
    }

    private List<Map<String, Object>> publishedShiftsOf(long employeeId, YearMonth month) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : mapper.listShift()) {
            if (R.lng(s, "employeeId") != employeeId) continue;
            if (!"PUBLISHED".equals(R.str(s, "status"))) continue;
            if (!YearMonth.from(LocalDate.parse(R.str(s, "shiftDate"))).equals(month)) continue;
            out.add(s);
        }
        return out;
    }

    static List<WorkTimeCalculator.Punch> toPunches(List<Map<String, Object>> rows) {
        List<WorkTimeCalculator.Punch> out = new ArrayList<>();
        for (Map<String, Object> p : rows) {
            out.add(new WorkTimeCalculator.Punch(R.str(p, "punchType"),
                    LocalDateTime.parse(R.str(p, "punchTime"), ServiceSupport.TS)));
        }
        return out;
    }

    private LocalDateTime firstPunchTime(List<Map<String, Object>> punches, String type) {
        for (Map<String, Object> p : punches) {
            if (type.equals(R.str(p, "punchType"))) {
                return LocalDateTime.parse(R.str(p, "punchTime"), ServiceSupport.TS);
            }
        }
        return null;
    }

    /** requestedTime 兼容 HH:mm / HH:mm:ss / yyyy-MM-dd HH:mm:ss。 */
    static LocalDateTime parseRequestedTime(LocalDate date, String requestedTime) {
        String s = requestedTime.trim();
        try {
            if (s.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}(:\\d{2})?")) {
                return s.length() == 16
                        ? LocalDateTime.parse(s, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        : LocalDateTime.parse(s, ServiceSupport.TS);
            }
            if (s.matches("\\d{2}:\\d{2}")) return LocalDateTime.of(date, LocalTime.parse(s));
            if (s.matches("\\d{2}:\\d{2}:\\d{2}")) {
                return LocalDateTime.of(date, LocalTime.parse(s, HMS));
            }
        } catch (RuntimeException e) {
            throw new BizException("requestedTime 格式应为 HH:mm：" + requestedTime);
        }
        throw new BizException("requestedTime 格式应为 HH:mm：" + requestedTime);
    }

    private Map<String, Object> correctionView(Map<String, Object> row) {
        Map<String, Object> emp = mapper.employeeById(R.lng(row, "employeeId"));
        return R.of("id", R.lng(row, "id"), "employeeId", R.lng(row, "employeeId"),
                "employeeName", emp == null ? null : R.str(emp, "name"),
                "date", R.str(row, "corrDate"), "requestedType", R.str(row, "requestedType"),
                "requestedTime", R.str(row, "requestedTime"), "reason", R.str(row, "reason"),
                "status", R.str(row, "status"), "approver", R.str(row, "approver"),
                "createdAt", R.str(row, "createdAt"));
    }

    Map<String, Object> requireEmployee(long employeeId) {
        Map<String, Object> emp = mapper.employeeById(employeeId);
        if (emp == null) throw new BizException("员工不存在：" + employeeId);
        return emp;
    }

    /** employeeId 缺省：员工/店长默认本人档案；人事无档案必须显式传。 */
    static long resolveEmployeeId(CurrentUser user, Long employeeId) {
        if (employeeId != null) return employeeId;
        if (user.getEmployeeId() != null) return user.getEmployeeId();
        throw new BizException("employeeId 不能为空");
    }
}
