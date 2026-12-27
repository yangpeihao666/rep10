import { describe, expect, it } from 'vitest'
import { coverageColor, shiftColor, shiftsOf, splitViolations, toCsv } from '../utils/shift'
import type { Shift } from '../types'

const s = (id: number, emp: number, date: string, st: string): Shift =>
  ({ id, employeeId: emp, date, startTime: st, endTime: '17:00' })

describe('shift utils', () => {
  it('班次颜色按时段', () => {
    expect(shiftColor(s(1, 1, '2026-12-21', '08:00'))).toBe('#2e7d32')
    expect(shiftColor(s(1, 1, '2026-12-21', '17:00'))).toBe('#e65100')
    expect(shiftColor(s(1, 1, '2026-12-21', '22:00'))).toBe('#4a148c')
  })
  it('覆盖率热力色', () => {
    expect(coverageColor({ date: '', hour: 12, required: 4, assigned: 4 })).toBe('#c8e6c9')
    expect(coverageColor({ date: '', hour: 12, required: 5, assigned: 4 })).toBe('#fff9c4')
    expect(coverageColor({ date: '', hour: 12, required: 4, assigned: 2 })).toBe('#ffcdd2')
  })
  it('违规红黄分级', () => {
    const { errors, warns } = splitViolations([
      { date: '', rule: '36協定', level: 'ERROR', message: '' },
      { date: '', rule: '連続勤務', level: 'WARN', message: '' },
    ])
    expect(errors).toHaveLength(1); expect(warns).toHaveLength(1)
  })
  it('shiftsOf 按员工日期过滤排序', () => {
    const list = [s(1, 3, '2026-12-21', '17:00'), s(2, 3, '2026-12-21', '09:00'), s(3, 4, '2026-12-21', '09:00')]
    expect(shiftsOf(list, 3, '2026-12-21').map(x => x.id)).toEqual([2, 1])
  })
  it('toCsv BOM+转义', () => {
    const csv = toCsv(['a', 'b'], [['x,y', 1]])
    expect(csv.charCodeAt(0)).toBe(0xfeff); expect(csv).toContain('"x,y",1')
  })
})
