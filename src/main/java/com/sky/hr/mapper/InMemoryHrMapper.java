package com.sky.hr.mapper;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * demo profile 内存仓储：HrMapper 的内存实现 + 相对日期种子（DemoSeed）。
 * 为什么存在：无 Oracle 时后端可冒烟启动、前端可联调、单测可当假 Mapper 用；
 * 服务层只依赖 HrMapper 接口，Oracle 注解实现与本类可互换，业务代码零分支。
 * 数据重启即重置（种子重新生成），仅演示用途；返回行均为拷贝，防外部改动污染仓储。
 */
@Component
@Profile("demo")
public class InMemoryHrMapper implements HrMapper {

    private final Map<String, List<Map<String, Object>>> tables = new ConcurrentHashMap<>();
    private final AtomicLong idSeq = new AtomicLong(1000);

    /** Spring 装配用：带演示种子。 */
    public InMemoryHrMapper() {
        this(true);
    }

    /** 单测用：seed=false 时空仓储，自行 insert 构造场景。 */
    public InMemoryHrMapper(boolean seed) {
        if (seed) DemoSeed.populate(this);
    }

    // ---- 通用仓储原语（DemoSeed 与各表方法共用） ----
    List<Map<String, Object>> table(String name) {
        return tables.computeIfAbsent(name, k -> Collections.synchronizedList(new ArrayList<>()));
    }

