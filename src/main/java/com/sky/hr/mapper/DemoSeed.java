package com.sky.hr.mapper;

import com.alibaba.fastjson.JSON;
import com.sky.hr.common.PasswordHasher;
import com.sky.hr.common.R;
import com.sky.hr.domain.PayrollCalculator;
import com.sky.hr.domain.RuleParams;
import com.sky.hr.domain.WorkTimeCalculator;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * demo 种子数据（相对日期生成，任何一天启动演示口径一致）：
 * 组织（本部/関東エリア/3门店/部门）、20员工混合雇用形态（含1名17岁アルバイト）、
 * 本周排班、上月全月打卡+工资样本（已月结锁定+LABOR_COST_CLOSED Outbox）、
 * 本月至今打卡、待审批修正/希望休/代班各若干（门户待办演示）。
 * 演示账号口令均为 Hr@123456（固定盐哈希，仅本地演示，上线必须改密/删除）。
 */
final class DemoSeed {
    private DemoSeed() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static long seq = 1;

    /** 员工种子行：id,姓名,门店,部门,雇用形态,时薪,月薪,技能,出生年偏移,交通费 */
    private record Emp(long id, String name, String store, String dept, String type,
                       Integer hourly, Integer monthly, String skills, int age, int transport) {}

    private static final List<Emp> EMPS = List.of(
            new Emp(1, "佐藤健", "SH001", "ホール", "FULL_TIME", null, 380000, "ホール,レジ,店長業務", 38, 15000),
            new Emp(2, "高橋美咲", "SH001", "ホール", "PART_TIME", 1250, null, "ホール,ドリンク", 29, 8000),
            new Emp(3, "鈴木大輔", "SH001", "キッチン", "FULL_TIME", null, 340000, "キッチン,仕込み", 33, 12000),
            new Emp(4, "田中由美", "SH001", "ホール", "PART_TIME", 1200, null, "ホール,レジ", 45, 6000),
            new Emp(5, "伊藤翔太", "SH001", "キッチン", "PART_TIME", 1300, null, "キッチン", 26, 8000),
            new Emp(6, "渡辺恵", "SH001", "ホール", "PART_TIME", 1150, null, "ホール", 52, 5000),
            new Emp(7, "山本蓮", "SH001", "キッチン", "ARUBAITO", 1150, null, "キッチン,洗い場", 21, 5000),
            new Emp(8, "中村葵", "SH001", "ホール", "ARUBAITO", 1100, null, "ホール,ドリンク", 20, 5000),
            new Emp(9, "小林颯", "SH001", "ホール", "ARUBAITO", 1100, null, "ホール", 19, 4000),
            new Emp(10, "加藤凛", "SH001", "ホール", "ARUBAITO", 1050, null, "ホール", 17, 3000),
            new Emp(11, "吉田誠", "SH002", "ホール", "FULL_TIME", null, 360000, "ホール,レジ,店長業務", 41, 14000),
            new Emp(12, "山田真理", "SH002", "キッチン", "FULL_TIME", null, 320000, "キッチン,仕込み", 35, 11000),
            new Emp(13, "佐々木亮", "SH002", "ホール", "PART_TIME", 1250, null, "ホール,ドリンク", 31, 7000),
            new Emp(14, "山口智子", "SH002", "ホール", "PART_TIME", 1200, null, "ホール,レジ", 48, 6000),
            new Emp(15, "松本海", "SH002", "キッチン", "ARUBAITO", 1150, null, "キッチン", 22, 5000),
            new Emp(16, "井上結衣", "SH002", "ホール", "ARUBAITO", 1100, null, "ホール", 20, 4000),
            new Emp(17, "木村拓也", "SH003", "ホール", "FULL_TIME", null, 350000, "ホール,レジ,店長業務", 36, 13000),
            new Emp(18, "林沙織", "SH003", "キッチン", "FULL_TIME", null, 310000, "キッチン", 30, 10000),
            new Emp(19, "清水和子", "SH003", "ホール", "PART_TIME", 1200, null, "ホール,レジ", 55, 5000),
            new Emp(20, "森大和", "SH003", "キッチン", "ARUBAITO", 1100, null, "キッチン,洗い場", 23, 5000)
    );

