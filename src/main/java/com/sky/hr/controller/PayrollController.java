package com.sky.hr.controller;

import com.sky.hr.common.Permissions;
import com.sky.hr.common.RequirePermission;
import com.sky.hr.common.Result;
import com.sky.hr.service.PayrollService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 工资接口：列表/计算/工资条/CSV导出（CSV 为 text/csv 直出，不套信封）。 */
@RestController
@RequestMapping("/api/payroll")
public class PayrollController {
    private final PayrollService service;
    public PayrollController(PayrollService service) { this.service = service; }

    @GetMapping
    @RequirePermission(Permissions.PAYROLL_READ)
    public Result<List<Map<String, Object>>> list(
            @RequestParam(required = false) String storeCode,
            @RequestParam(required = false) String month) {
        return Result.success(service.list(storeCode, month));
    }

    @PostMapping("/calculate")
    @RequirePermission(Permissions.PAYROLL_CALCULATE)
    public Result<Map<String, Object>> calculate(@RequestBody Map<String, Object> body) {
        return Result.success(service.calculate(body));
    }

    @GetMapping("/{employeeId}/payslip")
    @RequirePermission(Permissions.PAYROLL_READ)
    public Result<Map<String, Object>> payslip(@PathVariable long employeeId,
                                               @RequestParam(required = false) String month) {
        return Result.success(service.payslip(employeeId, month));
    }

    @GetMapping("/export")
    @RequirePermission(Permissions.PAYROLL_READ)
    public ResponseEntity<String> export(@RequestParam(required = false) String storeCode,
                                         @RequestParam(required = false) String month) {
        String csv = service.exportCsv(storeCode, month);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"payroll-" + (month == null ? "current" : month) + ".csv\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(csv);
    }
}
