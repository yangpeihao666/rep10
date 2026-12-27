package com.sky.hr.controller;

import com.sky.hr.common.Permissions;
import com.sky.hr.common.RequirePermission;
import com.sky.hr.common.Result;
import com.sky.hr.service.ShiftService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 排班接口：周排班 CRUD/约束校验/发布/希望休/代班。 */
@RestController
@RequestMapping("/api/shifts")
public class ShiftController {
    private final ShiftService service;
    public ShiftController(ShiftService service) { this.service = service; }

    @GetMapping
    @RequirePermission(Permissions.SHIFT_READ)
    public Result<List<Map<String, Object>>> list(
            @RequestParam(required = false) String storeCode,
            @RequestParam(required = false) String weekStart) {
        return Result.success(service.listWeek(storeCode, weekStart));
    }

    @PostMapping
    @RequirePermission(Permissions.SHIFT_WRITE)
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return Result.success(service.create(body));
    }

    @PutMapping("/{id}")
    @RequirePermission(Permissions.SHIFT_WRITE)
    public Result<Map<String, Object>> update(@PathVariable long id,
                                              @RequestBody Map<String, Object> body) {
        return Result.success(service.update(id, body));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(Permissions.SHIFT_WRITE)
    public Result<Void> delete(@PathVariable long id) {
        service.delete(id);
        return Result.success();
    }

    @PostMapping("/validate")
    @RequirePermission(Permissions.SHIFT_WRITE)
    public Result<Map<String, Object>> validate(@RequestBody Map<String, Object> body) {
        return Result.success(service.validate(body));
    }

    @PostMapping("/publish")
    @RequirePermission(Permissions.SHIFT_WRITE)
    public Result<Map<String, Object>> publish(@RequestBody Map<String, Object> body) {
        return Result.success(service.publish(body));
    }

    @PostMapping("/dayoff-requests")
    @RequirePermission(Permissions.SHIFT_REQUEST)
    public Result<Map<String, Object>> createDayoff(@RequestBody Map<String, Object> body) {
        return Result.success(service.createDayoff(body));
    }

    @GetMapping("/dayoff-requests")
    @RequirePermission(Permissions.SHIFT_READ)
    public Result<List<Map<String, Object>>> listDayoff() {
        return Result.success(service.listDayoff());
    }

    @PostMapping("/swap-requests")
    @RequirePermission(Permissions.SHIFT_REQUEST)
    public Result<Map<String, Object>> createSwap(@RequestBody Map<String, Object> body) {
        return Result.success(service.createSwap(body));
    }

    @GetMapping("/swap-requests")
    @RequirePermission(Permissions.SHIFT_READ)
    public Result<List<Map<String, Object>>> listSwap() {
        return Result.success(service.listSwap());
    }
}
