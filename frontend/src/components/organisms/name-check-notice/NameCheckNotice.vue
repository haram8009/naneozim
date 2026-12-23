<script setup lang="ts">
import { computed } from 'vue'
import alertCircle from '@/assets/icons/alert-circle.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { withDirection } from '@/utils/josa'

/**
 * 짐 이름 칸 아래의 이름 확인(log 12/22, Figma 이름 확인 섹션 1314:7637).
 * - `unmatched`: 사전에서 찾지 못한 이름(확인 필요 1314:7638). [비슷한 품목 찾기]
 * - `notFound`: 찾아봤지만 후보가 없음(후보 없음 1314:7715). [비슷한 품목 찾기] [그대로 두기]
 * - `limit`: 계정의 하루 횟수를 다 씀(물품 분석 한도 P0 · 04 1471:53931, S23 #437). 찾기를 숨긴다
 * - `failed`: 시간 초과나 외부 오류. [비슷한 품목 찾기] [그대로 두기]
 *   두 문구는 Figma와 아직 대조하지 못했다(open.md '화면')
 * - `chosen`: 후보를 골라 그 품목으로 미리 본 뒤(고른 뒤 판정 1314:8051). '보조배터리로 확인했어요 · 바꾸기'
 * 서버가 기능을 꺼 두었으면(`searchable` false) 링크 없이 '확인 필요'만 남기고, 고른 뒤면 [바꾸기]를 숨긴다. 누른 링크가 사라질 때 포커스를
 * 받을 수 있게 그때만 바깥 상자에 tabindex="-1"을 준다(탭으로는 들르지 않고, 포커스 테두리는 그대로 보인다).
 * `busy`(후보를 기다리는 최대 6초)면 찾기 버튼을 잠가 '찾는 중이에요'로 바꾼다. 누른 버튼에 포커스가 남도록
 * disabled 대신 aria-disabled로 잠근다. 바뀐 글자와 결과 문구는 감싸는 폼이 늘 두는 role="status" 자리에서
 * 낭독기가 읽는다. 이 표시는 이름이 확인 필요일 때만 그려져, 스스로 상태 자리가 되면 처음 뜰 때를 놓친다.
 * 글자 버튼은 줄 높이를 그대로 두고 누르는 영역만 위아래로 44px까지 넓힌다.
 */
const props = withDefaults(
  defineProps<{
    state: 'unmatched' | 'notFound' | 'limit' | 'failed' | 'chosen'
    chosenName?: string
    searchable?: boolean
    busy?: boolean
  }>(),
  { chosenName: '', searchable: true },
)
const emit = defineEmits<{ search: []; keep: []; change: [] }>()

const MESSAGES = {
  unmatched: '이름만으로는 반입 규칙을 확인할 수 없어요.',
  notFound: '비슷한 품목을 찾지 못했어요.',
  limit: '오늘 찾을 수 있는 횟수를 모두 썼어요. 내일 다시 찾거나 이대로 저장해 주세요.',
  failed: '지금은 품목을 찾을 수 없어요. 잠시 뒤 다시 찾거나 이대로 저장해 주세요.',
}
const canSearch = computed(() => props.searchable && props.state !== 'limit')
</script>

<template>
  <div :tabindex="canSearch ? undefined : -1">
    <p v-if="state === 'chosen'" class="text-12 text-muted">
      {{ withDirection(chosenName) }} 확인했어요
      <template v-if="searchable">
        ·
        <button
          type="button"
          aria-label="고른 품목 바꾸기"
          class="-mx-2 -my-3.5 px-2 py-3.5"
          @click="emit('change')"
        >
          바꾸기
        </button>
      </template>
    </p>
    <div v-else class="flex flex-col gap-1">
      <p class="flex items-center gap-1.5 text-14 font-bold text-ink">
        <AppIcon :src="alertCircle" class="size-4 text-warn" />
        확인 필요
      </p>
      <p class="text-12 break-keep text-muted">
        {{ MESSAGES[state] }}
      </p>
      <div v-if="canSearch" class="mt-1 flex gap-4 text-12">
        <button
          type="button"
          class="-my-3.5 py-3.5 text-brand aria-disabled:opacity-50"
          :aria-disabled="busy"
          @click="busy || emit('search')"
        >
          {{ busy ? '찾는 중이에요' : '비슷한 품목 찾기' }}
        </button>
        <button
          v-if="state !== 'unmatched'"
          type="button"
          class="-my-3.5 py-3.5 text-muted aria-disabled:opacity-50"
          :aria-disabled="busy"
          @click="busy || emit('keep')"
        >
          그대로 두기
        </button>
      </div>
    </div>
  </div>
</template>
