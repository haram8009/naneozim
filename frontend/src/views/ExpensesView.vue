<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api, call } from '@/api/client'
import cart from '@/assets/icons/cart.svg'
import plus from '@/assets/icons/plus.svg'
import receipt from '@/assets/icons/receipt.svg'
import AppIcon from '@/components/AppIcon.vue'
import ExpenseAddSheet from '@/components/ExpenseAddSheet.vue'
import { Button } from '@/components/ui/button'
import { useExpenses } from '@/composables/useExpenses'
import { useTabBarInert } from '@/composables/useTabBarInert'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { newIdempotencyKey, type ExpenseFields } from '@/utils/expense'
import { formatWon, personOf } from '@/utils/settlement'

/**
 * 경비 · 정산 접힘(Figma 1122:9361)과 지출 없음 D(1122:9316)의 뼈대. 불러오는 동안은 비워 둔다.
 * 내 정산 카드·송금 목록·'정산 자세히'는 #37이 표시한 자리에 넣는다(log 12/13 '경비 화면 나누기').
 * 멤버 이름과 수는 홈 응답에서 가져온다(useExpenses).
 * '+ 지출'과 '첫 지출 추가'는 지출 추가 시트를 연다. 멱등키는 시트를 열 때 한 번 만들어
 * 실패한 뒤 다시 보내도 같은 값을 쓴다(S11, NT41). 보내는 동안은 등록을 잠근다.
 */
const route = useRoute()
const tripId = computed(() => Number(route.params.tripId))
const { expenses, members, me, reload } = useExpenses(tripId)
const handleError = useTripErrorHandler()

/** 열린 지출 추가 시트의 멱등키. 닫혀 있으면 null이다. */
const adding = ref<string | null>(null)
const saving = ref(false)
let opener: HTMLElement | null = null
useTabBarInert(() => adding.value !== null)
// 같은 화면에서 다른 방으로 옮기면 열린 시트는 앞 방의 것이라 닫는다.
watch(tripId, () => (adding.value = null))

function openAdd(event: Event) {
  if (!members.value || me.value === null) return
  opener = event.currentTarget as HTMLElement
  adding.value = newIdempotencyKey()
}

async function closeAdd() {
  adding.value = null
  await nextTick()
  // 지출 없음의 '첫 지출 추가'는 등록 뒤 사라지므로 머리글의 '+ 지출'로 돌려준다.
  ;(opener?.isConnected
    ? opener
    : document.querySelector<HTMLElement>('[data-add-expense]')
  )?.focus()
}

async function add(fields: ExpenseFields) {
  const key = adding.value
  if (key === null || saving.value) return
  saving.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/expenses', {
        params: { path: { tripId: tripId.value }, header: { 'Idempotency-Key': key } },
        body: fields,
      }),
    )
    await reload()
    await closeAdd()
  } catch (error) {
    handleError(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <main class="flex flex-col gap-6 px-5 pt-4 pb-6" :inert="adding !== null">
    <div class="flex items-center justify-between gap-3">
      <h1 class="text-26 font-bold text-ink">경비</h1>
      <button
        type="button"
        aria-label="지출 추가"
        data-add-expense
        :disabled="!members || me === null"
        class="flex min-h-11 items-center gap-1 px-2 text-16 font-bold text-ink disabled:opacity-50"
        @click="openAdd"
      >
        <AppIcon :src="plus" class="size-5" />
        지출
      </button>
    </div>
    <template v-if="expenses && members">
      <section aria-label="여행 금액">
        <p class="text-14 text-muted">여행 금액</p>
        <p class="text-ink">
          <span class="text-40 font-bold">{{ formatWon(expenses.tripAmountWon) }}</span
          ><span class="text-20 font-bold">원</span>
        </p>
        <p class="text-14 text-muted">
          지출 {{ expenses.items.length }}건 · 멤버 {{ members.length }}명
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
                >{{ personOf(members, expense.payerMemberId).name }} 결제 ·
                {{ expense.shareCount }}명</span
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
        <Button class="mt-4 w-full" @click="openAdd">첫 지출 추가</Button>
      </section>
      <!-- #37: '정산 자세히 보기' 자리 -->
    </template>
  </main>
  <ExpenseAddSheet
    v-if="adding !== null && members && me !== null"
    :members="members"
    :payer-member-id="me"
    :busy="saving"
    @submit="add"
    @close="closeAdd"
  />
</template>
