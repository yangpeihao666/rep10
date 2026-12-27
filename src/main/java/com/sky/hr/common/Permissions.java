package com.sky.hr.common;

import java.util.*;

/**
 * 角色 -> 权限码矩阵（代码内维护，可审计可单测，同 MES 口径）。
 * 角色：HR 人事（全集团）/ STORE_MANAGER 店长（本店）/ EMPLOYEE 员工（本人）。
 * 权限后端强制，前端菜单显隐用同一套码；数据范围隔离见 ScopeGuard。
 */
public final class Permissions {
    public static final String ORG_READ = "org:read";
    public static final String EMPLOYEE_READ = "employee:read";
    public static final String EMPLOYEE_WRITE = "employee:write";
    public static final String ATTENDANCE_READ = "attendance:read";
    public static final String ATTENDANCE_PUNCH = "attendance:punch";
    public static final String ATTENDANCE_APPROVE = "attendance:approve";
    public static final String ATTENDANCE_CLOSE = "attendance:close";
    public static final String SHIFT_READ = "shift:read";
    public static final String SHIFT_WRITE = "shift:write";
    public static final String SHIFT_REQUEST = "shift:request";
    public static final String PAYROLL_READ = "payroll:read";
    public static final String PAYROLL_CALCULATE = "payroll:calculate";
    public static final String INTEGRATION_READ = "integration:read";
    public static final String INTEGRATION_WRITE = "integration:write";

    private static final Map<String, Set<String>> ROLE_PERMISSIONS = new HashMap<>();
    static {
        Set<String> all = new HashSet<>(Arrays.asList(ORG_READ, EMPLOYEE_READ, EMPLOYEE_WRITE,
                ATTENDANCE_READ, ATTENDANCE_PUNCH, ATTENDANCE_APPROVE, ATTENDANCE_CLOSE,
                SHIFT_READ, SHIFT_WRITE, SHIFT_REQUEST, PAYROLL_READ, PAYROLL_CALCULATE,
                INTEGRATION_READ, INTEGRATION_WRITE));
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_HR, all);
        // 店长：本店员工/考勤审批/排班全流程/工资查看；不做员工建档、月结、工资计算、集成（人事职责）
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_MANAGER, new HashSet<>(Arrays.asList(ORG_READ,
                EMPLOYEE_READ, ATTENDANCE_READ, ATTENDANCE_PUNCH, ATTENDANCE_APPROVE,
                SHIFT_READ, SHIFT_WRITE, SHIFT_REQUEST, PAYROLL_READ)));
        // 员工：看组织/本人档案、打卡、提修正/希望休/代班、看本人排班与工资条
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_EMPLOYEE, new HashSet<>(Arrays.asList(ORG_READ,
                EMPLOYEE_READ, ATTENDANCE_READ, ATTENDANCE_PUNCH,
                SHIFT_READ, SHIFT_REQUEST, PAYROLL_READ)));
    }
    private Permissions() {}
    public static boolean has(String role, String permission) {
        Set<String> s = role == null ? null : ROLE_PERMISSIONS.get(role);
        return s != null && s.contains(permission);
    }
}
