import type { Meta, StoryObj } from '@storybook/vue3-vite'
import HostOptions from './HostOptions.vue'

const candidates = [
  { memberId: 2, name: '하람', colorIndex: 1 },
  { memberId: 3, name: '민지', colorIndex: 2 },
  { memberId: 4, name: '준호', colorIndex: 3 },
]

const meta = {
  title: 'Organisms/HostOptions',
  component: HostOptions,
  args: { candidates, labelledby: 'title', modelValue: null },
  decorators: [
    () => ({ template: '<div class="max-w-90 p-5"><h2 id="title">다음 방장</h2><story /></div>' }),
  ],
} satisfies Meta<typeof HostOptions>

export default meta
type Story = StoryObj<typeof meta>

/** 방장 넘기기에서 하람을 고름(Figma 1304:6003) */
export const Picked: Story = { args: { modelValue: 2 } }

/** 방장이 나갈 때: '아무에게나'까지(Figma 방 나가기 확인 · 방장 1304:6124) */
export const WithAnyone: Story = { args: { anyone: true, modelValue: 'anyone' } }
