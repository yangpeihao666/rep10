package com.sky.hr.integration;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.hr.service.IntegrationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka 入站消费者（开关默认关，关时不装配）：store-events 门店同步。
 * ack-mode manual（application.yml）：处理完成（成功/幂等跳过/失败进异常队列）
 * 才 ack；解析失败原文进异常队列后 ack，避免毒丸阻塞分区，重试走异常队列。
 * 信封顶层字段（eventId/contractVersion/aggregateId/aggregateVersion/
 * correctionOf/occurredAt）优先于 payload 旧位置，兼容旧生产方扁平形态。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sky.hr.kafka", name = "enabled", havingValue = "true")
public class HrEventConsumer {
    private final IntegrationService integration;
    public HrEventConsumer(IntegrationService integration) { this.integration = integration; }

    @KafkaListener(topics = "${sky.hr.kafka.store-topic:store-events}", groupId = "sky-hr")
    public void onStore(String message, Acknowledgment ack) { handle("store-events", message, ack); }

    @SuppressWarnings("unchecked")
    private void handle(String topic, String message, Acknowledgment ack) {
        try {
            JSONObject envelope = JSON.parseObject(message);
            if (envelope == null) throw new IllegalArgumentException("事件不是 JSON 对象");
            String eventType = envelope.getString("eventType");
            JSONObject payload = envelope.getJSONObject("payload");
            Map<String, Object> payloadMap = payload == null
                    ? new HashMap<>() : JSON.parseObject(payload.toJSONString(), Map.class);
            if (eventType == null) eventType = String.valueOf(payloadMap.get("eventType"));
            // 信封顶层优先，payload 旧位置兼容
            for (String k : new String[]{"eventId", "contractVersion", "aggregateId",
                    "aggregateVersion", "correctionOf", "occurredAt"}) {
                if (envelope.get(k) != null) payloadMap.put(k, envelope.get(k));
            }
            integration.handle(topic, eventType, payloadMap);
        } catch (com.alibaba.fastjson.JSONException | IllegalArgumentException e) {
            // 解析失败：原文进异常队列后 ack，不堵分区
            log.warn("人事事件解析失败已进异常队列 topic={} err={}", topic, e.getMessage());
            try { integration.recordParseFailure(topic, message, e.getMessage()); }
            catch (RuntimeException ignored) { /* 异常登记再失败只能靠日志 */ }
        } catch (RuntimeException e) {
            // handle 内部失败已进异常队列
            log.warn("人事事件处理失败已进异常队列 topic={} err={}", topic, e.getMessage());
        } finally {
            if (ack != null) ack.acknowledge();
        }
    }
}
