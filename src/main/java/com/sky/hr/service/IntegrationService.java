package com.sky.hr.service;

import com.alibaba.fastjson.JSON;
import com.sky.hr.common.BizException;
import com.sky.hr.common.R;
import com.sky.hr.mapper.HrMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 入站集成（H4）：store-events（订货系统门店同步 -> 组织树门店节点 upsert）。
 * 统一口径（八系统一致）：
 * - 缺 eventId 拒绝并进异常队列（禁止随机派生，否则重投无法幂等）；
 * - 幂等先登记唯一键（hr_event_log PROCESSING）再处理，处理完改 PROCESSED，
 *   失败改 FAILED 并进异常队列；PROCESSING 重投按在途重复跳过，
 *   FAILED 重投清除旧登记后重放；
 * - 解析失败（Kafka 层）同样进异常队列保留原文，不堵分区；
 * - 异常自动重试调度：OPEN 且退避到期者批量重试（上限 20/轮），
 *   退避 min(2^retryCount,30) 分钟，累计失败达 5 次转 DEAD 死信待人工；
 * - 健康端点数据 health()：Outbox 积压/死信、异常 OPEN/DEAD 计数。
 * Kafka 消费者与 /simulate 手工模拟走同一 handle 入口，口径一致。
 */
@Service
public class IntegrationService {
    /** 异常自动重试累计上限，达到转 DEAD（人工修复后仍可手动重试）。 */
    static final int MAX_EXCEPTION_RETRIES = 5;
    /** 自动重试单轮批量上限，防异常洪峰打满。 */
    static final int AUTO_RETRY_BATCH = 20;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HrMapper mapper;
    public IntegrationService(HrMapper mapper) { this.mapper = mapper; }

