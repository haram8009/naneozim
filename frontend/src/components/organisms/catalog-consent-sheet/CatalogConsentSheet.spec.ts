import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import CatalogConsentSheet from './CatalogConsentSheet.vue'

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function sheet(busy = false) {
  wrapper = mount(CatalogConsentSheet, { props: { busy }, attachTo: document.body })
  return wrapper
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

describe('외부 처리 안내 시트', () => {
  it('보내는 곳, 보관 기간, 거절해도 저장할 수 있음을 알린다', () => {
    const text = sheet().get('[role="dialog"]').text()
    expect(text).toContain('비슷한 품목을 AI로 찾아볼까요?')
    expect(text).toContain(
      '입력한 짐 이름과 나너짐의 품목 목록을 SSAFY GMS를 거쳐 OpenAI에 보낼 수 있어요.',
    )
    expect(text).toContain(
      'OpenAI는 오남용 방지를 위해 요청과 응답이 담긴 기록을 기본적으로 최대 30일 보관할 수 있어요.',
    )
    expect(text).toContain('동의하지 않아도 짐을 저장할 수 있어요.')
  })

  it('찾아보기를 누르면 동의를 알리고 안 할래요는 닫는다', async () => {
    const w = sheet()
    await button(w, '찾아보기').trigger('click')
    await button(w, '안 할래요').trigger('click')
    expect(w.emitted('accept')).toHaveLength(1)
    expect(w.emitted('close')).toHaveLength(1)
  })

  it('찾는 동안 찾기 버튼을 잠그고 찾는 중이에요를 보이며 닫지 않는다', async () => {
    const w = sheet(true)
    const searching = button(w, '찾는 중이에요')
    expect(searching.attributes('disabled')).toBeUndefined()
    expect(searching.attributes('aria-disabled')).toBe('true')
    await searching.trigger('click')
    expect(w.emitted('accept')).toBeUndefined()
    await button(w, '안 할래요').trigger('click')
    await w.get('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(w.emitted('close')).toBeUndefined()
  })
})
