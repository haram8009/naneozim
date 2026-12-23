<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import type { components } from '@/api/schema'
import plus from '@/assets/icons/plus.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import ExpenseAddSheet from '@/components/organisms/expense-add-sheet/ExpenseAddSheet.vue'
import ExpenseDetailSheet from '@/components/organisms/expense-detail-sheet/ExpenseDetailSheet.vue'
import SettlementDetails from '@/components/organisms/settlement-details/SettlementDetails.vue'
import SettlementSummaryCard from '@/components/organisms/settlement-summary-card/SettlementSummaryCard.vue'
import TransferList from '@/components/organisms/transfer-list/TransferList.vue'
import { Button } from '@/components/atoms/button'
import { useExpenses } from '@/composables/useExpenses'
import { useStayed } from '@/composables/useStayed'
import { useTabBarInert } from '@/composables/useTabBarInert'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useToastStore } from '@/stores/useToastStore'
import { Tag } from '@/components/atoms/tag'
import {
  deleteExpenseBody,
  expenseConflictLatest,
  newIdempotencyKey,
  type ExpenseFields,
} from '@/utils/expense'
import { formatWon, personOf } from '@/utils/settlement'

/**
 * 경비 · 정산 접힘(Figma 1122:9361)과 지출 없음 D(1122:9316)의 뼈대. 불러오는 동안은 비워 둔다.
 * 내 정산 카드·송금 목록·'정산 자세히'(S13, Figma 1114:15433)는 서버가 준 정산을 그대로 그린다.
 * 정산이 null이면(차액 합계가 0이 아님) 정산 부분을 숨기고 토스트로 한 번 알린다(log 12/13, NT46).
 * 멤버 이름과 수는 경비 응답의 members(나간 멤버 포함)에서, 보는 멤버만 홈에서 가져온다(useExpenses).
 * '+ 지출'과 '첫 지출 추가'는 지출 추가 시트를 연다. 멱등키는 시트를 열 때 한 번 만들어
 * 실패한 뒤 다시 보내도 같은 값을 쓴다(S11, NT41). 보내는 동안은 등록을 잠근다.
 * 지출 줄은 그 지출을 불러와 상세 시트를 연다(S12). 고치면 받아 둔 version을 싣고, 409면 `latest`로
 * 다시 채우고 시트 안에 알린다(NT73). 지우기는 확인 시트를 거친다(NT43). 이미 지워진 지출이면
 * 시트를 닫고 목록을 다시 부른다.
 * 주소에 `?expense=<id>`가 있으면(공용 짐 수정의 '경비에서 지출 보기', log 12/13) 그 지출의 상세를 열고
 * 주소에서 뺀다. 뒤로 가거나 다시 열어도 시트가 다시 뜨지 않게 하려고서다.
 */
const route = useRoute()
const router = useRouter()
const tripId = computed(() => String(route.params.tripId))
const { expenses, members, me, reload } = useExpenses(tripId)
const handleError = useTripErrorHandler()
const trackStay = useStayed()
const toast = useToastStore()

const settlement = computed(() => expenses.value?.settlement ?? null)
watch(
  settlement,
  (value) => {
    if (value) trackBeta({ name: 'settlement_view', tripId: tripId.value }, tripId.value)
  },
  { immediate: true },
)
/** 내 차액. 정산 멤버에 내가 없으면(지출이 없는 방 등) 주고받을 돈이 없다. */
const myBalanceWon = computed(
  () => settlement.value?.members.find((member) => member.memberId === me.value)?.balanceWon ?? 0,
)
/** 지출 추가에서 고를 수 있는 멤버. 나간 멤버는 고를 수 없다(S22, 서버 ExpenseRules). */
const activeMembers = computed(() => members.value?.filter((member) => !member.left) ?? null)
const myName = computed(
  () => members.value?.find((member) => member.memberId === me.value)?.name ?? null,
)
// 정산을 못 받은 채로 화면이 열리거나, 다시 부른 응답에서 없어지면 한 번만 알린다. 5초마다 다시 띄우지 않는다.
watch(
  () => expenses.value !== null && expenses.value.settlement === null,
  (missing) => {
    if (missing) toast.show('정산을 계산하지 못했어요. 잠시 뒤 다시 열어 주세요.')
  },
)

/** 열린 지출 추가 시트의 멱등키. 닫혀 있으면 null이다. */
const adding = ref<string | null>(null)
/** 열린 지출 상세의 지출. 충돌하면 `latest`로 바뀐다. */
const detail = ref<components['schemas']['ExpenseResponse'] | null>(null)
const notice = ref<string | null>(null)
/** 지출 삭제 확인 시트가 열렸는지. 그동안 상세는 가려 두고 고치던 값은 남긴다. */
const confirming = ref(false)
/** 상세를 불러오는 중인 지출. 그동안 그 줄을 바쁨으로 알리고 다른 줄도 막는다. */
const opening = ref<number | null>(null)
const saving = ref(false)
let opener: HTMLElement | null = null
const sheetOpen = computed(() => adding.value !== null || detail.value !== null)
useTabBarInert(() => sheetOpen.value)
// 같은 화면에서 다른 방으로 옮기면 열린 시트는 앞 방의 것이라 닫고, 앞 방의 요청이 새 방의 버튼을 잠그지 않게 한다.
// 앞 방의 늦은 응답은 요청마다 useStayed로 가린다(#797).
watch(tripId, () => {
  adding.value = null
  detail.value = null
  confirming.value = false
  opening.value = null
  saving.value = false
})

