<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { components } from '@/api/schema'
import alertBadge from '@/assets/icons/alert-badge.svg'
import chevronRight from '@/assets/icons/chevron-right.svg'
import { floorPercent } from '@/utils/format'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import MemberAvatar from '@/components/organisms/member-avatar/MemberAvatar.vue'
import ProgressBar from '@/components/atoms/progress-bar/ProgressBar.vue'
import Tag from '@/components/atoms/tag/Tag.vue'

/**
 * 홈 '멤버별 준비'의 멤버 카드(Figma 1127:6073). 준비 진행률과 가방이 남은 정도를 보인다.
 * - 가방 막대는 서버가 준 `bagRemainingPercent`를 그대로 쓰고, null이면(항공편 없음·허용량 미입력·둘 다 0kg) 없다(S18).
 * - 안 챙긴 필수 짐이 있으면 아바타에 '!' 뱃지(log '멤버 카드 알림'). 항목 이름은 보이지 않는다.
 * - 390px보다 좁으면 '확정 전'을 이름 아래로 옮기고 준비 줄은 '8/25'와 '32%'만(log 12/11 '홈 멤버 카드 준비 줄 · 360px').
 * - `newHost`면 이름 옆에 brand 채움 '새 방장' 태그를 단다(Figma 여행방 홈 · 새 방장 1304:6364, log 12/19).
 * - 누르면 다른 멤버의 짐으로, 내 카드는 내 짐 탭으로 간다(log 12/13 '내 멤버 카드').
 * - ›는 390px 이상에서 이름 줄 끝(Figma), 더 좁으면 준비 줄의 퍼센트 오른쪽에 둔다. 좁을 때 내 카드의 이름이 잘리지 않게 한다(log 12/13 '홈 멤버 카드 › 위치').
 */
const props = defineProps<{
  member: components['schemas']['HomeMember']
  colorIndex: number
  isMe: boolean
  tripId: string
  newHost?: boolean
}>()

const to = computed(() =>
  props.isMe
    ? { name: 'my-items', params: { tripId: props.tripId } }
    : { name: 'member-items', params: { tripId: props.tripId, memberId: props.member.memberId } },
)

const count = computed(
  () => `${props.member.progress.checkedCount}/${props.member.progress.totalCount}`,
)
const percent = computed(() =>
  floorPercent(props.member.progress.checkedCount, props.member.progress.totalCount),
)
const status = computed(() => (props.member.confirmed ? '확정함' : '확정 전'))
</script>

<template>
  <RouterLink
    :to="to"
    class="block rounded-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand"
  >
    <article class="flex h-full flex-col gap-2.5 rounded-md border border-line bg-paper p-3.5">
      <div class="flex items-center gap-2">
        <span class="relative shrink-0">
          <MemberAvatar :name="member.name" :color-index="colorIndex" />
          <img
            v-if="member.hasUncheckedRequired"
            :src="alertBadge"
            alt=""
            width="14"
            height="14"
            class="absolute -top-1.5 -right-1.5"
          />
        </span>
        <div class="flex min-w-0 flex-col">
          <!-- 이름만 줄이고 '(나)'는 남긴다. 어느 카드가 내 것인지는 이 글자로만 알린다.
               '새 방장'이 들어갈 자리가 없으면 이름을 줄이지 않고 다음 줄로 내린다. -->
          <h3 class="flex min-w-0 flex-wrap gap-x-1 gap-y-0.5 text-16 font-bold text-ink">
            <span class="truncate">{{ member.name }}</span
            >{{ isMe ? ' ' : '' }}<span v-if="isMe" class="shrink-0">(나)</span
            ><template v-if="newHost"
              >{{ ' ' }}<Tag variant="solid" class="self-center">새 방장</Tag></template
            >
          </h3>
          <p class="text-14 text-muted xs:hidden">{{ status }}</p>
        </div>
        <span v-if="member.hasUncheckedRequired" class="sr-only">안 챙긴 필수 짐이 있어요</span>
        <AppIcon :src="chevronRight" class="ml-auto size-4 text-muted max-xs:hidden" />
      </div>
      <div class="flex flex-col gap-1">
        <!-- '10/10 · 확정 전'처럼 길면 넘치지 않고 왼쪽 글자가 줄을 바꾼다. -->
        <p class="flex items-baseline justify-between gap-2">
          <span class="min-w-0 text-14 text-muted">
            {{ count }}<span class="hidden xs:inline"> · {{ status }}</span>
          </span>
          <span class="flex shrink-0 items-center gap-0.5">
            <span class="text-16 font-bold text-ink tabular-nums">{{ percent }}%</span>
            <AppIcon :src="chevronRight" class="size-4 text-muted xs:hidden" />
          </span>
        </p>
        <ProgressBar :value="percent" />
        <template v-if="member.bagRemainingPercent !== null">
          <p class="text-14 text-muted">가방 {{ member.bagRemainingPercent }}% 남음</p>
          <ProgressBar :value="member.bagRemainingPercent" tone="ink" />
        </template>
      </div>
    </article>
  </RouterLink>
</template>
