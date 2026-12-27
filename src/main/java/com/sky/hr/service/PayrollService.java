package com.sky.hr.service;

import com.sky.hr.common.*;
import com.sky.hr.config.HrProperties;
import com.sky.hr.domain.PayrollCalculator;
import com.sky.hr.domain.RuleParams;
import com.sky.hr.domain.WorkTimeCalculator;
import com.sky.hr.mapper.HrMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;

/**
 * 工资（H3）与月结（H4）：工时集计->割増明细->落库/工资条/CSV；
 * 月结锁定同事务发 LABOR_COST_CLOSED（按门店/成本中心，金额字符串，eventId 幂等）。
 * 未计算月份的列表/工资条按当前打卡即时试算返回（不落库），前端无需先点计算才有数；
 * 正式口径以 calculate 落库行与月结锁定为准。
 */
@Service
public class PayrollService {
    private final HrMapper mapper;
    private final HrProperties properties;
    private final AttendanceService attendanceService;
    private final OutboxService outboxService;
    public PayrollService(HrMapper mapper, HrProperties properties,
                          AttendanceService attendanceService, OutboxService outboxService) {
        this.mapper = mapper; this.properties = properties;
        this.attendanceService = attendanceService; this.outboxService = outboxService;
    }

    // ---------- 列表 / 工资条 / CSV ----------
    public List<Map<String, Object>> list(String storeCode, String month) {
        CurrentUser user = CurrentUser.get();
        String scopeStore = ScopeGuard.resolveStore(user, storeCode);
        YearMonth ym = ServiceSupport.parseMonth(month);
        Map<Long, Map<String, Object>> stored = storedRows(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> emp : mapper.listEmployee()) {
            if (!ScopeGuard.canSeeEmployee(user, emp)) continue;
            if (scopeStore != null && !scopeStore.equals(R.str(emp, "storeCode"))) continue;
            Map<String, Object> row = stored.get(R.lng(emp, "id"));
            out.add(row != null ? payrollView(row, emp) : payrollView(computeRow(emp, ym), emp));
        }
        return out;
    }

    public Map<String, Object> payslip(long employeeId, String month) {
        CurrentUser user = CurrentUser.get();
        Map<String, Object> emp = attendanceService.requireEmployee(employeeId);
        ScopeGuard.assertEmployee(user, emp);
        YearMonth ym = ServiceSupport.parseMonth(month);
        Map<String, Object> row = storedRows(ym).get(employeeId);
        Map<String, Object> view = payrollView(row != null ? row : computeRow(emp, ym), emp);
        view.put("month", ym.toString());
        view.put("employeeCode", R.str(emp, "code"));
        view.put("storeCode", R.str(emp, "storeCode"));
        view.put("department", R.str(emp, "department"));
        view.put("locked", attendanceService.isLocked(ym));
        return view;
    }

    /** CSV 导出（UTF-8 BOM，Excel 日文环境直接打开不乱码）。 */
    public String exportCsv(String storeCode, String month) {
        YearMonth ym = ServiceSupport.parseMonth(month);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("month,employeeId,name,employmentType,basePay,overtimePay,nightPay,holidayPay,")
                .append("transportAllowance,totalPay,regularMinutes,overtimeMinutes,nightMinutes,holidayMinutes\n");
        for (Map<String, Object> row : list(storeCode, month)) {
            sb.append(ym).append(',')
                    .append(row.get("employeeId")).append(',')
                    .append(csvCell(R.str(row, "name"))).append(',')
                    .append(row.get("employmentType")).append(',')
                    .append(plain(row.get("basePay"))).append(',')
                    .append(plain(row.get("overtimePay"))).append(',')
                    .append(plain(row.get("nightPay"))).append(',')
                    .append(plain(row.get("holidayPay"))).append(',')
                    .append(plain(row.get("transportAllowance"))).append(',')
                    .append(plain(row.get("totalPay"))).append(',')
                    .append(row.get("regularMinutes")).append(',')
                    .append(row.get("overtimeMinutes")).append(',')
                    .append(row.get("nightMinutes")).append(',')
                    .append(row.get("holidayMinutes")).append('\n');
        }
        return sb.toString();
    }

    // ---------- 计算 / 月结 ----------
    /** 全员工资计算落库（人事）：锁定月份拒绝重算（须先解锁）。 */
    @Transactional
    public Map<String, Object> calculate(Map<String, Object> body) {
        YearMonth month = ServiceSupport.parseMonth(R.str(body, "month"));
        attendanceService.assertNotLocked(month, "重算工资");
        return doCalculate(month);
    }