/** 닫힌 뒤 연 버튼으로 포커스를 돌려준다. 사라졌으면(지운 줄, '첫 지출 추가') 머리글의 '+ 지출'로. */
async function returnFocus() {
  await nextTick()
  ;(opener?.isConnected
    ? opener
    : document.querySelector<HTMLElement>('[data-add-expense]')
  )?.focus()
}

const isGone = (error: unknown) => error instanceof ApiError && error.code === 'EXPENSE_NOT_FOUND'
const isForbidden = (error: unknown) => error instanceof ApiError && error.code === 'FORBIDDEN'
/** 동시 수정 충돌 안내(Figma 1122:10012). 고친 사람은 응답에 없어 '다른 사람'으로 쓴다(NT73). */
const CONFLICT_NOTICE =
  '다른 사람이 먼저 수정했어요. 최신 내용으로 바꿨으니 확인하고 다시 저장해 주세요.'

function openAdd(event: Event) {
  if (!members.value || me.value === null) return
  opener = event.currentTarget as HTMLElement
  adding.value = newIdempotencyKey()
}

async function closeAdd() {
  adding.value = null
  await returnFocus()
}

async function add(fields: ExpenseFields) {
  const key = adding.value
  if (key === null || saving.value) return
  const trip = tripId.value
  const stayed = trackStay()
  saving.value = true
  try {
    await call(
      api.POST('/trips/{tripId}/expenses', {
        params: { path: { tripId: trip }, header: { 'Idempotency-Key': key } },
        body: fields,
      }),
    )
    trackBeta({ name: 'expense_saved', tripId: trip }, key)
    if (!stayed()) return
    await reload()
    if (stayed()) await closeAdd()
  } catch (error) {
    handleError(error, stayed())
  } finally {
    if (stayed()) saving.value = false
  }
}

/** 연 버튼이 없으면(주소로 연 경우) 닫힌 뒤 머리글의 '+ 지출'로 포커스를 돌려준다. */
async function openDetail(from: HTMLElement | null, expenseId: number) {
  if (opening.value !== null || !members.value) return
  opener = from
  opening.value = expenseId
  const trip = tripId.value
  const stayed = trackStay()
  try {
    const expense = await call(
      api.GET('/trips/{tripId}/expenses/{expenseId}', {
        params: { path: { tripId: trip, expenseId } },
      }),
    )
    if (!stayed()) return
    notice.value = null
    detail.value = expense
  } catch (error) {
    if (trip !== tripId.value) return
    handleError(error, stayed())
    if (isGone(error) && stayed()) await reload()
  } finally {
    if (stayed()) opening.value = null
  }
}

watch(
  [() => route.query.expense, members],
  ([expense, loaded]) => {
    if (typeof expense !== 'string' || !loaded) return
    void router.replace({ query: { ...route.query, expense: undefined } })
    const expenseId = Number(expense)
    if (Number.isInteger(expenseId) && expenseId > 0) void openDetail(null, expenseId)
  },
  { immediate: true },
)

/**
 * 권한이 바뀌어 거부되면(방장이 바뀐 뒤 등) 지출을 다시 불러 읽기 전용으로 바꾼다.
 * 그사이 시트를 닫았거나 다른 방으로 옮겼으면 두지 않는다.
 */
async function refreshDetail(trip: string, expenseId: number) {
  try {
    const expense = await call(
      api.GET('/trips/{tripId}/expenses/{expenseId}', {
        params: { path: { tripId: trip, expenseId } },
      }),
    )
    if (trip === tripId.value && detail.value?.id === expenseId) detail.value = expense
  } catch {
    // 거부 문구는 이미 띄웠다. 다시 부르지 못하면 지금 시트를 그대로 둔다.
  }
}

async function closeDetail() {
  detail.value = null
  confirming.value = false
  await returnFocus()
}

