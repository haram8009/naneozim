<script setup lang="ts">
import alertCircle from '@/assets/icons/alert-circle.svg'
import alertTriangle from '@/assets/icons/alert-triangle.svg'
import type { CarriageNotice } from '@/utils/carriage'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/**
 * 짐 추가·수정에서 고른 위치의 반입 안내(Figma 내 짐 수정 1122:8205, log 12/13 '짐 추가·수정의 반입 경고').
 * 규칙이 있으면 노란 상자에 서버 문구를 쓰고 아래에 '기준 날짜 · 출처 · 최종 확인은 항공사에서'를 둔다.
 * '출처'만 규칙의 출처 주소를 새 탭으로 연다(log 12/13 '기준일·출처 줄의 링크').
 * 규칙에 없는 이름이면 상자 없이 회색 한 줄. 이름 확인으로 고른 품목이 금지면 빨간 한 줄(log 12/22).
 * 안내가 없으면 비운다.
 * 처음 뜨는 경고도 낭독기가 읽도록 role="status" 자리는 늘 두고 안쪽만 바꾼다.
 */
defineProps<{ notice: CarriageNotice | null }>()
</script>

<template>
  <div role="status" class="flex flex-col gap-2">
    <template v-if="notice?.kind === 'rule'">
      <p class="flex gap-2 rounded-md bg-warn-bg px-3.5 py-3 text-14 break-keep text-warn-ink">
        <AppIcon :src="alertTriangle" class="mt-0.5 size-4 text-warn" />
        {{ notice.note }}
      </p>
      <!-- 조각 사이 공백이 늘지 않게 한 줄씩 붙인다. 출처 링크는 줄 높이를 그대로 두고 누르는 영역만 위아래로 44px까지 넓힌다. -->
      <p class="text-12 text-muted">
        <template v-if="notice.effectiveDate">기준 {{ notice.effectiveDate }} · </template
        ><template v-if="notice.sourceUrl"
          ><a
            :href="notice.sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="-my-3.5 inline-block py-3.5 underline"
            >출처<span class="sr-only"> (새 탭)</span></a
          >
          · </template
        >최종 확인은 항공사에서
      </p>
    </template>
    <p v-else-if="notice?.kind === 'blocked'" class="flex items-center gap-1.5 text-12 text-danger">
      <AppIcon :src="alertCircle" class="size-4" />
      {{ notice.text }}
    </p>
    <p v-else-if="notice" class="text-14 text-muted">
      반입 규칙에 없는 짐이에요. 위험한 물건이면 항공사에서 확인해 주세요.
    </p>
  </div>
</template>
