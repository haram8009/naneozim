function parts(date: string) {
  const [, month, day] = date.split('-').map(Number)
  return { month: month!, day: day! }
}

/** 여행 날짜 'YYYY-MM-DD' 두 개를 '12월 3일 – 6일'로. */
export function formatTripDates(startDate: string, endDate: string): string {
  const start = parts(startDate)
  const end = parts(endDate)
  const from = `${start.month}월 ${start.day}일`
  if (startDate === endDate) return from
  const to = start.month === end.month ? `${end.day}일` : `${end.month}월 ${end.day}일`
  return `${from} – ${to}`
}
