import { describe, expect, it } from 'vitest'
import { baggageForm, baggageRequest } from '@/utils/baggageForm'

describe('baggageForm', () => {
  it('허용량을 정한 적이 없으면 비행기 타요에 빈 칸으로 연다', () => {
    expect(baggageForm(null)).toEqual({
      noFlight: false,
      cabinKg: '',
      checkedKg: '',
      bagWeightKg: '',
    })
  })

  it('받은 허용량을 kg 글자로 채우고, 가방 무게 0은 빈칸이 아니라 0이다', () => {
    expect(
      baggageForm({ noFlight: false, cabinAllowanceG: 7000, checkedAllowanceG: 0, bagWeightG: 0 }),
    ).toEqual({ noFlight: false, cabinKg: '7', checkedKg: '0', bagWeightKg: '0' })
  })

  it('항공편 없음이면 칸은 비우고 항공편 없음을 고른다', () => {
    expect(
      baggageForm({
        noFlight: true,
        cabinAllowanceG: null,
        checkedAllowanceG: null,
        bagWeightG: 0,
      }),
    ).toEqual({ noFlight: true, cabinKg: '', checkedKg: '', bagWeightKg: '' })
  })
})

describe('baggageRequest', () => {
  const form = { noFlight: false, cabinKg: '7', checkedKg: '15', bagWeightKg: '' }

  it('NT56 가방 무게를 비우면 0으로 보낸다', () => {
    expect(baggageRequest(form)).toEqual({
      noFlight: false,
      cabinAllowanceG: 7000,
      checkedAllowanceG: 15000,
      bagWeightG: 0,
    })
  })

  it('소수 kg은 그램으로 바꾼다', () => {
    expect(baggageRequest({ ...form, checkedKg: '23.5', bagWeightKg: '2.3' })).toMatchObject({
      checkedAllowanceG: 23500,
      bagWeightG: 2300,
    })
  })

  it('항공편 없음이면 허용량 칸은 보내지 않는다', () => {
    expect(baggageRequest({ ...form, noFlight: true })).toEqual({ noFlight: true })
  })

  it.each([
    ['기내가 빈칸', { cabinKg: '' }],
    ['위탁이 빈칸', { checkedKg: ' ' }],
    ['숫자가 아님', { cabinKg: '칠' }],
    ['100kg 넘음', { checkedKg: '100.1' }],
    ['가방 무게 100kg 넘음', { bagWeightKg: '101' }],
  ])('%s이면 보낼 수 없다(null)', (_, change) => {
    expect(baggageRequest({ ...form, ...change })).toBeNull()
  })

  it('NT67 기내와 위탁을 모두 0kg으로 보낼 수 있다', () => {
    expect(baggageRequest({ ...form, cabinKg: '0', checkedKg: '0' })).toEqual({
      noFlight: false,
      cabinAllowanceG: 0,
      checkedAllowanceG: 0,
      bagWeightG: 0,
    })
  })

  it('0kg과 100kg은 보낼 수 있다', () => {
    expect(baggageRequest({ ...form, cabinKg: '0', checkedKg: '100' })).not.toBeNull()
  })
})
