package com.sky.hr.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 排班约束引擎单测：休憩/未成年深夜/深夜标记/连续/週休日/36協定/覆盖率/重叠/希望休。 */
class ShiftConstraintEngineTest {
    private final RuleParams p = new RuleParams();
    private final LocalDate monday = LocalDate.parse("2026-12-21"); // 周一
    private long seq = 1;

    private ShiftConstraintEngine.ShiftInput shift(long empId, String date,
                                                  String start, String end, int breakMin) {
        return new ShiftConstraintEngine.ShiftInput(seq++, empId, LocalDate.parse(date),
                start, end, breakMin, "DRAFT");
    }

    private Map<Long, ShiftConstraintEngine.EmployeeInput> employees() {
        return Map.of(
                1L, new ShiftConstraintEngine.EmployeeInput(1L, "成人A", LocalDate.parse("1990-01-01"), "FULL_TIME"),
                2L, new ShiftConstraintEngine.EmployeeInput(2L, "未成年B", LocalDate.parse("2009-06-01"), "ARUBAITO"));
    }

    private ShiftConstraintEngine.Result validate(List<ShiftConstraintEngine.ShiftInput> shifts) {
        return ShiftConstraintEngine.validate(shifts, employees(), List.of(), monday, p);
    }

    private boolean hasRule(ShiftConstraintEngine.Result r, String rule) {
        return r.violations().stream().anyMatch(v -> rule.equals(v.rule()));
    }

    private String levelOf(ShiftConstraintEngine.Result r, String rule) {
        return r.violations().stream().filter(v -> rule.equals(v.rule()))
                .map(ShiftConstraintEngine.Violation::level).findFirst().orElse(null);
    }

    @Test
    void 劳动超6小时休憩不足45分报错() {
        // 9:00-16:00 在岗7h，休憩30 -> 劳动390分>360，须45
        var r = validate(List.of(shift(1, "2026-12-21", "09:00", "16:00", 30)));
        assertTrue(hasRule(r, "BREAK_INSUFFICIENT"));
        assertEquals("ERROR", levelOf(r, "BREAK_INSUFFICIENT"));
    }

    @Test
    void 劳动超8小时休憩须60分() {
        // 9:00-18:00 休憩45 -> 劳动495分>480，须60
        var r = validate(List.of(shift(1, "2026-12-21", "09:00", "18:00", 45)));
        assertTrue(hasRule(r, "BREAK_INSUFFICIENT"));
        // 休憩60则合规
        var ok = validate(List.of(shift(1, "2026-12-21", "09:00", "18:00", 60)));
        assertFalse(hasRule(ok, "BREAK_INSUFFICIENT"));
    }

    @Test
    void 劳动6小时以内可无休憩() {
        var r = validate(List.of(shift(1, "2026-12-21", "10:00", "16:00", 0)));
        assertFalse(hasRule(r, "BREAK_INSUFFICIENT"));
    }

    @Test
    void 未成年深夜禁止() {
        // 17岁排17:00-23:00 含深夜 -> ERROR
        var r = validate(List.of(shift(2, "2026-12-21", "17:00", "23:00", 45)));
        assertTrue(hasRule(r, "MINOR_NIGHT"));
        assertEquals("ERROR", levelOf(r, "MINOR_NIGHT"));
        assertFalse(hasRule(r, "NIGHT_WORK"));
    }

    @Test
    void 成人深夜仅标记警告() {
        var r = validate(List.of(shift(1, "2026-12-21", "17:00", "23:00", 45)));
        assertTrue(hasRule(r, "NIGHT_WORK"));
        assertEquals("WARN", levelOf(r, "NIGHT_WORK"));
        assertFalse(hasRule(r, "MINOR_NIGHT"));
    }

    @Test
    void 跨午夜班深夜判定() {
        var r = validate(List.of(shift(2, "2026-12-21", "20:00", "01:00", 45)));
        assertTrue(hasRule(r, "MINOR_NIGHT"));
    }

