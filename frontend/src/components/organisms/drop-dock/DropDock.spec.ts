import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import DropDock from '@/components/organisms/drop-dock/DropDock.vue'
import type { DropTarget } from '@/utils/carriage'

const targets: DropTarget[] = [
  { location: 'CABIN', label: '기내', lines: ['0.6 → 0.8 kg'], tone: 'normal' },
  { location: 'CHECKED', label: '위탁', lines: ['경고 후', '들어가요'], tone: 'warn' },
  { location: 'ON_BODY', label: '몸에 지님', lines: ['지금 여기'], tone: 'current' },
]

function zones(wrapper: ReturnType<typeof mount>) {
  return wrapper.findAll('[data-drop-location]')
}

describe('DropDock', () => {
  it('어느 가방에 넣을지 묻고 세 칸에 이름과 보조 글씨 줄을 차례로 보인다', () => {
    const wrapper = mount(DropDock, { props: { targets, active: null } })
    expect(wrapper.text()).toContain('어느 가방에 넣을까요?')
    expect(zones(wrapper).map((zone) => zone.attributes('data-drop-location'))).toEqual([
      'CABIN',
      'CHECKED',
      'ON_BODY',
    ])
    const lines = zones(wrapper)[1]!
      .findAll('span')
      .map((line) => line.text())
    expect(lines).toEqual(['위탁', '경고 후', '들어가요'])
  })

  it('손가락 아래 칸을 놓을 곳으로 표시한다', () => {
    const wrapper = mount(DropDock, { props: { targets, active: 'CABIN' } })
    expect(zones(wrapper).map((zone) => zone.attributes('data-state'))).toEqual([
      'active',
      'warn',
      'current',
    ])
  })

  it('지금 칸 위에서는 놓아도 옮기지 않아 표시하지 않는다', () => {
    const wrapper = mount(DropDock, { props: { targets, active: 'ON_BODY' } })
    expect(zones(wrapper)[2]!.attributes('data-state')).toBe('current')
  })
})

describe('DropDock 경고 칸', () => {
  it('넣을 수 없는 칸은 손가락이 올라가도 주황 경고로 남는다', () => {
    const wrapper = mount(DropDock, { props: { targets, active: 'CHECKED' } })
    expect(zones(wrapper)[1]!.attributes('data-state')).toBe('warn')
  })

  it('허용량을 넘는 칸은 손가락이 올라가면 놓을 곳으로 표시하되 무게 글씨는 주황으로 둔다', () => {
    const over: DropTarget[] = [
      { location: 'CABIN', label: '기내', lines: ['6.8 → 7.4 kg'], tone: 'over' },
      targets[1]!,
      targets[2]!,
    ]
    const wrapper = mount(DropDock, { props: { targets: over, active: 'CABIN' } })
    expect(zones(wrapper)[0]!.attributes('data-state')).toBe('active')
    expect(zones(wrapper)[0]!.findAll('span')[1]!.attributes('data-tone')).toBe('over')
  })

  it('두 자리 kg도 화살표 뒤에서만 줄이 바뀐다', () => {
    const long: DropTarget[] = [
      { location: 'CABIN', label: '기내', lines: ['12.5 → 13.1 kg'], tone: 'normal' },
      targets[1]!,
      targets[2]!,
    ]
    const wrapper = mount(DropDock, { props: { targets: long, active: null } })
    expect(zones(wrapper)[0]!.findAll('span')[1]!.text()).toBe('12.5\u00a0→ 13.1\u00a0kg')
  })
})