    /** 班次形态：开始,结束,休憩分（按雇用形态与序号轮换）。 */
    private record Pattern(String start, String end, int breakMinutes) {}

    private static Pattern patternOf(Emp e) {
        return switch (e.type()) {
            case "FULL_TIME" -> new Pattern("09:00", "18:00", 60);
            case "PART_TIME" -> (e.id() % 2 == 0)
                    ? new Pattern("10:00", "15:00", 0)
                    : new Pattern("11:00", "16:00", 0);
            default -> e.age() < 18
                    ? new Pattern("17:00", "21:00", 0)          // 未成年不排深夜
                    : (e.id() % 2 == 0)
                        ? new Pattern("17:00", "23:00", 45)     // 含深夜1h，割増演示
                        : new Pattern("17:00", "22:00", 0);
        };
    }

    /** 该员工该日是否出勤（轮休：正社员/パート週5、アルバイト週4，序号错开）。 */
    private static boolean worksOn(Emp e, LocalDate date) {
        int dow = date.getDayOfWeek().getValue(); // 1=周一
        if ("ARUBAITO".equals(e.type())) {
            return (dow + (int) e.id()) % 7 < 4;
        }
        // 正社员/パート周日原则休（法定休日）；正社员个别周日出勤作休日割増演示：
        // id%3==0 者每月第一、二个周日出勤
        if (dow == 7) {
            return "FULL_TIME".equals(e.type()) && e.id() % 3 == 0 && date.getDayOfMonth() <= 14;
        }
        return (dow + (int) e.id()) % 7 < 5;
    }

    static void populate(InMemoryHrMapper db) {
        seq = 1;
        LocalDate today = LocalDate.now();
        seedOrg(db);
        seedEmployees(db, today);
        seedUsers(db);
        seedWeekShifts(db, today);
        // 上月打卡 -> 工资样本 -> 月结锁定 + 人工成本事件（H3/H4 演示闭环）
        YearMonth lastMonth = YearMonth.from(today).minusMonths(1);
        Map<Long, List<WorkTimeCalculator.DayInput>> lastMonthDays = seedPunches(db, lastMonth.atDay(1), lastMonth.atEndOfMonth());
        seedPayrollAndClose(db, lastMonth, lastMonthDays);
        // 本月至今打卡（不含今天，今天单独相对当前时刻生成）
        if (today.getDayOfMonth() > 1) {
            seedPunches(db, today.withDayOfMonth(1), today.minusDays(1));
        }
        seedTodayPunches(db, today);
        seedRequests(db, today);
    }

    private static void seedOrg(InMemoryHrMapper db) {
        Object[][] orgs = {
                {"HQ", "集团本部", "HQ", null, 1},
                {"AREA-KANTO", "関東エリア", "AREA", "HQ", 1},
                {"SH001", "新宿店", "STORE", "AREA-KANTO", 1},
                {"SH002", "池袋店", "STORE", "AREA-KANTO", 2},
                {"SH003", "横浜店", "STORE", "AREA-KANTO", 3},
                {"SH001-HALL", "ホール", "DEPARTMENT", "SH001", 1},
                {"SH001-KITCHEN", "キッチン", "DEPARTMENT", "SH001", 2},
                {"SH002-HALL", "ホール", "DEPARTMENT", "SH002", 1},
                {"SH002-KITCHEN", "キッチン", "DEPARTMENT", "SH002", 2},
                {"SH003-HALL", "ホール", "DEPARTMENT", "SH003", 1},
                {"SH003-KITCHEN", "キッチン", "DEPARTMENT", "SH003", 2},
        };
        for (Object[] o : orgs) {
            db.insertOrg(R.of("id", seq++, "code", o[0], "name", o[1], "type", o[2],
                    "parentCode", o[3], "sortNo", o[4], "status", 1));
        }
    }

