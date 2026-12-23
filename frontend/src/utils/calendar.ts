/** 'YYYY-MM-DD' 날짜와 'YYYY-MM' 달을 다루는 달력 계산. 계산은 모두 UTC 자정으로 해서 기기 시간대와 무관하다. */

const WEEKDAYS = '일월화수목금토'

/**
 * 한국 공휴일(대체공휴일 포함). 일요일에 겹친 공휴일은 따로 빨갛게 하므로 빼도 된다. 토요일 공휴일은 넣는다.
 * 서버에 공휴일 정보가 없어 프론트 상수로 둔다. 해가 바뀌기 전에 다음 해를 더한다(log 12/11 '달력 공휴일').
 */
const HOLIDAYS = new Set([
  // 2026
  '2026-01-01',
  '2026-02-16',
  '2026-02-17',
  '2026-02-18',
  '2026-03-02',
  '2026-05-05',
  '2026-05-25',
  '2026-06-03',
  '2026-06-06',
  '2026-08-15',
  '2026-08-17',
  '2026-09-24',
  '2026-09-25',
  '2026-09-26',
  '2026-10-03',
  '2026-10-05',
  '2026-10-09',
  '2026-12-25',
  // 2027
  '2027-01-01',
  '2027-02-06',
  '2027-02-08',
  '2027-02-09',
  '2027-03-01',
  '2027-05-05',
  '2027-05-13',
  '2027-08-16',
  '2027-09-14',
  '2027-09-15',
  '2027-09-16',
  '2027-10-04',
  '2027-10-09',
  '2027-10-11',
  '2027-12-25',
  '2027-12-27',
])

const pad = (n: number) => String(n).padStart(2, '0')

function toUtc(date: string): Date {
  return new Date(`${date}T00:00:00Z`)
}

/** 서울 기준 오늘. 서버가 `dDay`를 Asia/Seoul로 세는 것과 맞춘다. */
export function todayInSeoul(now: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(now)
}

/** `today`에서 `date`까지 남은 날. 당일은 0, 지난 날은 음수다. 서버 `dDay`가 없는 미리보기에서 쓴다. */
export function daysUntil(date: string, today: string): number {
  return Math.round((toUtc(date).getTime() - toUtc(today).getTime()) / 86_400_000)
}

/** 날짜가 속한 달 'YYYY-MM'. */
export function monthOf(date: string): string {
  return date.slice(0, 7)
}

/** 달을 앞뒤로 옮긴다. */
export function addMonths(month: string, count: number): string {
  const [year, mon] = month.split('-').map(Number)
  const d = new Date(Date.UTC(year!, mon! - 1 + count, 1))
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}`
}

/** 달력 칸. 1일 앞은 요일 수만큼 null로 비운다. */
export function monthCells(month: string): (string | null)[] {
  const first = toUtc(`${month}-01`)
  const days = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
  const blanks: null[] = Array.from({ length: first.getUTCDay() }, () => null)
  return [...blanks, ...Array.from({ length: days }, (_, i) => `${month}-${pad(i + 1)}`)]
}

/** 공휴일(대체공휴일 포함). */
export function isHoliday(date: string): boolean {
  return HOLIDAYS.has(date)
}

/** 일요일이나 공휴일. */
export function isRedDay(date: string): boolean {
  return toUtc(date).getUTCDay() === 0 || isHoliday(date)
}

/** '12/3'. */
export function shortDate(date: string): string {
  const [, month, day] = date.split('-').map(Number)
  return `${month}/${day}`
}

/** '목요일'. */
export function weekdayName(date: string): string {
  return `${WEEKDAYS[toUtc(date).getUTCDay()]}요일`
}

/** 달력 날짜 칸의 이름 '1월 2일 토요일'. */
export function dayLabel(date: string): string {
  const [, month, day] = date.split('-').map(Number)
  return `${month}월 ${day}일 ${weekdayName(date)}`
}

/** 달력 제목 '2026년 12월'. */
export function monthTitle(month: string): string {
  const [year, mon] = month.split('-').map(Number)
  return `${year}년 ${mon}월`
}

/** 달력 머리의 요일 글자. */
export const WEEKDAY_LETTERS = [...WEEKDAYS]

/** 서울 기준 '2026년 12월 24일 오후 12:05'. 브라우저마다 '오후'를 'PM'으로 쓰기도 해서 직접 만든다. */
export function seoulDateTime(now = new Date()): string {
  const [date, time] = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Seoul',
    dateStyle: 'short',
    timeStyle: 'short',
  })
    .format(now)
    .split(' ')
  const [year, month, day] = date!.split('-').map(Number)
  const [hour, minute] = time!.split(':')
  const h = Number(hour)
  return `${year}년 ${month}월 ${day}일 ${h < 12 ? '오전' : '오후'} ${h % 12 || 12}:${minute}`
}