async function save(fields: Partial<ExpenseFields>) {
  const expense = detail.value
  if (expense === null || saving.value) return
  const trip = tripId.value
  const stayed = trackStay()
  saving.value = true
  try {
    await call(
      api.PATCH('/trips/{tripId}/expenses/{expenseId}', {
        params: { path: { tripId: trip, expenseId: expense.id } },
        body: { version: expense.version, ...fields },
      }),
    )
    if (!stayed()) return
    await reload()
    if (stayed()) await closeDetail()
  } catch (error) {
    // 다른 방으로 옮긴 뒤 온 결과는 시트·토스트에 반영하지 않는다(log 12/12 '짐 편집 대상 전환'과 같다).
    if (trip !== tripId.value) return
    const latest = expenseConflictLatest(error)
    // 같은 방의 다른 화면에 있거나 떠났다 돌아왔으면 실패만 알리고 지금 시트는 그대로 둔다.
    if (!stayed()) return latest ? undefined : handleError(error, false)
    if (latest) {
      detail.value = latest
      notice.value = CONFLICT_NOTICE
      return
    }
    notice.value = null
    handleError(error)
    if (isForbidden(error)) await refreshDetail(trip, expense.id)
    if (isGone(error)) {
      await reload()
      if (stayed()) await closeDetail()
    }
  } finally {
    if (stayed()) saving.value = false
  }
}

async function cancelDelete() {
  confirming.value = false
  await nextTick()
  // 읽기 전용으로 바뀌어 '지출 삭제'가 없으면 시트 제목으로.
  ;(
    document.querySelector<HTMLElement>('[data-delete-expense]') ??
    document.querySelector<HTMLElement>('[role="dialog"] h2[tabindex]')
  )?.focus()
}

async function remove() {
  const expense = detail.value
  if (expense === null || saving.value) return
  const trip = tripId.value
  const stayed = trackStay()
  saving.value = true
  try {
    await call(
      api.DELETE('/trips/{tripId}/expenses/{expenseId}', {
        params: { path: { tripId: trip, expenseId: expense.id } },
      }),
    )
    if (!stayed()) return
    await reload()
    if (stayed()) await closeDetail()
  } catch (error) {
    if (trip !== tripId.value) return
    handleError(error, stayed())
    if (!stayed()) return
    if (isGone(error)) {
      await reload()
      if (stayed()) await closeDetail()
    } else {
      if (isForbidden(error)) await refreshDetail(trip, expense.id)
      if (!stayed()) return
      // 상세의 '지출 삭제'가 풀린 뒤에 포커스를 줄 수 있다.
      saving.value = false
      await cancelDelete()
    }
  } finally {
    if (stayed()) saving.value = false
  }
}
</script>

<template>
  <main class="flex flex-col gap-6 px-5 pt-4 pb-6" :inert="sheetOpen">
    <header
      class="sticky top-0 z-10 -mx-5 -mt-4 flex h-14 shrink-0 items-center justify-between gap-3 bg-paper px-5"
    >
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
    </header>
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
      <template v-if="settlement">
        <SettlementSummaryCard v-if="myName !== null" :name="myName" :balance-won="myBalanceWon" />
        <TransferList :transfers="settlement.transfers" :members="members" />
      </template>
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
            class="border-b border-line last:border-b-0"
          >
            <button
              type="button"
              class="flex min-h-16 w-full items-center gap-3 py-3 text-left aria-busy:opacity-50"
              :aria-busy="opening === expense.id ? 'true' : undefined"
              @click="openDetail($event.currentTarget as HTMLElement, expense.id)"
            >
              <span class="flex min-w-0 flex-1 flex-col">
                <span class="flex items-center gap-1.5">
                  <span class="truncate text-16 font-bold text-ink">{{ expense.title }}</span>
                  <span
                    v-if="expense.itemId !== null"
                    class="shrink-0 rounded-pill bg-brand-soft px-2 py-0.5 text-12 font-bold text-brand-ink"
                    >공용 짐 구매</span
                  >
                </span>
                <span class="flex items-center gap-1 text-14 text-muted"
                  ><span class="truncate">{{ personOf(members, expense.payerMemberId).name }}</span
                  ><template v-if="personOf(members, expense.payerMemberId).left"
                    >{{ ' ' }}<Tag>나감</Tag></template
                  ><span class="shrink-0">결제 · {{ expense.shareCount }}명</span></span
                >
              </span>
              <span class="shrink-0 text-16 font-bold text-ink tabular-nums"
                >{{ formatWon(expense.amountWon) }}원</span
              >
            </button>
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
      <SettlementDetails
        v-if="settlement && expenses.items.length > 0"
        :settlement-members="settlement.members"
        :members="members"
      />
    </template>
  </main>
  <ExpenseAddSheet
    v-if="adding !== null && activeMembers && me !== null"
    :members="activeMembers"
    :payer-member-id="me"
    :busy="saving"
    @submit="add"
    @close="closeAdd"
  />
  <ExpenseDetailSheet
    v-if="detail && members"
    v-show="!confirming"
    :members="members"
    :expense="detail"
    :notice="notice"
    :busy="saving"
    @save="save"
    @delete="confirming = true"
    @close="closeDetail"
  />
  <ConfirmSheet
    v-if="detail && confirming"
    title="지출을 지울까요?"
    :body="[deleteExpenseBody(detail)]"
    confirm-label="지우기"
    :busy="saving"
    @confirm="remove"
    @cancel="cancelDelete"
  />
</template>