    /**
     * 月结（人事）：算工资落库 -> 锁定 -> 按门店发 LABOR_COST_CLOSED（同事务）。
     * payload 按财务契约：contractVersion/storeCode/month/totalLaborCost
     * （金额字符串 2 位小数）/employeeCount，信封顶层带 aggregateVersion。
     * 幂等：已锁定月份重复调用直接返回 alreadyClosed，不重算不重发；
     * 解锁后再次月结 = 修正事件：新 eventId（...-vN）、aggregateVersion 递增、
     * 带 correctionOf 指向上一版 eventId，财务据此红冲旧凭证后按新版重记，
     * 净额只认修正后金额（不再是旧版 eventId 幂等挡下修正）。
     */
    @Transactional
    public Map<String, Object> closeMonth(Map<String, Object> body) {
        CurrentUser user = CurrentUser.get();
        YearMonth month = ServiceSupport.parseMonth(R.str(body, "month"));
        Map<String, Object> existing = mapper.monthCloseByMonth(month.toString());
        if (existing != null && R.int0(existing, "locked") == 1) {
            Map<String, Object> view = attendanceService.monthCloseView(existing);
            view.put("alreadyClosed", true);
            view.put("stores", storeTotals(month));
            return view;
        }
        doCalculate(month);
        if (existing == null) {
            mapper.insertMonthClose(R.of("id", mapper.nextId(), "month", month.toString(),
                    "locked", 1, "unlockStatus", "NONE", "closedBy", user.getUsername(),
                    "closedAt", ServiceSupport.nowTs(), "unlockRequestedBy", null));
        } else {
            Map<String, Object> upd = new LinkedHashMap<>(existing);
            upd.put("locked", 1);
            upd.put("unlockStatus", "NONE");
            upd.put("closedBy", user.getUsername());
            upd.put("closedAt", ServiceSupport.nowTs());
            upd.put("unlockRequestedBy", null);
            mapper.updateMonthClose(upd);
        }
        List<Map<String, Object>> stores = new ArrayList<>();
        for (Map<String, Object> st : storeTotals(month)) {
            String storeCode = R.str(st, "storeCode");
            String amount = R.str(st, "amount");
            int employeeCount = R.int0(st, "employeeCount");
            String aggregateId = month + ":" + storeCode;
            // 上一版事件（同聚合）：有则本次为修正，版本递增+correctionOf 指向上一版
            List<Map<String, Object>> prior = new ArrayList<>();
            for (Map<String, Object> o : mapper.listOutbox()) {
                if ("LABOR_COST_CLOSED".equals(R.str(o, "eventType"))
                        && aggregateId.equals(R.str(o, "aggregateId"))) prior.add(o);
            }
            int version = prior.size() + 1;
            String correctionOf = prior.isEmpty() ? null
                    : R.str(prior.get(prior.size() - 1), "eventId");
            String eventId = "LABOR_COST_CLOSED-" + month + "-" + storeCode
                    + (version > 1 ? "-v" + version : "");
            Map<String, Object> payload = R.of("contractVersion", 1,
                    "month", month.toString(), "storeCode", storeCode,
                    "costCenter", storeCode, "totalLaborCost", amount, "amount", amount,
                    "employeeCount", employeeCount, "currency", "JPY");
            if (new BigDecimal(amount).signum() <= 0) {
                // 零人件费不发事件（财务凭证金额不能为零，契约口径），视图标注跳过
                stores.add(R.of("storeCode", storeCode, "costCenter", storeCode,
                        "amount", amount, "totalLaborCost", amount,
                        "employeeCount", employeeCount, "skippedZero", true));
                continue;
            }
            outboxService.publish("LABOR_COST_CLOSED", aggregateId, payload,
                    eventId, version, correctionOf);
            Map<String, Object> view = R.of("storeCode", storeCode, "costCenter", storeCode,
                    "amount", amount, "totalLaborCost", amount,
                    "employeeCount", employeeCount, "eventId", eventId,
                    "aggregateVersion", version);
            if (correctionOf != null) view.put("correctionOf", correctionOf);
            stores.add(view);
        }
        Map<String, Object> view = attendanceService.monthCloseView(
                mapper.monthCloseByMonth(month.toString()));
        view.put("alreadyClosed", false);
        view.put("stores", stores);
        return view;
    }

