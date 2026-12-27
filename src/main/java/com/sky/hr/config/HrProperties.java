package com.sky.hr.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** 人事系统自定义配置（application.yml 的 sky.hr.*），密钥只从环境变量注入。 */
@Data
@Component
@ConfigurationProperties(prefix = "sky.hr")
public class HrProperties {
    private Jwt jwt = new Jwt();
    private Oidc oidc = new Oidc();
    private Kafka kafka = new Kafka();
    private Payroll payroll = new Payroll();
    private Shift shift = new Shift();
    private AdminBootstrap adminBootstrap = new AdminBootstrap();

    @Data public static class Jwt {
        private String secret;
        private long ttlMillis = 7200000L;
    }
    @Data public static class Oidc {
        /** 默认关：关时只认本地 JWT；开启后与本地账密并行。 */
        private boolean enabled = false;
        /** Keycloak issuer，例 http://localhost:8180/auth/realms/sky-group；开启时必填。 */
        private String issuerUri;
        private String jwksUri;
        private String clientId = "hr";
        /** 期望 aud；为空不校验，配 audience mapper 后再收紧。 */
        private String audience;
    }
    @Data public static class Kafka {
        /** 默认关：关时不装配消费者，Outbox 只落库不发送。 */
        private boolean enabled = false;
        /** 出站：hr-events（LABOR_COST_CLOSED 等人事事件，财务消费）。 */
        private String hrTopic = "hr-events";
        /** 入站：store-events（订货系统门店同步）。 */
        private String storeTopic = "store-events";
    }
    @Data public static class Payroll {
        /** 割増参数（演示口径，可配置）：残業倍率。 */
        private BigDecimal overtimeRate = new BigDecimal("1.25");
        /** 深夜割増分（在通常/残業/休日倍率之上叠加 +0.25）。 */
        private BigDecimal nightPremium = new BigDecimal("0.25");
        /** 法定休日倍率。 */
        private BigDecimal holidayRate = new BigDecimal("1.35");
        /** 月薪折算时薪分母（演示 160h/月）。 */
        private BigDecimal monthlyStandardHours = new BigDecimal("160");
    }
    @Data public static class Shift {
        /** 36協定演示参数：月残業上限（分）。 */
        private int monthlyOvertimeLimitMinutes = 2700;
        /** 36協定演示参数：年残業上限（分）。 */
        private int yearlyOvertimeLimitMinutes = 21600;
        /** 覆盖率统计营业时段 [openHour, closeHour)。 */
        private int openHour = 9;
        private int closeHour = 23;
        private int defaultRequired = 2;
        private int peakRequired = 3;
        /** 高峰时段 "11-14,17-21"（左闭右开）。 */
        private String peakHours = "11-14,17-21";
    }
    @Data public static class AdminBootstrap {
        private String username;
        private String password;
    }
}
