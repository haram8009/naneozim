import { useToastStore } from '@/stores/useToastStore'

/** 링크를 복사하고 결과를 토스트로 알린다. 복사는 누른 순간에만 되므로 누르면 바로 부른다. */
export function useCopyLink() {
  const toast = useToastStore()
  return async function copyLink(url: string) {
    try {
      await navigator.clipboard.writeText(url)
      toast.show('링크를 복사했어요')
    } catch {
      toast.show('링크를 복사하지 못했어요. 다시 시도해 주세요.')
    }
  }
}
