import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import CarriageNotice from '@/components/organisms/carriage-notice/CarriageNotice.vue'
import ItemForm, { type ItemFormValue } from './ItemForm.vue'

const meta = {
  title: 'Organisms/ItemForm',
  component: ItemForm,
  render: (args) => ({
    components: { ItemForm },
    setup: () => ({ args, form: ref<ItemFormValue>({ ...args.modelValue }) }),
    template: '<div class="p-5"><ItemForm v-bind="args" v-model="form" /></div>',
  }),
} satisfies Meta<typeof ItemForm>

export default meta
type Story = StoryObj<typeof meta>

const personal: ItemFormValue = {
  name: '보조배터리 10000mAh',
  quantity: 1,
  weightText: '200',
  category: 'PERSONAL',
  location: 'CABIN',
}

/** 내 짐 수정 · 개인 */
export const Personal: Story = {
  args: { modelValue: personal, categories: [] },
}

/** 합친 수량이 한도를 넘음 (Figma 1471:58860) */
export const QuantityExceeded: Story = {
  args: {
    modelValue: { ...personal, quantity: 2 },
    categories: [],
    quantityHint: ['기존 1개 포함 총 3개 · 허용 2개', '수량을 1개 줄여 주세요'],
  },
}

/** 내 짐 수정 · 필수: 이름 칸 아래 안내 */
export const Required: Story = {
  args: {
    modelValue: {
      ...personal,
      name: '여권',
      weightText: '100',
      category: 'REQUIRED',
      location: 'ON_BODY',
    },
    categories: [],
    nameHint: ['이름을 바꾸면 모두의 목록에서 바뀌어요.', '수량과 무게는 내 것만 바뀌어요.'],
  },
}

/** 내 짐 추가 · 예상 무게: 무게 칸에 '예상', 위치 칸 아래 반입 경고(location 슬롯) */
export const EstimatedWithNotice: Story = {
  args: {
    modelValue: { ...personal, location: 'CHECKED' },
    categories: ['PERSONAL', 'REQUIRED'],
    weightEstimated: true,
  },
  render: (args) => ({
    components: { ItemForm, CarriageNotice },
    setup: () => ({
      args,
      form: ref<ItemFormValue>({ ...args.modelValue }),
      notice: {
        kind: 'rule',
        note: '위탁 수하물에 넣을 수 없어요',
        effectiveDate: '2026-12-23',
      } as const,
    }),
    template: `<div class="p-5"><ItemForm v-bind="args" v-model="form">
      <template #location><CarriageNotice :notice="notice" class="not-empty:mt-3" /></template>
    </ItemForm></div>`,
  }),
}

/** 위치를 아직 고르지 않은 위험 품목, 무게 모름 */
export const NoLocation: Story = {
  args: {
    modelValue: { ...personal, weightText: '', location: null },
    categories: ['PERSONAL', 'REQUIRED'],
    locationNeeded: true,
  },
}

/** 이름을 분석하는 중(Figma 1453:8161): 무게 칸에 '확인 중…' */
export const Analyzing: Story = {
  args: {
    modelValue: { ...personal, weightText: '', location: null },
    categories: ['PERSONAL', 'REQUIRED'],
    analyzing: true,
  },
}

/** 분석 실패(1453:8340): 이름 칸 빨간 테두리 */
export const NameInvalid: Story = {
  args: {
    modelValue: { ...personal, weightText: '', location: null },
    categories: ['PERSONAL', 'REQUIRED'],
    nameInvalid: true,
  },
}

/** 공백만 적은 이름: 빨간 테두리와 이유 */
export const NameUnusable: Story = {
  args: {
    modelValue: { ...personal, name: '   ', weightText: '' },
    categories: ['PERSONAL', 'REQUIRED'],
  },
}

/** g 정수가 아닌 무게: 빨간 테두리와 이유. 합계는 보이지 않는다 */
export const WeightInvalid: Story = {
  args: {
    modelValue: { ...personal, weightText: '1.5' },
    categories: ['PERSONAL', 'REQUIRED'],
  },
}

/** 넣을 수 없는 위치(1453:8293): 고를 수는 있고 흐린 글자로 나눠 보인다 */
export const BlockedLocation: Story = {
  args: {
    modelValue: personal,
    categories: ['PERSONAL', 'REQUIRED'],
    weightEstimated: true,
    blockedLocations: ['CHECKED'],
  },
}

/** 공용 짐 추가·수정(1122:7344): 이름·무게 칸 제목이 다르고 수량·분류·합계가 없다. 위치는 기내·위탁 두 칸, 예상 무게면 '예상' */
export const Shared: Story = {
  args: {
    modelValue: {
      ...personal,
      name: '전기포트',
      weightText: '900',
      category: 'SHARED',
      location: 'CHECKED',
    },
    categories: [],
    shared: true,
    weightEstimated: true,
  },
}

/** 지금 위치가 몸에 지님인 공용 짐: 셋째 칸으로 고른 채 보인다 */
export const SharedOnBody: Story = {
  args: {
    modelValue: {
      ...personal,
      name: '여권 지갑',
      weightText: '100',
      category: 'SHARED',
      location: 'ON_BODY',
    },
    categories: [],
    shared: true,
  },
}
