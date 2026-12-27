package com.sky.hr.service;

import com.sky.hr.common.*;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 员工档案（H0）：列表按角色范围隔离（人事全集团/店长本店/员工本人），
 * 建档/修改仅人事（权限矩阵 employee:write）。雇用形态三档：
 * FULL_TIME 正社员（月薪）/ PART_TIME パート（时薪）/ ARUBAITO アルバイト（时薪）。
 */
@Service
public class EmployeeService {
    private static final Set<String> EMPLOYMENT_TYPES =
            Set.of("FULL_TIME", "PART_TIME", "ARUBAITO");

    private final HrMapper mapper;
    private final OrgService orgService;
    public EmployeeService(HrMapper mapper, OrgService orgService) {
        this.mapper = mapper; this.orgService = orgService;
    }

    public Map<String, Object> list(String storeCode, String keyword, int page, int size) {
        CurrentUser user = CurrentUser.get();
        String scopeStore = ScopeGuard.resolveStore(user, storeCode);
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : mapper.listEmployee()) {
            if (!ScopeGuard.canSeeEmployee(user, row)) continue;
            if (scopeStore != null && !scopeStore.equals(R.str(row, "storeCode"))) continue;
            if (keyword != null && !keyword.trim().isEmpty()) {
                String kw = keyword.trim();
                String name = R.str(row, "name");
                String code = R.str(row, "code");
                if ((name == null || !name.contains(kw)) && (code == null || !code.contains(kw))) {
                    continue;
                }
            }
            filtered.add(ServiceSupport.employeeView(row));
        }
        int total = filtered.size();
        int p = Math.max(1, page);
        int s = size <= 0 ? 20 : Math.min(size, 200);
        int from = Math.min((p - 1) * s, total);
        int to = Math.min(from + s, total);
        return R.of("total", total, "records", filtered.subList(from, to));
    }

    public Map<String, Object> create(Map<String, Object> body) {
        Map<String, Object> row = normalize(body, null);
        // 编码唯一（DB 唯一约束兜底，服务层先给可读提示）
        for (Map<String, Object> e : mapper.listEmployee()) {
            if (Objects.equals(R.str(e, "code"), R.str(row, "code"))) {
                throw new BizException("员工编码已存在：" + R.str(row, "code"));
            }
        }
        row.put("id", mapper.nextId());
        mapper.insertEmployee(row);
        return ServiceSupport.employeeView(mapper.employeeById(R.lng(row, "id")));
    }

    public Map<String, Object> update(long id, Map<String, Object> body) {
        Map<String, Object> existing = mapper.employeeById(id);
        if (existing == null) throw new BizException("员工不存在");
        Map<String, Object> row = normalize(R.merge(existing, body), existing);
        row.put("id", id);
        mapper.updateEmployee(row);
        return ServiceSupport.employeeView(mapper.employeeById(id));
    }

    /** 入参规范化+校验：必填、雇用形态、门店存在、薪资口径（月薪制须月薪、时薪制须时薪）。 */
    private Map<String, Object> normalize(Map<String, Object> body, Map<String, Object> existing) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", R.requireText(body, "code", "员工编码"));
        row.put("name", R.requireText(body, "name", "员工姓名"));
        String storeCode = R.requireText(body, "storeCode", "所属门店");
        if (!orgService.isStore(storeCode)) throw new BizException("门店不存在或已停用：" + storeCode);
        row.put("storeCode", storeCode);
        row.put("department", R.str(body, "department"));
        String type = R.requireText(body, "employmentType", "雇用形态");
        if (!EMPLOYMENT_TYPES.contains(type)) {
            throw new BizException("雇用形态应为 FULL_TIME/PART_TIME/ARUBAITO：" + type);
        }
        row.put("employmentType", type);
        row.put("hourlyWage", R.bd(body, "hourlyWage"));
        row.put("monthlySalary", R.bd(body, "monthlySalary"));
        if ("FULL_TIME".equals(type) && R.bd0(row, "monthlySalary").signum() <= 0) {
            throw new BizException("正社员须设置月薪 monthlySalary");
        }
        if (!"FULL_TIME".equals(type) && R.bd0(row, "hourlyWage").signum() <= 0) {
            throw new BizException("パート/アルバイト须设置时薪 hourlyWage");
        }
        row.put("skills", R.csvOf(body.get("skills")));
        String hireDate = R.str(body, "hireDate");
        if (hireDate != null) ServiceSupport.parseDate(hireDate, "入职日期");
        row.put("hireDate", hireDate);
        String birthDate = R.str(body, "birthDate");
        if (birthDate != null) ServiceSupport.parseDate(birthDate, "出生日期");
        row.put("birthDate", birthDate);
        row.put("transportAllowance", R.bd(body, "transportAllowance"));
        String status = R.str(body, "status");
        row.put("status", status == null || status.trim().isEmpty() ? "ACTIVE" : status.trim());
        return row;
    }
}
