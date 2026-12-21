<script setup lang="ts">
import { computed, ref, useId } from 'vue'
import type { components } from '@/api/schema'
import chevronRight from '@/assets/icons/chevron-right.svg'
import { balanceText, formatWon, personOf, type SettlementPeople } from '@/utils/settlement'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import { Tag } from '@/components/atoms/tag'

type SettlementMember = components['schemas']['SettlementMember']

/**
 * 경비 화면 아래 '정산 자세히'(Figma 접힘 1122:9361, 펼침 1114:15433).
 * 처음에는 접혀 있고, 펼치면 용어 설명 한 줄과 멤버별 낸 돈 · 내 몫 · 차액을 보인다(S13).
 */
const props = defineProps<{
  settlementMembers: SettlementMember[]
  members: SettlementPeople
}>()

const expanded = ref(false)
const panelId = useId()

const rows = computed(() =>
  props.settlementMembers.map((member) => ({
    memberId: member.memberId,
    person: personOf(props.members, member.memberId),
    paid: formatWon(member.paidWon),
    owed: formatWon(member.owedWon),
    balance: balanceText(member.balanceWon),
  })),
)
</script>

<template>
  <section>
    <button
      type="button"
      class="flex h-13 w-full items-center justify-between border-t border-line text-16 font-bold text-ink"
      :aria-expanded="expanded"
      :aria-controls="panelId"
      @click="expanded = !expanded"
    >
      {{ expanded ? '정산 자세히 접기' : '정산 자세히 보기' }}
      <AppIcon
        :src="chevronRight"
        class="size-6 text-ink"
        :class="expanded ? '-rotate-90' : 'rotate-90'"
      />
    </button>
    <div v-show="expanded" :id="panelId" class="pb-2">
      <template v-if="expanded">
        <p class="pb-2 text-14 text-muted">
          낸 돈은 내가 결제한 금액, 내 몫은 함께 쓴 지출을 나눈 사람 수로 나눈 금액이에요. 낸 돈이
          내 몫보다 많으면 받고, 적으면 보내요.
        </p>
        <ul>
          <li v-for="row in rows" :key="row.memberId" class="flex items-center gap-3 py-2.5">
            <MemberAvatar :name="row.person.name" :color-index="row.person.colorIndex" />
            <span class="flex min-w-0 flex-1 flex-col">
              <span class="flex items-center gap-1">
                <span class="truncate text-16 font-bold text-ink">{{ row.person.name }}</span>
                <template v-if="row.person.left">{{ ' ' }}<Tag>나감</Tag></template>
              </span>
              <span class="text-14 text-muted">낸 돈 {{ row.paid }}</span>
              <span class="text-14 text-muted">내 몫 {{ row.owed }}</span>
            </span>
            <span
              class="shrink-0 text-16 font-bold"
              :class="row.balance.receives ? 'text-brand-ink' : 'text-ink'"
            >
              {{ row.balance.text }}
            </span>
          </li>
        </ul>
      </template>
    </div>
  </section>
</template>
