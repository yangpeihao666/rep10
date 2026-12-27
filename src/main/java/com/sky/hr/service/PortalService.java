package com.sky.hr.service;

import com.sky.hr.common.CurrentUser;
import com.sky.hr.common.R;
import com.sky.hr.common.ScopeGuard;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 门户待办汇总：按角色范围统计待处理事项（仅返回 count>0 的项，total=各 count 之和）。
 * 人事/店长看审批类待办（修正/希望休/代班/未发布排班，人事另加解锁申请/集成异常）；
 * 员工看本人申请处理中件数。link 为前端路由约定，门户聚合时直达对应页面。
 */
@Service
public class PortalService {
    private final HrMapper mapper;
    public PortalService(HrMapper mapper) { this.mapper = mapper; }

    public Map<String, Object> todos() {
        CurrentUser user = CurrentUser.get();
        List<Map<String, Object>> items = new ArrayList<>();

        int corrections = 0;
        for (Map<String, Object> row : mapper.listCorrection()) {
            if (!"PENDING".equals(R.str(row, "status"))) continue;
            if (visible(user, R.lng(row, "employeeId"))) corrections++;
        }
        add(items, "ATTENDANCE_CORRECTION",
                user.isEmployee() ? "我的考勤修正申请处理中" : "待审批考勤修正",
                corrections, "/attendance/corrections");

        int dayoffs = 0;
        for (Map<String, Object> row : mapper.listDayoff()) {
            if (!"PENDING".equals(R.str(row, "status"))) continue;
            if (visible(user, R.lng(row, "employeeId"))) dayoffs++;
        }
        add(items, "DAYOFF_REQUEST",
                user.isEmployee() ? "我的希望休申请处理中" : "待处理希望休申请",
                dayoffs, "/shifts/dayoff-requests");

        int swaps = 0;
        for (Map<String, Object> row : mapper.listSwap()) {
            if (!"PENDING".equals(R.str(row, "status"))) continue;
            if (visible(user, R.lng(row, "fromEmployeeId"))) swaps++;
        }
        add(items, "SWAP_REQUEST",
                user.isEmployee() ? "我的代班申请处理中" : "待处理代班申请",
                swaps, "/shifts/swap-requests");

        if (!user.isEmployee()) {
            LocalDate monday = ServiceSupport.mondayOf(LocalDate.now());
            int drafts = 0;
            for (Map<String, Object> s : mapper.listShift()) {
                if (!"DRAFT".equals(R.str(s, "status"))) continue;
                LocalDate date = LocalDate.parse(R.str(s, "shiftDate"));
                if (date.isBefore(monday) || date.isAfter(monday.plusDays(6))) continue;
                if (user.isManager() && !Objects.equals(user.getStoreCode(), R.str(s, "storeCode"))) {
                    continue;
                }
                drafts++;
            }
            add(items, "DRAFT_SHIFT", "本周未发布排班", drafts, "/shifts");
        }

        if (user.isHr()) {
            int unlocks = 0;
            for (Map<String, Object> row : mapper.listMonthClose()) {
                if ("PENDING".equals(R.str(row, "unlockStatus"))) unlocks++;
            }
            add(items, "UNLOCK_REQUEST", "待批准月结解锁申请", unlocks, "/attendance/monthly");

            int exceptions = 0;
            for (Map<String, Object> row : mapper.listExceptionRow()) {
                if ("OPEN".equals(R.str(row, "status"))) exceptions++;
            }
            add(items, "INTEGRATION_EXCEPTION", "集成异常待重试", exceptions, "/integration/exceptions");
        }

        int total = items.stream().mapToInt(i -> R.int0(i, "count")).sum();
        return R.of("total", total, "items", items);
    }

    private boolean visible(CurrentUser user, Long employeeId) {
        if (employeeId == null) return false;
        Map<String, Object> emp = mapper.employeeById(employeeId);
        return emp != null && ScopeGuard.canSeeEmployee(user, emp);
    }

    private void add(List<Map<String, Object>> items, String type, String title,
                     int count, String link) {
        if (count > 0) {
            items.add(R.of("type", type, "title", title, "count", count, "link", link));
        }
    }
}
