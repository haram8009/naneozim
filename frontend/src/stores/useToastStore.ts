import { ref } from 'vue'
import { defineStore } from 'pinia'

/** Figma Toast 컴포넌트 설명: 2.2초 뒤 사라진다. */
export const TOAST_DURATION_MS = 2200

/** 화면 아래 한 줄 알림. 한 번에 하나만 보이고, 새 문구가 오면 바꾼다. */
export const useToastStore = defineStore('toast', () => {
  const message = ref<string | null>(null)
  let timer: ReturnType<typeof setTimeout> | undefined

  function show(text: string) {
    clearTimeout(timer)
    message.value = text
    timer = setTimeout(() => {
      message.value = null
    }, TOAST_DURATION_MS)
  }

  return { message, show }
})
