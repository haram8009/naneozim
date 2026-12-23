<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import HostOptions, {
  type HostCandidate,
} from '@/components/organisms/host-options/HostOptions.vue'

/**
 * 방 나가기 확인. 셋 중 하나를 그린다(시안 members.html B안).
 * - 마지막 멤버(`last`): 방이 닫힌다고 묻는다(Figma 1304:6287).
 * - 방장(`candidates`가 있음): 다음 방장이나 '아무에게나'를 골라야 나갈 수 있다(1304:6124).
 * - 멤버: 맡은 공용 짐과 기록이 어떻게 되는지 묻는다(1304:6063).
 * `itemCount`는 내가 가져가기로 한 공용 짐 수다. 0이면 짐 문장을 뺀다.
 * confirm은 다음 방장 memberId를 낸다. 멤버·마지막 멤버·'아무에게나'는 null이다.
 */
const props = defineProps<{
  destination: string
  itemCount: number
  last?: boolean
  candidates?: HostCandidate[]
  busy?: boolean
}>()
const emit = defineEmits<{ confirm: [nextHostMemberId: number | null]; cancel: [] }>()

const picked = ref<number | 'anyone' | null>(null)
// 다시 불러온 후보에서 고른 사람이 빠지면(먼저 나감) 다시 고르게 한다.
watch(
  () => props.candidates,
  (list) => {
    if (typeof picked.value === 'number' && !list?.some((m) => m.memberId === picked.value))
      picked.value = null
  },
)
const choosing = computed(() => !props.last && props.candidates !== undefined)
const items = computed(() =>
  props.itemCount > 0 ? `가져가기로 한 공용 짐 ${props.itemCount}개는 미정이 돼요.` : '',
)

const title = computed(() => {
  if (props.last) return '나가면 여행방이 닫혀요'
  if (choosing.value) return '누가 방장을 맡을까요?'
  return `${props.destination} 여행방에서 나갈까요?`
})
const body = computed(() => {
  if (props.last)
    return `마지막 멤버라 나가면 ${props.destination} 여행방이 닫혀요. 초대 링크로도 다시 들어올 수 없고, 짐과 지출 기록도 볼 수 없어요.`
  if (choosing.value) return ['나가기 전에 다음 방장을 골라 주세요.', items.value].join(' ').trim()
  return [items.value, '지출과 정산 기록은 남아요. 초대 링크로 다시 들어오면 내 짐이 이어져요.']
    .join(' ')
    .trim()
})

const cancelButton = useTemplateRef('cancel-button')
onMounted(() => cancelButton.value?.focus())

function cancel() {
  if (!props.busy) emit('cancel')
}

function confirm() {
  if (choosing.value && picked.value === null) return
  emit('confirm', typeof picked.value === 'number' ? picked.value : null)
}
</script>

<template>
  <Sheet id="leave-trip" @close="cancel()">
    <SheetTitle class="wrap-anywhere">{{ title }}</SheetTitle>
    <SheetDescription class="mt-2 wrap-anywhere">{{ body }}</SheetDescription>
    <!-- 6명 방이면 시트가 작은 화면보다 길어진다. 후보만 스크롤해 버튼이 화면 안에 남게 한다. -->
    <div v-if="choosing" class="mt-3.5 -mx-1 min-h-0 overflow-y-auto px-1">
      <HostOptions
        v-model="picked"
        :candidates="candidates ?? []"
        anyone
        labelledby="leave-trip-title"
      />
    </div>
    <SheetFooter class="mt-6.5">
      <Button
        ref="cancel-button"
        variant="secondary"
        class="flex-1"
        :disabled="busy"
        @click="cancel()"
      >
        취소
      </Button>
      <Button
        variant="danger"
        class="flex-1"
        :disabled="busy || (choosing && picked === null)"
        @click="confirm()"
      >
        {{ last ? '나가고 닫기' : '나가기' }}
      </Button>
    </SheetFooter>
  </Sheet>
</template>
