import type { Meta, StoryObj } from '@storybook/vue3-vite'
import type { DropTarget } from '@/utils/carriage'
import DropDock from './DropDock.vue'

const meta = {
  title: 'Components/DropDock',
  component: DropDock,
  render: (args) => ({
    components: { DropDock },
    setup: () => ({ args }),
    template: '<div class="p-5"><DropDock v-bind="args" /></div>',
  }),
} satisfies Meta<typeof DropDock>

export default meta
type Story = StoryObj<typeof meta>

const fromChecked: DropTarget[] = [
  { location: 'CABIN', label: '기내', lines: ['0.6 → 0.8 kg'], tone: 'normal' },
  { location: 'CHECKED', label: '위탁', lines: ['지금 여기'], tone: 'current' },
  { location: 'ON_BODY', label: '몸에 지님', lines: ['무게에서', '빠져요'], tone: 'normal' },
]

/** 가방별 · 끄는 중(Figma 1127:5648). 위탁에 든 짐을 기내 위로 끌고 있음 */
export const OverCabin: Story = { args: { targets: fromChecked, active: 'CABIN' } }

/** 아직 어느 칸 위에도 없음 */
export const NoneActive: Story = { args: { targets: fromChecked, active: null } }

/** 위탁에 넣을 수 없는 짐: 막지 않고 주황으로 '경고 후 / 들어가요' */
export const Forbidden: Story = {
  args: {
    targets: [
      { location: 'CABIN', label: '기내', lines: ['지금 여기'], tone: 'current' },
      { location: 'CHECKED', label: '위탁', lines: ['경고 후', '들어가요'], tone: 'warn' },
      { location: 'ON_BODY', label: '몸에 지님', lines: ['무게에서', '빠져요'], tone: 'normal' },
    ],
    active: 'CHECKED',
  },
}

/** 놓으면 기내 허용량을 넘음: 무게 글씨만 주황, 손가락이 올라가 있음 */
export const OverAllowance: Story = {
  args: {
    targets: [
      { location: 'CABIN', label: '기내', lines: ['6.8 → 7.4 kg'], tone: 'over' },
      { location: 'CHECKED', label: '위탁', lines: ['지금 여기'], tone: 'current' },
      { location: 'ON_BODY', label: '몸에 지님', lines: ['무게에서', '빠져요'], tone: 'normal' },
    ],
    active: 'CABIN',
  },
}

/** NT23 확정한 뒤: 다른 칸에 '옮기면 확정이 풀려요' */
export const Confirmed: Story = {
  args: {
    targets: [
      {
        location: 'CABIN',
        label: '기내',
        lines: ['0.6 → 0.8 kg', '옮기면 확정이 풀려요'],
        tone: 'normal',
      },
      { location: 'CHECKED', label: '위탁', lines: ['지금 여기'], tone: 'current' },
      {
        location: 'ON_BODY',
        label: '몸에 지님',
        lines: ['무게에서', '빠져요', '옮기면 확정이 풀려요'],
        tone: 'normal',
      },
    ],
    active: null,
  },
}

/** 무게가 없는 짐: 가방 칸은 이름만 */
export const NoWeight: Story = {
  args: {
    targets: [
      { location: 'CABIN', label: '기내', lines: [], tone: 'normal' },
      { location: 'CHECKED', label: '위탁', lines: [], tone: 'normal' },
      { location: 'ON_BODY', label: '몸에 지님', lines: ['지금 여기'], tone: 'current' },
    ],
    active: null,
  },
}
