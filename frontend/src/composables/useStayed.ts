import { watch } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 응답이 왔을 때 요청을 보낸 그 화면이 아직 열려 있는지 본다. 요청을 보내기 전에 부르고, 응답 뒤에 받은 함수를 부른다.
 * 주소를 비교하면 떠났다가 같은 화면으로 돌아온 것을 놓치고, 다른 방의 같은 화면으로 바로 옮기면
 * 컴포넌트가 다시 쓰여 내려갔는지로도 모른다. 그래서 주소가 한 번이라도 바뀌었는지를 센다(#791).
 */
export function useStayed() {
  const route = useRoute()
  let moves = 0
  // 화면이 내려가면 감시도 멈춘다. 그 전에 세도록 바로 부른다.
  watch(
    () => route.path,
    () => (moves += 1),
    { flush: 'sync' },
  )

  return function track() {
    const started = moves
    return () => moves === started
  }
}
