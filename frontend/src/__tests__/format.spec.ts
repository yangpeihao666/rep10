import { describe, expect, it } from 'vitest'
import { addDays, hhmm, isEmployeeRole, mondayOf, weekDates, yen } from '../utils/format'

describe('format', () => {
  it('yen 千分位', () => { expect(yen(320000)).toBe('¥320,000'); expect(yen(undefined)).toBe('-') })
  it('hhmm 提取', () => { expect(hhmm('2026-12-27T09:03:00')).toBe('09:03'); expect(hhmm('')).toBe('-') })
  it('mondayOf 周一为首', () => {
    expect(mondayOf(new Date(2026, 11, 27))).toBe('2026-12-21') // 2026-12-27 周日
    expect(mondayOf(new Date(2026, 11, 21))).toBe('2026-12-21')
  })
  it('weekDates 7天含日语曜日', () => {
    const w = weekDates('2026-12-21')
    expect(w).toHaveLength(7); expect(w[0].ja).toBe('月'); expect(w[6].date).toBe('2026-12-27')
  })
  it('addDays 跨月', () => { expect(addDays('2026-12-31', 1)).toBe('2027-01-01') })
  it('isEmployeeRole', () => {
    expect(isEmployeeRole('EMPLOYEE')).toBe(true)
    expect(isEmployeeRole('ADMIN')).toBe(false); expect(isEmployeeRole(undefined)).toBe(false)
  })
})
