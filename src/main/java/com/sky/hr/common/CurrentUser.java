package com.sky.hr.common;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 当前登录用户（JWT/OIDC 拦截器解析后放 ThreadLocal）。
 * 与 MES 多角色不同：人事系统单角色（HR 人事 / STORE_MANAGER 店长 / EMPLOYEE 员工），
 * 且带数据范围锚点 storeCode（店长本店）与 employeeId（员工本人），
 * 权限隔离在服务层按这两个锚点校验（见 ScopeGuard），不只靠前端菜单显隐。
 */
@Data
@AllArgsConstructor
public class CurrentUser {
    public static final String ROLE_HR = "HR";
    public static final String ROLE_MANAGER = "STORE_MANAGER";
    public static final String ROLE_EMPLOYEE = "EMPLOYEE";

    private Long userId;
    private String username;
    private String name;
    private String role;
    /** 所属门店（店长/员工有，人事为 null=全集团）。 */
    private String storeCode;
    /** 关联员工档案 id（人事可为 null）。 */
    private Long employeeId;

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();
    public static void set(CurrentUser u) { HOLDER.set(u); }
    public static CurrentUser get() {
        CurrentUser u = HOLDER.get();
        if (u == null) throw new BizException("未登录或登录已过期");
        return u;
    }
    public static void clear() { HOLDER.remove(); }
    public boolean isHr() { return ROLE_HR.equals(role); }
    public boolean isManager() { return ROLE_MANAGER.equals(role); }
    public boolean isEmployee() { return ROLE_EMPLOYEE.equals(role); }
}
