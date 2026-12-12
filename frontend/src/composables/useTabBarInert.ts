import { inject, onScopeDispose, provide, ref, watch, type InjectionKey, type Ref } from 'vue'

const key: InjectionKey<Ref<boolean>> = Symbol('tabBarInert')

/** 아래 탭이 있는 레이아웃(TripLayout)이 부른다. 돌려준 값이 true면 아래 탭을 inert로 막는다. */
export function provideTabBarInert(): Ref<boolean> {
  const inert = ref(false)
  provide(key, inert)
  return inert
}

/**
 * 아래 탭이 있는 화면에서 시트를 열 때, 열린 동안 아래 탭도 막는다. 머리글과 본문은 연 화면이 막는다.
 * 아래 탭이 없는 레이아웃이면 아무것도 하지 않는다. 화면을 떠나면 푼다.
 */
export function useTabBarInert(open: () => boolean) {
  const inert = inject(key, null)
  if (!inert) return
  watch(open, (value) => (inert.value = value), { immediate: true })
  onScopeDispose(() => (inert.value = false))
}
