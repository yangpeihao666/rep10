package com.sky.hr.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.hr.common.BizException;
import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.R;
import com.sky.hr.config.HrProperties;
import com.sky.hr.integration.OutboxPublisher;
import com.sky.hr.mapper.InMemoryHrMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 集成契约补强单测：缺 eventId 拒绝进异常、幂等先登记、解析失败进异常、
 * 异常自动重试退避/死信、Outbox 退避封顶、健康汇总、确定性 eventId。
 */
class HrIntegrationContractTest {
    private InMemoryHrMapper mapper;
    private IntegrationService integration;
    private OutboxService outbox;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryHrMapper(true);
        integration = new IntegrationService(mapper);
        outbox = new OutboxService(mapper, new HrProperties());
        CurrentUser.set(new CurrentUser(1L, "admin", "人事管理者", "HR", null, null));
    }

    @AfterEach
    void tearDown() { CurrentUser.clear(); }

    @Test
    void 缺eventId拒绝并进异常不随机派生() {
        assertThrows(BizException.class, () -> integration.handle(
                "store-events", "STORE_CREATED", R.of("storeCode", "SH009")));
        assertEquals(1, integration.exceptions().size());
        assertNull(integration.exceptions().get(0).get("eventId"));
        assertNull(mapper.orgByCode("SH009"), "拒绝事件不得落业务数据");
    }

    @Test
    void 幂等先登记处理后状态流转() {
        Map<String, Object> payload = R.of("eventId", "evt-reg-1",
                "storeCode", "SH010", "storeName", "立川店");
        integration.handle("store-events", "STORE_CREATED", payload);
        assertEquals("PROCESSED", mapper.eventLogByEventId("evt-reg-1").get("status"));
        // 失败登记为 FAILED，修复后同 eventId 重放成功
        assertThrows(BizException.class, () -> integration.handle(
                "store-events", "STORE_CREATED", R.of("eventId", "evt-reg-2")));
        assertEquals("FAILED", mapper.eventLogByEventId("evt-reg-2").get("status"));
        integration.handle("store-events", "STORE_CREATED",
                R.of("eventId", "evt-reg-2", "storeCode", "SH011", "storeName", "町田店"));
        assertEquals("PROCESSED", mapper.eventLogByEventId("evt-reg-2").get("status"));
    }

    @Test
    void 解析失败原文进异常队列() {
        integration.recordParseFailure("store-events", "{not-json", "syntax error");
        assertEquals(1, integration.exceptions().size());
        assertEquals("{not-json", integration.exceptions().get(0).get("payloadJson"));
        assertTrue(String.valueOf(integration.exceptions().get(0).get("errorMessage"))
                .contains("解析失败"));
    }

    @Test
    void 异常自动重试退避与死信() {
        // 退避未到期不重试：刚失败的异常 updatedAt=now，retryCount=1 需等 2 分钟
        assertThrows(BizException.class, () -> integration.handle(
                "store-events", "STORE_CREATED", R.of("eventId", "evt-auto-1")));
        assertEquals(0, integration.autoRetryExceptions());
        // 把 updatedAt 拨回过去 -> 到期重试（仍失败，计数递增）
        Map<String, Object> ex = integration.exceptions().get(0);
        Map<String, Object> upd = new java.util.LinkedHashMap<>(ex);
        upd.put("updatedAt", "2020-01-01 00:00:00");
        mapper.updateExceptionRow(upd);
        assertEquals(1, integration.autoRetryExceptions());
        assertEquals(1, R.int0(integration.exceptions().get(0), "retryCount"));
        // 退避函数：retryCount 越大等待越久，封顶 30 分钟
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 12, 0);
        assertTrue(IntegrationService.backoffDue("2026-12-27 11:00:00", 5, now));
        assertFalse(IntegrationService.backoffDue("2026-12-27 11:59:00", 1, now));
    }

    @Test
    void 健康汇总与死信重放() {
        Map<String, Object> health = integration.health();
        assertEquals("sky-hr", health.get("system"));
        assertEquals(3, R.int0(health, "outboxPending")); // 种子 3 条 LABOR_COST_CLOSED
        assertEquals("UP", health.get("status"));
        // 人工置 DEAD 后健康降级，重放回 PENDING
        Map<String, Object> row = mapper.listOutbox().get(0);
        Map<String, Object> upd = new java.util.LinkedHashMap<>(row);
        upd.put("status", "DEAD"); upd.put("attempts", 8);
        mapper.updateOutbox(upd);
        assertEquals("DEGRADED", integration.health().get("status"));
        Map<String, Object> replayed = integration.replayOutbox(R.lng(row, "id"));
        assertEquals("PENDING", replayed.get("status"));
        assertEquals(0, R.int0(replayed, "attempts"));
    }

    @Test
    void 确定性eventId与信封顶层字段() {
        String id1 = outbox.publish("LABOR_COST_CLOSED", "2026-12:SH001",
                R.of("month", "2026-12", "storeCode", "SH001",
                        "totalLaborCost", "100.00", "employeeCount", 1));
        int size = mapper.listOutbox().size();
        String id2 = outbox.publish("LABOR_COST_CLOSED", "2026-12:SH001",
                R.of("month", "2026-12", "storeCode", "SH001",
                        "totalLaborCost", "100.00", "employeeCount", 1));
        assertEquals(id1, id2, "同内容重发同 eventId");
        assertEquals(size, mapper.listOutbox().size(), "同 eventId 不重复落库");
        JSONObject env = JSON.parseObject(R.str(mapper.outboxByEventId(id1), "payloadJson"));
        assertEquals(1, env.getIntValue("contractVersion"));
        assertTrue(env.getIntValue("aggregateVersion") >= 1);
        assertNotNull(env.getString("occurredAt"));
        assertEquals("100.00", env.getJSONObject("payload").getString("totalLaborCost"));
    }

    @Test
    void 发布退避封顶() throws Exception {
        java.lang.reflect.Method m = OutboxPublisher.class
                .getDeclaredMethod("nextDelayMillis", int.class);
        m.setAccessible(true);
        assertEquals(5000L, m.invoke(null, 0));
        assertEquals(10000L, m.invoke(null, 1));
        assertEquals(300000L, m.invoke(null, 20)); // 封顶 300s
    }

    /**
     * 契约原文落盘：月结+解锁重结的 LABOR_COST_CLOSED Outbox 原文写到
     * target/contract/，供财务契约测试夹具取用（生产端原文，禁止手搓样本）。
     */
    @Test
    void 契约原文落盘() throws Exception {
        AttendanceService attendance = new AttendanceService(mapper, new HrProperties());
        PayrollService payroll = new PayrollService(mapper, new HrProperties(), attendance, outbox);
        String month = YearMonth.now().toString();
        payroll.closeMonth(R.of("month", month));
        String v1 = laborEnvelope(month, "SH001", 1);
        // 解锁重结生成修正事件 v2
        CurrentUser.set(new CurrentUser(2L, "manager1", "佐藤健", "STORE_MANAGER", "SH001", 1L));
        attendance.unlockRequest(R.of("month", month));
        CurrentUser.set(new CurrentUser(1L, "admin", "人事管理者", "HR", null, null));
        attendance.unlockApprove(R.of("month", month));
        payroll.closeMonth(R.of("month", month));
        String v2 = laborEnvelope(month, "SH001", 2);
        java.nio.file.Path dir = java.nio.file.Paths.get("target/contract");
        java.nio.file.Files.createDirectories(dir);
        java.nio.file.Files.writeString(dir.resolve("hr-labor-cost-closed-v1.json"), v1);
        java.nio.file.Files.writeString(dir.resolve("hr-labor-cost-closed-v2.json"), v2);
        assertTrue(v2.contains("correctionOf"));
    }

    private String laborEnvelope(String month, String store, int version) {
        return mapper.listOutbox().stream()
                .filter(o -> "LABOR_COST_CLOSED".equals(R.str(o, "eventType"))
                        && (month + ":" + store).equals(R.str(o, "aggregateId"))
                        && R.str(o, "payloadJson").contains("\"aggregateVersion\":" + version))
                .map(o -> R.str(o, "payloadJson")).findFirst().orElseThrow();
    }
}
