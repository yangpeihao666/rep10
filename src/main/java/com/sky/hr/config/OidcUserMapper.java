package com.sky.hr.config;

import com.sky.hr.common.BizException;
import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.R;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * OIDC claims -> 人事当前用户。口径（不扩大权限，同 MES）：
 * preferred_username 必须在人事系统建档（未建档拒绝，不开虚拟用户——打卡/审批审计须落到人）；
 * 本地停用拒绝；有效角色 = 本地角色 ∩ 令牌映射角色，为空拒绝并提示对齐。
 * storeCode/employeeId 取本地档案（范围隔离锚点不信任令牌自带声明）。
 */
@Component
public class OidcUserMapper {
    private final HrMapper mapper;
    public OidcUserMapper(HrMapper mapper) { this.mapper = mapper; }

    public CurrentUser toCurrentUser(OidcClaims claims) {
        String username = claims.getPreferredUsername();
        if (username == null) throw new BizException("统一登录凭证缺少 preferred_username，请联系管理员");
        Map<String, Object> local = mapper.userByUsername(username);
        if (local == null) throw new BizException("账号 " + username + " 未在人事系统建档，请联系管理员开通");
        if (R.int0(local, "status") != 1) throw new BizException("人事系统本地账号已停用，请联系管理员");
        List<String> tokenRoles = OidcRoleMapping.mapRoles(claims.getRoles());
        String effective = OidcRoleMapping.effectiveRole(R.str(local, "role"), tokenRoles);
        if (effective == null) {
            throw new BizException("统一登录角色与人事本地角色无交集（令牌映射=" + tokenRoles
                    + "，本地=" + R.str(local, "role") + "），请联系管理员对齐");
        }
        String name = R.str(local, "name");
        return new CurrentUser(R.lng(local, "id"), username,
                name != null ? name : claims.getName(), effective,
                R.str(local, "storeCode"), R.lng(local, "employeeId"));
    }
}
