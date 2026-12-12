import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { ref } from 'vue'
import MyItemsViewSwitch from './MyItemsViewSwitch.vue'

const meta = {
  title: 'Components/MyItemsViewSwitch',
  component: MyItemsViewSwitch,
} satisfies Meta<typeof MyItemsViewSwitch>

export default meta
type Story = StoryObj<typeof meta>

function story(selected: 'category' | 'bag'): Story {
  return {
    args: { modelValue: selected },
    render: (args) => ({
      components: { MyItemsViewSwitch },
      setup: () => ({ view: ref(args.modelValue) }),
      template: '<div class="p-5"><MyItemsViewSwitch v-model="view" /></div>',
    }),
  }
}

/** 종류별 고름(처음) */
export const ByCategory = story('category')

/** 가방별 고름 */
export const ByBag = story('bag')
