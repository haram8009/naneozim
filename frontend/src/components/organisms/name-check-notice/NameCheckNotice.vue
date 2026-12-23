<script setup lang="ts">
import alertCircle from '@/assets/icons/alert-circle.svg'
import refresh from '@/assets/icons/refresh.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import { withDirection } from '@/utils/josa'

/**
 * 짐 이름 칸 아래의 이름 확인(log 12/22, Figma 이름 확인 섹션 1314:7637).
 * - `unmatched`: 사전에서 찾지 못한 이름(확인 필요 1314:7638). [비슷한 품목 찾기]
 * - `notFound`: 찾아봤지만 후보가 없음(후보 없음 1314:7715). [비슷한 품목 찾기] [그대로 두기]
 * - `failed`: 시간 초과, 외부 오류, 하루 한도(물품 분석 한도 P0 · 04 1471:53931의 시트 뒤, S23 #437). 한 줄과 [다시 시도]
 * - `chosen`: 후보를 골라 그 품목으로 미리 본 뒤(고른 뒤 판정 1314:8051). '보조배터리로 확인했어요 · 바꾸기'
 * 서버가 기능을 꺼 두었으면(`searchable` false) 링크 없이 '확인 필요'만 남기고, 고른 뒤면 [바꾸기]를 숨긴다. 누른 링크가 사라질 때 포커스를
 * 받을 수 있게 그때만 바깥 상자에 tabindex="-1"을 준다(탭으로는 들르지 않고, 포커스 테두리는 그대로 보인다).
 * `busy`(후보를 기다리는 최대 6초)면 찾기 버튼을 잠가 '찾는 중이에요'로 바꾼다. 누른 버튼에 포커스가 남도록
 * disabled 대신 aria-disabled로 잠근다. 바뀐 글자와 결과 문구는 감싸는 폼이 늘 두는 role="status" 자리에서
 * 낭독기가 읽는다. 이 표시는 이름이 확인 필요일 때만 그려져, 스스로 상태 자리가 되면 처음 뜰 때를 놓친다.
 * 글자 버튼은 줄 높이를 그대로 두고 누르는 영역만 위아래로 44px까지 넓힌다.
 */
withDefaults(
  defineProps<{
    state: 'unmatched' | 'notFound' | 'failed' | 'chosen'
    chosenName?: string
    preferencesFailed?: boolean
    searchable?: boolean
    busy?: boolean
  }>(),
  { chosenName: '', searchable: true },
)
const emit = defineEmits<{ search: []; keep: []; change: [] }>()

const MESSAGES = {
  unmatched: '이름만으로는 반입 규칙을 확인할 수 없어요.',
  notFound: '비슷한 품목을 찾지 못했어요.',
}
</script>

<template>
  <div :tabindex="searchable ? undefined : -1">
    <p v-if="state === 'chosen' && preferencesFailed" class="text-12 text-danger">
      AI 전송 설정을 불러오지 못했어요.
    </p>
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
    <div v-else-if="state === 'failed'" class="flex items-center justify-between gap-3 text-12">
      <p class="break-keep text-danger">
        {{
          preferencesFailed
            ? 'AI 전송 설정을 확인할 수 없어 분석하지 못했어요.'
            : '분석하지 못했어요'
        }}
      </p>
      <button
        v-if="searchable"
        type="button"
        class="-my-3.5 flex shrink-0 items-center gap-1 py-3.5 font-bold text-brand aria-disabled:opacity-50"
        :aria-disabled="busy"
        @click="busy || emit('search')"
      >
        <AppIcon :src="refresh" class="size-4" />
        {{ busy ? '찾는 중이에요' : '다시 시도' }}
      </button>
    </div>
    <div v-else class="flex flex-col gap-1">
      <p class="flex items-center gap-1.5 text-14 font-bold text-ink">
        <AppIcon :src="alertCircle" class="size-4 text-warn" />
        확인 필요
      </p>
      <p class="text-12 break-keep text-muted">
        {{ MESSAGES[state] }}
      </p>
      <div v-if="searchable" class="mt-1 flex gap-4 text-12">
        <button
          type="button"
          class="-my-3.5 py-3.5 text-brand aria-disabled:opacity-50"
          :aria-disabled="busy"
          @click="busy || emit('search')"
        >
          {{ busy ? '찾는 중이에요' : '비슷한 품목 찾기' }}
        </button>
        <button
          v-if="state === 'notFound'"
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
