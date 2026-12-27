package com.sky.hr.config;

import com.sky.hr.common.CurrentUser;

import java.util.*;

/**
 * 集团 realm role -> 人事本地角色映射（纯逻辑可单测）。
 * hr-admin/group-admin->HR / store-manager->STORE_MANAGER / employee->EMPLOYEE；
 * 其余集团角色在人事系统无职责，不映射。
 * 本地单角色：有效角色须本地与令牌映射同时授予（见 OidcUserMapper），防任一边单独扩权。
 */
public final class OidcRoleMapping {
    private static final Map<String, String> MAPPING = new LinkedHashMap<>();
    static {
        MAPPING.put("group-admin", CurrentUser.ROLE_HR);
        MAPPING.put("hr-admin", CurrentUser.ROLE_HR);
        MAPPING.put("store-manager", CurrentUser.ROLE_MANAGER);
        MAPPING.put("employee", CurrentUser.ROLE_EMPLOYEE);
    }
    private OidcRoleMapping() {}
    /** 令牌角色映射出的本地角色集合（去重保序）。 */
    public static List<String> mapRoles(Set<String> realmRoles) {
        List<String> out = new ArrayList<>();
        if (realmRoles == null) return out;
        for (Map.Entry<String, String> e : MAPPING.entrySet()) {
            if (realmRoles.contains(e.getKey()) && !out.contains(e.getValue())) out.add(e.getValue());
        }
        return out;
    }
    /** 有效角色判定：本地角色在令牌映射集合内才生效，否则返回 null（拒绝）。 */
    public static String effectiveRole(String localRole, List<String> tokenRoles) {
        if (localRole == null || tokenRoles == null) return null;
        return tokenRoles.contains(localRole) ? localRole : null;
    }
}
