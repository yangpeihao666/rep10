package com.sky.hr.common;

import java.util.Map;

/**
 * 数据范围隔离（H0）：人事全集团 / 店长本店 / 员工本人，后端强制校验。
 * 为什么单独一层：@RequirePermission 只答"能不能调接口"，答不了"能不能看 SH002 的人"；
 * 所有服务层入口先过这里，越权统一抛 BizException，前端隐藏菜单只是体验优化不是防线。
 * 纯静态逻辑（只读 CurrentUser 与员工行 Map），可单测。
 */
public final class ScopeGuard {
    private ScopeGuard() {}

    /** 校验可访问某门店数据：人事不限；店长/员工仅本店。storeCode 为空表示全集团，仅人事可。 */
    public static void assertStore(CurrentUser user, String storeCode) {
        if (user.isHr()) return;
        if (storeCode == null || storeCode.trim().isEmpty()) {
            throw new BizException("当前角色必须指定本店 storeCode");
        }
        if (!storeCode.equals(user.getStoreCode())) {
            throw new BizException("无权访问其他门店数据：" + storeCode);
        }
    }

    /**
     * 解析实际查询门店：人事可传空=全集团；店长/员工传空默认本店，传他店直接拒绝。
     * 返回 null 表示全集团（仅人事）。
     */
    public static String resolveStore(CurrentUser user, String requested) {
        if (user.isHr()) {
            return requested == null || requested.trim().isEmpty() ? null : requested.trim();
        }
        if (requested == null || requested.trim().isEmpty()) return user.getStoreCode();
        assertStore(user, requested.trim());
        return requested.trim();
    }

    /** 校验可访问某员工档案行：人事不限；店长仅本店员工；员工仅本人。 */
    public static void assertEmployee(CurrentUser user, Map<String, Object> employeeRow) {
        if (employeeRow == null) throw new BizException("员工不存在");
        if (user.isHr()) return;
        if (user.isManager()) {
            if (!java.util.Objects.equals(user.getStoreCode(), R.str(employeeRow, "storeCode"))) {
                throw new BizException("无权访问其他门店员工");
            }
            return;
        }
        // 员工：仅本人（employeeId 锚点比对，防改参数看同事工资）
        Long target = R.lng(employeeRow, "id");
        if (user.getEmployeeId() == null || !user.getEmployeeId().equals(target)) {
            throw new BizException("无权访问其他员工数据");
        }
    }

    /** 员工列表可见性过滤谓词（与 assertEmployee 同口径，供列表查询用）。 */
    public static boolean canSeeEmployee(CurrentUser user, Map<String, Object> employeeRow) {
        try {
            assertEmployee(user, employeeRow);
            return true;
        } catch (BizException e) {
            return false;
        }
    }
}
