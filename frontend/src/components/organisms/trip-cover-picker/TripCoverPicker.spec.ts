import { mount } from '@vue/test-utils'
import { expect, it } from 'vitest'
import TripCoverPicker from './TripCoverPicker.vue'

it('현재 그림을 표시하고 다시 누르면 선택을 해제한다', async () => {
  const w = mount(TripCoverPicker, { props: { modelValue: 5 } })
  const balloon = w.get('button[aria-label="열기구"]')
  expect(balloon.attributes('aria-pressed')).toBe('true')
  await balloon.trigger('click')
  expect(w.emitted('update:modelValue')).toEqual([[undefined]])
})
