package com.sky.hr.controller;

import com.sky.hr.common.Permissions;
import com.sky.hr.common.RequirePermission;
import com.sky.hr.common.Result;
import com.sky.hr.service.EmployeeService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 员工档案：列表分页（范围隔离在服务层），建档/修改仅人事。 */
@RestController
@RequestMapping("/api/employees")
public class EmployeeController {
    private final EmployeeService service;
    public EmployeeController(EmployeeService service) { this.service = service; }

    @GetMapping
    @RequirePermission(Permissions.EMPLOYEE_READ)
    public Result<Map<String, Object>> list(
            @RequestParam(required = false) String storeCode,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.success(service.list(storeCode, keyword, page, size));
    }

    @PostMapping
    @RequirePermission(Permissions.EMPLOYEE_WRITE)
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return Result.success(service.create(body));
    }

    @PutMapping("/{id}")
    @RequirePermission(Permissions.EMPLOYEE_WRITE)
    public Result<Map<String, Object>> update(@PathVariable long id,
                                              @RequestBody Map<String, Object> body) {
        return Result.success(service.update(id, body));
    }
}