    private static void seedEmployees(InMemoryHrMapper db, LocalDate today) {
        for (Emp e : EMPS) {
            db.insertEmployee(R.of(
                    "id", e.id(), "code", String.format("E%04d", e.id()), "name", e.name(),
                    "storeCode", e.store(), "department", e.dept(), "employmentType", e.type(),
                    "hourlyWage", e.hourly(), "monthlySalary", e.monthly(), "skills", e.skills(),
                    "hireDate", today.minusYears(1 + e.id() % 5).toString(),
                    "birthDate", today.minusYears(e.age()).minusMonths(2).toString(),
                    "transportAllowance", e.transport(), "status", "ACTIVE"));
        }
    }

    private static void seedUsers(InMemoryHrMapper db) {
        String hash = PasswordHasher.hashWithSalt("Hr@123456",
                "sky-hr-demo-salt".getBytes(StandardCharsets.UTF_8));
        db.insertUser(R.of("id", 1L, "username", "admin", "passwordHash", hash, "name", "人事管理者",
                "role", "HR", "storeCode", null, "employeeId", null, "status", 1));
        db.insertUser(R.of("id", 2L, "username", "manager1", "passwordHash", hash, "name", "佐藤健",
                "role", "STORE_MANAGER", "storeCode", "SH001", "employeeId", 1L, "status", 1));
        db.insertUser(R.of("id", 3L, "username", "employee1", "passwordHash", hash, "name", "高橋美咲",
                "role", "EMPLOYEE", "storeCode", "SH001", "employeeId", 2L, "status", 1));
    }

    private static void seedWeekShifts(InMemoryHrMapper db, LocalDate today) {
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        for (Emp e : EMPS) {
            Pattern pat = patternOf(e);
            for (int d = 0; d < 7; d++) {
                LocalDate date = monday.plusDays(d);
                if (!worksOn(e, date)) continue;
                db.insertShift(R.of("id", seq++, "employeeId", e.id(), "storeCode", e.store(),
                        "shiftDate", date.toString(), "startTime", pat.start(), "endTime", pat.end(),
                        "breakMinutes", pat.breakMinutes(), "position", e.dept(),
                        // 过去日期视为已发布，今天起为草稿（发布流程可演示）
                        "status", date.isBefore(today) ? "PUBLISHED" : "DRAFT"));
            }
        }
    }

