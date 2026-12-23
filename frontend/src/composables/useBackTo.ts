import { useRouter, type RouteLocationRaw } from 'vue-router'

/** 바로 앞이 그 화면이면 기록을 쌓지 않고 뒤로 간다. 아니면(주소를 바로 열었을 때 등) 이 화면을 그 화면으로 바꾼다. */
export function useBackTo() {
  const router = useRouter()
  return (target: RouteLocationRaw) => {
    if (router.options.history.state.back === router.resolve(target).fullPath) router.back()
    else void router.replace(target)
  }
}
