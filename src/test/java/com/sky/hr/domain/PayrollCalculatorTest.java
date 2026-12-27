package com.sky.hr.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 割増计算单测：残業1.25/深夜+0.25叠加/休日1.35/月薪折算/交通费/丸め。 */
class PayrollCalculatorTest {
    private final RuleParams p = new RuleParams();

    private WorkTimeCalculator.MonthResult work(int regular, int overtime, int night, int holiday) {
        return new WorkTimeCalculator.MonthResult(regular, overtime, night, holiday,
                regular + overtime + holiday, 20);
    }

    @Test
    void 时薪制通常与残業割増() {
        var emp = new PayrollCalculator.EmployeePayInput("PART_TIME",
                new BigDecimal("1200"), null, new BigDecimal("8000"));
        // 通常100h=120000，残業10h*1200*1.25=15000，交通8000
        var slip = PayrollCalculator.calculate(emp, work(6000, 600, 0, 0), p);
        assertEquals(new BigDecimal("120000"), slip.basePay());
        assertEquals(new BigDecimal("15000"), slip.overtimePay());
        assertEquals(new BigDecimal("8000"), slip.transportAllowance());
        assertEquals(new BigDecimal("143000"), slip.totalPay());
    }

    @Test
    void 深夜割増与残業叠加() {
        var emp = new PayrollCalculator.EmployeePayInput("ARUBAITO",
                new BigDecimal("1000"), null, BigDecimal.ZERO);
        // 深夜残業10h：残業分12500 + 深夜分2500 = 实际1.50倍
        var slip = PayrollCalculator.calculate(emp, work(0, 600, 600, 0), p);
        assertEquals(new BigDecimal("12500"), slip.overtimePay());
        assertEquals(new BigDecimal("2500"), slip.nightPay());
        assertEquals(new BigDecimal("15000"), slip.totalPay());
    }

    @Test
    void 休日割増135与深夜叠加() {
        var emp = new PayrollCalculator.EmployeePayInput("PART_TIME",
                new BigDecimal("1000"), null, BigDecimal.ZERO);
        // 休日8h*1000*1.35=10800，深夜2h*1000*0.25=500
        var slip = PayrollCalculator.calculate(emp, work(0, 0, 120, 480), p);
        assertEquals(new BigDecimal("10800"), slip.holidayPay());
        assertEquals(new BigDecimal("500"), slip.nightPay());
    }

    @Test
    void 月薪制折算时薪160() {
        var emp = new PayrollCalculator.EmployeePayInput("FULL_TIME",
                null, new BigDecimal("320000"), new BigDecimal("10000"));
        // 折算时薪2000；base=月薪全额，残業10h*2000*1.25=25000
        var slip = PayrollCalculator.calculate(emp, work(9600, 600, 0, 0), p);
        assertEquals(new BigDecimal("320000"), slip.basePay());
        assertEquals(new BigDecimal("25000"), slip.overtimePay());
        assertEquals(new BigDecimal("355000"), slip.totalPay());
        assertEquals(0, new BigDecimal("2000").compareTo(PayrollCalculator.hourlyRate(emp, p)));
    }

    @Test
    void 无出勤不支给交通费() {
        var emp = new PayrollCalculator.EmployeePayInput("PART_TIME",
                new BigDecimal("1200"), null, new BigDecimal("8000"));
        var slip = PayrollCalculator.calculate(emp,
                new WorkTimeCalculator.MonthResult(0, 0, 0, 0, 0, 0), p);
        assertEquals(BigDecimal.ZERO, slip.transportAllowance());
        assertEquals(BigDecimal.ZERO, slip.totalPay());
    }

    @Test
    void 明细日元丸め合计一致() {
        var emp = new PayrollCalculator.EmployeePayInput("ARUBAITO",
                new BigDecimal("1050"), null, BigDecimal.ZERO);
        // 通常37分*1050/60=647.5 -> 648
        var slip = PayrollCalculator.calculate(emp, work(37, 0, 0, 0), p);
        assertEquals(new BigDecimal("648"), slip.basePay());
        assertEquals(slip.basePay().add(slip.overtimePay()).add(slip.nightPay())
                .add(slip.holidayPay()).add(slip.transportAllowance()), slip.totalPay());
    }

    @Test
    void 逐日入口集计后计算() {
        var emp = new PayrollCalculator.EmployeePayInput("PART_TIME",
                new BigDecimal("1200"), null, BigDecimal.ZERO);
        var day = new WorkTimeCalculator.DayInput(LocalDate.parse("2026-12-21"),
                List.of(new WorkTimeCalculator.Interval(
                        LocalDate.parse("2026-12-21").atTime(9, 0),
                        LocalDate.parse("2026-12-21").atTime(19, 0))), false);
        var slip = PayrollCalculator.calculate(emp, List.of(day), p);
        // 通常8h=9600，残業2h*1200*1.25=3000
        assertEquals(new BigDecimal("9600"), slip.basePay());
        assertEquals(new BigDecimal("3000"), slip.overtimePay());
    }
}
