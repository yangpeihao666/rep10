package com.sky.hr.controller;

import com.sky.hr.common.Permissions;
import com.sky.hr.common.RequirePermission;
import com.sky.hr.common.Result;
import com.sky.hr.service.OrgService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 组织树：本部/エリア/门店/部门嵌套 children。 */
@RestController
@RequestMapping("/api/org")
public class OrgController {
    private final OrgService service;
    public OrgController(OrgService service) { this.service = service; }
    @GetMapping("/tree")
    @RequirePermission(Permissions.ORG_READ)
    public Result<List<Map<String, Object>>> tree() { return Result.success(service.tree()); }
}
