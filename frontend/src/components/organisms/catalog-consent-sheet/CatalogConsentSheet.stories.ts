import type { Meta, StoryObj } from '@storybook/vue3-vite'
import CatalogConsentSheet from './CatalogConsentSheet.vue'

const meta = {
  title: 'Organisms/CatalogConsentSheet',
  component: CatalogConsentSheet,
  args: { busy: false },
} satisfies Meta<typeof CatalogConsentSheet>

export default meta
type Story = StoryObj<typeof meta>

/** 처음 [비슷한 품목 찾기]를 눌렀을 때(Figma 외부 처리 안내 1314:7791) */
export const Default: Story = {}

/** [찾아보기]를 누르고 후보를 기다리는 동안(log 12/22) */
export const Searching: Story = { args: { busy: true } }
