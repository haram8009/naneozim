import type { Meta, StoryObj } from '@storybook/vue3-vite'
import BrandHeader from './BrandHeader.vue'

const meta = {
  title: 'Molecules/BrandHeader',
  component: BrandHeader,
} satisfies Meta<typeof BrandHeader>

export default meta

/** 첫 방문 소개·접속 오류·초대 미리보기의 위쪽 */
export const Default: StoryObj<typeof meta> = {}