    /**
     * 区间内按班次形态生成打卡（确定性微扰：迟到/残業各若干），
     * 返回各员工逐日劳动区间供工资样本计算（与打卡行同源，保证样本可复算）。
     */
    private static Map<Long, List<WorkTimeCalculator.DayInput>> seedPunches(
            InMemoryHrMapper db, LocalDate from, LocalDate to) {
        RuleParams params = new RuleParams();
        Map<Long, List<WorkTimeCalculator.DayInput>> byEmp = new HashMap<>();
        for (Emp e : EMPS) {
            Pattern pat = patternOf(e);
            List<WorkTimeCalculator.DayInput> days = new ArrayList<>();
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                if (!worksOn(e, date)) continue;
                int jitter = (int) ((e.id() * 7 + date.getDayOfMonth() * 3) % 11) - 5; // -5..+5分
                LocalDateTime in = LocalDateTime.of(date, LocalTime.parse(pat.start())).plusMinutes(jitter);
                LocalDateTime out = LocalDateTime.of(date, LocalTime.parse(pat.end()));
                if (out.isBefore(in)) out = out.plusDays(1);
                // 约每4天残業1h（正社员/パート）
                if ((e.id() + date.getDayOfMonth()) % 4 == 0 && !"ARUBAITO".equals(e.type())) {
                    out = out.plusMinutes(60);
                }
                List<WorkTimeCalculator.Punch> punches = new ArrayList<>();
                punches.add(new WorkTimeCalculator.Punch("CLOCK_IN", in));
                if (pat.breakMinutes() > 0) {
                    LocalDateTime breakStart = in.plusHours(3);
                    punches.add(new WorkTimeCalculator.Punch("BREAK_START", breakStart));
                    punches.add(new WorkTimeCalculator.Punch("BREAK_END",
                            breakStart.plusMinutes(pat.breakMinutes())));
                }
                punches.add(new WorkTimeCalculator.Punch("CLOCK_OUT", out));
                for (WorkTimeCalculator.Punch p : punches) {
                    db.insertPunch(R.of("id", seq++, "employeeId", e.id(),
                            "punchDate", date.toString(), "punchType", p.type(),
                            "punchTime", p.time().format(TS), "source", "DEMO_SEED"));
                }
                days.add(new WorkTimeCalculator.DayInput(date,
                        WorkTimeCalculator.intervalsFromPunches(punches),
                        WorkTimeCalculator.isHoliday(date, params)));
            }
            byEmp.put(e.id(), days);
        }
        return byEmp;
    }

    /** 上月工资样本 + 月结锁定 + 按门店 LABOR_COST_CLOSED Outbox（金额字符串，eventId 幂等键）。 */
    private static void seedPayrollAndClose(InMemoryHrMapper db, YearMonth month,
                                            Map<Long, List<WorkTimeCalculator.DayInput>> byEmp) {
        RuleParams params = new RuleParams();
        Map<String, BigDecimal> storeTotals = new TreeMap<>();
        Map<String, Integer> storeCounts = new TreeMap<>();
        for (Emp e : EMPS) {
            PayrollCalculator.Payslip slip = PayrollCalculator.calculate(
                    new PayrollCalculator.EmployeePayInput(e.type(),
                            e.hourly() == null ? null : BigDecimal.valueOf(e.hourly()),
                            e.monthly() == null ? null : BigDecimal.valueOf(e.monthly()),
                            BigDecimal.valueOf(e.transport())),
                    byEmp.getOrDefault(e.id(), List.of()), params);
            db.insertPayroll(R.of("id", seq++, "employeeId", e.id(), "month", month.toString(),
                    "storeCode", e.store(), "employmentType", e.type(),
                    "basePay", slip.basePay(), "overtimePay", slip.overtimePay(),
                    "nightPay", slip.nightPay(), "holidayPay", slip.holidayPay(),
                    "transportAllowance", slip.transportAllowance(), "totalPay", slip.totalPay(),
                    "regularMinutes", slip.regularMinutes(), "overtimeMinutes", slip.overtimeMinutes(),
                    "nightMinutes", slip.nightMinutes(), "holidayMinutes", slip.holidayMinutes(),
                    "workDays", slip.workDays(), "status", "CLOSED"));
            storeTotals.merge(e.store(), slip.totalPay(), BigDecimal::add);
            storeCounts.merge(e.store(), 1, Integer::sum);
        }
        db.insertMonthClose(R.of("id", seq++, "month", month.toString(), "locked", 1,
                "unlockStatus", "NONE", "closedBy", "admin",
                "closedAt", month.plusMonths(1).atDay(1).atTime(10, 0).format(TS),
                "unlockRequestedBy", null));
        for (Map.Entry<String, BigDecimal> en : storeTotals.entrySet()) {
            String eventId = "LABOR_COST_CLOSED-" + month + "-" + en.getKey();
            // 财务契约 payload：contractVersion/storeCode/month/totalLaborCost（金额字符串）/employeeCount
            String total = en.getValue().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
            Map<String, Object> payload = R.of("contractVersion", 1, "month", month.toString(),
                    "storeCode", en.getKey(), "costCenter", en.getKey(),
                    "totalLaborCost", total, "amount", total,
                    "employeeCount", storeCounts.getOrDefault(en.getKey(), 0),
                    "aggregateVersion", 1, "currency", "JPY");
            Map<String, Object> envelope = R.of("eventId", eventId, "contractVersion", 1,
                    "eventType", "LABOR_COST_CLOSED",
                    "aggregateId", month + ":" + en.getKey(), "aggregateVersion", 1,
                    "occurredAt", month.plusMonths(1).atDay(1).atTime(10, 0).toString(),
                    "source", "sky-hr", "payload", payload);
            db.insertOutbox(R.of("id", seq++, "eventId", eventId, "topic", "hr-events",
                    "eventType", "LABOR_COST_CLOSED", "aggregateId", month + ":" + en.getKey(),
                    "payloadJson", JSON.toJSONString(envelope), "status", "PENDING", "attempts", 0,
                    "createdAt", month.plusMonths(1).atDay(1).atTime(10, 0).format(TS), "sentAt", null));
        }
    }

    /** 今日打卡：employee1 等数人工作中（相对当前时刻，保证状态 WORKING 可继续打卡演示）。 */
    private static void seedTodayPunches(InMemoryHrMapper db, LocalDate today) {
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        // employee1（id=2）与同店数人：3小时前上班、1小时前休憩45分后复工（时刻钳制在今天内）
        for (long empId : new long[]{1L, 2L, 3L, 4L}) {
            LocalDateTime in = now.minusHours(3);
            if (in.toLocalDate().isBefore(today)) in = today.atTime(0, 5);
            insertPunch(db, empId, today, "CLOCK_IN", in);
            LocalDateTime breakStart = in.plusHours(2);
            if (breakStart.isBefore(now.minusMinutes(50))) {
                insertPunch(db, empId, today, "BREAK_START", breakStart);
                insertPunch(db, empId, today, "BREAK_END", breakStart.plusMinutes(45));
            }
        }
    }

    private static void insertPunch(InMemoryHrMapper db, long empId, LocalDate date,
                                    String type, LocalDateTime time) {
        db.insertPunch(R.of("id", seq++, "employeeId", empId, "punchDate", date.toString(),
                "punchType", type, "punchTime", time.format(TS), "source", "DEMO_SEED"));
    }

    /** 待审批样本：修正2件、希望休1件、代班1件（门户待办演示）。 */
    private static void seedRequests(InMemoryHrMapper db, LocalDate today) {
        String now = LocalDateTime.now().format(TS);
        db.insertCorrection(R.of("id", seq++, "employeeId", 2L,
                "corrDate", today.minusDays(1).toString(), "requestedType", "CLOCK_OUT",
                "requestedTime", "15:30", "reason", "打下班卡遗漏", "status", "PENDING",
                "approver", null, "createdAt", now));
        db.insertCorrection(R.of("id", seq++, "employeeId", 7L,
                "corrDate", today.minusDays(2).toString(), "requestedType", "CLOCK_IN",
                "requestedTime", "17:00", "reason", "打卡机故障", "status", "PENDING",
                "approver", null, "createdAt", now));
        LocalDate nextMonday = today.plusDays(8 - today.getDayOfWeek().getValue());
        db.insertDayoff(R.of("id", seq++, "employeeId", 2L, "reqDate", nextMonday.plusDays(2).toString(),
                "reason", "家庭事务", "status", "PENDING", "createdAt", now));
        // 代班：找本周 employee1 的一个班次（优先草稿，无草稿时任一班次，保证种子稳定）
        List<Map<String, Object>> empShifts = new ArrayList<>();
        for (Map<String, Object> s : db.listShift()) {
            if (R.lng(s, "employeeId") == 2L) empShifts.add(s);
        }
        empShifts.sort(Comparator.comparing(s -> !"DRAFT".equals(R.str(s, "status"))));
        if (!empShifts.isEmpty()) {
            db.insertSwap(R.of("id", seq++, "fromEmployeeId", 2L, "toEmployeeId", 4L,
                    "shiftId", R.lng(empShifts.get(0), "id"), "reason", "当日有事，请田中さん代班",
                    "status", "PENDING", "createdAt", now));
        }
    }
}
