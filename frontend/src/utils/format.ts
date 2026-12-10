const kg = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 1 })

/** 그램(`weightG`)을 화면의 kg로. 소수 한 자리, 딱 떨어지면 정수. */
export function formatKg(weightG: number): string {
  return `${kg.format(weightG / 1000)} kg`
}

/** 짐 무게 글자. 모르면 null, 어림값이면 '예상 '을 붙인다. */
export function formatItemWeight(item: {
  weightG: number | null
  weightEstimated: boolean
}): string | null {
  if (item.weightG === null) return null
  return item.weightEstimated ? `예상 ${formatKg(item.weightG)}` : formatKg(item.weightG)
}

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
