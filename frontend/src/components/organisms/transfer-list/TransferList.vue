<script setup lang="ts">
import { computed, useId } from 'vue'
import type { components } from '@/api/schema'
import arrowRight from '@/assets/icons/arrow-right.svg'
import { formatWon, personOf, type SettlementPeople } from '@/utils/settlement'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import { Tag } from '@/components/atoms/tag'

type Transfer = components['schemas']['Transfer']

/**
 * 송금 목록(Figma 경비 · 정산 펼침 1114:15433 '송금 목록', List/Transfer row).
 * 서버가 준 순서대로 그린다. 송금이 없으면(지출 없음, 모두 똑같이 냄) 아무것도 그리지 않는다.
 */
const props = defineProps<{
  transfers: Transfer[]
  members: SettlementPeople
}>()

const titleId = useId()

const rows = computed(() =>
  props.transfers.map((transfer) => ({
    from: personOf(props.members, transfer.fromMemberId),
    to: personOf(props.members, transfer.toMemberId),
    amount: `${formatWon(transfer.amountWon)}원`,
  })),
)
</script>

<template>
  <section v-if="rows.length > 0" :aria-labelledby="titleId">
    <h2 :id="titleId" class="pb-2.5 text-20 font-bold text-ink">송금 목록</h2>
    <ul>
      <li
        v-for="(row, index) in rows"
        :key="index"
        :class="row.from.left || row.to.left ? 'flex-col gap-1 py-3' : 'gap-2.5'"
        class="flex min-h-14 items-center border-t border-line text-16 text-ink first:border-t-0"
      >
        <!-- 화면 읽기 프로그램은 '준호 님이 시온 님에게 321,000원', 나갔으면 '하람 나감 님이 …'로 읽는다. -->
        <div
          class="flex min-w-0 items-center"
          :class="row.from.left || row.to.left ? 'w-full gap-1.5' : 'gap-2.5'"
        >
          <MemberAvatar :name="row.from.name" :color-index="row.from.colorIndex" />
          <span class="truncate">{{ row.from.name }}</span>
          <template v-if="row.from.left">{{ ' ' }}<Tag>나감</Tag></template>
          <span class="sr-only"> 님이 </span>
          <AppIcon :src="arrowRight" class="size-4 text-muted" />
          <MemberAvatar :name="row.to.name" :color-index="row.to.colorIndex" />
          <span class="truncate">{{ row.to.name }}</span>
          <template v-if="row.to.left">{{ ' ' }}<Tag>나감</Tag></template>
          <span class="sr-only"> 님에게 </span>
        </div>
        <span class="ml-auto shrink-0 font-bold">{{ row.amount }}</span>
      </li>
    </ul>
  </section>
</template>
