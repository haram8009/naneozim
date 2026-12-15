import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

describe('AppIcon', () => {
  it('작은따옴표가 든 data URL 아이콘도 마스크로 그린다', () => {
    // Vite는 작은 SVG를 작은따옴표가 든 data URL로 넣는다. 따옴표 없는 url()이면 브라우저가 값을 버린다.
    const src = "data:image/svg+xml,%3csvg%20xmlns='http://www.w3.org/2000/svg'%3e%3c/svg%3e"
    const wrapper = mount(AppIcon, { props: { src } })

    expect(wrapper.attributes('style')).toContain(`url("${src}")`)
  })
})
