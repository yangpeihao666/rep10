// 演示数据（后端 8085 未就绪时降级，页面标注「演示数据」）。日期相对今天生成，预览不显陈旧。
import type {
  Correction, Coverage, DayoffRequest, Employee, IntegrationException, MonthlyAttendance,
  OrgNode, OutboxEvent, PayrollRow, Payslip, PunchRecord, Shift, Todo, UserInfo, ValidateResult,
} from '../types'
import { addDays, mondayOf, monthStr, todayStr } from '../utils/format'

export const DEMO_USERS: Record<string, UserInfo> = {
  admin: { id: 1, username: 'admin', name: '人事管理员', role: 'ADMIN', storeCode: 'S001', employeeId: 1 },
  manager1: { id: 2, username: 'manager1', name: '赤羽店 店长', role: 'MANAGER', storeCode: 'S001', employeeId: 2 },
  employee1: { id: 3, username: 'employee1', name: '佐藤 健', role: 'EMPLOYEE', storeCode: 'S001', employeeId: 3 },
}
export const DEMO_PASSWORD = 'Hr@123456'

export const mockOrg: OrgNode[] = [
  { id: 1, code: 'HQ', name: '总部（本社）', type: 'HQ', children: [
    { id: 2, code: 'S001', name: '赤羽店', type: 'STORE', storeCode: 'S001', children: [
      { id: 21, name: '厨房（キッチン）', type: 'DEPT' }, { id: 22, name: '大厅（ホール）', type: 'DEPT' },
    ] },
    { id: 3, code: 'S002', name: '池袋店', type: 'STORE', storeCode: 'S002', children: [
      { id: 31, name: '厨房（キッチン）', type: 'DEPT' }, { id: 32, name: '大厅（ホール）', type: 'DEPT' },
    ] },
  ] },
]
export const mockEmployees: Employee[] = [
  { id: 1, code: 'E001', name: '人事管理员', storeCode: 'S001', department: '管理', employmentType: 'FULL_TIME', monthlySalary: 380000, skills: ['人事'], hireDate: '2023-04-01', status: 'ACTIVE' },
  { id: 2, code: 'E002', name: '田中 美咲', storeCode: 'S001', department: 'ホール', employmentType: 'FULL_TIME', monthlySalary: 320000, skills: ['レジ', '接客'], hireDate: '2023-06-01', status: 'ACTIVE' },
  { id: 3, code: 'E003', name: '佐藤 健', storeCode: 'S001', department: 'キッチン', employmentType: 'PART_TIME', hourlyWage: 1250, skills: ['調理'], hireDate: '2024-01-15', status: 'ACTIVE' },
  { id: 4, code: 'E004', name: '鈴木 葵', storeCode: 'S001', department: 'ホール', employmentType: 'ARUBAITO', hourlyWage: 1180, skills: ['接客', 'ドリンク'], hireDate: '2024-09-01', status: 'ACTIVE' },
  { id: 5, code: 'E005', name: '高橋 大地', storeCode: 'S001', department: 'キッチン', employmentType: 'FULL_TIME', monthlySalary: 300000, skills: ['調理', '発注'], hireDate: '2022-04-01', status: 'ACTIVE' },
  { id: 6, code: 'E006', name: '伊藤 凛', storeCode: 'S002', department: 'ホール', employmentType: 'PART_TIME', hourlyWage: 1220, skills: ['レジ'], hireDate: '2024-05-01', status: 'ACTIVE' },
]
const today = todayStr(); const monday = mondayOf(); const month = monthStr()
export const mockTodayPunches: PunchRecord[] = [
  { id: 1, employeeId: 3, type: 'CLOCK_IN', punchTime: `${today}T09:02:00` },
  { id: 2, employeeId: 3, type: 'BREAK_START', punchTime: `${today}T12:00:00` },
  { id: 3, employeeId: 3, type: 'BREAK_END', punchTime: `${today}T12:45:00` },
]
export const mockMonthly: MonthlyAttendance[] = mockEmployees.map((e, i) => ({
  employeeId: e.id!, employeeCode: e.code, employeeName: e.name,
  workDays: 20 - (i % 3), totalHours: 160 - i * 6, overtimeHours: [12, 8, 0, 2, 28, 4][i],
  lateCount: i % 2, earlyLeaveCount: 0, absentCount: i === 4 ? 1 : 0,
  status: 'OPEN', locked: false,
}))
export const mockCorrections: Correction[] = [
  { id: 1, employeeId: 3, employeeName: '佐藤 健', date: addDays(today, -2), type: '打卡遗漏（打刻漏れ）', reason: '下班忘记打卡，实际18:05退勤', status: 'PENDING' },
  { id: 2, employeeId: 4, employeeName: '鈴木 葵', date: addDays(today, -4), type: '迟到修正', reason: '电车延误（遅延証明あり）', status: 'PENDING' },
]
const pat: [number, string, string][] = [
  [3, '09:00', '17:00'], [4, '10:00', '15:00'], [5, '08:00', '17:00'], [2, '09:00', '18:00'],
]
export const mockShifts: Shift[] = []
let sid = 1
for (let d = 0; d < 7; d++) {
  for (const [emp, st, en] of pat) {
    if (d === 6 && emp === 4) continue
    mockShifts.push({ id: sid++, employeeId: emp, date: addDays(monday, d), startTime: st, endTime: en, storeCode: 'S001', status: 'DRAFT' })
  }
  mockShifts.push({ id: sid++, employeeId: 3, date: addDays(monday, d), startTime: '17:00', endTime: '21:00', storeCode: 'S001', status: 'DRAFT' })
}
export const mockValidate: ValidateResult = {
  violations: [
    { employeeId: 5, employeeName: '高橋 大地', date: addDays(monday, 5), rule: '36協定', level: 'ERROR', message: '月残業見込み 52h が36協定上限45hを超過（残業超限）' },
    { employeeId: 3, employeeName: '佐藤 健', date: addDays(monday, 6), rule: '連続勤務', level: 'WARN', message: '连续出勤7天，建议安排休息日（連続勤務7日）' },
    { employeeId: 4, employeeName: '鈴木 葵', date: addDays(monday, 2), rule: '希望休', level: 'WARN', message: '希望休日にシフトが入っています（希望休冲突）' },
  ],
  coverage: Array.from({ length: 7 }, (_, d) =>
    [9, 12, 15, 18, 20].map(hour => ({
      date: addDays(monday, d), hour,
      required: hour === 12 || hour === 18 ? 4 : 3,
      assigned: hour === 20 ? 2 : hour === 12 ? 4 : 3,
    } as Coverage))).flat(),
}
export const mockDayoff: DayoffRequest[] = [
  { id: 1, employeeId: 4, employeeName: '鈴木 葵', date: addDays(monday, 2), reason: '大学考试（試験）', status: 'PENDING' },
  { id: 2, employeeId: 3, employeeName: '佐藤 健', date: addDays(monday, 9), reason: '私事', status: 'APPROVED' },
]
export const mockPayroll: PayrollRow[] = mockEmployees.map((e, i) => {
  const base = e.monthlySalary ?? (e.hourlyWage! * 120)
  const ot = [30000, 20000, 0, 3000, 70000, 6000][i]
  const gross = base + ot + 10000
  const ded = Math.round(gross * 0.16)
  return {
    employeeId: e.id!, employeeCode: e.code, employeeName: e.name,
    basePay: base, overtimePay: ot, allowances: 10000, grossPay: gross,
    deductions: ded, netPay: gross - ded, workHours: 160 - i * 6, overtimeHours: [12, 8, 0, 2, 28, 4][i],
  }
})
export function mockPayslip(employeeId: number): Payslip {
  const r = mockPayroll.find(p => p.employeeId === employeeId) ?? mockPayroll[2]
  return {
    employeeId, employeeName: r.employeeName, month,
    items: [
      { label: '基本給（基本工资）', amount: r.basePay!, type: '支給' },
      { label: '残業手当（加班费）', amount: r.overtimePay!, type: '支給' },
      { label: '通勤手当（交通补贴）', amount: r.allowances!, type: '支給' },
      { label: '社会保険・税（社保个税）', amount: -r.deductions!, type: '控除' },
    ],
    grossPay: r.grossPay, deductions: r.deductions, netPay: r.netPay,
  }
}
export const mockTodos: Todo[] = [
  { id: 1, title: '考勤修正待审批 2件（勤怠修正）', type: 'CORRECTION', status: 'PENDING' },
  { id: 2, title: '希望休申请待确认 1件', type: 'DAYOFF', status: 'PENDING' },
  { id: 3, title: `${month} 工资集计未执行（給与計算）`, type: 'PAYROLL', status: 'PENDING' },
]
export const mockOutbox: OutboxEvent[] = [
  { id: 1, eventType: 'ATTENDANCE_CLOSED', aggregateId: month, status: 'SENT', retryCount: 0, createdAt: `${today}T08:00:00` },
  { id: 2, eventType: 'PAYROLL_CALCULATED', aggregateId: month, status: 'PENDING', retryCount: 1, createdAt: `${today}T09:10:00` },
  { id: 3, eventType: 'SHIFT_PUBLISHED', aggregateId: monday, status: 'SENT', retryCount: 0, createdAt: `${addDays(today, -1)}T18:30:00` },
]
export const mockExceptions: IntegrationException[] = [
  { id: 1, eventType: 'PAYROLL_CALCULATED', message: '财务系统返回 503，待重试（連携エラー）', status: 'OPEN', createdAt: `${today}T09:11:00` },
]
