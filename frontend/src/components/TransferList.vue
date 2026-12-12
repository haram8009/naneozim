<script setup lang="ts">
import { computed } from 'vue'
import type { components } from '@/api/schema'
import arrowRight from '@/assets/icons/arrow-right.svg'
import { formatWon, personOf } from '@/utils/settlement'
import AppIcon from './AppIcon.vue'
import MemberAvatar from './MemberAvatar.vue'

type Transfer = components['schemas']['Transfer']

/**
 * 송금 목록(Figma 경비 · 정산 펼침 1114:15433 '송금 목록', List/Transfer row).
 * 서버가 준 순서대로 그린다. 송금이 없으면(지출 없음, 모두 똑같이 냄) 아무것도 그리지 않는다.
 */
const props = defineProps<{
  transfers: Transfer[]
  members: readonly { memberId: number; name: string }[]
}>()

const rows = computed(() =>
  props.transfers.map((transfer) => ({
    from: personOf(props.members, transfer.fromMemberId),
    to: personOf(props.members, transfer.toMemberId),
    amount: `${formatWon(transfer.amountWon)}원`,
  })),
)
</script>

<template>
  <section v-if="rows.length > 0" aria-labelledby="transfer-list-title">
    <h2 id="transfer-list-title" class="pb-2.5 text-20 font-bold text-ink">송금 목록</h2>
    <ul>
      <li
        v-for="(row, index) in rows"
        :key="index"
        :aria-label="`${row.from.name} → ${row.to.name} ${row.amount}`"
        class="flex h-14 items-center gap-2.5 border-t border-line text-16 text-ink first:border-t-0"
      >
        <MemberAvatar :name="row.from.name" :color-index="row.from.colorIndex" />
        <span aria-hidden="true" class="truncate">{{ row.from.name }}</span>
        <AppIcon :src="arrowRight" class="size-4 text-muted" />
        <MemberAvatar :name="row.to.name" :color-index="row.to.colorIndex" />
        <span aria-hidden="true" class="flex-1 truncate">{{ row.to.name }}</span>
        <span aria-hidden="true" class="shrink-0 font-bold">{{ row.amount }}</span>
      </li>
    </ul>
  </section>
</template>
