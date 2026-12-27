package com.sky.hr.config;

import com.sky.hr.common.BizException;
import com.sky.hr.common.CurrentUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 本地 JWT 签发/解析（HS256），claims 带 userId/name/role/storeCode/employeeId；
 * 密钥为空拒绝启动（demo profile 在 application-demo.yml 给演示密钥）。
 * storeCode/employeeId 进 token 是为拦截器免查库即可建 CurrentUser 做范围隔离；
 * 代价是调店/角色变更须重新登录才生效（演示口径，生产可缩短 TTL 缓解）。
 */
@Component
public class JwtUtil {
    private final HrProperties properties;
    public JwtUtil(HrProperties properties) { this.properties = properties; }

    @PostConstruct
    public void checkSecret() {
        String secret = properties.getJwt().getSecret();
        if (secret == null || secret.trim().length() < 16) {
            throw new IllegalStateException("HR_JWT_SECRET 未设置或过短（至少16字符），拒绝启动");
        }
    }
    public String createToken(CurrentUser user) {
        long now = System.currentTimeMillis();
        return Jwts.builder().setSubject(user.getUsername())
                .claim("userId", user.getUserId())
                .claim("name", user.getName())
                .claim("role", user.getRole())
                .claim("storeCode", user.getStoreCode())
                .claim("employeeId", user.getEmployeeId())
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + properties.getJwt().getTtlMillis()))
                .signWith(SignatureAlgorithm.HS256,
                        properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8))
                .compact();
    }
    public CurrentUser parseToken(String token) {
        try {
            Claims c = Jwts.parser()
                    .setSigningKey(properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8))
                    .parseClaimsJws(token).getBody();
            Number uid = c.get("userId", Number.class);
            Number eid = c.get("employeeId", Number.class);
            String role = c.get("role", String.class);
            if (role == null || role.trim().isEmpty()) {
                throw new BizException("登录已过期或凭证无效，请重新登录");
            }
            return new CurrentUser(uid == null ? null : uid.longValue(), c.getSubject(),
                    c.get("name", String.class), role,
                    c.get("storeCode", String.class),
                    eid == null ? null : eid.longValue());
        } catch (BizException e) { throw e; }
        catch (RuntimeException e) { throw new BizException("登录已过期或凭证无效，请重新登录"); }
    }
}
