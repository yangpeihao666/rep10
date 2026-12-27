package com.sky.hr.service;

import com.sky.hr.common.*;
import com.sky.hr.config.HrProperties;
import com.sky.hr.domain.RuleParams;
import com.sky.hr.domain.ShiftConstraintEngine;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * 排班（H2）：周排班 CRUD / 约束校验（ShiftConstraintEngine）/ 发布 /
 * 希望休申请 / 代班申请。店长仅本店，员工仅看本人班次、提本人申请。
 * 发布门槛：存在 ERROR 违规（休憩不足/未成年深夜/无週休日/重叠/36協定年超）拒绝发布，
 * WARN（深夜标记/连续出勤/覆盖不足等）可发布但随响应返回供确认。
 */
@Service
public class ShiftService {
    private final HrMapper mapper;
    private final HrProperties properties;
    private final AttendanceService attendanceService;
    public ShiftService(HrMapper mapper, HrProperties properties,
                        AttendanceService attendanceService) {
        this.mapper = mapper; this.properties = properties;
        this.attendanceService = attendanceService;
    }

    // ---------- 周排班查询/维护 ----------
    public List<Map<String, Object>> listWeek(String storeCode, String weekStart) {
        CurrentUser user = CurrentUser.get();
        String scopeStore = ScopeGuard.resolveStore(user, storeCode);
        LocalDate monday = weekStart == null || weekStart.trim().isEmpty()
                ? ServiceSupport.mondayOf(LocalDate.now())
                : ServiceSupport.mondayOf(ServiceSupport.parseDate(weekStart, "weekStart"));
        LocalDate sunday = monday.plusDays(6);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : mapper.listShift()) {
            LocalDate date = LocalDate.parse(R.str(s, "shiftDate"));
            if (date.isBefore(monday) || date.isAfter(sunday)) continue;
            if (scopeStore != null && !scopeStore.equals(R.str(s, "storeCode"))) continue;
            // 员工仅本人班次（隔离口径：员工本人）
            if (user.isEmployee() && !Objects.equals(user.getEmployeeId(), R.lng(s, "employeeId"))) {
                continue;
            }
            out.add(shiftView(s));
        }
        out.sort(Comparator.comparing((Map<String, Object> s) -> R.str(s, "date"))
                .thenComparing(s -> R.str(s, "startTime")));
        return out;
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> body) {
        Map<String, Object> row = normalize(body, null);
        row.put("id", mapper.nextId());
        mapper.insertShift(row);
        return shiftView(mapper.shiftById(R.lng(row, "id")));
    }

    @Transactional
    public Map<String, Object> update(long id, Map<String, Object> body) {
        Map<String, Object> existing = mapper.shiftById(id);
        if (existing == null) throw new BizException("排班不存在");
        // 入参字段名 date 对应落库 shiftDate，合并前对齐
        Map<String, Object> input = new LinkedHashMap<>(body);
        if (input.containsKey("date")) input.put("shiftDate", input.get("date"));
        Map<String, Object> row = normalize(R.merge(existing, input), existing);
        row.put("id", id);
        mapper.updateShift(row);
        return shiftView(mapper.shiftById(id));
    }

    @Transactional
    public void delete(long id) {
        Map<String, Object> existing = mapper.shiftById(id);
        if (existing == null) throw new BizException("排班不存在");
        ScopeGuard.assertStore(CurrentUser.get(), R.str(existing, "storeCode"));
        attendanceService.assertNotLocked(
                YearMonth.from(LocalDate.parse(R.str(existing, "shiftDate"))), "删除排班");
        mapper.deleteShift(id);
    }

    /** 班次入参规范化：员工属店校验、时刻格式、月结锁定、状态默认 DRAFT。 */
    private Map<String, Object> normalize(Map<String, Object> body, Map<String, Object> existing) {
        CurrentUser user = CurrentUser.get();
        Long empId = R.idOf(body, "employeeId");
        if (empId == null) throw new BizException("employeeId 不能为空");
        Map<String, Object> emp = attendanceService.requireEmployee(empId);
        ScopeGuard.assertEmployee(user, emp);
        if (user.isEmployee()) throw new BizException("员工不能维护排班");
        String dateStr = R.str(body, "date") != null ? R.str(body, "date") : R.str(body, "shiftDate");
        LocalDate date = ServiceSupport.parseDate(dateStr, "排班日期");
        attendanceService.assertNotLocked(YearMonth.from(date), "维护排班");
        String start = R.requireText(body, "startTime", "开始时刻");
        String end = R.requireText(body, "endTime", "结束时刻");
        ServiceSupport.requireTime(start, "startTime");
        ServiceSupport.requireTime(end, "endTime");
        if (start.equals(end)) throw new BizException("开始与结束时刻不能相同");
        String storeCode = R.str(body, "storeCode");
        if (storeCode == null || storeCode.trim().isEmpty()) storeCode = R.str(emp, "storeCode");
        if (!storeCode.equals(R.str(emp, "storeCode"))) {
            throw new BizException("员工不属于该门店，不能跨店排班（演示口径）");
        }
        ScopeGuard.assertStore(user, storeCode);
        String status = R.str(body, "status");
        if (status == null || status.trim().isEmpty()) {
            status = existing == null ? "DRAFT" : R.str(existing, "status");
        }
        if (!Set.of("DRAFT", "PUBLISHED").contains(status)) {
            throw new BizException("排班状态应为 DRAFT/PUBLISHED：" + status);
        }
        return R.of("employeeId", empId, "storeCode", storeCode, "shiftDate", date.toString(),
                "startTime", start, "endTime", end,
                "breakMinutes", body.get("breakMinutes") == null ? 0 : R.int0(body, "breakMinutes"),
                "position", R.str(body, "position") != null
                        ? R.str(body, "position") : R.str(emp, "department"),
                "status", status);
    }

    // ---------- 约束校验 / 发布 ----------
    public Map<String, Object> validate(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        if (user.isEmployee()) throw new BizException("员工不能执行排班校验");
        String storeCode = ScopeGuard.resolveStore(user, R.str(body, "storeCode"));
        if (storeCode == null) throw new BizException("storeCode 不能为空（按门店校验）");
        LocalDate monday = ServiceSupport.mondayOf(ServiceSupport.parseDate(
                R.str(body, "weekStart") == null
                        ? LocalDate.now().toString() : R.str(body, "weekStart"), "weekStart"));
        ShiftConstraintEngine.Result result = runEngine(storeCode, monday);
        return validateView(storeCode, monday, result);
    }

    /** 发布本周排班：ERROR 违规拒绝；通过后 DRAFT->PUBLISHED，返回校验摘要。 */
    @Transactional
    public Map<String, Object> publish(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        if (user.isEmployee()) throw new BizException("员工不能发布排班");
        String storeCode = ScopeGuard.resolveStore(user, R.str(body, "storeCode"));
        if (storeCode == null) throw new BizException("storeCode 不能为空（按门店发布）");
        LocalDate monday = ServiceSupport.mondayOf(ServiceSupport.parseDate(
                R.str(body, "weekStart") == null
                        ? LocalDate.now().toString() : R.str(body, "weekStart"), "weekStart"));
        attendanceService.assertNotLocked(YearMonth.from(monday), "发布排班");
        ShiftConstraintEngine.Result result = runEngine(storeCode, monday);
        if (result.hasError()) {
            String first = result.violations().stream()
                    .filter(v -> "ERROR".equals(v.level()))
                    .map(ShiftConstraintEngine.Violation::message)
                    .findFirst().orElse("");
            long errors = result.violations().stream()
                    .filter(v -> "ERROR".equals(v.level())).count();
            throw new BizException("排班存在 " + errors + " 项ERROR违规，不能发布。例：" + first);
        }
        int published = 0;
        for (Map<String, Object> s : mapper.listShift()) {
            if (!storeCode.equals(R.str(s, "storeCode"))) continue;
            LocalDate date = LocalDate.parse(R.str(s, "shiftDate"));
            if (date.isBefore(monday) || date.isAfter(monday.plusDays(6))) continue;
            if (!"DRAFT".equals(R.str(s, "status"))) continue;
            Map<String, Object> upd = new LinkedHashMap<>(s);
            upd.put("status", "PUBLISHED");
            mapper.updateShift(upd);
            published++;
        }
        Map<String, Object> view = validateView(storeCode, monday, result);
        view.put("published", published);
        return view;
    }

    /** 组装引擎入参：该店全部班次（连续/36協定上下文）+ 本店员工 + 待处理希望休。 */
    private ShiftConstraintEngine.Result runEngine(String storeCode, LocalDate monday) {
        RuleParams params = ServiceSupport.ruleParams(properties);
        List<ShiftConstraintEngine.ShiftInput> shifts = new ArrayList<>();
        for (Map<String, Object> s : mapper.listShift()) {
            if (!storeCode.equals(R.str(s, "storeCode"))) continue;
            shifts.add(new ShiftConstraintEngine.ShiftInput(R.lng(s, "id"), R.lng(s, "employeeId"),
                    LocalDate.parse(R.str(s, "shiftDate")), R.str(s, "startTime"),
                    R.str(s, "endTime"), R.int0(s, "breakMinutes"), R.str(s, "status")));
        }
        Map<Long, ShiftConstraintEngine.EmployeeInput> employees = new HashMap<>();
        for (Map<String, Object> e : mapper.listEmployee()) {
            if (!storeCode.equals(R.str(e, "storeCode"))) continue;
            employees.put(R.lng(e, "id"), new ShiftConstraintEngine.EmployeeInput(
                    R.lng(e, "id"), R.str(e, "name"),
                    R.str(e, "birthDate") == null ? null : LocalDate.parse(R.str(e, "birthDate")),
                    R.str(e, "employmentType")));
        }
        List<ShiftConstraintEngine.DayoffInput> dayoffs = new ArrayList<>();
        for (Map<String, Object> d : mapper.listDayoff()) {
            if ("REJECTED".equals(R.str(d, "status"))) continue;
            if (!employees.containsKey(R.lng(d, "employeeId"))) continue;
            dayoffs.add(new ShiftConstraintEngine.DayoffInput(
                    R.lng(d, "employeeId"), LocalDate.parse(R.str(d, "reqDate"))));
        }
        return ShiftConstraintEngine.validate(shifts, employees, dayoffs, monday, params);
    }

    private Map<String, Object> validateView(String storeCode, LocalDate monday,
                                             ShiftConstraintEngine.Result result) {
        List<Map<String, Object>> violations = new ArrayList<>();
        for (ShiftConstraintEngine.Violation v : result.violations()) {
            violations.add(R.of("employeeId", v.employeeId(), "date", v.date(),
                    "rule", v.rule(), "level", v.level(), "message", v.message()));
        }
        List<Map<String, Object>> coverage = new ArrayList<>();
        for (ShiftConstraintEngine.Coverage c : result.coverage()) {
            coverage.add(R.of("date", c.date(), "hour", c.hour(),
                    "required", c.required(), "assigned", c.assigned()));
        }
        return R.of("storeCode", storeCode, "weekStart", monday.toString(),
                "violations", violations, "coverage", coverage);
    }

    // ---------- 希望休 / 代班申请 ----------
    public Map<String, Object> createDayoff(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        long empId = AttendanceService.resolveEmployeeId(user, R.idOf(body, "employeeId"));
        ScopeGuard.assertEmployee(user, attendanceService.requireEmployee(empId));
        LocalDate date = ServiceSupport.parseDate(R.str(body, "date"), "希望休日期");
        Map<String, Object> row = R.of("id", mapper.nextId(), "employeeId", empId,
                "reqDate", date.toString(), "reason", R.str(body, "reason"),
                "status", "PENDING", "createdAt", ServiceSupport.nowTs());
        mapper.insertDayoff(row);
        return dayoffView(mapper.dayoffById(R.lng(row, "id")));
    }

    public List<Map<String, Object>> listDayoff() {
        CurrentUser user = CurrentUser.get();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : mapper.listDayoff()) {
            Map<String, Object> emp = mapper.employeeById(R.lng(row, "employeeId"));
            if (emp == null || !ScopeGuard.canSeeEmployee(user, emp)) continue;
            out.add(dayoffView(row));
        }
        return out;
    }

    public Map<String, Object> createSwap(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        long fromId = AttendanceService.resolveEmployeeId(user, R.idOf(body, "fromEmployeeId"));
        Map<String, Object> from = attendanceService.requireEmployee(fromId);
        ScopeGuard.assertEmployee(user, from);
        Long toId = R.idOf(body, "toEmployeeId");
        if (toId == null) throw new BizException("toEmployeeId 不能为空");
        Map<String, Object> to = attendanceService.requireEmployee(toId);
        if (!Objects.equals(R.str(from, "storeCode"), R.str(to, "storeCode"))) {
            throw new BizException("代班员工须为同店员工");
        }
        Long shiftId = R.idOf(body, "shiftId");
        if (shiftId == null) throw new BizException("shiftId 不能为空");
        Map<String, Object> shift = mapper.shiftById(shiftId);
        if (shift == null) throw new BizException("排班不存在");
        if (!Objects.equals(R.lng(shift, "employeeId"), fromId)) {
            throw new BizException("该班次不属于申请人，不能申请代班");
        }
        Map<String, Object> row = R.of("id", mapper.nextId(), "fromEmployeeId", fromId,
                "toEmployeeId", toId, "shiftId", shiftId, "reason", R.str(body, "reason"),
                "status", "PENDING", "createdAt", ServiceSupport.nowTs());
        mapper.insertSwap(row);
        return swapView(mapper.swapById(R.lng(row, "id")));
    }

    public List<Map<String, Object>> listSwap() {
        CurrentUser user = CurrentUser.get();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : mapper.listSwap()) {
            Map<String, Object> from = mapper.employeeById(R.lng(row, "fromEmployeeId"));
            if (from == null || !ScopeGuard.canSeeEmployee(user, from)) continue;
            out.add(swapView(row));
        }
        return out;
    }

    // ---------- 视图 ----------
    Map<String, Object> shiftView(Map<String, Object> s) {
        Map<String, Object> emp = mapper.employeeById(R.lng(s, "employeeId"));
        return R.of("id", R.lng(s, "id"), "employeeId", R.lng(s, "employeeId"),
                "employeeName", emp == null ? null : R.str(emp, "name"),
                "storeCode", R.str(s, "storeCode"), "date", R.str(s, "shiftDate"),
                "startTime", R.str(s, "startTime"), "endTime", R.str(s, "endTime"),
                "breakMinutes", R.int0(s, "breakMinutes"), "position", R.str(s, "position"),
                "status", R.str(s, "status"));
    }

    private Map<String, Object> dayoffView(Map<String, Object> row) {
        Map<String, Object> emp = mapper.employeeById(R.lng(row, "employeeId"));
        return R.of("id", R.lng(row, "id"), "employeeId", R.lng(row, "employeeId"),
                "employeeName", emp == null ? null : R.str(emp, "name"),
                "date", R.str(row, "reqDate"), "reason", R.str(row, "reason"),
                "status", R.str(row, "status"), "createdAt", R.str(row, "createdAt"));
    }

    private Map<String, Object> swapView(Map<String, Object> row) {
        Map<String, Object> from = mapper.employeeById(R.lng(row, "fromEmployeeId"));
        Map<String, Object> to = mapper.employeeById(R.lng(row, "toEmployeeId"));
        return R.of("id", R.lng(row, "id"), "fromEmployeeId", R.lng(row, "fromEmployeeId"),
                "fromEmployeeName", from == null ? null : R.str(from, "name"),
                "toEmployeeId", R.lng(row, "toEmployeeId"),
                "toEmployeeName", to == null ? null : R.str(to, "name"),
                "shiftId", R.lng(row, "shiftId"), "reason", R.str(row, "reason"),
                "status", R.str(row, "status"), "createdAt", R.str(row, "createdAt"));
    }
}
