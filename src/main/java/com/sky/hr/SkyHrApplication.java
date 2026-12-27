package com.sky.hr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 餐饮集团人事考勤排班系统启动类（端口 8085）。
 * 定位：人事域——组织/员工/打卡/排班约束/工时集计/割増工资/月结锁定；
 * 不管订货（订货系统）、库存账本（ERP）、钱（财务，月结只发 LABOR_COST_CLOSED 事件）、
 * 统一登录（门户 Keycloak，OIDC 开关默认关）。
 * 单模块分包同 MES：controller/service/mapper/domain/config/integration。
 * demo profile 时 MyBatis 不装配，HrMapper 由内存仓储实现（见 InMemoryHrMapper）。
 */
@SpringBootApplication
@EnableScheduling // Outbox 发布器需要定时任务
public class SkyHrApplication {
    public static void main(String[] args) {
        SpringApplication.run(SkyHrApplication.class, args);
    }
}
