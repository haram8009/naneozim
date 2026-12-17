<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useDocumentTitle } from '@/composables/useDocumentTitle'
import { useMemberItems } from '@/composables/useMemberItems'
import { formatItemWeight, formatKg } from '@/utils/format'
import IconTile from '@/components/molecules/icon-tile/IconTile.vue'
import { itemIcon } from '@/utils/itemIcon'

/**
 * 다른 멤버의 짐(Figma 1122:9241). 그 멤버가 공개한 짐의 이름·무게와 비공개 짐의 무게 합계만 보인다(S17).
 * 서버가 보는 사람 기준으로 비공개 짐을 합계로만 준다(ADR 0004). 체크 여부는 안 챙긴 필수 짐만 보인다(S8).
 * 가방 카드와 줄의 위치는 응답에 없어 그리지 않는다(log 12/13).
 * 줄 앞 아이콘은 짐 이름으로 고르고, 안 챙긴 필수 짐에는 빨간 느낌표를 붙인다(log 12/17).
 */
const route = useRoute()
const tripId = computed(() => Number(route.params.tripId))
const memberId = computed(() => Number(route.params.memberId))
const { memberItems, memberName: name } = useMemberItems(tripId, memberId)
useDocumentTitle(() => (name.value ? `${name.value}님의 짐` : undefined))

/** 공용 짐과 공개한 개인 짐. 위치와 체크는 보이지 않는다(log 12/13 '다른 멤버의 짐 · 줄의 위치'). */
const visibleRows = computed(() => {
  const response = memberItems.value
  if (!response) return []
  return [
    ...response.sharedItems.map((item) => ({
      name: item.name,
      sub: ['공용 짐', formatItemWeight(item)].filter(Boolean).join(' · '),
    })),
    ...response.visibleItems.map((item) => ({
      name: item.name,
      sub: ['개인 짐', item.weightG === null ? null : formatKg(item.weightG)]
        .filter(Boolean)
        .join(' · '),
    })),
  ]
})
</script>

<template>
  <PageHeader
    :title="name ? `${name}님의 짐` : ''"
    :back="{ name: 'trip-home', params: { tripId } }"
  />
  <main v-if="memberItems && name" class="flex flex-col gap-8 px-5 pt-2 pb-safe-6">
    <div class="flex flex-col gap-2">
      <p class="text-26 font-bold break-keep text-ink">{{ name }}님이 공개한<br />짐이에요</p>
      <p class="text-14 break-keep text-muted">
        안 챙긴 필수 짐 말고는 체크한 내용이 보이지 않아요.
      </p>
    </div>

    <section
      v-if="memberItems.uncheckedRequiredItemNames.length > 0"
      aria-labelledby="unchecked-required-title"
      class="flex flex-col gap-1"
    >
      <h2
        id="unchecked-required-title"
        class="flex items-baseline gap-2 text-20 font-bold text-ink"
      >
        안 챙긴 필수 짐
        <span class="text-16 text-danger">{{ memberItems.uncheckedRequiredItemNames.length }}</span>
      </h2>
      <ul>
        <li
          v-for="(itemName, index) in memberItems.uncheckedRequiredItemNames"
          :key="index"
          class="flex min-h-16 items-center gap-3 py-2"
        >
          <IconTile :src="itemIcon(itemName)" alert />
          <span class="flex min-w-0 flex-col">
            <span class="text-16 font-bold wrap-break-word text-ink">{{ itemName }}</span>
            <span class="text-14 text-muted">
              필수 짐 · <strong class="font-bold text-danger">아직 안 챙겼어요</strong>
            </span>
          </span>
        </li>
      </ul>
    </section>

    <section aria-labelledby="visible-items-title" class="flex flex-col gap-1">
      <h2 id="visible-items-title" class="flex items-baseline gap-2 text-20 font-bold text-ink">
        공개한 짐
        <span class="text-16 text-muted">{{ visibleRows.length }}</span>
      </h2>
      <ul class="divide-y divide-line">
        <li
          v-for="(row, index) in visibleRows"
          :key="index"
          class="flex min-h-16 items-center gap-3 py-2"
        >
          <IconTile :src="itemIcon(row.name)" />
          <span class="flex min-w-0 flex-col">
            <span class="text-16 font-bold wrap-break-word text-ink">{{ row.name }}</span>
            <span class="text-14 text-muted">{{ row.sub }}</span>
          </span>
        </li>
      </ul>
    </section>

    <p
      class="flex items-baseline gap-3 rounded-md border border-line bg-paper px-4 py-3.5 text-16 font-bold"
    >
      <span class="text-ink">비공개 개인 짐 합계</span>
      <span class="text-muted tabular-nums">{{ formatKg(memberItems.privateWeightG) }}</span>
    </p>
  </main>
</template>
