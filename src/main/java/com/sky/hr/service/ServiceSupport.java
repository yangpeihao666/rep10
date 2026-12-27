package com.sky.hr.service;

import com.sky.hr.common.BizException;
import com.sky.hr.common.R;
import com.sky.hr.config.HrProperties;
import com.sky.hr.domain.RuleParams;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 服务层共用小工具：规则参数组装、员工视图、日期解析（口径统一，避免各服务各写一份）。 */
final class ServiceSupport {
    private ServiceSupport() {}

    static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    /** HrProperties -> 纯逻辑 RuleParams（割増/36協定/覆盖率配置注入点）。 */
    static RuleParams ruleParams(HrProperties props) {
        RuleParams p = new RuleParams();
        p.overtimeRate = props.getPayroll().getOvertimeRate();
        p.nightPremium = props.getPayroll().getNightPremium();
        p.holidayRate = props.getPayroll().getHolidayRate();
        p.monthlyStandardHours = props.getPayroll().getMonthlyStandardHours();
        p.monthlyOvertimeLimitMinutes = props.getShift().getMonthlyOvertimeLimitMinutes();
        p.yearlyOvertimeLimitMinutes = props.getShift().getYearlyOvertimeLimitMinutes();
        p.applyCoverage(props.getShift().getOpenHour(), props.getShift().getCloseHour(),
                props.getShift().getDefaultRequired(), props.getShift().getPeakRequired(),
                props.getShift().getPeakHours());
        return p;
    }

    /** 员工行 -> API 视图（skills 逗号串转数组，其余字段直出）。 */
    static Map<String, Object> employeeView(Map<String, Object> row) {
        Map<String, Object> v = new LinkedHashMap<>(row);
        String skills = R.str(row, "skills");
        List<String> list = new ArrayList<>();
        if (skills != null) {
            for (String s : skills.split(",")) {
                if (!s.trim().isEmpty()) list.add(s.trim());
            }
        }
        v.put("skills", list);
        return v;
    }

    static LocalDate parseDate(String s, String label) {
        if (s == null || s.trim().isEmpty()) throw new BizException(label + "不能为空");
        try {
            return LocalDate.parse(s.trim());
        } catch (RuntimeException e) {
            throw new BizException(label + "格式应为 yyyy-MM-dd：" + s);
        }
    }

    static YearMonth parseMonth(String s) {
        if (s == null || s.trim().isEmpty()) return YearMonth.now();
        try {
            return YearMonth.parse(s.trim());
        } catch (RuntimeException e) {
            throw new BizException("month 格式应为 yyyy-MM：" + s);
        }
    }

    /** 本周周一（排班周口径：周一起算，与週休日/週残業一致）。 */
    static LocalDate mondayOf(LocalDate date) {
        return date.minusDays(date.getDayOfWeek().getValue() - 1L);
    }

    static String nowTs() {
        return LocalDateTime.now().format(TS);
    }

    /** 校验 HH:mm 时刻串。 */
    static void requireTime(String s, String label) {
        if (s == null || !s.trim().matches("([01]\\d|2[0-3]):[0-5]\\d")) {
            throw new BizException(label + "格式应为 HH:mm：" + s);
        }
    }
}
