import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import IconTile from './IconTile.vue'

describe('IconTile', () => {
  it('아이콘은 꾸밈이라 화면 읽기에서 숨긴다', () => {
    const w = mount(IconTile, { props: { src: 'bag.svg' } })
    expect(w.find('[aria-hidden="true"]').exists()).toBe(true)
    expect(w.find('img').exists()).toBe(false)
  })

  it('alert면 빨간 느낌표를 붙인다. 상태는 줄의 글자로 알리므로 이름은 비운다', () => {
    const w = mount(IconTile, { props: { src: 'bag.svg', alert: true } })
    expect(w.get('img').attributes('alt')).toBe('')
  })
})
