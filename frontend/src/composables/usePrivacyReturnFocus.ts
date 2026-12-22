import { watch, type Ref } from 'vue'
import { useRouter } from 'vue-router'

/**
 * 개인정보 처리방침을 보고 뒤로 돌아오면 눌렀던 링크로 포커스를 되돌린다(베타 첫 방문 #336).
 * 라우터가 방문 기록에 남기는 앞 주소로 판단한다. 늦게 그려지는 링크는 나타날 때 옮긴다.
 */
export function usePrivacyReturnFocus(link: Readonly<Ref<{ $el: HTMLElement } | null>>) {
  const router = useRouter()
  let returning = router.options.history.state.forward === router.resolve({ name: 'privacy' }).path
  watch(
    link,
    (shown) => {
      if (!returning || !shown) return
      returning = false
      shown.$el.focus()
    },
    { immediate: true, flush: 'post' },
  )
}