    @Test
    void 连续出勤超6天警告且无週休日报错() {
        List<ShiftConstraintEngine.ShiftInput> shifts = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            shifts.add(shift(1, monday.plusDays(i).toString(), "09:00", "17:00", 60));
        }
        var r = validate(shifts);
        assertTrue(hasRule(r, "CONSECUTIVE_DAYS"));
        assertEquals("WARN", levelOf(r, "CONSECUTIVE_DAYS"));
        assertTrue(hasRule(r, "WEEKLY_HOLIDAY"));
        assertEquals("ERROR", levelOf(r, "WEEKLY_HOLIDAY"));
    }

    @Test
    void 週休一日则无连续与週休违规() {
        List<ShiftConstraintEngine.ShiftInput> shifts = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            shifts.add(shift(1, monday.plusDays(i).toString(), "09:00", "17:00", 60));
        }
        var r = validate(shifts);
        assertFalse(hasRule(r, "CONSECUTIVE_DAYS"));
        assertFalse(hasRule(r, "WEEKLY_HOLIDAY"));
    }

    @Test
    void 月残業超36協定45小时警告() {
        // 12月每天劳动10h（残業2h），24天=48h>45h；目标周含12-21
        List<ShiftConstraintEngine.ShiftInput> shifts = new ArrayList<>();
        for (int d = 1; d <= 24; d++) {
            shifts.add(shift(1, String.format("2026-12-%02d", d), "09:00", "20:00", 60));
        }
        var r = validate(shifts);
        assertTrue(hasRule(r, "OVERTIME_36_MONTH"));
        assertEquals("WARN", levelOf(r, "OVERTIME_36_MONTH"));
    }

    @Test
    void 年残業超36協定360小时报错() {
        // 全年200天残業2h=400h>360h（分布各月，月上限不触发为主）
        List<ShiftConstraintEngine.ShiftInput> shifts = new ArrayList<>();
        LocalDate start = LocalDate.parse("2026-01-01");
        for (int i = 0; i < 200; i++) {
            shifts.add(shift(1, start.plusDays(i * 1L).toString(), "09:00", "20:00", 60));
        }
        // 目标周在2026年内（12-21周），年残業汇总含全年班次
        var r = validate(shifts);
        assertTrue(hasRule(r, "OVERTIME_36_YEAR"));
        assertEquals("ERROR", levelOf(r, "OVERTIME_36_YEAR"));
    }

    @Test
    void 同日班次重叠报错() {
        var r = validate(List.of(
                shift(1, "2026-12-21", "09:00", "15:00", 0),
                shift(1, "2026-12-21", "14:00", "20:00", 45)));
        assertTrue(hasRule(r, "SHIFT_OVERLAP"));
    }

    @Test
    void 希望休日排班警告() {
        var r = ShiftConstraintEngine.validate(
                List.of(shift(1, "2026-12-23", "09:00", "17:00", 60)),
                employees(),
                List.of(new ShiftConstraintEngine.DayoffInput(1L, LocalDate.parse("2026-12-23"))),
                monday, p);
        assertTrue(hasRule(r, "DAYOFF_CONFLICT"));
    }

    @Test
    void 覆盖率逐日逐小时与不足警告() {
        var r = validate(List.of(shift(1, "2026-12-21", "09:00", "18:00", 60)));
        assertEquals(7 * 14, r.coverage().size()); // 7天 * 9-23时14小时
        var monday9 = r.coverage().stream()
                .filter(c -> c.date().equals("2026-12-21") && c.hour() == 9).findFirst().orElseThrow();
        assertEquals(2, monday9.required());
        assertEquals(1, monday9.assigned());
        assertTrue(hasRule(r, "COVERAGE_SHORTAGE"));
    }

    @Test
    void 高峰时段所需人数更高() {
        var r = validate(List.of());
        var noon = r.coverage().stream()
                .filter(c -> c.date().equals("2026-12-21") && c.hour() == 12).findFirst().orElseThrow();
        assertEquals(3, noon.required());
    }
}
