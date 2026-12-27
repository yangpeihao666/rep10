import { describe, expect, it } from 'vitest'
import { api } from '../api/hr'
import { demoState } from '../api/client'

// 后端未启动（jsdom 无 /api 服务）时应降级演示数据；演示账号可登录、错密码被拒。
describe('mock fallback', () => {
  it('演示账号登录并标注演示数据', async () => {
    const r = await api.login('employee1', 'Hr@123456')
    expect(r.user.role).toBe('EMPLOYEE')
    expect(demoState.active).toBe(true)
  })
  it('错密码拒绝', async () => {
    await expect(api.login('admin', 'wrong')).rejects.toThrow()
  })
  it('员工/排班/校验演示数据可用', async () => {
    expect((await api.employees('S001')).length).toBeGreaterThan(0)
    expect((await api.shifts('S001', '2026-12-21')).length).toBeGreaterThan(0)
    const v = await api.validateShifts('S001', '2026-12-21')
    expect(v.violations.length).toBeGreaterThan(0); expect(v.coverage.length).toBeGreaterThan(0)
  })
})
