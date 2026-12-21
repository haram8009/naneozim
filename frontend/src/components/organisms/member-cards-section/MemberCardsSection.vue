<script setup lang="ts">
import type { components } from '@/api/schema'
import MemberCard from '@/components/organisms/member-card/MemberCard.vue'

/**
 * 홈 '멤버별 준비'(Figma 1127:6068). 카드 두 장씩, 멤버 색은 멤버 목록 순서(MemberAvatar).
 * 방장 혼자면 카드 한 장이 칸 전체 폭이다(홈 B2 475:10841).
 */
defineProps<{
  members: components['schemas']['HomeMember'][]
  myMemberId: number
  tripId: string
  /** '새 방장' 태그를 달 멤버(useNewHost). */
  newHostId?: number | null
}>()
</script>

<template>
  <section aria-labelledby="member-cards-title" class="flex flex-col gap-3">
    <h2 id="member-cards-title" class="text-20 font-bold text-ink">멤버별 준비</h2>
    <div class="grid grid-cols-2 gap-2.5">
      <MemberCard
        v-for="(member, index) in members"
        :key="member.memberId"
        :member="member"
        :color-index="index"
        :is-me="member.memberId === myMemberId"
        :trip-id="tripId"
        :new-host="member.memberId === newHostId"
        :class="{ 'col-span-2': members.length === 1 }"
      />
    </div>
  </section>
</template>
