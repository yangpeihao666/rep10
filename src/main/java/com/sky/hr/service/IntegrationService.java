package com.sky.hr.service;

import com.alibaba.fastjson.JSON;
import com.sky.hr.common.BizException;
import com.sky.hr.common.R;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 入站集成（H4）：store-events（订货系统门店同步 -> 组织树门店节点 upsert）。
 * eventId 幂等（hr_event_log 唯一），处理失败进异常队列可重试。
 * Kafka 消费者与 /simulate 手工模拟走同一 handle 入口，口径一致（同 MES）。
 */
@Service
public class IntegrationService {
    private final HrMapper mapper;
    public IntegrationService(HrMapper mapper) { this.mapper = mapper; }

    /** 统一入口；返回处理摘要。重复 eventId 返回 duplicate=true 不重复落库。 */
    public Map<String, Object> handle(String topic, String eventType, Map<String, Object> payload) {
        if (payload == null) payload = Collections.emptyMap();
        String eventId = R.str(payload, "eventId");
        if (eventId == null) eventId = UUID.randomUUID().toString();
        if (mapper.eventLogByEventId(eventId) != null) {
            return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
        }
        try {
            Map<String, Object> result = dispatch(topic, eventType, payload);
            mapper.insertEventLog(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "status", "PROCESSED", "createdAt", ServiceSupport.nowTs()));
            result.put("eventId", eventId);
            result.put("duplicate", false);
            result.put("status", "PROCESSED");
            return result;
        } catch (RuntimeException e) {
            // 异常队列：保留原始 payload 供修复后 retry，不吞错（向上抛给调用方/消费者决定 ack）
            mapper.insertExceptionRow(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "errorMessage", e.getMessage(), "status", "OPEN", "retryCount", 0,
                    "createdAt", ServiceSupport.nowTs(), "updatedAt", ServiceSupport.nowTs()));
            throw e;
        }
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

    /** 异常重试：用原始 payload 重新走 handle（失败未写事件日志，可直接重试）。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> retry(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        if ("RESOLVED".equals(R.str(ex, "status"))) throw new BizException("异常已解决");
        Map<String, Object> payload = JSON.parseObject(R.str(ex, "payloadJson"), Map.class);
        Map<String, Object> result = handle(R.str(ex, "topic"), R.str(ex, "eventType"), payload);
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "RESOLVED");
        upd.put("retryCount", R.int0(ex, "retryCount") + 1);
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return result;
    }

    private String firstText(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            String v = R.str(m, k);
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }
}
