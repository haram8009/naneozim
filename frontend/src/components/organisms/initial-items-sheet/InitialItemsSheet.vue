<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import InitialItemList, {
  type InitialItemSection,
} from '@/components/organisms/initial-item-list/InitialItemList.vue'
import type { Picker, useInitialItems } from '@/composables/useInitialItems'
import CandidateSheet from './CandidateSheet.vue'
import { withReason } from '@/utils/josa'

type SuggestedItem = components['schemas']['SuggestedItem']

/**
 * 처음 개인 짐 고르기 시트 '내 짐은 무엇을 챙길까요?'(Figma 참여 직후 1314:5713, 추천 없는 방 1314:6693).
 * '{목적지}라서 챙기면 좋은 짐'(추천, 체크 안 함)과 '늘 챙기는 짐'(기본, 체크) 두 칸이다.
 * [기본 짐만 쓰기]는 체크와 상관없이 기본 짐을 모두, [선택한 짐으로 설정]은 체크한 짐을 choose로 알린다.
 * 추천이 없으면 뒤의 버튼만 둔다. 보내는 동안(busy)은 닫지 않는다. 뒤 화면 inert는 연 쪽이 한다.
 */
const props = defineProps<{
  items: SuggestedItem[]
  destination: string
  busy?: boolean
  picker?: Picker
}>()
const emit = defineEmits<{
  choose: Parameters<ReturnType<typeof useInitialItems>['choose']>
  close: []
}>()

const manual = new Set<number>()
const checkedIds = ref(new Set<number>())
watch(
  () => props.items,
  (items) => {
    manual.clear()
    checkedIds.value = new Set(items.filter((i) => !i.recommended).map((i) => i.catalogItemId))
  },
  { immediate: true },
)

const recommended = computed(() => props.items.filter((i) => i.recommended))
const defaults = computed(() => props.items.filter((i) => !i.recommended))
const sections = computed<InitialItemSection[]>(() => [
  {
    id: 'recommended',
    title: `${withReason(props.destination)} 챙기면 좋은 짐`,
    items: recommended.value,
  },
  { id: 'defaults', title: '늘 챙기는 짐', items: defaults.value },
])

function toggle(catalogItemId: number, checked: boolean) {
  const ids = new Set(checkedIds.value)
  if (checked) {
    ids.add(catalogItemId)
    manual.add(catalogItemId)
  } else ids.delete(catalogItemId)
  checkedIds.value = ids
}

/** 열리면 제목에 포커스를 둔다. 긴 목록의 첫 체크 상자보다 무엇을 묻는지가 먼저 읽힌다. */
const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => (title.value?.$el as HTMLElement | undefined)?.focus())

function close() {
  if (!props.busy) emit('close')
}
</script>

<template>
  <CandidateSheet
    v-if="picker"
    :picker="picker"
    :destination="destination"
    :busy="busy"
    @close="close"
    @choose="(ids, manual, favorites) => emit('choose', ids, manual, favorites)"
  />
  <Sheet v-else :inset="false" peek @close="close()">
    <SheetTitle ref="title" tabindex="-1" class="px-5 pb-3 outline-none">
      내 짐은 무엇을 챙길까요?
    </SheetTitle>
    <!-- 짐이 많으면 목록만 스크롤한다. 제목과 버튼은 늘 보인다. -->
    <InitialItemList
      class="min-h-0 overflow-y-auto px-5 pb-4"
      :sections="sections"
      :checked-ids="checkedIds"
      @toggle="toggle"
    />
    <SheetFooter class="gap-2.5 px-5 pt-3">
      <Button
        v-if="recommended.length > 0"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="
          emit(
            'choose',
            defaults.map((i) => i.catalogItemId),
          )
        "
      >
        기본 짐만 쓰기
      </Button>
      <Button
        class="flex-1"
        :disabled="busy"
        @click="
          emit(
            'choose',
            items.map((i) => i.catalogItemId).filter((id) => checkedIds.has(id)),
            defaults
              .map((i) => i.catalogItemId)
              .filter((id) => manual.has(id) && checkedIds.has(id)),
          )
        "
      >
        선택한 짐으로 설정
      </Button>
    </SheetFooter>
  </Sheet>
</template>
