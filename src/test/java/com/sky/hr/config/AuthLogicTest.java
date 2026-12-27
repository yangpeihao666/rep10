package com.sky.hr.config;

import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.PasswordHasher;
import com.sky.hr.common.Permissions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 认证纯逻辑单测：PBKDF2/JWT往返/OIDC角色映射/权限矩阵。 */
class AuthLogicTest {

    @Test
    void 密码哈希校验() {
        String hash = PasswordHasher.hash("Hr@123456");
        assertTrue(PasswordHasher.matches("Hr@123456", hash));
        assertFalse(PasswordHasher.matches("wrong", hash));
        assertFalse(PasswordHasher.matches("Hr@123456", "garbage"));
        // 种子固定盐哈希同口径可校验
        String seedHash = PasswordHasher.hashWithSalt("Hr@123456",
                "sky-hr-demo-salt".getBytes(StandardCharsets.UTF_8));
        assertTrue(PasswordHasher.matches("Hr@123456", seedHash));
    }

    @Test
    void 本地JWT往返带范围锚点() {
        HrProperties props = new HrProperties();
        props.getJwt().setSecret("test-secret-at-least-16-chars");
        JwtUtil jwt = new JwtUtil(props);
        CurrentUser user = new CurrentUser(2L, "manager1", "佐藤健",
                CurrentUser.ROLE_MANAGER, "SH001", 1L);
        CurrentUser parsed = jwt.parseToken(jwt.createToken(user));
        assertEquals("manager1", parsed.getUsername());
        assertEquals(CurrentUser.ROLE_MANAGER, parsed.getRole());
        assertEquals("SH001", parsed.getStoreCode());
        assertEquals(1L, parsed.getEmployeeId());
    }

    @Test
    void JWT密钥过短拒绝启动() {
        HrProperties props = new HrProperties();
        props.getJwt().setSecret("short");
        assertThrows(IllegalStateException.class, () -> new JwtUtil(props).checkSecret());
    }

    @Test
    void OIDC角色映射与交集() {
        assertEquals(List.of("HR"), OidcRoleMapping.mapRoles(Set.of("hr-admin", "unknown")));
        assertEquals(List.of("HR", "STORE_MANAGER"),
                OidcRoleMapping.mapRoles(Set.of("group-admin", "store-manager")));
        assertEquals("STORE_MANAGER",
                OidcRoleMapping.effectiveRole("STORE_MANAGER", List.of("STORE_MANAGER")));
        // 本地店长但令牌只有员工角色 -> 无交集拒绝（不扩大权限）
        assertNull(OidcRoleMapping.effectiveRole("STORE_MANAGER", List.of("EMPLOYEE")));
    }

    @Test
    void OIDC默认关闭且开启须配issuer() {
        HrProperties props = new HrProperties();
        OidcTokenVerifier verifier = new OidcTokenVerifier(props);
        assertFalse(verifier.isEnabled());
        verifier.checkConfig(); // 关时不报错
        props.getOidc().setEnabled(true);
        assertThrows(IllegalStateException.class, verifier::checkConfig);
    }

    @Test
    void 权限矩阵职责分离() {
        assertTrue(Permissions.has("HR", Permissions.ATTENDANCE_CLOSE));
        assertTrue(Permissions.has("HR", Permissions.PAYROLL_CALCULATE));
        assertFalse(Permissions.has("STORE_MANAGER", Permissions.ATTENDANCE_CLOSE));
        assertFalse(Permissions.has("STORE_MANAGER", Permissions.EMPLOYEE_WRITE));
        assertTrue(Permissions.has("STORE_MANAGER", Permissions.SHIFT_WRITE));
        assertTrue(Permissions.has("EMPLOYEE", Permissions.ATTENDANCE_PUNCH));
        assertFalse(Permissions.has("EMPLOYEE", Permissions.ATTENDANCE_APPROVE));
        assertFalse(Permissions.has("EMPLOYEE", Permissions.INTEGRATION_READ));
        assertFalse(Permissions.has(null, Permissions.ORG_READ));
    }
}
