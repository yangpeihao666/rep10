package com.sky.hr.domain;

import com.sky.hr.common.BizException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 工时分类单测：通常/残業/深夜跨午夜/休日/週残業/打卡序列。 */
class WorkTimeCalculatorTest {
    private final RuleParams p = new RuleParams();

    private WorkTimeCalculator.DayInput day(String date, boolean holiday, String... spans) {
        List<WorkTimeCalculator.Interval> intervals = new java.util.ArrayList<>();
        for (String s : spans) {
            String[] se = s.split("-");
            LocalDate d = LocalDate.parse(date);
            LocalDateTime start = LocalDateTime.of(d, java.time.LocalTime.parse(se[0]));
            LocalDateTime end = LocalDateTime.of(d, java.time.LocalTime.parse(se[1]));
            if (!end.isAfter(start)) end = end.plusDays(1);
            intervals.add(new WorkTimeCalculator.Interval(start, end));
        }
        return new WorkTimeCalculator.DayInput(LocalDate.parse(date), intervals, holiday);
    }

    @Test
    void 平日8小时内全通常() {
        var r = WorkTimeCalculator.classifyDay(day("2026-12-21", false, "09:00-12:00", "13:00-18:00"), p);
        assertEquals(480, r.regularMinutes());
        assertEquals(0, r.overtimeMinutes());
        assertEquals(0, r.nightMinutes());
    }

    @Test
    void 平日超8小时分残業() {
        var r = WorkTimeCalculator.classifyDay(day("2026-12-21", false, "09:00-12:00", "13:00-20:00"), p);
        assertEquals(480, r.regularMinutes());
        assertEquals(120, r.overtimeMinutes());
    }

    @Test
    void 深夜跨午夜逐分钟判定() {
        // 17:00-01:00（休憩已扣假设连续）：深夜=22:00-01:00 共180分
        var r = WorkTimeCalculator.classifyDay(day("2026-12-21", false, "17:00-01:00"), p);
        assertEquals(480, r.totalMinutes());
        assertEquals(180, r.nightMinutes());
    }

    @Test
    void 早朝5点前算深夜() {
        // 04:00-09:00：深夜04:00-05:00=60分
        var r = WorkTimeCalculator.classifyDay(day("2026-12-21", false, "04:00-09:00"), p);
        assertEquals(60, r.nightMinutes());
    }

    @Test
    void 法定休日全计休日不分残業() {
        var r = WorkTimeCalculator.classifyDay(day("2026-12-20", true, "09:00-19:00"), p);
        assertEquals(600, r.holidayMinutes());
        assertEquals(0, r.regularMinutes());
        assertEquals(0, r.overtimeMinutes());
    }

    @Test
    void 休日深夜叠加标记() {
        var r = WorkTimeCalculator.classifyDay(day("2026-12-20", true, "17:00-23:00"), p);
        assertEquals(360, r.holidayMinutes());
        assertEquals(60, r.nightMinutes());
    }

    @Test
    void 週40小时超分再分类残業() {
        // 周一至周六每天8h：日残業0，週通常48h -> 週残業8h=480分
        List<WorkTimeCalculator.DayInput> days = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            days.add(day("2026-12-" + (21 + i), false, "09:00-17:00"));
        }
        var m = WorkTimeCalculator.classifyMonth(days, p);
        assertEquals(2400, m.regularMinutes());
        assertEquals(480, m.overtimeMinutes());
        assertEquals(6, m.workDays());
    }

    @Test
    void 打卡序列扣休憩成区间() {
        var punches = List.of(
                new WorkTimeCalculator.Punch("CLOCK_IN", LocalDateTime.parse("2026-12-21T09:00")),
                new WorkTimeCalculator.Punch("BREAK_START", LocalDateTime.parse("2026-12-21T12:00")),
                new WorkTimeCalculator.Punch("BREAK_END", LocalDateTime.parse("2026-12-21T13:00")),
                new WorkTimeCalculator.Punch("CLOCK_OUT", LocalDateTime.parse("2026-12-21T18:00")));
        var intervals = WorkTimeCalculator.intervalsFromPunches(punches);
        assertEquals(2, intervals.size());
        assertEquals(480, intervals.stream().mapToLong(WorkTimeCalculator.Interval::minutes).sum());
        assertEquals("FINISHED", WorkTimeCalculator.statusFromPunches(punches));
    }

    @Test
    void 打卡顺序非法抛错() {
        var punches = List.of(
                new WorkTimeCalculator.Punch("CLOCK_OUT", LocalDateTime.parse("2026-12-21T18:00")));
        assertThrows(BizException.class, () -> WorkTimeCalculator.intervalsFromPunches(punches));
        var dup = List.of(
                new WorkTimeCalculator.Punch("CLOCK_IN", LocalDateTime.parse("2026-12-21T09:00")),
                new WorkTimeCalculator.Punch("CLOCK_IN", LocalDateTime.parse("2026-12-21T10:00")));
        assertThrows(BizException.class, () -> WorkTimeCalculator.intervalsFromPunches(dup));
    }

    @Test
    void 未收班区间不计工时() {
        var punches = List.of(
                new WorkTimeCalculator.Punch("CLOCK_IN", LocalDateTime.parse("2026-12-21T09:00")));
        assertTrue(WorkTimeCalculator.intervalsFromPunches(punches).isEmpty());
        assertEquals("WORKING", WorkTimeCalculator.statusFromPunches(punches));
    }
}
