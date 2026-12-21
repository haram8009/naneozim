import type { Meta, StoryObj } from '@storybook/vue3-vite'
import editIcon from '@/assets/icons/edit.svg'
import userRemoveIcon from '@/assets/icons/user-remove.svg'
import MenuRow from './MenuRow.vue'

const meta = {
  title: 'Molecules/MenuRow',
  component: MenuRow,
  decorators: [() => ({ template: '<div class="max-w-90"><story /></div>' })],
} satisfies Meta<typeof MenuRow>

export default meta
type Story = StoryObj<typeof meta>

/** 누르면 다른 화면으로 가는 줄(여행 정보 수정 · 방장 1304:5538) */
export const Link: Story = {
  args: { icon: editIcon, to: '/', chevron: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">여행 정보 수정</MenuRow>',
  }),
}

/** 방장만 누를 수 있어 잠긴 줄(여행 정보 수정 · 멤버 1304:5622) */
export const Disabled: Story = {
  args: { icon: editIcon, disabled: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template:
      '<MenuRow v-bind="args">여행 정보 수정<template #trailing><span class="text-14 text-muted">방장만</span></template></MenuRow>',
  }),
}

/** 빨간 버튼 줄(멤버 할 일 시트의 내보내기 1304:5691) */
export const Danger: Story = {
  args: { icon: userRemoveIcon, button: true, danger: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">내보내기</MenuRow>',
  }),
}
