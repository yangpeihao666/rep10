import type { Coverage, Shift, Violation } from '../types'

/** 班次色块：按开始时间分早/中/晚/夜（シフト色分け） */
export function shiftColor(s: Shift): string {
  const h = Number((s.startTime || '09:00').slice(0, 2))
  if (h < 10) return '#2e7d32'       // 早班 绿
  if (h < 15) return '#1f5fa8'       // 中班 蓝
  if (h < 21) return '#e65100'       // 晚班 橙
  return '#4a148c'                   // 夜班 紫
}
export function shiftLabel(s: Shift): string {
  const t = (x: string) => (x || '').slice(0, 5)
  return `${t(s.startTime)}-${t(s.endTime)}`
}
/** 覆盖率热力色：assigned/required，>=1 绿，>=0.8 黄，<0.8 红，required=0 灰 */
export function coverageColor(c: Coverage): string {
  if (!c.required) return '#eeeeee'
  const r = c.assigned / c.required
  if (r >= 1) return '#c8e6c9'
  if (r >= 0.8) return '#fff9c4'
  return '#ffcdd2'
}
export function coverageRate(c: Coverage): string {
  if (!c.required) return '-'
  return `${c.assigned}/${c.required}`
}
/** 约束校验分级：ERROR 红 / WARN 黄（36協定・連続勤務等） */
export function splitViolations(vs: Violation[]): { errors: Violation[]; warns: Violation[] } {
  const errors: Violation[] = []; const warns: Violation[] = []
  for (const v of vs) {
    const lv = (v.level || '').toUpperCase()
    if (lv === 'WARN' || lv === 'WARNING' || lv === 'YELLOW') warns.push(v)
    else errors.push(v)
  }
  return { errors, warns }
}
/** 某员工某日的班次（周网格单元格） */
export function shiftsOf(shifts: Shift[], employeeId: number, date: string): Shift[] {
  return shifts.filter(s => s.employeeId === employeeId && s.date === date)
    .sort((a, b) => a.startTime.localeCompare(b.startTime))
}
/** CSV 导出（工资集计），带 BOM 防 Excel 日文乱码 */
export function toCsv(headers: string[], rows: (string | number)[][]): string {
  const esc = (v: string | number) => {
    const s = String(v ?? '')
    return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
  }
  return '﻿' + [headers, ...rows].map(r => r.map(esc).join(',')).join('\r\n')
}
export function downloadCsv(filename: string, csv: string): void {
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url; a.download = filename; a.click()
  URL.revokeObjectURL(url)
}
