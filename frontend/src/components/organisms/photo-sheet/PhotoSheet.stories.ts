import type { Meta, StoryObj } from '@storybook/vue3-vite'
import { createPinia, setActivePinia } from 'pinia'
import PhotoSheet from './PhotoSheet.vue'
import { useAiPreferences } from '@/composables/useAiPreferences'

const meta = {
  component: PhotoSheet,
  render: () => ({
    components: { PhotoSheet },
    setup() {
      setActivePinia(createPinia())
      const ai = useAiPreferences()
      ai.preferences.value = {
        textEnabled: null,
        photoAcknowledged: true,
        noticeVersion: { text: 2, photo: 1 },
        available: { text: true, photo: true },
      }
      return { ai }
    },
    template: '<PhotoSheet trip-id="tokyoTrip_42" :items="[]" :ai="ai"/>',
  }),
} satisfies Meta<typeof PhotoSheet>
export default meta
export const Select: StoryObj = {}
