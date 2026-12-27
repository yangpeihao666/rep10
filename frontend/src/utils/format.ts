// 金额/时间/日期格式化（中文界面，金额日元）
export function yen(v?: number | null): string {
  if (v === undefined || v === null || Number.isNaN(v)) return '-'
  return '¥' + Math.round(v).toLocaleString('ja-JP')
}
export function hours(v?: number | null): string {
  if (v === undefined || v === null || Number.isNaN(v)) return '-'
  return `${Number(v).toFixed(1)}h`
}
/** '2026-12-27T09:03:00' / '09:03:00' -> '09:03' */
export function hhmm(t?: string | null): string {
  if (!t) return '-'
  const m = t.match(/(\d{2}):(\d{2})/)
  return m ? `${m[1]}:${m[2]}` : t
}
export function todayStr(d = new Date()): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}
export function monthStr(d = new Date()): string { return todayStr(d).slice(0, 7) }
/** 周一为周首（シフト周视图） */
export function mondayOf(d = new Date()): string {
  const x = new Date(d.getFullYear(), d.getMonth(), d.getDate())
  const dow = (x.getDay() + 6) % 7 // 周一=0
  x.setDate(x.getDate() - dow)
  return todayStr(x)
}
export function addDays(dateStr: string, n: number): string {
  const [y, m, dd] = dateStr.split('-').map(Number)
  const x = new Date(y, m - 1, dd + n)
  return todayStr(x)
}
export const WEEK_JA = ['月', '火', '水', '木', '金', '土', '日']
export function weekDates(weekStart: string): { date: string; label: string; ja: string }[] {
  return Array.from({ length: 7 }, (_, i) => {
    const date = addDays(weekStart, i)
    return { date, label: date.slice(5).replace('-', '/'), ja: WEEK_JA[i] }
  })
}
export const PUNCH_LABEL: Record<string, string> = {
  CLOCK_IN: '上班打卡（出勤）', CLOCK_OUT: '下班打卡（退勤）',
  BREAK_START: '休息开始（休憩開始）', BREAK_END: '休息结束（休憩終了）',
}
export const EMPLOYMENT_LABEL: Record<string, string> = {
  FULL_TIME: '正式员工（正社員）', PART_TIME: '兼职（パート）',
  ARUBAITO: '打工（アルバイト）', CONTRACT: '合同工（契約社員）',
}
export function employmentLabel(v?: string): string { return (v && EMPLOYMENT_LABEL[v]) || v || '-' }
export function isEmployeeRole(role?: string): boolean {
  return !!role && role.toUpperCase().includes('EMPLOYEE')
}
