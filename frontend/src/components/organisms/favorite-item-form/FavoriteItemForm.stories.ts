import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import { emptyItemForm, type ItemFormValue } from '@/utils/itemForm'
import FavoriteItemForm from './FavoriteItemForm.vue'

const meta = {
  title: 'Organisms/FavoriteItemForm',
  component: FavoriteItemForm,
  render: (args) => ({
    components: { FavoriteItemForm },
    setup: () => ({ args, form: ref<ItemFormValue>({ ...args.modelValue }) }),
    template: '<div class="p-5"><FavoriteItemForm v-bind="args" v-model="form" /></div>',
  }),
} satisfies Meta<typeof FavoriteItemForm>
export default meta
type Story = StoryObj<typeof meta>

const saved: ItemFormValue = {
  ...emptyItemForm(),
  name: '보조배터리',
  weightText: '215',
  location: 'CABIN',
}

/** 직접 저장(1453:9669) */
export const 직접_저장: Story = { args: { modelValue: { ...emptyItemForm(), location: null } } }
/** 기본 정보 수정(1453:9751) */
export const 수정: Story = { args: { modelValue: saved } }
export const 예상_무게: Story = { args: { modelValue: saved, weightEstimated: true } }
