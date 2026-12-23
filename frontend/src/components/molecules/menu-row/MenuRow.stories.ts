import type { Meta, StoryObj } from '@storybook/vue3-vite'
import editIcon from '@/assets/icons/edit.svg'
import userIcon from '@/assets/icons/user.svg'
import userRemoveIcon from '@/assets/icons/user-remove.svg'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import Tag from '@/components/atoms/tag/Tag.vue'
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

/** 누를 수 있는 멤버 줄: 아바타, (나), 방장 태그(멤버 관리 · 방장 1397:8126) */
export const MemberRow: Story = {
  args: { button: true, chevron: true, tall: true },
  render: (args) => ({
    components: { MenuRow, MemberAvatar, Tag },
    setup: () => ({ args }),
    template: `<MenuRow v-bind="args">
      <template #leading><MemberAvatar name="시온" :color-index="0" size="lg" /></template>
      <span class="truncate">시온</span>{{ ' ' }}<span class="font-normal">(나)</span><Tag>방장</Tag>
    </MenuRow>`,
  }),
}

/** 누를 수 없는 멤버 줄: ›가 없다(멤버 관리 · 멤버 1397:8198의 남의 줄) */
export const MemberRowStatic: Story = {
  args: { tall: true },
  render: (args) => ({
    components: { MenuRow, MemberAvatar },
    setup: () => ({ args }),
    template: `<MenuRow v-bind="args">
      <template #leading><MemberAvatar name="민지" :color-index="2" size="lg" /></template>
      <span class="truncate">민지</span>
    </MenuRow>`,
  }),
}

/** 시트 안 줄: 좌우 여백은 시트가 준다(멤버 할 일 1304:5691의 이름 고치기) */
export const SheetRow: Story = {
  args: { icon: editIcon, button: true, flush: true },
  decorators: [() => ({ template: '<div class="px-5"><story /></div>' })],
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">이름 고치기</MenuRow>',
  }),
}

/** 큰 줄(내 정보 1471:57708) */
export const Roomy: Story = {
  args: { icon: userIcon, to: '/', chevron: true, roomy: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">내 계정</MenuRow>',
  }),
}

/** 아이콘 없는 큰 줄(서비스 안내 1471:57900). 아래 줄이 글자와 같은 자리에서 시작한다. */
export const RoomyWithoutIcon: Story = {
  args: { to: '/', chevron: true, roomy: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">나너짐 소개</MenuRow>',
  }),
}

/** 누를 수 있지만 덜 쓰는 줄(내 계정 1393:7169의 회원 탈퇴) */
export const Quiet: Story = {
  args: { button: true, quiet: true },
  render: (args) => ({
    components: { MenuRow },
    setup: () => ({ args }),
    template: '<MenuRow v-bind="args">회원 탈퇴</MenuRow>',
  }),
}
