package com.sky.hr.config;

import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.PasswordHasher;
import com.sky.hr.common.R;
import com.sky.hr.mapper.HrMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 管理员初始化：环境变量 HR_ADMIN_USERNAME/PASSWORD，仅库中无 HR 角色时创建一次（同 MES）。 */
@Slf4j
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final HrMapper mapper;
    private final HrProperties properties;
    public AdminBootstrap(HrMapper mapper, HrProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }
    @Override
    public void run(ApplicationArguments args) {
        String username = properties.getAdminBootstrap().getUsername();
        String password = properties.getAdminBootstrap().getPassword();
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            log.warn("未设置 HR_ADMIN_USERNAME/HR_ADMIN_PASSWORD，跳过管理员初始化");
            return;
        }
        if (mapper.countByRole(CurrentUser.ROLE_HR) > 0) {
            log.info("库中已有 HR 角色，跳过管理员初始化");
            return;
        }
        mapper.insertUser(R.of("id", mapper.nextId(), "username", username,
                "passwordHash", PasswordHasher.hash(password), "name", "人事管理员",
                "role", CurrentUser.ROLE_HR, "storeCode", null, "employeeId", null, "status", 1));
        log.info("已按环境变量初始化管理员账号：{}", username);
    }
}
