import type { Meta, StoryObj } from '@storybook/vue3-vite'
import PrivacyLink from './PrivacyLink.vue'

const meta = {
  title: 'Molecules/PrivacyLink',
  component: PrivacyLink,
  render: () => ({
    components: { PrivacyLink },
    template: '<div class="p-5"><PrivacyLink /></div>',
  }),
} satisfies Meta<typeof PrivacyLink>

export default meta

/** 첫 방문 소개·접속 오류·초대 미리보기의 아래쪽 링크 */
export const Default: StoryObj<typeof meta> = {}