    List<Map<String, Object>> all(String name) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : table(name)) out.add(new LinkedHashMap<>(row));
        out.sort(Comparator.comparing(r -> ((Number) r.get("id")).longValue()));
        return out;
    }

    Map<String, Object> byId(String name, long id) {
        for (Map<String, Object> row : table(name)) {
            if (((Number) row.get("id")).longValue() == id) return new LinkedHashMap<>(row);
        }
        return null;
    }

    Map<String, Object> byField(String name, String field, Object value) {
        for (Map<String, Object> row : table(name)) {
            if (Objects.equals(row.get(field), value)) return new LinkedHashMap<>(row);
        }
        return null;
    }

    int insert(String name, Map<String, Object> m) {
        table(name).add(new LinkedHashMap<>(m));
        return 1;
    }

    int update(String name, Map<String, Object> m) {
        List<Map<String, Object>> rows = table(name);
        long id = ((Number) m.get("id")).longValue();
        for (int i = 0; i < rows.size(); i++) {
            if (((Number) rows.get(i).get("id")).longValue() == id) {
                rows.set(i, new LinkedHashMap<>(m));
                return 1;
            }
        }
        return 0;
    }

    int delete(String name, long id) {
        return table(name).removeIf(r -> ((Number) r.get("id")).longValue() == id) ? 1 : 0;
    }

    @Override public long nextId() { return idSeq.getAndIncrement(); }

    @Override public List<Map<String, Object>> listUser() { return all("User"); }
    @Override public Map<String, Object> userById(long id) { return byId("User", id); }
    @Override public int insertUser(Map<String, Object> m) { return insert("User", m); }
    @Override public int updateUser(Map<String, Object> m) { return update("User", m); }

    @Override public List<Map<String, Object>> listOrg() { return all("Org"); }
    @Override public Map<String, Object> orgById(long id) { return byId("Org", id); }
    @Override public int insertOrg(Map<String, Object> m) { return insert("Org", m); }
    @Override public int updateOrg(Map<String, Object> m) { return update("Org", m); }

    @Override public List<Map<String, Object>> listEmployee() { return all("Employee"); }
    @Override public Map<String, Object> employeeById(long id) { return byId("Employee", id); }
    @Override public int insertEmployee(Map<String, Object> m) { return insert("Employee", m); }
    @Override public int updateEmployee(Map<String, Object> m) { return update("Employee", m); }

    @Override public List<Map<String, Object>> listShift() { return all("Shift"); }
    @Override public Map<String, Object> shiftById(long id) { return byId("Shift", id); }
    @Override public int insertShift(Map<String, Object> m) { return insert("Shift", m); }
    @Override public int updateShift(Map<String, Object> m) { return update("Shift", m); }

    @Override public List<Map<String, Object>> listPunch() { return all("Punch"); }
    @Override public Map<String, Object> punchById(long id) { return byId("Punch", id); }
    @Override public int insertPunch(Map<String, Object> m) { return insert("Punch", m); }
    @Override public int updatePunch(Map<String, Object> m) { return update("Punch", m); }

    @Override public List<Map<String, Object>> listCorrection() { return all("Correction"); }
    @Override public Map<String, Object> correctionById(long id) { return byId("Correction", id); }
    @Override public int insertCorrection(Map<String, Object> m) { return insert("Correction", m); }
    @Override public int updateCorrection(Map<String, Object> m) { return update("Correction", m); }

    @Override public List<Map<String, Object>> listDayoff() { return all("Dayoff"); }
    @Override public Map<String, Object> dayoffById(long id) { return byId("Dayoff", id); }
    @Override public int insertDayoff(Map<String, Object> m) { return insert("Dayoff", m); }
    @Override public int updateDayoff(Map<String, Object> m) { return update("Dayoff", m); }

    @Override public List<Map<String, Object>> listSwap() { return all("Swap"); }
    @Override public Map<String, Object> swapById(long id) { return byId("Swap", id); }
    @Override public int insertSwap(Map<String, Object> m) { return insert("Swap", m); }
    @Override public int updateSwap(Map<String, Object> m) { return update("Swap", m); }

    @Override public List<Map<String, Object>> listMonthClose() { return all("MonthClose"); }
    @Override public Map<String, Object> monthCloseById(long id) { return byId("MonthClose", id); }
    @Override public int insertMonthClose(Map<String, Object> m) { return insert("MonthClose", m); }
    @Override public int updateMonthClose(Map<String, Object> m) { return update("MonthClose", m); }

    @Override public List<Map<String, Object>> listPayroll() { return all("Payroll"); }
    @Override public Map<String, Object> payrollById(long id) { return byId("Payroll", id); }
    @Override public int insertPayroll(Map<String, Object> m) { return insert("Payroll", m); }

    @Override public List<Map<String, Object>> listOutbox() { return all("Outbox"); }
    @Override public Map<String, Object> outboxById(long id) { return byId("Outbox", id); }
    @Override public int insertOutbox(Map<String, Object> m) { return insert("Outbox", m); }
    @Override public int updateOutbox(Map<String, Object> m) { return update("Outbox", m); }

    @Override public List<Map<String, Object>> listEventLog() { return all("EventLog"); }
    @Override public Map<String, Object> eventLogById(long id) { return byId("EventLog", id); }
    @Override public int insertEventLog(Map<String, Object> m) { return insert("EventLog", m); }
    @Override public int updateEventLog(Map<String, Object> m) { return update("EventLog", m); }
    @Override public int deleteEventLog(String eventId) {
        int before = table("EventLog").size();
        table("EventLog").removeIf(r -> eventId.equals(r.get("eventId")));
        return before - table("EventLog").size();
    }

    @Override public List<Map<String, Object>> listExceptionRow() { return all("ExceptionRow"); }
    @Override public Map<String, Object> exceptionRowById(long id) { return byId("ExceptionRow", id); }
    @Override public int insertExceptionRow(Map<String, Object> m) { return insert("ExceptionRow", m); }
    @Override public int updateExceptionRow(Map<String, Object> m) { return update("ExceptionRow", m); }

    // ---- 专用查询 ----
    @Override public Map<String, Object> userByUsername(String username) {
        return byField("User", "username", username);
    }
    @Override public int countByRole(String role) {
        int n = 0;
        for (Map<String, Object> u : table("User")) if (role.equals(u.get("role"))) n++;
        return n;
    }
    @Override public Map<String, Object> orgByCode(String code) { return byField("Org", "code", code); }
    @Override public int deleteShift(long id) { return delete("Shift", id); }
    @Override public Map<String, Object> monthCloseByMonth(String month) {
        return byField("MonthClose", "month", month);
    }
    @Override public int deletePayrollByMonth(String month) {
        int before = table("Payroll").size();
        table("Payroll").removeIf(r -> month.equals(r.get("month")));
        return before - table("Payroll").size();
    }
    @Override public List<Map<String, Object>> pendingOutbox() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : all("Outbox")) {
            if ("PENDING".equals(row.get("status"))) out.add(row);
        }
        return out;
    }
    @Override public Map<String, Object> outboxByEventId(String eventId) {
        return byField("Outbox", "eventId", eventId);
    }
    @Override public Map<String, Object> eventLogByEventId(String eventId) {
        return byField("EventLog", "eventId", eventId);
    }
}
