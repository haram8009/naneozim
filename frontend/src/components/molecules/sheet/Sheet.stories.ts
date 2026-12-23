import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetHandle, SheetTitle } from '.'

const meta = { title: 'Molecules/Sheet', component: Sheet } satisfies Meta<typeof Sheet>
export default meta
type Story = StoryObj<typeof meta>

/** 제목 · 설명 · 버튼 두 개(삭제 확인 1122:8561과 같은 짜임) */
export const 확인: Story = {
  render: () => ({
    components: { Sheet, SheetTitle, SheetDescription, SheetFooter, Button },
    template: `
      <Sheet>
        <SheetTitle>보조배터리 10000mAh를 지울까요?</SheetTitle>
        <SheetDescription class="mt-2">내 짐에서 사라져요. 목록을 확정했다면 확정이 풀려요.</SheetDescription>
        <SheetFooter class="mt-7">
          <Button variant="secondary" class="flex-1">취소</Button>
          <Button variant="danger" class="flex-1">지우기</Button>
        </SheetFooter>
      </Sheet>`,
  }),
}

/** 폼 시트: 패널이 form이고 좌우 여백은 안쪽 칸이 준다(지출 추가) */
export const 폼: Story = {
  render: () => ({
    components: { Sheet, SheetTitle, Button },
    template: `
      <Sheet as="form" :inset="false" @submit.prevent>
        <SheetTitle class="px-5">지출 추가</SheetTitle>
        <div class="mt-4 min-h-0 overflow-y-auto px-5 text-16 text-ink-2">입력 칸이 들어가는 자리</div>
        <div class="mt-6 px-5"><Button type="submit" class="w-full">지출 등록</Button></div>
      </Sheet>`,
  }),
}

/** 손잡이 막대가 있는 시트(물품 분석 한도 1471:53931과 같은 짜임) */
export const 손잡이: Story = {
  render: () => ({
    components: { Sheet, SheetHandle, SheetTitle, SheetDescription, SheetFooter, Button },
    template: `
      <Sheet class="pb-safe-9">
        <SheetHandle />
        <SheetTitle>오늘 분석 30회를 모두 사용했어요</SheetTitle>
        <SheetDescription class="mt-5">한국 시간 자정부터 다시 쓸 수 있어요.</SheetDescription>
        <SheetFooter class="mt-11 gap-2.5">
          <Button variant="secondary" class="flex-2">닫기</Button>
          <Button class="flex-3">직접 입력하기</Button>
        </SheetFooter>
      </Sheet>`,
  }),
}
