import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick } from 'vue'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'

describe('Sheet', () => {
  function open(template: string) {
    return mount(
      defineComponent({
        components: { Sheet, SheetTitle, SheetDescription, SheetFooter },
        template,
      }),
      { attachTo: document.body },
    )
  }

  it('제목과 설명을 대화 상자의 이름과 설명으로 잇는다', async () => {
    const w = open(`
      <Sheet>
        <SheetTitle>여권을 지울까요?</SheetTitle>
        <SheetDescription>내 짐에서 사라져요.</SheetDescription>
        <SheetFooter><button>지우기</button></SheetFooter>
      </Sheet>`)
    await nextTick()
    const dialog = w.get('[role="dialog"]')

    expect(dialog.attributes('aria-modal')).toBe('true')
    expect(w.get(`#${dialog.attributes('aria-labelledby')}`).text()).toBe('여권을 지울까요?')
    expect(w.get(`#${dialog.attributes('aria-describedby')}`).text()).toBe('내 짐에서 사라져요.')
    w.unmount()
  })

  it('설명이 없으면 aria-describedby를 두지 않는다', () => {
    const w = open(`<Sheet><SheetTitle>누가 가져갈까요?</SheetTitle></Sheet>`)

    expect(w.get('[role="dialog"]').attributes('aria-describedby')).toBeUndefined()
    w.unmount()
  })

  it('Esc와 바깥 누르기에만 close를 낸다', async () => {
    const w = mount(Sheet, { slots: { default: '<p>안</p>' } })

    await w.get('[role="dialog"] p').trigger('click')
    expect(w.emitted('close')).toBeUndefined()

    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    await w.trigger('click')
    expect(w.emitted('close')).toHaveLength(2)
  })

  it('as="form"이면 패널이 폼이 되고, 넘긴 속성과 제출을 패널이 받는다', async () => {
    let submitted = 0
    const w = mount(Sheet, {
      props: { as: 'form', inset: false },
      attrs: { class: 'gap-1', onSubmit: (e: Event) => (e.preventDefault(), submitted++) },
      slots: { default: '<button type="submit">등록</button>' },
    })
    const panel = w.get('[role="dialog"]')

    expect(panel.element.tagName).toBe('FORM')
    expect(panel.classes()).toContain('gap-1')
    expect(panel.classes()).not.toContain('px-5')
    await panel.trigger('submit')
    expect(submitted).toBe(1)
  })

  it('id를 주면 제목 id를 그것으로 만들어, 안의 다른 요소도 제목을 이름으로 쓸 수 있다', () => {
    const w = open(`
      <Sheet id="assignee">
        <SheetTitle>누가 가져갈까요?</SheetTitle>
        <div role="radiogroup" aria-labelledby="assignee-title" />
      </Sheet>`)

    expect(w.get('[role="dialog"]').attributes('aria-labelledby')).toBe('assignee-title')
    expect(w.get('#assignee-title').text()).toBe('누가 가져갈까요?')
    w.unmount()
  })

  it('id를 주지 않으면 시트마다 다른 id를 만든다', () => {
    const w = open(`
      <Sheet><SheetTitle>하나</SheetTitle></Sheet>
      <Sheet><SheetTitle>둘</SheetTitle></Sheet>`)
    const [first, second] = w.findAll('[role="dialog"]').map((d) => d.attributes('aria-labelledby'))

    expect(first).not.toContain('undefined')
    expect(first).not.toBe(second)
    w.unmount()
  })

  it('조각을 Sheet 밖에 두면 오류를 낸다', () => {
    expect(() => mount(SheetTitle)).toThrow('SheetTitle는 Sheet 안에 둔다.')
  })
})
