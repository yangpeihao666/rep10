package com.sky.hr.controller;

import com.sky.hr.common.Permissions;
import com.sky.hr.common.RequirePermission;
import com.sky.hr.common.Result;
import com.sky.hr.service.AttendanceService;
import com.sky.hr.service.PayrollService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 考勤接口：今日/打卡/月报/修正审批/月结锁定/解锁。
 * 月结关闭委托 PayrollService（算工资+锁定+发人工成本事件同事务）。
 */
@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {
    private final AttendanceService service;
    private final PayrollService payrollService;
    public AttendanceController(AttendanceService service, PayrollService payrollService) {
        this.service = service; this.payrollService = payrollService;
    }

    @GetMapping("/today")
    @RequirePermission(Permissions.ATTENDANCE_READ)
    public Result<Map<String, Object>> today(@RequestParam(required = false) Long employeeId) {
        return Result.success(service.today(employeeId));
    }

    @PostMapping("/punch")
    @RequirePermission(Permissions.ATTENDANCE_PUNCH)
    public Result<Map<String, Object>> punch(@RequestBody Map<String, Object> body) {
        return Result.success(service.punch(body));
    }

    @GetMapping("/monthly")
    @RequirePermission(Permissions.ATTENDANCE_READ)
    public Result<List<Map<String, Object>>> monthly(
            @RequestParam(required = false) String storeCode,
            @RequestParam(required = false) String month) {
        return Result.success(service.monthly(storeCode, month));
    }

    @PostMapping("/corrections")
    @RequirePermission(Permissions.ATTENDANCE_PUNCH)
    public Result<Map<String, Object>> createCorrection(@RequestBody Map<String, Object> body) {
        return Result.success(service.createCorrection(body));
    }

    @GetMapping("/corrections")
    @RequirePermission(Permissions.ATTENDANCE_READ)
    public Result<List<Map<String, Object>>> listCorrections(
            @RequestParam(required = false) String status) {
        return Result.success(service.listCorrections(status));
    }

    @PostMapping("/corrections/{id}/approve")
    @RequirePermission(Permissions.ATTENDANCE_APPROVE)
    public Result<Map<String, Object>> approveCorrection(@PathVariable long id) {
        return Result.success(service.approveCorrection(id));
    }

    @PostMapping("/corrections/{id}/reject")
    @RequirePermission(Permissions.ATTENDANCE_APPROVE)
    public Result<Map<String, Object>> rejectCorrection(@PathVariable long id) {
        return Result.success(service.rejectCorrection(id));
    }

    /** 月结锁定（人事）：算工资+锁定+按门店发 LABOR_COST_CLOSED。 */
    @PostMapping("/close")
    @RequirePermission(Permissions.ATTENDANCE_CLOSE)
    public Result<Map<String, Object>> close(@RequestBody Map<String, Object> body) {
        return Result.success(payrollService.closeMonth(body));
    }

    /** 申请解锁（店长/人事）。 */
    @PostMapping("/unlock-request")
    @RequirePermission(Permissions.ATTENDANCE_APPROVE)
    public Result<Map<String, Object>> unlockRequest(@RequestBody Map<String, Object> body) {
        return Result.success(service.unlockRequest(body));
    }

    /** 批准解锁（人事）。/unlock-request/approve 为契约别名，同义。 */
    @PostMapping({"/unlock-approve", "/unlock-request/approve"})
    @RequirePermission(Permissions.ATTENDANCE_CLOSE)
    public Result<Map<String, Object>> unlockApprove(@RequestBody Map<String, Object> body) {
        return Result.success(service.unlockApprove(body));
    }
}
