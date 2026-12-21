import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import AssigneeSheet from '@/components/organisms/assignee-sheet/AssigneeSheet.vue'
import { mockTripHome } from '@/mocks/handlers'
import { assigneeOptions } from '@/utils/assignee'

const home = mockTripHome('tokyoTrip_42')

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function sheet(currentId: number | null, busy = false) {
  wrapper = mount(AssigneeSheet, {
    props: {
      itemName: '헤어드라이어',
      sub: '위탁',
      options: assigneeOptions(home.members, home.sharedItems, home.me.memberId, currentId),
      currentId,
      busy,
    },
    attachTo: document.body,
  })
  return wrapper
}

function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text().includes(label))!
    .get<HTMLInputElement>('input[type="radio"]')
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

describe('담당자 선택 시트', () => {
  it('제목, 위치, 줄을 보이고 지금 담당자를 골라 둔 채 포커스를 둔다', () => {
    const w = sheet(2)
    expect(w.get('[role="dialog"]').text()).toContain('헤어드라이어, 누가 가져갈까요?')
    expect(w.text()).toContain('위탁')
    expect(w.findAll('input[type="radio"]')).toHaveLength(5)
    expect(radio(w, '하람').element.checked).toBe(true)
    expect(document.activeElement).toBe(radio(w, '하람').element)
  })

  it('담당자가 없으면 아직 미정을 골라 둔다', () => {
    expect(radio(sheet(null), '아직 미정').element.checked).toBe(true)
  })

  it('확인을 누르면 고른 사람을 알린다', async () => {
    const w = sheet(2)
    await radio(w, '민지').setValue(true)
    await button(w, '확인').trigger('click')
    await radio(w, '아직 미정').setValue(true)
    await button(w, '확인').trigger('click')
    expect(w.emitted('confirm')).toEqual([[3], [null]])
  })

  it('닫기, Esc, 바깥을 누르면 닫는다', async () => {
    const w = sheet(2)
    await button(w, '닫기').trigger('click')
    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    await w.trigger('click')
    expect(w.emitted('close')).toHaveLength(3)
  })

  it('보내는 중에는 닫히지 않고 버튼이 잠긴다', async () => {
    const w = sheet(2, true)
    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(w.emitted('close')).toBeUndefined()
    expect(button(w, '확인').attributes('disabled')).toBeDefined()
    expect(radio(w, '민지').element.matches(':disabled')).toBe(true)
  })
})
