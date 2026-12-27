package com.sky.hr.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * MyBatis Mapper 扫描：仅非 demo profile 装配（Oracle 注解 Mapper）。
 * demo profile 时 HrMapper 由 InMemoryHrMapper 内存实现提供，
 * 若此处无条件扫描会注册出第二个 HrMapper bean 冲突，故按 profile 分流。
 */
@Configuration
@Profile("!demo")
@MapperScan("com.sky.hr.mapper")
public class MyBatisConfig {
}
