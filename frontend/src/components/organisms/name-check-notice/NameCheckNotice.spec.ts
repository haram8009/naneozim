import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import NameCheckNotice from './NameCheckNotice.vue'

type Props = InstanceType<typeof NameCheckNotice>['$props']

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function notice(props: Props) {
  wrapper = mount(NameCheckNotice, { props })
  return wrapper
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)
}

describe('이름 확인 표시', () => {
  it('이름만으로 확인하지 못하면 확인 필요와 비슷한 품목 찾기를 보인다', async () => {
    const w = notice({ state: 'unmatched' })
    expect(w.text()).toContain('확인 필요')
    expect(w.text()).toContain('이름만으로는 반입 규칙을 확인할 수 없어요.')
    expect(button(w, '그대로 두기')).toBeUndefined()
    await button(w, '비슷한 품목 찾기')!.trigger('click')
    expect(w.emitted('search')).toHaveLength(1)
  })

  it('NT106 찾지 못하면 다시 찾기와 그대로 두기를 보인다', async () => {
    const w = notice({ state: 'notFound' })
    expect(w.text()).toContain('확인 필요')
    expect(w.text()).toContain('비슷한 품목을 찾지 못했어요.')
    await button(w, '비슷한 품목 찾기')!.trigger('click')
    await button(w, '그대로 두기')!.trigger('click')
    expect(w.emitted('search')).toHaveLength(1)
    expect(w.emitted('keep')).toHaveLength(1)
  })

  it('찾는 동안 찾기 버튼을 잠그고 찾는 중이에요를 보이되 포커스는 버튼에 남긴다', async () => {
    const w = notice({ state: 'notFound', busy: true })
    expect(button(w, '비슷한 품목 찾기')).toBeUndefined()
    const searching = button(w, '찾는 중이에요')!
    expect(searching.attributes('disabled')).toBeUndefined()
    expect(searching.attributes('aria-disabled')).toBe('true')
    await searching.trigger('click')
    await button(w, '그대로 두기')!.trigger('click')
    expect(w.emitted('search')).toBeUndefined()
    expect(w.emitted('keep')).toBeUndefined()
  })

  it('기능이 꺼져 있으면 고른 품목만 알리고 바꾸기를 숨긴다', () => {
    const w = notice({ state: 'chosen', chosenName: '보조배터리', searchable: false })
    expect(w.text()).toBe('보조배터리로 확인했어요')
    expect(w.findAll('button')).toHaveLength(0)
  })

  it('기능이 꺼져 있으면 찾기와 그대로 두기를 숨기고 확인 필요만 보인다', () => {
    const w = notice({ state: 'notFound', searchable: false })
    expect(w.text()).toContain('확인 필요')
    expect(w.findAll('button')).toHaveLength(0)
  })

  it('하루 횟수를 다 썼으면 그렇게 알리고 찾기를 숨긴다', () => {
    const w = notice({ state: 'limit' })
    expect(w.text()).toContain('확인 필요')
    expect(w.text()).toContain('오늘 찾을 수 있는 횟수를 모두 썼어요.')
    expect(w.findAll('button')).toHaveLength(0)
    expect(w.attributes('tabindex')).toBe('-1')
  })

  it('일시적인 실패는 후보 없음과 다르게 알리고 다시 찾게 한다', async () => {
    const w = notice({ state: 'failed' })
    expect(w.text()).toContain('지금은 품목을 찾을 수 없어요.')
    expect(w.text()).not.toContain('비슷한 품목을 찾지 못했어요.')
    await button(w, '비슷한 품목 찾기')!.trigger('click')
    await button(w, '그대로 두기')!.trigger('click')
    expect(w.emitted('search')).toHaveLength(1)
    expect(w.emitted('keep')).toHaveLength(1)
  })

  it('상태 자리는 감싸는 폼이 늘 두므로 따로 만들지 않는다', () => {
    const w = notice({ state: 'unmatched' })
    expect(w.find('[role="status"]').exists()).toBe(false)
  })

  it('품목을 고르면 고른 품목과 바꾸기를 보인다', async () => {
    const w = notice({ state: 'chosen', chosenName: '보조배터리' })
    expect(w.text()).not.toContain('확인 필요')
    expect(w.text()).toContain('보조배터리로 확인했어요')
    expect(button(w, '바꾸기')!.attributes('aria-label')).toBe('고른 품목 바꾸기')
    await button(w, '바꾸기')!.trigger('click')
    expect(w.emitted('change')).toHaveLength(1)
  })
})
