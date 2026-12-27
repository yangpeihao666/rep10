package com.sky.hr.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 人事注解式 Mapper（单接口聚合各表 CRUD + 专用查询，同 MES 口径）。
 * 行以 Map<String,Object> 返回，列别名即 API camelCase 字段名，服务层经 R 工具取数；
 * 日期列 TO_CHAR 成 yyyy-MM-dd / yyyy-MM-dd HH:mm:ss 字符串与前端契约直对。id 统一取 seq_hr_id。
 * demo profile 时本接口由 InMemoryHrMapper 内存实现（注解被忽略），服务层代码不变。
 * 列表查询全表返回、服务层过滤聚合（演示规模；生产应按门店/月份加 WHERE 与索引，见设计说明）。
 */
public interface HrMapper {

    @Select("SELECT seq_hr_id.NEXTVAL FROM DUAL")
    long nextId();


    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", store_code AS \"storeCode\", employee_id AS \"employeeId\", status AS \"status\" FROM hr_user ORDER BY id")
    List<Map<String, Object>> listUser();
    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", store_code AS \"storeCode\", employee_id AS \"employeeId\", status AS \"status\" FROM hr_user WHERE id=#{id}")
    Map<String, Object> userById(@Param("id") long id);
    @Insert("INSERT INTO hr_user (id, username, password_hash, name, role, store_code, employee_id, status) VALUES (#{m.id}, #{m.username}, #{m.passwordHash}, #{m.name}, #{m.role}, #{m.storeCode}, #{m.employeeId}, #{m.status})")
    int insertUser(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_user SET username=#{m.username}, password_hash=#{m.passwordHash}, name=#{m.name}, role=#{m.role}, store_code=#{m.storeCode}, employee_id=#{m.employeeId}, status=#{m.status} WHERE id=#{m.id}")
    int updateUser(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", type AS \"type\", parent_code AS \"parentCode\", sort_no AS \"sortNo\", status AS \"status\" FROM hr_org ORDER BY id")
    List<Map<String, Object>> listOrg();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", type AS \"type\", parent_code AS \"parentCode\", sort_no AS \"sortNo\", status AS \"status\" FROM hr_org WHERE id=#{id}")
    Map<String, Object> orgById(@Param("id") long id);
    @Insert("INSERT INTO hr_org (id, code, name, type, parent_code, sort_no, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.type}, #{m.parentCode}, #{m.sortNo}, #{m.status})")
    int insertOrg(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_org SET code=#{m.code}, name=#{m.name}, type=#{m.type}, parent_code=#{m.parentCode}, sort_no=#{m.sortNo}, status=#{m.status} WHERE id=#{m.id}")
    int updateOrg(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", store_code AS \"storeCode\", department AS \"department\", employment_type AS \"employmentType\", hourly_wage AS \"hourlyWage\", monthly_salary AS \"monthlySalary\", skills AS \"skills\", TO_CHAR(hire_date,'YYYY-MM-DD') AS \"hireDate\", TO_CHAR(birth_date,'YYYY-MM-DD') AS \"birthDate\", transport_allowance AS \"transportAllowance\", status AS \"status\" FROM hr_employee ORDER BY id")
    List<Map<String, Object>> listEmployee();
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", store_code AS \"storeCode\", department AS \"department\", employment_type AS \"employmentType\", hourly_wage AS \"hourlyWage\", monthly_salary AS \"monthlySalary\", skills AS \"skills\", TO_CHAR(hire_date,'YYYY-MM-DD') AS \"hireDate\", TO_CHAR(birth_date,'YYYY-MM-DD') AS \"birthDate\", transport_allowance AS \"transportAllowance\", status AS \"status\" FROM hr_employee WHERE id=#{id}")
    Map<String, Object> employeeById(@Param("id") long id);
    @Insert("INSERT INTO hr_employee (id, code, name, store_code, department, employment_type, hourly_wage, monthly_salary, skills, hire_date, birth_date, transport_allowance, status) VALUES (#{m.id}, #{m.code}, #{m.name}, #{m.storeCode}, #{m.department}, #{m.employmentType}, #{m.hourlyWage}, #{m.monthlySalary}, #{m.skills}, TO_DATE(#{m.hireDate},'YYYY-MM-DD'), TO_DATE(#{m.birthDate},'YYYY-MM-DD'), #{m.transportAllowance}, #{m.status})")
    int insertEmployee(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_employee SET code=#{m.code}, name=#{m.name}, store_code=#{m.storeCode}, department=#{m.department}, employment_type=#{m.employmentType}, hourly_wage=#{m.hourlyWage}, monthly_salary=#{m.monthlySalary}, skills=#{m.skills}, hire_date=TO_DATE(#{m.hireDate},'YYYY-MM-DD'), birth_date=TO_DATE(#{m.birthDate},'YYYY-MM-DD'), transport_allowance=#{m.transportAllowance}, status=#{m.status} WHERE id=#{m.id}")
    int updateEmployee(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", store_code AS \"storeCode\", TO_CHAR(shift_date,'YYYY-MM-DD') AS \"shiftDate\", start_time AS \"startTime\", end_time AS \"endTime\", break_minutes AS \"breakMinutes\", position AS \"position\", status AS \"status\" FROM hr_shift ORDER BY id")
    List<Map<String, Object>> listShift();
    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", store_code AS \"storeCode\", TO_CHAR(shift_date,'YYYY-MM-DD') AS \"shiftDate\", start_time AS \"startTime\", end_time AS \"endTime\", break_minutes AS \"breakMinutes\", position AS \"position\", status AS \"status\" FROM hr_shift WHERE id=#{id}")
    Map<String, Object> shiftById(@Param("id") long id);
    @Insert("INSERT INTO hr_shift (id, employee_id, store_code, shift_date, start_time, end_time, break_minutes, position, status) VALUES (#{m.id}, #{m.employeeId}, #{m.storeCode}, TO_DATE(#{m.shiftDate},'YYYY-MM-DD'), #{m.startTime}, #{m.endTime}, #{m.breakMinutes}, #{m.position}, #{m.status})")
    int insertShift(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_shift SET employee_id=#{m.employeeId}, store_code=#{m.storeCode}, shift_date=TO_DATE(#{m.shiftDate},'YYYY-MM-DD'), start_time=#{m.startTime}, end_time=#{m.endTime}, break_minutes=#{m.breakMinutes}, position=#{m.position}, status=#{m.status} WHERE id=#{m.id}")
    int updateShift(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(punch_date,'YYYY-MM-DD') AS \"punchDate\", punch_type AS \"punchType\", TO_CHAR(punch_time,'YYYY-MM-DD HH24:MI:SS') AS \"punchTime\", source AS \"source\" FROM hr_punch ORDER BY id")
    List<Map<String, Object>> listPunch();
    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(punch_date,'YYYY-MM-DD') AS \"punchDate\", punch_type AS \"punchType\", TO_CHAR(punch_time,'YYYY-MM-DD HH24:MI:SS') AS \"punchTime\", source AS \"source\" FROM hr_punch WHERE id=#{id}")
    Map<String, Object> punchById(@Param("id") long id);
    @Insert("INSERT INTO hr_punch (id, employee_id, punch_date, punch_type, punch_time, source) VALUES (#{m.id}, #{m.employeeId}, TO_DATE(#{m.punchDate},'YYYY-MM-DD'), #{m.punchType}, TO_TIMESTAMP(#{m.punchTime},'YYYY-MM-DD HH24:MI:SS'), #{m.source})")
    int insertPunch(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_punch SET employee_id=#{m.employeeId}, punch_date=TO_DATE(#{m.punchDate},'YYYY-MM-DD'), punch_type=#{m.punchType}, punch_time=TO_TIMESTAMP(#{m.punchTime},'YYYY-MM-DD HH24:MI:SS'), source=#{m.source} WHERE id=#{m.id}")
    int updatePunch(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(corr_date,'YYYY-MM-DD') AS \"corrDate\", requested_type AS \"requestedType\", requested_time AS \"requestedTime\", reason AS \"reason\", status AS \"status\", approver AS \"approver\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_correction ORDER BY id")
    List<Map<String, Object>> listCorrection();
    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(corr_date,'YYYY-MM-DD') AS \"corrDate\", requested_type AS \"requestedType\", requested_time AS \"requestedTime\", reason AS \"reason\", status AS \"status\", approver AS \"approver\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_correction WHERE id=#{id}")
    Map<String, Object> correctionById(@Param("id") long id);
    @Insert("INSERT INTO hr_correction (id, employee_id, corr_date, requested_type, requested_time, reason, status, approver, created_at) VALUES (#{m.id}, #{m.employeeId}, TO_DATE(#{m.corrDate},'YYYY-MM-DD'), #{m.requestedType}, #{m.requestedTime}, #{m.reason}, #{m.status}, #{m.approver}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertCorrection(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_correction SET employee_id=#{m.employeeId}, corr_date=TO_DATE(#{m.corrDate},'YYYY-MM-DD'), requested_type=#{m.requestedType}, requested_time=#{m.requestedTime}, reason=#{m.reason}, status=#{m.status}, approver=#{m.approver}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateCorrection(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(req_date,'YYYY-MM-DD') AS \"reqDate\", reason AS \"reason\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_dayoff_request ORDER BY id")
    List<Map<String, Object>> listDayoff();
    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", TO_CHAR(req_date,'YYYY-MM-DD') AS \"reqDate\", reason AS \"reason\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_dayoff_request WHERE id=#{id}")
    Map<String, Object> dayoffById(@Param("id") long id);
    @Insert("INSERT INTO hr_dayoff_request (id, employee_id, req_date, reason, status, created_at) VALUES (#{m.id}, #{m.employeeId}, TO_DATE(#{m.reqDate},'YYYY-MM-DD'), #{m.reason}, #{m.status}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertDayoff(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_dayoff_request SET employee_id=#{m.employeeId}, req_date=TO_DATE(#{m.reqDate},'YYYY-MM-DD'), reason=#{m.reason}, status=#{m.status}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateDayoff(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", from_employee_id AS \"fromEmployeeId\", to_employee_id AS \"toEmployeeId\", shift_id AS \"shiftId\", reason AS \"reason\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_swap_request ORDER BY id")
    List<Map<String, Object>> listSwap();
    @Select("SELECT id AS \"id\", from_employee_id AS \"fromEmployeeId\", to_employee_id AS \"toEmployeeId\", shift_id AS \"shiftId\", reason AS \"reason\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_swap_request WHERE id=#{id}")
    Map<String, Object> swapById(@Param("id") long id);
    @Insert("INSERT INTO hr_swap_request (id, from_employee_id, to_employee_id, shift_id, reason, status, created_at) VALUES (#{m.id}, #{m.fromEmployeeId}, #{m.toEmployeeId}, #{m.shiftId}, #{m.reason}, #{m.status}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertSwap(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_swap_request SET from_employee_id=#{m.fromEmployeeId}, to_employee_id=#{m.toEmployeeId}, shift_id=#{m.shiftId}, reason=#{m.reason}, status=#{m.status}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateSwap(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", month AS \"month\", locked AS \"locked\", unlock_status AS \"unlockStatus\", closed_by AS \"closedBy\", TO_CHAR(closed_at,'YYYY-MM-DD HH24:MI:SS') AS \"closedAt\", unlock_requested_by AS \"unlockRequestedBy\" FROM hr_month_close ORDER BY id")
    List<Map<String, Object>> listMonthClose();
    @Select("SELECT id AS \"id\", month AS \"month\", locked AS \"locked\", unlock_status AS \"unlockStatus\", closed_by AS \"closedBy\", TO_CHAR(closed_at,'YYYY-MM-DD HH24:MI:SS') AS \"closedAt\", unlock_requested_by AS \"unlockRequestedBy\" FROM hr_month_close WHERE id=#{id}")
    Map<String, Object> monthCloseById(@Param("id") long id);
    @Insert("INSERT INTO hr_month_close (id, month, locked, unlock_status, closed_by, closed_at, unlock_requested_by) VALUES (#{m.id}, #{m.month}, #{m.locked}, #{m.unlockStatus}, #{m.closedBy}, TO_TIMESTAMP(#{m.closedAt},'YYYY-MM-DD HH24:MI:SS'), #{m.unlockRequestedBy})")
    int insertMonthClose(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_month_close SET month=#{m.month}, locked=#{m.locked}, unlock_status=#{m.unlockStatus}, closed_by=#{m.closedBy}, closed_at=TO_TIMESTAMP(#{m.closedAt},'YYYY-MM-DD HH24:MI:SS'), unlock_requested_by=#{m.unlockRequestedBy} WHERE id=#{m.id}")
    int updateMonthClose(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", month AS \"month\", store_code AS \"storeCode\", employment_type AS \"employmentType\", base_pay AS \"basePay\", overtime_pay AS \"overtimePay\", night_pay AS \"nightPay\", holiday_pay AS \"holidayPay\", transport_allowance AS \"transportAllowance\", total_pay AS \"totalPay\", regular_minutes AS \"regularMinutes\", overtime_minutes AS \"overtimeMinutes\", night_minutes AS \"nightMinutes\", holiday_minutes AS \"holidayMinutes\", work_days AS \"workDays\", status AS \"status\" FROM hr_payroll ORDER BY id")
    List<Map<String, Object>> listPayroll();
    @Select("SELECT id AS \"id\", employee_id AS \"employeeId\", month AS \"month\", store_code AS \"storeCode\", employment_type AS \"employmentType\", base_pay AS \"basePay\", overtime_pay AS \"overtimePay\", night_pay AS \"nightPay\", holiday_pay AS \"holidayPay\", transport_allowance AS \"transportAllowance\", total_pay AS \"totalPay\", regular_minutes AS \"regularMinutes\", overtime_minutes AS \"overtimeMinutes\", night_minutes AS \"nightMinutes\", holiday_minutes AS \"holidayMinutes\", work_days AS \"workDays\", status AS \"status\" FROM hr_payroll WHERE id=#{id}")
    Map<String, Object> payrollById(@Param("id") long id);
    @Insert("INSERT INTO hr_payroll (id, employee_id, month, store_code, employment_type, base_pay, overtime_pay, night_pay, holiday_pay, transport_allowance, total_pay, regular_minutes, overtime_minutes, night_minutes, holiday_minutes, work_days, status) VALUES (#{m.id}, #{m.employeeId}, #{m.month}, #{m.storeCode}, #{m.employmentType}, #{m.basePay}, #{m.overtimePay}, #{m.nightPay}, #{m.holidayPay}, #{m.transportAllowance}, #{m.totalPay}, #{m.regularMinutes}, #{m.overtimeMinutes}, #{m.nightMinutes}, #{m.holidayMinutes}, #{m.workDays}, #{m.status})")
    int insertPayroll(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM hr_outbox ORDER BY id")
    List<Map<String, Object>> listOutbox();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM hr_outbox WHERE id=#{id}")
    Map<String, Object> outboxById(@Param("id") long id);
    @Insert("INSERT INTO hr_outbox (id, event_id, topic, event_type, aggregate_id, payload_json, status, attempts, created_at, sent_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.aggregateId}, #{m.payloadJson}, #{m.status}, #{m.attempts}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.sentAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertOutbox(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_outbox SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, aggregate_id=#{m.aggregateId}, payload_json=#{m.payloadJson}, status=#{m.status}, attempts=#{m.attempts}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), sent_at=TO_TIMESTAMP(#{m.sentAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateOutbox(@Param("m") Map<String, Object> m);

    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_event_log ORDER BY id")
    List<Map<String, Object>> listEventLog();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_event_log WHERE id=#{id}")
    Map<String, Object> eventLogById(@Param("id") long id);
    @Insert("INSERT INTO hr_event_log (id, event_id, topic, event_type, payload_json, status, created_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.payloadJson}, #{m.status}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertEventLog(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_event_log SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, payload_json=#{m.payloadJson}, status=#{m.status}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateEventLog(@Param("m") Map<String, Object> m);
    @Delete("DELETE FROM hr_event_log WHERE event_id=#{eventId}")
    int deleteEventLog(@Param("eventId") String eventId);

    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", error_message AS \"errorMessage\", status AS \"status\", retry_count AS \"retryCount\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(updated_at,'YYYY-MM-DD HH24:MI:SS') AS \"updatedAt\" FROM hr_exception ORDER BY id")
    List<Map<String, Object>> listExceptionRow();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", error_message AS \"errorMessage\", status AS \"status\", retry_count AS \"retryCount\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(updated_at,'YYYY-MM-DD HH24:MI:SS') AS \"updatedAt\" FROM hr_exception WHERE id=#{id}")
    Map<String, Object> exceptionRowById(@Param("id") long id);
    @Insert("INSERT INTO hr_exception (id, event_id, topic, event_type, payload_json, error_message, status, retry_count, created_at, updated_at) VALUES (#{m.id}, #{m.eventId}, #{m.topic}, #{m.eventType}, #{m.payloadJson}, #{m.errorMessage}, #{m.status}, #{m.retryCount}, TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), TO_TIMESTAMP(#{m.updatedAt},'YYYY-MM-DD HH24:MI:SS'))")
    int insertExceptionRow(@Param("m") Map<String, Object> m);
    @Update("UPDATE hr_exception SET event_id=#{m.eventId}, topic=#{m.topic}, event_type=#{m.eventType}, payload_json=#{m.payloadJson}, error_message=#{m.errorMessage}, status=#{m.status}, retry_count=#{m.retryCount}, created_at=TO_TIMESTAMP(#{m.createdAt},'YYYY-MM-DD HH24:MI:SS'), updated_at=TO_TIMESTAMP(#{m.updatedAt},'YYYY-MM-DD HH24:MI:SS') WHERE id=#{m.id}")
    int updateExceptionRow(@Param("m") Map<String, Object> m);

    // ---- 专用查询 ----
    @Select("SELECT id AS \"id\", username AS \"username\", password_hash AS \"passwordHash\", name AS \"name\", role AS \"role\", store_code AS \"storeCode\", employee_id AS \"employeeId\", status AS \"status\" FROM hr_user WHERE username=#{username}")
    Map<String, Object> userByUsername(@Param("username") String username);
    @Select("SELECT COUNT(*) FROM hr_user WHERE role=#{role}")
    int countByRole(@Param("role") String role);
    @Select("SELECT id AS \"id\", code AS \"code\", name AS \"name\", type AS \"type\", parent_code AS \"parentCode\", sort_no AS \"sortNo\", status AS \"status\" FROM hr_org WHERE code=#{code}")
    Map<String, Object> orgByCode(@Param("code") String code);
    @Delete("DELETE FROM hr_shift WHERE id=#{id}")
    int deleteShift(@Param("id") long id);
    @Select("SELECT id AS \"id\", month AS \"month\", locked AS \"locked\", unlock_status AS \"unlockStatus\", closed_by AS \"closedBy\", TO_CHAR(closed_at,'YYYY-MM-DD HH24:MI:SS') AS \"closedAt\", unlock_requested_by AS \"unlockRequestedBy\" FROM hr_month_close WHERE month=#{month}")
    Map<String, Object> monthCloseByMonth(@Param("month") String month);
    @Delete("DELETE FROM hr_payroll WHERE month=#{month}")
    int deletePayrollByMonth(@Param("month") String month);
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM hr_outbox WHERE status='PENDING' ORDER BY id")
    List<Map<String, Object>> pendingOutbox();
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", aggregate_id AS \"aggregateId\", payload_json AS \"payloadJson\", status AS \"status\", attempts AS \"attempts\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\", TO_CHAR(sent_at,'YYYY-MM-DD HH24:MI:SS') AS \"sentAt\" FROM hr_outbox WHERE event_id=#{eventId}")
    Map<String, Object> outboxByEventId(@Param("eventId") String eventId);
    @Select("SELECT id AS \"id\", event_id AS \"eventId\", topic AS \"topic\", event_type AS \"eventType\", payload_json AS \"payloadJson\", status AS \"status\", TO_CHAR(created_at,'YYYY-MM-DD HH24:MI:SS') AS \"createdAt\" FROM hr_event_log WHERE event_id=#{eventId}")
    Map<String, Object> eventLogByEventId(@Param("eventId") String eventId);
}