    /** 统一入口；返回处理摘要。重复 eventId 返回 duplicate=true 不重复落库。 */
    public Map<String, Object> handle(String topic, String eventType, Map<String, Object> payload) {
        if (payload == null) payload = Collections.emptyMap();
        String eventId = R.str(payload, "eventId");
        if (eventId == null || eventId.trim().isEmpty()) {
            // 缺 eventId 无法幂等登记：拒绝+进异常，禁止随机生成掩盖生产方缺陷
            BizException e = new BizException("事件缺少 eventId，拒绝处理（无法幂等登记）");
            recordException(null, topic, eventType, e.getMessage(), JSON.toJSONString(payload));
            throw e;
        }
        Map<String, Object> existing = mapper.eventLogByEventId(eventId);
        if (existing != null) {
            String st = R.str(existing, "status");
            if ("PROCESSED".equals(st) || "IGNORED".equals(st) || "PROCESSING".equals(st)) {
                return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
            }
            mapper.deleteEventLog(eventId); // FAILED 重放：清旧登记再处理
        }
        // 幂等先登记唯一键再处理：并发重投撞唯一约束的一方按重复跳过
        try {
            mapper.insertEventLog(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "status", "PROCESSING", "createdAt", ServiceSupport.nowTs()));
        } catch (RuntimeException dup) {
            return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
        }
        try {
            Map<String, Object> result = dispatch(topic, eventType, payload);
            updateLogStatus(eventId, Boolean.TRUE.equals(result.get("ignored")) ? "IGNORED" : "PROCESSED");
            result.put("eventId", eventId);
            result.put("duplicate", false);
            if (!result.containsKey("status")) result.put("status", "PROCESSED");
            return result;
        } catch (RuntimeException e) {
            updateLogStatus(eventId, "FAILED");
            recordException(eventId, topic, eventType, e.getMessage(), JSON.toJSONString(payload));
            throw e;
        }
    }

    private void updateLogStatus(String eventId, String status) {
        Map<String, Object> row = mapper.eventLogByEventId(eventId);
        if (row == null) return;
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("status", status);
        mapper.updateEventLog(upd);
    }

    /** Kafka 解析失败入口：原文进异常队列（eventId 未知记 null），不堵分区。 */
    public void recordParseFailure(String topic, String raw, String error) {
        recordException(null, topic, null, "事件解析失败：" + error, raw);
    }

    /** 异常登记：同 eventId 已有 OPEN 行则更新（重试计数+1，达上限转 DEAD），不堆重复行。 */
    void recordException(String eventId, String topic, String eventType, String error, String payloadJson) {
        String msg = error == null ? "未知错误" : error;
        if (msg.length() > 1000) msg = msg.substring(0, 1000);
        if (eventId != null) {
            for (Map<String, Object> ex : mapper.listExceptionRow()) {
                if (eventId.equals(R.str(ex, "eventId")) && "OPEN".equals(R.str(ex, "status"))) {
                    Map<String, Object> upd = new LinkedHashMap<>(ex);
                    int retries = R.int0(ex, "retryCount") + 1;
                    upd.put("retryCount", retries);
                    upd.put("errorMessage", msg);
                    upd.put("payloadJson", payloadJson);
                    upd.put("status", retries >= MAX_EXCEPTION_RETRIES ? "DEAD" : "OPEN");
                    upd.put("updatedAt", ServiceSupport.nowTs());
                    mapper.updateExceptionRow(upd);
                    return;
                }
            }
        }
        mapper.insertExceptionRow(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                "eventType", eventType, "payloadJson", payloadJson,
                "errorMessage", msg, "status", "OPEN", "retryCount", 0,
                "createdAt", ServiceSupport.nowTs(), "updatedAt", ServiceSupport.nowTs()));
    }

    @Transactional
    Map<String, Object> dispatch(String topic, String eventType, Map<String, Object> payload) {
        if ("store-events".equals(topic)) {
            if ("STORE_CREATED".equals(eventType) || "STORE_UPDATED".equals(eventType)
                    || "STORE_SYNCED".equals(eventType)) {
                return storeSynced(payload, true);
            }
            if ("STORE_DISABLED".equals(eventType)) {
                return storeSynced(payload, false);
            }
        }
        throw new BizException("不支持的事件：" + topic + "/" + eventType);
    }

    /**
     * 门店同步：按 storeCode upsert 组织 STORE 节点（订货为门店主数据来源，人事只镜像）。
     * payload: {storeCode, storeName, areaCode?}；areaCode 缺省挂 AREA-KANTO（存在时），
     * 停用只改 status 不删节点（历史排班/工资仍引用门店编码）。
     */
    private Map<String, Object> storeSynced(Map<String, Object> payload, boolean enabled) {
        String storeCode = firstText(payload, "storeCode", "code");
        if (storeCode == null) throw new BizException("门店同步事件缺少 storeCode");
        String storeName = firstText(payload, "storeName", "name");
        String areaCode = firstText(payload, "areaCode", "parentCode");
        Map<String, Object> existing = mapper.orgByCode(storeCode);
        if (existing == null) {
            if (!enabled) return R.of("storeCode", storeCode, "synced", false);
            String parent = areaCode != null && mapper.orgByCode(areaCode) != null
                    ? areaCode
                    : (mapper.orgByCode("AREA-KANTO") != null ? "AREA-KANTO" : null);
            mapper.insertOrg(R.of("id", mapper.nextId(), "code", storeCode,
                    "name", storeName == null ? storeCode : storeName, "type", "STORE",
                    "parentCode", parent, "sortNo", 99, "status", 1));
            // 新店默认部门（ホール/キッチン），与种子门店结构一致
            mapper.insertOrg(R.of("id", mapper.nextId(), "code", storeCode + "-HALL",
                    "name", "ホール", "type", "DEPARTMENT", "parentCode", storeCode,
                    "sortNo", 1, "status", 1));
            mapper.insertOrg(R.of("id", mapper.nextId(), "code", storeCode + "-KITCHEN",
                    "name", "キッチン", "type", "DEPARTMENT", "parentCode", storeCode,
                    "sortNo", 2, "status", 1));
        } else {
            Map<String, Object> upd = new LinkedHashMap<>(existing);
            if (storeName != null) upd.put("name", storeName);
            if (areaCode != null && mapper.orgByCode(areaCode) != null) {
                upd.put("parentCode", areaCode);
            }
            upd.put("status", enabled ? 1 : 0);
            mapper.updateOrg(upd);
        }
        return R.of("storeCode", storeCode, "synced", true, "enabled", enabled);
    }

    public List<Map<String, Object>> outbox() { return mapper.listOutbox(); }
    public List<Map<String, Object>> exceptions() { return mapper.listExceptionRow(); }

    /** 异常重试：用原始 payload 重新走 handle（失败登记会被清除后重放）。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> retry(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        if ("RESOLVED".equals(R.str(ex, "status"))) throw new BizException("异常已解决");
        if ("CLOSED".equals(R.str(ex, "status"))) throw new BizException("异常已关闭，不能重试");
        Map<String, Object> payload;
        try {
            payload = JSON.parseObject(R.str(ex, "payloadJson"), Map.class);
        } catch (RuntimeException parseError) {
            throw new BizException("异常原文不是合法 JSON payload，无法自动重试，请人工核对后关闭");
        }
        if (payload == null) payload = new HashMap<>();
        if (R.str(payload, "eventId") == null && R.str(ex, "eventId") != null) {
            payload.put("eventId", R.str(ex, "eventId"));
        }
        Map<String, Object> result = handle(R.str(ex, "topic"), R.str(ex, "eventType"), payload);
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "RESOLVED");
        upd.put("retryCount", R.int0(ex, "retryCount") + 1);
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return result;
    }

    /** 异常关闭（人工确认不再重试，如毒丸/已手工处理）。 */
    public Map<String, Object> closeException(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "CLOSED");
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return upd;
    }

    /** Outbox 死信/积压重放：状态回 PENDING、attempts 清零，发布器下轮投递。 */
    public Map<String, Object> replayOutbox(long id) {
        Map<String, Object> row = mapper.outboxById(id);
        if (row == null) throw new BizException("Outbox 记录不存在");
        if ("SENT".equals(R.str(row, "status"))) throw new BizException("Outbox 已发送，不能重放");
        Map<String, Object> upd = new LinkedHashMap<>(row);
        upd.put("status", "PENDING");
        upd.put("attempts", 0);
        mapper.updateOutbox(upd);
        return upd;
    }

    /**
     * 异常自动重试调度：OPEN 且退避到期者批量重试（每轮上限 20）。
     * 退避按 updatedAt + min(2^retryCount,30) 分钟；失败由 handle 更新
     * 异常行计数，达上限转 DEAD 不再自动重试。单条失败不影响其余。
     */
    @Scheduled(fixedDelayString = "${sky.hr.integration.auto-retry-delay-millis:60000}")
    public int autoRetryExceptions() {
        int tried = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> ex : mapper.listExceptionRow()) {
            if (tried >= AUTO_RETRY_BATCH) break;
            if (!"OPEN".equals(R.str(ex, "status"))) continue;
            if (R.int0(ex, "retryCount") >= MAX_EXCEPTION_RETRIES) continue;
            if (!backoffDue(R.str(ex, "updatedAt"), R.int0(ex, "retryCount"), now)) continue;
            tried++;
            try {
                retry(R.lng(ex, "id"));
            } catch (RuntimeException ignored) {
                // 失败已由 handle 登记计数/转 DEAD，继续下一条
            }
        }
        return tried;
    }

    /** 退避是否到期：updatedAt 解析失败视为到期（不因时间格式卡死重试）。 */
    static boolean backoffDue(String updatedAt, int retryCount, LocalDateTime now) {
        if (updatedAt == null) return true;
        try {
            long delayMinutes = Math.min(1L << Math.min(retryCount, 5), 30L);
            return !LocalDateTime.parse(updatedAt, TS).plusMinutes(delayMinutes).isAfter(now);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** 健康汇总：Outbox 积压/死信、异常 OPEN/DEAD、事件登记计数，供健康端点与告警。 */
    public Map<String, Object> health() {
        Map<String, Integer> outboxCounts = new LinkedHashMap<>();
        String oldestPending = null;
        for (Map<String, Object> o : mapper.listOutbox()) {
            outboxCounts.merge(R.str(o, "status"), 1, Integer::sum);
            if ("PENDING".equals(R.str(o, "status"))) {
                String created = R.str(o, "createdAt");
                if (created != null && (oldestPending == null || created.compareTo(oldestPending) < 0)) {
                    oldestPending = created;
                }
            }
        }
        Map<String, Integer> exceptionCounts = new LinkedHashMap<>();
        for (Map<String, Object> e : mapper.listExceptionRow()) {
            exceptionCounts.merge(R.str(e, "status"), 1, Integer::sum);
        }
        int dead = outboxCounts.getOrDefault("DEAD", 0) + exceptionCounts.getOrDefault("DEAD", 0);
        return R.of("system", "sky-hr", "status", dead > 0 ? "DEGRADED" : "UP",
                "outbox", outboxCounts, "outboxPending", outboxCounts.getOrDefault("PENDING", 0),
                "outboxDeadLetter", outboxCounts.getOrDefault("DEAD", 0),
                "oldestPendingAt", oldestPending,
                "exceptions", exceptionCounts,
                "exceptionOpen", exceptionCounts.getOrDefault("OPEN", 0),
                "exceptionDead", exceptionCounts.getOrDefault("DEAD", 0));
    }

    private String firstText(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            String v = R.str(m, k);
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }
}
