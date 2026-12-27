package com.sky.hr.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 工资割増计算纯逻辑（H3）：工时分类分钟 -> 工资明细金额（日元，整数丸め）。
 *
 * 明细口径（与 API payslip 字段一致，前端直接展示）：
 * - basePay：通常分。时薪制=通常分钟×时薪；月薪制=月薪全额（固定）。
 * - overtimePay：残業分全额（残業分钟×时薪×1.25），月薪制亦在月薪外全额支给。
 * - nightPay：深夜割増分のみ（深夜分钟×时薪×0.25），与通常/残業/休日叠加——
 *   即深夜残業实际倍率 1.25+0.25=1.50、深夜休日 1.35+0.25=1.60。
 * - holidayPay：休日分全额（休日分钟×时薪×1.35）。
 * - transportAllowance：员工档案月額交通费（当月有出勤才支给，演示口径）。
 * - 时薪换算：时薪制用档案 hourlyWage；月薪制 monthlySalary/160h（参数可配）。
 * 各明细独立四舍五入到日元，totalPay=明细合计（工资条对账以明细和为准）。
 * 社会保険料/所得税控除不在本期范围（见设计说明遗留）。
 */
public final class PayrollCalculator {
    private PayrollCalculator() {}

    /** 员工薪酬输入。 */
    public record EmployeePayInput(String employmentType, BigDecimal hourlyWage,
                                   BigDecimal monthlySalary, BigDecimal transportAllowance) {
        public boolean isMonthly() {
            return "FULL_TIME".equals(employmentType);
        }
    }

    /** 工资明细结果（金额日元整数，分钟为分类口径）。 */
    public record Payslip(BigDecimal basePay, BigDecimal overtimePay, BigDecimal nightPay,
                          BigDecimal holidayPay, BigDecimal transportAllowance, BigDecimal totalPay,
                          int regularMinutes, int overtimeMinutes, int nightMinutes,
                          int holidayMinutes, int workDays) {}

    /** 折算时薪：月薪制=月薪/标准工时，时薪制=档案时薪。 */
    public static BigDecimal hourlyRate(EmployeePayInput emp, RuleParams p) {
        if (emp.isMonthly()) {
            BigDecimal salary = emp.monthlySalary() == null ? BigDecimal.ZERO : emp.monthlySalary();
            return salary.divide(p.monthlyStandardHours, 4, RoundingMode.HALF_UP);
        }
        return emp.hourlyWage() == null ? BigDecimal.ZERO : emp.hourlyWage();
    }

    /** 由月次工时分类直接算明细（服务层集计后调用；单测可直测割増）。 */
    public static Payslip calculate(EmployeePayInput emp,
                                    WorkTimeCalculator.MonthResult work,
                                    RuleParams p) {
        BigDecimal hourly = hourlyRate(emp, p);
        BigDecimal basePay = emp.isMonthly()
                ? yen(emp.monthlySalary() == null ? BigDecimal.ZERO : emp.monthlySalary())
                : yen(minutesPay(work.regularMinutes(), hourly, BigDecimal.ONE));
        BigDecimal overtimePay = yen(minutesPay(work.overtimeMinutes(), hourly, p.overtimeRate));
        BigDecimal nightPay = yen(minutesPay(work.nightMinutes(), hourly, p.nightPremium));
        BigDecimal holidayPay = yen(minutesPay(work.holidayMinutes(), hourly, p.holidayRate));
        BigDecimal transport = work.workDays() > 0 && emp.transportAllowance() != null
                ? yen(emp.transportAllowance()) : BigDecimal.ZERO;
        BigDecimal total = basePay.add(overtimePay).add(nightPay).add(holidayPay).add(transport);
        return new Payslip(basePay, overtimePay, nightPay, holidayPay, transport, total,
                work.regularMinutes(), work.overtimeMinutes(), work.nightMinutes(),
                work.holidayMinutes(), work.workDays());
    }

    /** 便捷入口：逐日工时 -> 集计 -> 明细。 */
    public static Payslip calculate(EmployeePayInput emp,
                                    List<WorkTimeCalculator.DayInput> days,
                                    RuleParams p) {
        return calculate(emp, WorkTimeCalculator.classifyMonth(days, p), p);
    }

    private static BigDecimal minutesPay(int minutes, BigDecimal hourly, BigDecimal rate) {
        return hourly.multiply(rate)
                .multiply(BigDecimal.valueOf(minutes))
                .divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal yen(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP);
    }
}
