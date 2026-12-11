<script setup lang="ts">
import type { components } from '@/api/schema'
import MemberCard from './MemberCard.vue'

/** 홈 '멤버별 준비'(Figma 1127:6068). 카드 두 장씩, 멤버 색은 멤버 목록 순서(MemberAvatar). */
defineProps<{
  members: components['schemas']['HomeMember'][]
  myMemberId: number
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
      />
    </div>
  </section>
</template>
