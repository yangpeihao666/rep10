package com.sky.hr.service;

import com.sky.hr.common.R;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/** 组织树（H0）：本部/エリア/门店/部门按 parentCode 组装嵌套 children。 */
@Service
public class OrgService {
    private final HrMapper mapper;
    public OrgService(HrMapper mapper) { this.mapper = mapper; }

    public List<Map<String, Object>> tree() {
        List<Map<String, Object>> rows = mapper.listOrg();
        rows.sort(Comparator.comparingInt(r -> R.int0(r, "sortNo")));
        Map<String, Map<String, Object>> nodes = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (R.int0(row, "status") != 1) continue;
            nodes.put(R.str(row, "code"), R.of(
                    "code", R.str(row, "code"), "name", R.str(row, "name"),
                    "type", R.str(row, "type"), "children", new ArrayList<>()));
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> node = nodes.get(R.str(row, "code"));
            if (node == null) continue;
            Map<String, Object> parent = nodes.get(R.str(row, "parentCode"));
            if (parent == null) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children =
                        (List<Map<String, Object>>) parent.get("children");
                children.add(node);
            }
        }
        return roots;
    }

    /** 门店编码集合（校验员工/排班 storeCode 合法性用）。 */
    public boolean isStore(String code) {
        if (code == null) return false;
        Map<String, Object> org = mapper.orgByCode(code);
        return org != null && "STORE".equals(R.str(org, "type")) && R.int0(org, "status") == 1;
    }
}
