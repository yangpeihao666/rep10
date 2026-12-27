package com.sky.hr.service;

import com.sky.hr.common.BizException;
import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.R;
import com.sky.hr.config.HrProperties;
import com.sky.hr.config.JwtUtil;
import com.sky.hr.mapper.InMemoryHrMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 服务层单测：内存仓储（demo 种子）当假 Mapper，无 Oracle 全流程验证。
 * 覆盖权限隔离/打卡/修正审批/月结锁定与解锁/事件幂等/排班发布/工资/待办。
 */
class HrServiceTest {
    private InMemoryHrMapper mapper;
    private AuthService auth;
    private OrgService org;
    private EmployeeService employees;
    private AttendanceService attendance;
    private ShiftService shifts;
    private PayrollService payroll;
    private PortalService portal;
    private IntegrationService integration;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryHrMapper(true);
        HrProperties props = new HrProperties();
        props.getJwt().setSecret("test-secret-at-least-16-chars");
        auth = new AuthService(mapper, new JwtUtil(props));
        org = new OrgService(mapper);
        employees = new EmployeeService(mapper, org);
        attendance = new AttendanceService(mapper, props);
        shifts = new ShiftService(mapper, props, attendance);
        payroll = new PayrollService(mapper, props, attendance, new OutboxService(mapper, props));
        portal = new PortalService(mapper);
        integration = new IntegrationService(mapper);
    }

    @AfterEach
    void tearDown() {
        CurrentUser.clear();
    }

    private void asHr() {
        CurrentUser.set(new CurrentUser(1L, "admin", "人事管理者", "HR", null, null));
    }
    private void asManager() {
        CurrentUser.set(new CurrentUser(2L, "manager1", "佐藤健", "STORE_MANAGER", "SH001", 1L));
    }
    private void asEmployee() {
        CurrentUser.set(new CurrentUser(3L, "employee1", "高橋美咲", "EMPLOYEE", "SH001", 2L));
    }

    @Test
    void 演示账号登录与错密拒绝() {
        for (String username : List.of("admin", "manager1", "employee1")) {
            Map<String, Object> res = auth.login(R.of("username", username, "password", "Hr@123456"));
            assertNotNull(res.get("token"));
            @SuppressWarnings("unchecked")
            Map<String, Object> user = (Map<String, Object>) res.get("user");
            assertEquals(username, user.get("username"));
        }
        Map<String, Object> mgr = auth.login(R.of("username", "manager1", "password", "Hr@123456"));
        @SuppressWarnings("unchecked")
        Map<String, Object> mgrUser = (Map<String, Object>) mgr.get("user");
        assertEquals("STORE_MANAGER", mgrUser.get("role"));
        assertEquals("SH001", mgrUser.get("storeCode"));
        assertThrows(BizException.class,
                () -> auth.login(R.of("username", "admin", "password", "wrong")));
    }

    @Test
    void 组织树含三门店与部门() {
        asHr();
        List<Map<String, Object>> tree = org.tree();
        String json = tree.toString();
        assertTrue(json.contains("SH001") && json.contains("SH002") && json.contains("SH003"));
        assertTrue(json.contains("DEPARTMENT"));
    }

    @Test
    void 员工列表权限隔离() {
        asHr();
        assertEquals(20, R.int0(employees.list(null, null, 1, 50), "total"));
        asManager();
        assertEquals(10, R.int0(employees.list(null, null, 1, 50), "total")); // 本店SH001
        assertThrows(BizException.class, () -> employees.list("SH002", null, 1, 50));
        asEmployee();
        assertEquals(1, R.int0(employees.list(null, null, 1, 50), "total")); // 仅本人
    }

    @Test
    void 工资条权限隔离() {
        String lastMonth = YearMonth.now().minusMonths(1).toString();
        asEmployee();
        assertNotNull(payroll.payslip(2L, lastMonth)); // 本人可看
        assertThrows(BizException.class, () -> payroll.payslip(3L, lastMonth)); // 同事不可
        asManager();
        assertNotNull(payroll.payslip(2L, lastMonth)); // 本店可看
        assertThrows(BizException.class, () -> payroll.payslip(11L, lastMonth)); // 他店不可
    }

    @Test
    void 打卡状态机与重复打卡拒绝() {
        asEmployee();
        Map<String, Object> today = attendance.today(null);
        assertEquals("WORKING", today.get("status")); // 种子今日工作中
        assertThrows(BizException.class,
                () -> attendance.punch(R.of("employeeId", 2L, "type", "CLOCK_IN")));
        Map<String, Object> out = attendance.punch(R.of("employeeId", 2L, "type", "CLOCK_OUT"));
        assertEquals("FINISHED", out.get("status"));
        assertThrows(BizException.class,
                () -> attendance.punch(R.of("employeeId", 2L, "type", "CLOCK_OUT")));
        // 员工替他人打卡拒绝
        assertThrows(BizException.class,
                () -> attendance.punch(R.of("employeeId", 3L, "type", "CLOCK_IN")));
    }

    @Test
    void 修正审批落打卡且不可重复审批() {
        asEmployee();
        LocalDate yesterday = LocalDate.now().minusDays(1);
        Map<String, Object> corr = attendance.createCorrection(R.of(
                "employeeId", 2L, "date", yesterday.toString(),
                "requestedType", "CLOCK_OUT", "requestedTime", "15:30", "reason", "漏打卡"));
        long id = R.lng(corr, "id");
        // 员工不能自审
        assertThrows(BizException.class, () -> attendance.approveCorrection(id));
        asManager();
        Map<String, Object> approved = attendance.approveCorrection(id);
        assertEquals("APPROVED", approved.get("status"));
        boolean found = mapper.listPunch().stream().anyMatch(p ->
                R.lng(p, "employeeId") == 2L
                        && yesterday.toString().equals(R.str(p, "punchDate"))
                        && "CLOCK_OUT".equals(R.str(p, "punchType"))
                        && R.str(p, "punchTime").endsWith("15:30:00"));
        assertTrue(found);
        assertThrows(BizException.class, () -> attendance.approveCorrection(id));
    }

    @Test
    void 月结锁定解锁与事件幂等() {
        String lastMonth = YearMonth.now().minusMonths(1).toString();
        asHr();
        // 种子上月已月结：重复月结幂等返回，Outbox 不新增
        int outboxBefore = mapper.listOutbox().size();
        assertEquals(3, outboxBefore); // 3门店 LABOR_COST_CLOSED
        Map<String, Object> again = payroll.closeMonth(R.of("month", lastMonth));
        assertEquals(true, again.get("alreadyClosed"));
        assertEquals(outboxBefore, mapper.listOutbox().size());

        // 锁定月份不能申请修正
        asEmployee();
        assertThrows(BizException.class, () -> attendance.createCorrection(R.of(
                "employeeId", 2L, "date", lastMonth + "-10",
                "requestedType", "CLOCK_IN", "requestedTime", "10:00", "reason", "补卡")));

        // 店长申请解锁 -> 人事批准 -> 可申请修正 -> 再次月结锁定 -> 审批被锁拒绝，事件仍幂等
        asManager();
        Map<String, Object> req = attendance.unlockRequest(R.of("month", lastMonth));
        assertEquals("PENDING", req.get("unlockStatus"));
        asHr();
        Map<String, Object> unlocked = attendance.unlockApprove(R.of("month", lastMonth));
        assertEquals(false, unlocked.get("locked"));
        asEmployee();
        Map<String, Object> corr = attendance.createCorrection(R.of(
                "employeeId", 2L, "date", lastMonth + "-10",
                "requestedType", "CLOCK_IN", "requestedTime", "10:00", "reason", "补卡"));
        asHr();
        Map<String, Object> reclosed = payroll.closeMonth(R.of("month", lastMonth));
        assertEquals(false, reclosed.get("alreadyClosed"));
        // 解锁重结=修正事件：每店新 eventId（-v2）+aggregateVersion 递增+correctionOf，
        // 财务据此红冲重记，不再被旧 eventId 幂等挡下
        assertEquals(outboxBefore + 3, mapper.listOutbox().size());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> reStores = (List<Map<String, Object>>) reclosed.get("stores");
        for (Map<String, Object> s : reStores) {
            assertEquals(2, R.int0(s, "aggregateVersion"));
            assertTrue(R.str(s, "eventId").endsWith("-v2"), R.str(s, "eventId"));
            assertEquals("LABOR_COST_CLOSED-" + lastMonth + "-" + s.get("storeCode"),
                    s.get("correctionOf"));
        }
        asManager();
        assertThrows(BizException.class, () -> attendance.approveCorrection(R.lng(corr, "id")));
    }

    @Test
    void 当月月结发三门店成本事件() {
        asHr();
        String month = YearMonth.now().toString();
        Map<String, Object> res = payroll.closeMonth(R.of("month", month));
        assertEquals(true, res.get("locked"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stores = (List<Map<String, Object>>) res.get("stores");
        assertEquals(3, stores.size());
        for (Map<String, Object> s : stores) {
            // 财务契约：金额字符串 2 位小数 + employeeCount
            assertTrue(R.str(s, "totalLaborCost").matches("\\d+\\.\\d{2}"),
                    R.str(s, "totalLaborCost"));
            assertTrue(R.int0(s, "employeeCount") > 0);
            assertEquals(s.get("storeCode"), s.get("costCenter"));
        }
        // Outbox 原文信封：顶层 contractVersion/aggregateVersion，payload 财务契约字段
        Map<String, Object> labor = mapper.listOutbox().stream()
                .filter(o -> "LABOR_COST_CLOSED".equals(R.str(o, "eventType"))
                        && R.str(o, "aggregateId").startsWith(month))
                .findFirst().orElseThrow();
        com.alibaba.fastjson.JSONObject env =
                com.alibaba.fastjson.JSON.parseObject(R.str(labor, "payloadJson"));
        assertEquals(1, env.getIntValue("contractVersion"));
        assertEquals(1, env.getIntValue("aggregateVersion"));
        com.alibaba.fastjson.JSONObject pl = env.getJSONObject("payload");
        assertEquals(1, pl.getIntValue("contractVersion"));
        assertEquals(month, pl.getString("month"));
        assertTrue(pl.getString("totalLaborCost").matches("\\d+\\.\\d{2}"));
        assertTrue(pl.getIntValue("employeeCount") > 0);
        long laborEvents = mapper.listOutbox().stream()
                .filter(o -> "LABOR_COST_CLOSED".equals(R.str(o, "eventType"))).count();
        assertEquals(6, laborEvents); // 上月3 + 本月3
    }

    @Test
    void 排班校验与发布() {
        asManager();
        String monday = LocalDate.now().minusDays(LocalDate.now().getDayOfWeek().getValue() - 1L).toString();
        Map<String, Object> v = shifts.validate(R.of("storeCode", "SH001", "weekStart", monday));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> coverage = (List<Map<String, Object>>) v.get("coverage");
        assertEquals(98, coverage.size());
        Map<String, Object> published = shifts.publish(R.of("storeCode", "SH001", "weekStart", monday));
        assertTrue(R.int0(published, "published") > 0);
        // 店长不能发布他店，员工不能发布
        assertThrows(BizException.class,
                () -> shifts.publish(R.of("storeCode", "SH002", "weekStart", monday)));
        asEmployee();
        assertThrows(BizException.class,
                () -> shifts.publish(R.of("storeCode", "SH001", "weekStart", monday)));
        // 员工周排班仅本人
        List<Map<String, Object>> mine = shifts.listWeek("SH001", monday);
        assertTrue(mine.stream().allMatch(s -> R.lng(s, "employeeId") == 2L));
    }

    @Test
    void 工资列表试算与CSV导出() {
        asHr();
        String lastMonth = YearMonth.now().minusMonths(1).toString();
        List<Map<String, Object>> rows = payroll.list("SH001", lastMonth);
        assertEquals(10, rows.size());
        assertTrue(rows.stream().allMatch(r -> R.bd0(r, "totalPay").signum() > 0));
        String csv = payroll.exportCsv("SH001", lastMonth);
        assertTrue(csv.startsWith("\uFEFFmonth,employeeId"));
        assertEquals(11, csv.lines().count()); // 表头+10行
        Map<String, Object> calc = payroll.calculate(R.of("month", YearMonth.now().toString()));
        assertEquals(20, R.int0(calc, "count"));
    }

    @Test
    void 月度考勤汇总() {
        asManager();
        String lastMonth = YearMonth.now().minusMonths(1).toString();
        List<Map<String, Object>> rows = attendance.monthly("SH001", lastMonth);
        assertEquals(10, rows.size());
        assertTrue(rows.stream().allMatch(r -> Boolean.TRUE.equals(r.get("locked"))));
        assertTrue(rows.stream().anyMatch(r -> R.int0(r, "workDays") > 10));
        assertThrows(BizException.class, () -> attendance.monthly("SH002", lastMonth));
    }

    @Test
    void 门店同步事件幂等与异常队列() {
        asHr();
        Map<String, Object> payload = R.of("eventId", "evt-store-1",
                "storeCode", "SH004", "storeName", "吉祥寺店");
        Map<String, Object> first = integration.handle("store-events", "STORE_CREATED", payload);
        assertEquals(false, first.get("duplicate"));
        assertNotNull(mapper.orgByCode("SH004"));
        assertNotNull(mapper.orgByCode("SH004-HALL"));
        Map<String, Object> dup = integration.handle("store-events", "STORE_CREATED", payload);
        assertEquals(true, dup.get("duplicate"));
        // 不支持事件进异常队列
        assertThrows(BizException.class, () -> integration.handle(
                "store-events", "STORE_EXPLODED", R.of("eventId", "evt-bad-1")));
        assertEquals(1, integration.exceptions().size());
        // 异常重试成功路径：手工构造有效 payload 的异常行
        mapper.insertExceptionRow(R.of("id", mapper.nextId(), "eventId", "evt-retry-1",
                "topic", "store-events", "eventType", "STORE_UPDATED",
                "payloadJson", "{\"eventId\":\"evt-retry-1\",\"storeCode\":\"SH004\",\"storeName\":\"吉祥寺本店\"}",
                "errorMessage", "模拟失败", "status", "OPEN", "retryCount", 0,
                "createdAt", "2026-12-21 10:00:00", "updatedAt", "2026-12-21 10:00:00"));
        long exId = integration.exceptions().stream()
                .filter(e -> "evt-retry-1".equals(R.str(e, "eventId")))
                .mapToLong(e -> R.lng(e, "id")).findFirst().orElseThrow();
        Map<String, Object> retried = integration.retry(exId);
        assertEquals("PROCESSED", retried.get("status"));
        assertEquals("吉祥寺本店", R.str(mapper.orgByCode("SH004"), "name"));
    }

    @Test
    void 希望休代班与待办() {
        asEmployee();
        Map<String, Object> dayoff = shifts.createDayoff(R.of(
                "employeeId", 2L, "date", LocalDate.now().plusDays(7).toString(), "reason", "私事"));
        assertEquals("PENDING", dayoff.get("status"));
        // 代班：本人班次可申请，他人班次拒绝
        Map<String, Object> myShift = mapper.listShift().stream()
                .filter(s -> R.lng(s, "employeeId") == 2L).findFirst().orElseThrow();
        Map<String, Object> swap = shifts.createSwap(R.of(
                "fromEmployeeId", 2L, "toEmployeeId", 4L,
                "shiftId", R.lng(myShift, "id"), "reason", "有事"));
        assertEquals("PENDING", swap.get("status"));
        Map<String, Object> otherShift = mapper.listShift().stream()
                .filter(s -> R.lng(s, "employeeId") == 3L).findFirst().orElseThrow();
        assertThrows(BizException.class, () -> shifts.createSwap(R.of(
                "fromEmployeeId", 2L, "toEmployeeId", 4L,
                "shiftId", R.lng(otherShift, "id"), "reason", "x")));
        // 待办：人事看到审批类，员工只看到本人申请类
        asHr();
        Map<String, Object> hrTodos = portal.todos();
        assertTrue(R.int0(hrTodos, "total") > 0);
        asEmployee();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) portal.todos().get("items");
        assertTrue(items.stream().noneMatch(i -> "DRAFT_SHIFT".equals(i.get("type"))));
    }

    @Test
    void 员工建档校验() {
        asHr();
        Map<String, Object> created = employees.create(R.of(
                "code", "E9001", "name", "新規太郎", "storeCode", "SH001", "department", "ホール",
                "employmentType", "PART_TIME", "hourlyWage", 1200, "skills", List.of("ホール", "レジ"),
                "hireDate", "2026-12-01", "birthDate", "2000-01-01", "transportAllowance", 5000));
        assertEquals("E9001", created.get("code"));
        assertEquals(List.of("ホール", "レジ"), created.get("skills"));
        assertThrows(BizException.class, () -> employees.create(R.of(
                "code", "E9001", "name", "重复", "storeCode", "SH001",
                "employmentType", "PART_TIME", "hourlyWage", 1200)));
        assertThrows(BizException.class, () -> employees.create(R.of(
                "code", "E9002", "name", "无月薪", "storeCode", "SH001",
                "employmentType", "FULL_TIME")));
        assertThrows(BizException.class, () -> employees.create(R.of(
                "code", "E9003", "name", "假门店", "storeCode", "SH999",
                "employmentType", "PART_TIME", "hourlyWage", 1200)));
    }
}
