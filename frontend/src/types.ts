// 后端契约类型（8085，统一 {code,msg,data}）。未知扩展字段用索引签名兜底，避免后端加字段就编译失败。
export interface ApiResult<T> { code: number; msg: string; data: T }
export interface UserInfo {
  id: number; username: string; name: string; role: string
  storeCode?: string; employeeId?: number
}
export interface LoginResult { token: string; user: UserInfo }
export interface OrgNode {
  id?: number | string; code?: string; name: string; type?: string
  storeCode?: string; children?: OrgNode[]; [k: string]: unknown
}
export interface Employee {
  id?: number; code: string; name: string; storeCode: string; department?: string
  employmentType?: string; hourlyWage?: number; monthlySalary?: number
  skills?: string[]; hireDate?: string; status?: string; [k: string]: unknown
}
export type PunchType = 'CLOCK_IN' | 'CLOCK_OUT' | 'BREAK_START' | 'BREAK_END'
export interface PunchRecord {
  id?: number; employeeId?: number; type: PunchType | string
  punchTime?: string; time?: string; [k: string]: unknown
}
export interface MonthlyAttendance {
  employeeId: number; employeeCode?: string; employeeName?: string; name?: string
  workDays?: number; totalHours?: number; overtimeHours?: number
  lateCount?: number; earlyLeaveCount?: number; absentCount?: number
  status?: string; locked?: boolean; [k: string]: unknown
}
export interface Correction {
  id: number; employeeId: number; employeeName?: string; date: string
  type?: string; reason?: string; status: string; [k: string]: unknown
}
export interface Shift {
  id?: number; employeeId: number; employeeName?: string; date: string
  startTime: string; endTime: string; shiftType?: string; status?: string
  storeCode?: string; [k: string]: unknown
}
export interface Violation {
  employeeId?: number; employeeName?: string; date: string
  rule: string; level: string; message: string
}
export interface Coverage { date: string; hour: number; required: number; assigned: number }
export interface ValidateResult { violations: Violation[]; coverage: Coverage[] }
export interface DayoffRequest {
  id?: number; employeeId: number; employeeName?: string; date: string
  reason?: string; status?: string; [k: string]: unknown
}
export interface PayrollRow {
  employeeId: number; employeeCode?: string; employeeName?: string; name?: string
  basePay?: number; overtimePay?: number; nightPay?: number; holidayPay?: number
  allowances?: number; deductions?: number; grossPay?: number; netPay?: number
  workHours?: number; overtimeHours?: number; [k: string]: unknown
}
export interface Payslip {
  employeeId: number; employeeName?: string; month: string
  items?: { label: string; amount: number; type?: string }[]
  grossPay?: number; deductions?: number; netPay?: number; [k: string]: unknown
}
export interface Todo { id?: number; title: string; type?: string; status?: string; dueDate?: string; [k: string]: unknown }
export interface OutboxEvent {
  id?: number; eventType?: string; type?: string; aggregateId?: string
  status?: string; retryCount?: number; createdAt?: string; [k: string]: unknown
}
export interface IntegrationException {
  id?: number; eventType?: string; message?: string; error?: string
  status?: string; createdAt?: string; [k: string]: unknown
}
