import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import DistributionStatusSheet from './DistributionStatusSheet.vue'

describe('자동 분배 상태 (#271, 확정 화면 31~36)', () => {
  it('상위 화면의 개인 짐 정보가 시트 속성이나 본문으로 전달되지 않는다', () => {
    const w = mount(DistributionStatusSheet, {
      props: { state: 'blocked' },
      attrs: { 'data-item-name': '동행자의 비공개 짐' },
    })
    expect(w.html()).not.toContain('동행자의 비공개 짐')
  })

  it.each([
    ['membersChanged', '참여자가 바뀌었어요'],
    ['expired', '미리보기가 만료됐어요'],
  ] as const)('%s 상태에서는 사용자가 눌러야 다시 계산한다', async (state, title) => {
    const w = mount(DistributionStatusSheet, { props: { state } })
    expect(w.get('h2').text()).toContain(title)
    expect(w.text()).not.toContain('이대로 나누기')
    expect(w.emitted('action')).toBeUndefined()
    const buttons = w.findAll('button')
    expect(buttons.map((b) => b.text())).toEqual(['닫기', '다시 계산'])
    await buttons[1]!.trigger('click')
    expect(w.emitted('action')).toEqual([['recalculate']])
  })

  it.each(['membersChanged', 'expired'] as const)(
    '적용 중 %s 안내로 바뀌면 잠금을 풀고 사용자의 선택을 기다린다',
    async (state) => {
      const w = mount(DistributionStatusSheet, { props: { state: 'applying' } })
      await w.setProps({ state })
      expect(w.get('[role="dialog"]').attributes('aria-busy')).toBe('false')
      expect(w.text()).not.toContain('적용 중')
      expect(w.emitted('action')).toBeUndefined()
      expect(w.emitted('close')).toBeUndefined()

      await w.get('[role="dialog"]').trigger('keydown.esc')
      expect(w.emitted('close')).toHaveLength(1)
      expect(w.emitted('action')).toBeUndefined()
    },
  )

  it('만료 안내를 닫을 때 계산을 요청하지 않는다', async () => {
    const w = mount(DistributionStatusSheet, { props: { state: 'expired' } })
    await w.get('button').trigger('click')
    expect(w.emitted('close')).toHaveLength(1)
    expect(w.emitted('action')).toBeUndefined()
  })

  it('적용 중에는 재요청과 Esc·바깥 누르기를 막는다', async () => {
    const w = mount(DistributionStatusSheet, { props: { state: 'applying' } })
    expect(w.get('[role="dialog"]').attributes('aria-busy')).toBe('true')
    expect(w.get('button').attributes('disabled')).toBeDefined()
    await w.get('button').trigger('click')
    await w.get('[role="dialog"]').trigger('keydown.esc')
    await w.trigger('click')
    expect(w.emitted('action')).toBeUndefined()
    expect(w.emitted('close')).toBeUndefined()
  })

  it.each([
    ['blocked', '확정이 풀렸어요', '보관 위치 선택', 'chooseLocation'],
    ['warning', '주의 사항', '주의 사항 확인', 'reviewWarnings'],
    ['confirmed', '확정을 유지했어요', '여행방으로 돌아가기', 'returnToTrip'],
  ] as const)(
    '적용 중에서 %s로 바뀌면 본인에게 필요한 동작만 제공한다',
    async (state, title, label, action) => {
      const w = mount(DistributionStatusSheet, {
        props: { state: 'applying' },
        attachTo: document.body,
      })
      try {
        await w.setProps({ state })
        expect(w.get('h2').text()).toContain(title)
        expect(document.activeElement).toBe(w.get('h2').element)
        expect(w.get('[role="dialog"]').attributes('aria-busy')).not.toBe('true')
        expect(w.findAll('button').map((b) => b.text())).toEqual([label])
        await w.get('button').trigger('click')
        expect(w.emitted('action')).toEqual([[action]])
      } finally {
        w.unmount()
      }
    },
  )

  it('참여자가 바뀌면 이전 결과의 버튼과 안내가 남지 않는다', async () => {
    const w = mount(DistributionStatusSheet, { props: { state: 'warning' } })
    await w.setProps({ state: 'membersChanged' })
    expect(w.text()).not.toContain('주의 사항')
    expect(w.text()).toContain('다시 계산')
    await w.get('[role="dialog"]').trigger('keydown.esc')
    expect(w.emitted('close')).toHaveLength(1)
    expect(w.emitted('action')).toBeUndefined()
  })
})