    /** 计算并落库全员当月工资行（先删后插，重复计算覆盖）。 */
    private Map<String, Object> doCalculate(YearMonth month) {
        mapper.deletePayrollByMonth(month.toString());
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        for (Map<String, Object> emp : mapper.listEmployee()) {
            if (!"ACTIVE".equals(R.str(emp, "status"))) continue;
            Map<String, Object> row = computeRow(emp, month);
            row.put("id", mapper.nextId());
            row.put("status", "CALCULATED");
            mapper.insertPayroll(row);
            total = total.add(R.bd0(row, "totalPay"));
            count++;
        }
        return R.of("month", month.toString(), "count", count,
                "totalAmount", total.toPlainString());
    }

    /** 按门店汇总当月已落库工资总额+人数（金额字符串 2 位小数，财务事件口径）。 */
    private List<Map<String, Object>> storeTotals(YearMonth month) {
        Map<String, BigDecimal> totals = new TreeMap<>();
        Map<String, Integer> counts = new TreeMap<>();
        for (Map<String, Object> row : mapper.listPayroll()) {
            if (!month.toString().equals(R.str(row, "month"))) continue;
            totals.merge(R.str(row, "storeCode"), R.bd0(row, "totalPay"), BigDecimal::add);
            counts.merge(R.str(row, "storeCode"), 1, Integer::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : totals.entrySet()) {
            out.add(R.of("storeCode", e.getKey(), "costCenter", e.getKey(),
                    "amount", e.getValue().setScale(2, java.math.RoundingMode.HALF_UP)
                            .toPlainString(),
                    "employeeCount", counts.getOrDefault(e.getKey(), 0)));
        }
        return out;
    }

    // ---------- 计算核心 ----------
    /** 单员工当月工资行（未落库形态）：打卡集计 -> PayrollCalculator。 */
    Map<String, Object> computeRow(Map<String, Object> emp, YearMonth month) {
        RuleParams params = ServiceSupport.ruleParams(properties);
        List<WorkTimeCalculator.DayInput> days =
                attendanceService.dayInputs(R.lng(emp, "id"), month, params);
        PayrollCalculator.Payslip slip = PayrollCalculator.calculate(
                new PayrollCalculator.EmployeePayInput(R.str(emp, "employmentType"),
                        R.bd(emp, "hourlyWage"), R.bd(emp, "monthlySalary"),
                        R.bd(emp, "transportAllowance")),
                days, params);
        return R.of("employeeId", R.lng(emp, "id"), "month", month.toString(),
                "storeCode", R.str(emp, "storeCode"),
                "employmentType", R.str(emp, "employmentType"),
                "basePay", slip.basePay(), "overtimePay", slip.overtimePay(),
                "nightPay", slip.nightPay(), "holidayPay", slip.holidayPay(),
                "transportAllowance", slip.transportAllowance(), "totalPay", slip.totalPay(),
                "regularMinutes", slip.regularMinutes(), "overtimeMinutes", slip.overtimeMinutes(),
                "nightMinutes", slip.nightMinutes(), "holidayMinutes", slip.holidayMinutes(),
                "workDays", slip.workDays(), "status", "TRIAL");
    }

    private Map<Long, Map<String, Object>> storedRows(YearMonth month) {
        Map<Long, Map<String, Object>> map = new HashMap<>();
        for (Map<String, Object> row : mapper.listPayroll()) {
            if (month.toString().equals(R.str(row, "month"))) {
                map.put(R.lng(row, "employeeId"), row);
            }
        }
        return map;
    }

    private Map<String, Object> payrollView(Map<String, Object> row, Map<String, Object> emp) {
        return R.of("employeeId", R.lng(row, "employeeId"), "name", R.str(emp, "name"),
                "employmentType", R.str(row, "employmentType"),
                "basePay", R.bd0(row, "basePay"), "overtimePay", R.bd0(row, "overtimePay"),
                "nightPay", R.bd0(row, "nightPay"), "holidayPay", R.bd0(row, "holidayPay"),
                "transportAllowance", R.bd0(row, "transportAllowance"),
                "totalPay", R.bd0(row, "totalPay"),
                "regularMinutes", R.int0(row, "regularMinutes"),
                "overtimeMinutes", R.int0(row, "overtimeMinutes"),
                "nightMinutes", R.int0(row, "nightMinutes"),
                "holidayMinutes", R.int0(row, "holidayMinutes"));
    }

    private static String plain(Object v) {
        return v == null ? "0" : new BigDecimal(String.valueOf(v)).toPlainString();
    }

    private static String csvCell(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"")
                ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
