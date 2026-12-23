import { describe, expect, it } from 'vitest'
import {
  withCopula,
  withDirection,
  withObjectParticle,
  withQuotedObject,
  withReason,
  withSubjectParticle,
  withTopicParticle,
} from '../josa'

describe('withObjectParticle', () => {
  it('받침이 있으면 을, 없으면 를을 붙인다', () => {
    expect(withObjectParticle('여권')).toBe('여권을')
    expect(withObjectParticle('우산')).toBe('우산을')
    expect(withObjectParticle('헤어드라이어')).toBe('헤어드라이어를')
  })

  it('숫자와 영문으로 끝나면 읽는 소리로 고른다', () => {
    expect(withObjectParticle('보조배터리 10000mAh')).toBe('보조배터리 10000mAh를')
    expect(withObjectParticle('110V')).toBe('110V를')
    expect(withObjectParticle('충전기 1')).toBe('충전기 1을')
    expect(withObjectParticle('충전기 2')).toBe('충전기 2를')
    expect(withObjectParticle('USB-C 케이블')).toBe('USB-C 케이블을')
    expect(withObjectParticle('충전기 USB')).toBe('충전기 USB를')
    expect(withObjectParticle('HDMI 케이블 1m')).toBe('HDMI 케이블 1m을')
  })
})

describe('withQuotedObject', () => {
  it('이름을 따옴표로 묶고 이름의 받침에 맞춰 을/를을 붙인다', () => {
    expect(withQuotedObject('전기포트')).toBe("'전기포트'를")
    expect(withQuotedObject('여권')).toBe("'여권'을")
    expect(withQuotedObject('충전기 1')).toBe("'충전기 1'을")
    expect(withQuotedObject('USB')).toBe("'USB'를")
  })

  it('이모지와 괄호 속 덧붙임은 건너뛰고 앞말로 고른다', () => {
    expect(withQuotedObject('여권🛂')).toBe("'여권🛂'을")
    expect(withQuotedObject('선크림 ☀️')).toBe("'선크림 ☀️'을")
    expect(withQuotedObject('충전기(검정)')).toBe("'충전기(검정)'를")
    expect(withQuotedObject('여권(사본)')).toBe("'여권(사본)'을")
    expect(withQuotedObject('🧴')).toBe("'🧴'를")
  })
})

describe('withTopicParticle', () => {
  it('받침이 있으면 은, 없으면 는을 붙인다', () => {
    expect(withTopicParticle('폭죽')).toBe('폭죽은')
    expect(withTopicParticle('보조배터리')).toBe('보조배터리는')
  })
})

describe('withSubjectParticle', () => {
  it('받침이 있으면 이, 없으면 가를 붙이고 번호는 읽는 소리로 고른다', () => {
    expect(withSubjectParticle('하람 님')).toBe('하람 님이')
    expect(withSubjectParticle('탈퇴한 멤버')).toBe('탈퇴한 멤버가')
    expect(withSubjectParticle('탈퇴한 멤버 1')).toBe('탈퇴한 멤버 1이')
    expect(withSubjectParticle('탈퇴한 멤버 2')).toBe('탈퇴한 멤버 2가')
  })
})

describe('withCopula', () => {
  it('받침이 있으면 이에요, 없으면 예요를 붙인다', () => {
    expect(withCopula('시온')).toBe('시온이에요')
    expect(withCopula('하람')).toBe('하람이에요')
    expect(withCopula('민지')).toBe('민지예요')
    expect(withCopula('Joe')).toBe('Joe예요')
  })

  it('받침이 있으면 이라서, 없으면 라서를 붙인다', () => {
    expect(withReason('부산')).toBe('부산이라서')
    expect(withReason('오키나와')).toBe('오키나와라서')
    expect(withReason('LA')).toBe('LA라서')
  })
})

describe('withDirection', () => {
  it('받침이 없거나 ㄹ이면 로, 그 밖의 받침이면 으로를 붙인다', () => {
    expect(withDirection('보조배터리')).toBe('보조배터리로')
    expect(withDirection('지갑')).toBe('지갑으로')
    expect(withDirection('물')).toBe('물로')
  })

  it('숫자와 영문으로 끝나면 읽는 소리로 고른다', () => {
    expect(withDirection('충전기 1')).toBe('충전기 1로')
    expect(withDirection('충전기 3')).toBe('충전기 3으로')
    expect(withDirection('케이블 1m')).toBe('케이블 1m으로')
    expect(withDirection('110V')).toBe('110V로')
  })
})
