import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '.'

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
