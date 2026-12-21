import { afterEach, describe, expect, it } from 'vitest'
import { nextTick } from 'vue'
import { mount, type VueWrapper } from '@vue/test-utils'
import MemberChips from './MemberChips.vue'

const members = [
  { memberId: 1, name: '시온' },
  { memberId: 2, name: '하람' },
  { memberId: 3, name: '민지' },
]

/** 이름표 글자로 찾은 칩의 입력. */
function chip(wrapper: VueWrapper, name: string) {
  const label = wrapper.findAll('label').find((l) => l.text() === name)
  if (!label) throw new Error(`'${name}' 칩이 없어요`)
  return label.get('input')
}

/** 사람이 누르듯 칩을 누른다. 브라우저처럼 체크가 바뀌고 change가 따라온다. */
async function press(wrapper: VueWrapper, name: string) {
  ;(chip(wrapper, name).element as HTMLInputElement).click()
  await nextTick()
}

function checked(wrapper: VueWrapper, name: string) {
  return (chip(wrapper, name).element as HTMLInputElement).checked
}

// 브라우저는 문서에 붙은 입력만 누를 때 change를 보낸다.
afterEach(() => {
  document.body.innerHTML = ''
})

describe('MemberChips', () => {
  it('요약을 주면 줄 제목 뒤에 이어 보인다', () => {
    const wrapper = mount(MemberChips, {
      props: {
        legend: '나눌 사람',
        summary: '2명, 1명당 20,000원',
        members,
        modelValue: [1, 2],
      },
    })
    expect(wrapper.get('legend').text()).toBe('나눌 사람 · 2명, 1명당 20,000원')
  })

  it('하나 고르기는 라디오로 그리고 누른 사람을 고른다', async () => {
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '누가 냈나요?', members, modelValue: 1 },
    })
    expect(wrapper.get('legend').text()).toBe('누가 냈나요?')
    expect(chip(wrapper, '하람').attributes('type')).toBe('radio')
    await press(wrapper, '하람')
    expect(wrapper.emitted('update:modelValue')).toEqual([[2]])
  })

  it('여러 명 고르기는 체크 상자로 그리고 누르면 넣고 뺀다', async () => {
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '나눌 사람', members, modelValue: [1, 2] },
    })
    expect(chip(wrapper, '민지').attributes('type')).toBe('checkbox')
    expect([checked(wrapper, '시온'), checked(wrapper, '하람'), checked(wrapper, '민지')]).toEqual([
      true,
      true,
      false,
    ])
    await press(wrapper, '민지')
    await wrapper.setProps({ modelValue: [1, 2, 3] })
    await press(wrapper, '시온')
    expect(wrapper.emitted('update:modelValue')).toEqual([[[1, 2, 3]], [[2, 3]]])
  })

  it('나간 멤버는 고른 사람이거나 kept에 있을 때만 보이고, kept면 빼도 남는다', async () => {
    const withLeft = [
      ...members,
      { memberId: 4, name: '준호', left: true },
      { memberId: 5, name: '서연', left: true },
    ]
    const names = (wrapper: VueWrapper) => wrapper.findAll('label').map((l) => l.text())
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '나눌 사람', members: withLeft, modelValue: [1, 4], kept: [4] },
    })
    expect(names(wrapper)).toEqual(['시온', '하람', '민지', '준호 나감'])
    await wrapper.setProps({ modelValue: [1] })
    expect(names(wrapper)).toContain('준호 나감')
    await wrapper.setProps({ kept: undefined })
    expect(names(wrapper)).not.toContain('준호 나감')
  })

  it('NT40 나눌 사람이 한 명 남으면 그 사람은 뺄 수 없고 누를 수 없다고 알린다', async () => {
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '나눌 사람', members, modelValue: [2] },
    })
    expect(chip(wrapper, '하람').attributes('aria-disabled')).toBe('true')
    expect(chip(wrapper, '시온').attributes('aria-disabled')).toBeUndefined()
    await press(wrapper, '하람')
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
    expect(checked(wrapper, '하람')).toBe(true)
  })

  it('읽기 전용 결제자는 고른 사람만 보이고, 눌러도 바꾸지 않고 blocked를 알린다', async () => {
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '누가 냈나요?', members, modelValue: 1, readonly: true },
    })
    expect(wrapper.findAll('label').map((label) => label.text())).toEqual(['시온'])
    await press(wrapper, '시온')
    expect(wrapper.emitted('blocked')).toHaveLength(1)
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
  })

  it('읽기 전용 나눌 사람은 눌러도 바꾸지 않고 blocked를 알린다', async () => {
    const wrapper = mount(MemberChips, {
      attachTo: document.body,
      props: { legend: '나눌 사람', members, modelValue: [1, 2], readonly: true },
    })
    expect(wrapper.findAll('input').every((i) => i.attributes('aria-disabled') === 'true')).toBe(
      true,
    )
    await press(wrapper, '민지')
    await press(wrapper, '시온')
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
    expect(wrapper.emitted('blocked')).toHaveLength(2)
    expect([checked(wrapper, '시온'), checked(wrapper, '민지')]).toEqual([true, false])
  })
})
