package com.sky.hr.service;

import com.sky.hr.common.*;
import com.sky.hr.config.JwtUtil;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/** 本地账密登录：PBKDF2 校验（同 MES），成功签发本地 JWT。OIDC 路径见拦截器。 */
@Service
public class AuthService {
    private final HrMapper mapper;
    private final JwtUtil jwtUtil;
    public AuthService(HrMapper mapper, JwtUtil jwtUtil) { this.mapper = mapper; this.jwtUtil = jwtUtil; }

    public Map<String, Object> login(Map<String, Object> body) {
        String username = R.requireText(body, "username", "用户名");
        String password = R.str(body, "password");
        Map<String, Object> user = mapper.userByUsername(username);
        // 用户不存在与密码错误同提示，防账号枚举
        if (user == null || !PasswordHasher.matches(password, R.str(user, "passwordHash"))) {
            throw new BizException("用户名或密码错误");
        }
        if (R.int0(user, "status") != 1) throw new BizException("账号已停用，请联系管理员");
        CurrentUser cu = new CurrentUser(R.lng(user, "id"), username, R.str(user, "name"),
                R.str(user, "role"), R.str(user, "storeCode"), R.lng(user, "employeeId"));
        return R.of("token", jwtUtil.createToken(cu), "user", userView(cu));
    }

    public Map<String, Object> me() { return userView(CurrentUser.get()); }

    /** 登录响应 user 视图（契约：id/username/name/role/storeCode/employeeId）。 */
    static Map<String, Object> userView(CurrentUser u) {
        return R.of("id", u.getUserId(), "username", u.getUsername(), "name", u.getName(),
                "role", u.getRole(), "storeCode", u.getStoreCode(), "employeeId", u.getEmployeeId());
    }
}
