<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute } from 'vue-router'
import cart from '@/assets/icons/cart.svg'
import receipt from '@/assets/icons/receipt.svg'
import AppIcon from '@/components/AppIcon.vue'
import { useExpenses } from '@/composables/useExpenses'
import { useTripHome } from '@/composables/useTripHome'
import { formatWon } from '@/utils/settlement'

/**
 * 경비 · 정산 접힘(Figma 1122:9361)과 지출 없음 D(1122:9316)의 뼈대. 불러오는 동안은 비워 둔다.
 * 내 정산 카드·송금 목록·'정산 자세히'는 #37이 표시한 자리에 넣는다(log 12/13 '경비 화면 나누기').
 * 멤버 이름은 홈 응답에서 가져온다.
 */
const route = useRoute()
const tripId = computed(() => Number(route.params.tripId))
const { expenses } = useExpenses(tripId)
const { home, reload: reloadHome } = useTripHome(tripId)

const names = computed(
  () => new Map((home.value?.members ?? []).map((member) => [member.memberId, member.name])),
)

// 결제자가 홈을 불러온 뒤 참여한 멤버면 홈을 다시 불러 이름을 채운다.
watch([expenses, home], () => {
  if (!expenses.value || !home.value) return
  if (expenses.value.items.some((expense) => !names.value.has(expense.payerMemberId))) {
    void reloadHome()
  }
})
</script>

<template>
  <main class="flex flex-col gap-6 px-5 pt-4 pb-6">
    <h1 class="text-26 font-bold text-ink">경비</h1>
    <template v-if="expenses && home">
      <section aria-label="여행 금액">
        <p class="text-14 text-muted">여행 금액</p>
        <p class="text-ink">
          <span class="text-40 font-bold">{{ formatWon(expenses.tripAmountWon) }}</span
          ><span class="text-20 font-bold">원</span>
        </p>
        <p class="text-14 text-muted">
          지출 {{ expenses.items.length }}건 · 멤버 {{ home.members.length }}명
        </p>
      </section>
      <!-- #37: 내 정산 카드와 송금 목록 자리 -->
      <section
        v-if="expenses.items.length > 0"
        aria-labelledby="expense-list"
        class="flex flex-col gap-2"
      >
        <h2 id="expense-list" class="text-20 font-bold text-ink">
          지출 {{ expenses.items.length }}건
        </h2>
        <ul>
          <li
            v-for="expense in expenses.items"
            :key="expense.id"
            class="flex min-h-16 items-center gap-3 border-b border-line py-3 last:border-b-0"
          >
            <span class="flex size-11 shrink-0 items-center justify-center rounded-md bg-surface">
              <AppIcon :src="expense.itemId === null ? receipt : cart" class="size-6 text-ink" />
            </span>
            <span class="flex min-w-0 flex-1 flex-col">
              <span class="flex items-center gap-1.5">
                <span class="truncate text-16 font-bold text-ink">{{ expense.title }}</span>
                <span
                  v-if="expense.itemId !== null"
                  class="shrink-0 rounded-pill bg-brand-soft px-2 py-0.5 text-12 font-bold text-brand-ink"
                  >공용 짐 구매</span
                >
              </span>
              <span class="text-14 text-muted"
                >{{ names.get(expense.payerMemberId) }} 결제 · {{ expense.shareCount }}명</span
              >
            </span>
            <span class="shrink-0 text-16 font-bold text-ink"
              >{{ formatWon(expense.amountWon) }}원</span
            >
          </li>
        </ul>
      </section>
      <section v-else aria-labelledby="no-expenses" class="flex flex-col gap-2 pt-6">
        <h2 id="no-expenses" class="text-16 font-bold text-ink">아직 등록된 지출이 없어요</h2>
        <p class="text-16 text-muted">
          숙소비·식비처럼 함께 쓴 돈을 넣으면 누가 누구에게 얼마 보낼지 계산해 드려요.
        </p>
      </section>
      <!-- #37: '정산 자세히 보기' 자리 -->
    </template>
  </main>
</template>
