// 后端 API 契约封装（8085）。每个方法带 mock 降级，保证后端未就绪可独立预览。
import { request } from './client'
import * as M from './mock'
import type {
  Correction, DayoffRequest, Employee, IntegrationException, LoginResult, MonthlyAttendance,
  OrgNode, OutboxEvent, PayrollRow, Payslip, PunchRecord, PunchType, Shift, Todo, ValidateResult,
} from '../types'

export const api = {
  login(username: string, password: string): Promise<LoginResult> {
    return request({ method: 'POST', url: '/api/auth/login', data: { username, password } }, () => {
      const user = M.DEMO_USERS[username]
      if (!user || password !== M.DEMO_PASSWORD) throw new Error('演示账号：admin / manager1 / employee1，密码 Hr@123456')
      return { token: 'demo-token', user }
    })
  },
  orgTree: () => request<OrgNode[]>({ url: '/api/org/tree' }, () => M.mockOrg),
  employees: (storeCode?: string) =>
    request<Employee[]>({ url: '/api/employees', params: { storeCode } },
      () => M.mockEmployees.filter(e => !storeCode || e.storeCode === storeCode)),
  createEmployee: (e: Employee) =>
    request<Employee>({ method: 'POST', url: '/api/employees', data: e },
      () => ({ ...e, id: Math.max(...M.mockEmployees.map(x => x.id!)) + 1 })),
  updateEmployee: (e: Employee) =>
    request<Employee>({ method: 'PUT', url: `/api/employees/${e.id}`, data: e }, () => e),

  todayPunches: (employeeId: number) =>
    request<PunchRecord[]>({ url: '/api/attendance/today', params: { employeeId } },
      () => M.mockTodayPunches.filter(p => p.employeeId === employeeId)),
  punch: (employeeId: number, type: PunchType) =>
    request<PunchRecord>({ method: 'POST', url: '/api/attendance/punch', data: { employeeId, type } },
      () => ({ employeeId, type, punchTime: new Date().toISOString() })),
  monthly: (storeCode: string, month: string) =>
    request<MonthlyAttendance[]>({ url: '/api/attendance/monthly', params: { storeCode, month } },
      () => M.mockMonthly),
  corrections: () => request<Correction[]>({ url: '/api/attendance/corrections' }, () => M.mockCorrections),
  createCorrection: (c: Partial<Correction>) =>
    request<Correction>({ method: 'POST', url: '/api/attendance/corrections', data: c },
      () => ({ id: Date.now(), status: 'PENDING', date: '', employeeId: 0, ...c } as Correction)),
  approveCorrection: (id: number) =>
    request<unknown>({ method: 'POST', url: `/api/attendance/corrections/${id}/approve` }, () => ({ ok: true })),
  rejectCorrection: (id: number) =>
    request<unknown>({ method: 'POST', url: `/api/attendance/corrections/${id}/reject` }, () => ({ ok: true })),
  closeMonth: (month: string) =>
    request<unknown>({ method: 'POST', url: '/api/attendance/close', data: { month } }, () => ({ ok: true })),

  shifts: (storeCode: string, weekStart: string) =>
    request<Shift[]>({ url: '/api/shifts', params: { storeCode, weekStart } }, () => M.mockShifts),
  createShift: (s: Shift) =>
    request<Shift>({ method: 'POST', url: '/api/shifts', data: s }, () => ({ ...s, id: Date.now() })),
  updateShift: (s: Shift) =>
    request<Shift>({ method: 'PUT', url: `/api/shifts/${s.id}`, data: s }, () => s),
  deleteShift: (id: number) =>
    request<unknown>({ method: 'DELETE', url: `/api/shifts/${id}` }, () => ({ ok: true })),
  validateShifts: (storeCode: string, weekStart: string) =>
    request<ValidateResult>({ method: 'POST', url: '/api/shifts/validate', data: { storeCode, weekStart } },
      () => M.mockValidate),
  publishShifts: (storeCode: string, weekStart: string) =>
    request<unknown>({ method: 'POST', url: '/api/shifts/publish', data: { storeCode, weekStart } },
      () => ({ ok: true })),
  dayoffRequests: () =>
    request<DayoffRequest[]>({ url: '/api/shifts/dayoff-requests' }, () => M.mockDayoff),
  createDayoff: (d: Partial<DayoffRequest>) =>
    request<DayoffRequest>({ method: 'POST', url: '/api/shifts/dayoff-requests', data: d },
      () => ({ id: Date.now(), status: 'PENDING', date: '', employeeId: 0, ...d } as DayoffRequest)),
  createSwap: (d: Record<string, unknown>) =>
    request<unknown>({ method: 'POST', url: '/api/shifts/swap-requests', data: d }, () => ({ ok: true })),

  payroll: (storeCode: string, month: string) =>
    request<PayrollRow[]>({ url: '/api/payroll', params: { storeCode, month } }, () => M.mockPayroll),
  calculatePayroll: (storeCode: string, month: string) =>
    request<unknown>({ method: 'POST', url: '/api/payroll/calculate', data: { storeCode, month } },
      () => ({ ok: true })),
  payslip: (employeeId: number, month: string) =>
    request<Payslip>({ url: `/api/payroll/${employeeId}/payslip`, params: { month } },
      () => M.mockPayslip(employeeId)),
  exportPayroll: (month: string) =>
    request<string>({ url: '/api/payroll/export', params: { month }, responseType: 'text' }, () => ''),

  todos: () => request<Todo[]>({ url: '/api/portal/todos' }, () => M.mockTodos),
  simulate: (payload: Record<string, unknown>) =>
    request<unknown>({ method: 'POST', url: '/api/integration/simulate', data: payload }, () => ({ ok: true })),
  outbox: () => request<OutboxEvent[]>({ url: '/api/integration/outbox' }, () => M.mockOutbox),
  exceptions: () =>
    request<IntegrationException[]>({ url: '/api/integration/exceptions' }, () => M.mockExceptions),
}
