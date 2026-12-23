<script setup lang="ts">
import { computed, onMounted, ref, useId, useTemplateRef, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import type { components } from '@/api/schema'
import { goToLogin } from '@/router/goToLogin'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import closeIcon from '@/assets/icons/x.svg'
import { Button } from '@/components/atoms/button'
import Checkbox from '@/components/atoms/checkbox/Checkbox.vue'
import Radio from '@/components/atoms/radio/Radio.vue'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { withDirection } from '@/utils/josa'

type Item = components['schemas']['CatalogSearchItem']
const props = defineProps<{
  name: string
  chosen?: components['schemas']['CatalogCandidate'] | null
}>()
const emit = defineEmits<{ confirm: [value: { candidate: Item; rename: boolean }]; close: [] }>()
const route = useRoute()
const id = useId()
const input = useTemplateRef('input')
const query = ref('')
const retry = ref(0)
const items = ref<Item[]>([])
const selected = ref<Item>()
const rename = ref(false)
const renameLabel = computed(() => {
  if (!selected.value || /\d/.test(props.name)) return ''
  const name = selected.value.name
  return `이름도 ‘${name}’${withDirection(name).slice(name.length)} 바꾸기`
})
watch(selected, () => (rename.value = false))
const state = ref<'idle' | 'loading' | 'results' | 'empty' | 'failed'>('idle')
const message = ref('')
onMounted(() => {
  query.value = props.chosen?.name ?? ''
  input.value?.focus()
})

// 검색어 변경·재시도·닫기 때 이전 응답이 새 선택을 덮지 않게 한다.
watch([() => query.value.trim(), retry], ([q], _, cleanup) => {
  selected.value = undefined
  items.value = []
  if (!q) {
    state.value = 'idle'
    return
  }
  state.value = 'loading'
  const controller = new AbortController()
  const { signal } = controller
  const timer = setTimeout(async () => {
    try {
      const data = await call(api.GET('/catalog/items', { params: { query: { q } }, signal }))
      if (signal.aborted) return
      items.value = data.items
      selected.value =
        data.items.find((item) => item.catalogItemId === props.chosen?.catalogItemId) ??
        data.items[0]
      state.value = selected.value ? 'results' : 'empty'
    } catch (error) {
      if (signal.aborted) return
      if (error instanceof ApiError && error.code === 'UNAUTHENTICATED')
        return goToLogin(route.fullPath)
      message.value =
        error instanceof ApiError && error.status !== 0
          ? error.message
          : '연결을 확인하고 다시 시도해 주세요.'
      state.value = 'failed'
    }
  }, 250)
  cleanup(() => {
    clearTimeout(timer)
    controller.abort()
  })
})
function retrySearch() {
  input.value?.focus()
  retry.value++
}
function clear() {
  query.value = ''
  input.value?.focus()
}
</script>

<template>
  <Sheet class="h-119 overflow-y-auto" @close="emit('close')">
    <SheetTitle>어떤 품목인가요?</SheetTitle>
    <p class="mt-2 text-14 text-muted">AI로 보내지 않고 품목 사전에서 찾아요.</p>
    <div
      class="mt-4 flex min-h-13 items-center gap-3 rounded-md border-control px-4 text-muted focus-within:border-control-brand"
    >
      <svg
        aria-hidden="true"
        width="20"
        height="20"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
      >
        <circle cx="8" cy="8" r="6" />
        <path d="m13 13 6 6" />
      </svg>
      <label :for="id" class="sr-only">품목 이름 또는 별칭</label>
      <input
        :id="id"
        ref="input"
        v-model="query"
        type="search"
        maxlength="20"
        autocomplete="off"
        placeholder="품목 이름 또는 별칭"
        class="h-11 min-w-0 flex-1 text-16 text-ink outline-hidden placeholder:text-muted [&::-webkit-search-cancel-button]:hidden"
      />
      <button
        v-if="query"
        type="button"
        aria-label="검색어 지우기"
        class="-mr-3 flex size-11 items-center justify-center"
        @click="clear"
      >
        <AppIcon :src="closeIcon" class="size-5 rounded-pill border border-current" />
      </button>
    </div>
    <div
      role="status"
      class="text-14 text-muted"
      :class="state === 'results' ? 'mt-3 flex justify-between' : 'my-auto text-center'"
    >
      <template v-if="state === 'results'"
        ><span>검색 결과 {{ items.length }}개</span><span>1개당 예상 무게</span></template
      >
      <p v-else-if="state === 'idle'">예를 들어 충전기, 케이블로 검색해 보세요.</p>
      <p v-else-if="state === 'loading'" class="text-16 text-ink">
        <span
          aria-hidden="true"
          class="mx-auto mb-3 block size-6 rounded-pill border-2 border-brand border-t-transparent motion-safe:animate-spin"
        />품목을 찾고 있어요.
      </p>
      <template v-else-if="state === 'empty'"
        ><p class="mb-2 text-16 font-bold text-ink">일치하는 품목이 없어요.</p>
        ‘충전기’처럼 짧은 이름으로 찾아보세요.</template
      >
      <template v-else
        ><p class="mb-2 text-16 font-bold text-ink">품목을 불러오지 못했어요.</p>
        {{ message }}</template
      >
    </div>
    <div
      v-if="selected"
      role="radiogroup"
      aria-label="검색 결과"
      class="mt-2 min-h-13 flex-1 overflow-y-auto"
    >
      <label
        v-for="item in items"
        :key="item.catalogItemId"
        class="flex min-h-13 cursor-pointer items-center gap-3 py-2 text-16"
      >
        <Radio v-model="selected" :name="id" :value="item" />
        <span class="min-w-0 flex-1 wrap-anywhere"
          >{{ item.name
          }}<span v-if="item.matchedAlias" class="block text-14 text-muted"
            >별칭 · {{ item.matchedAlias }}</span
          ></span
        >
        <span>{{ item.unitWeightG.toLocaleString('ko-KR') }} g</span>
      </label>
    </div>
    <div v-if="renameLabel" class="mt-2 flex min-h-13 items-center gap-3 border-t border-line pt-3">
      <Checkbox :checked="rename" :label="renameLabel" @change="rename = $event" />
      <span aria-hidden="true" class="cursor-pointer text-16" @click="rename = !rename">{{
        renameLabel
      }}</span>
    </div>
    <SheetFooter class="mt-6 shrink-0">
      <Button variant="secondary" class="flex-1" @click="emit('close')">취소</Button>
      <Button v-if="state === 'failed'" class="flex-1" @click="retrySearch">다시 시도</Button>
      <Button v-else-if="state === 'empty'" class="flex-1" @click="input?.focus()"
        >검색어 수정</Button
      >
      <Button
        v-else
        class="flex-1"
        :disabled="!selected"
        @click="
          selected && emit('confirm', { candidate: selected, rename: !!renameLabel && rename })
        "
        >이 품목으로 확인</Button
      >
    </SheetFooter>
  </Sheet>
</template>
