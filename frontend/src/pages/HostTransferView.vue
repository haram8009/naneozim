<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api, call } from '@/api/client'
import { Button } from '@/components/atoms/button'
import ConfirmSheet from '@/components/molecules/confirm-sheet/ConfirmSheet.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import HostOptions from '@/components/organisms/host-options/HostOptions.vue'
import { useTripErrorHandler } from '@/composables/useTripErrorHandler'
import { useTripHome } from '@/composables/useTripHome'
import { useToastStore } from '@/stores/useToastStore'

/**
 * 방장 넘기기(Figma 1304:6003)와 확인 시트(1304:6040). 멤버 관리의 '방장 넘기기' 줄로 연다(S22).
 * 고르는 화면이라 다시 불러오지 않는다(fe_log 12/13). 방장이 아니면 멤버 관리으로 돌려보낸다.
 * 넘길 멤버가 없을 때도(혼자 남은 방장) 멤버 관리으로 보낸다. 멤버 관리도 그때는 이 줄을 보이지 않는다.
 * 넘기면 토스트를 띄우고 홈으로 간다(시안 B안). 이미 방장이 아니거나(403) 고른 멤버가 나갔으면(400)
 * 서버 문구를 띄우고 멤버 관리으로 가서 지금 권한을 보인다.
 */
const BACK_ON: ReadonlySet<string> = new Set(['FORBIDDEN', 'INVALID_INPUT'])

const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const handleError = useTripErrorHandler()
const tripId = computed(() => String(route.params.tripId))
const { home } = useTripHome(tripId)
const manage = computed(() => ({ name: 'member-manage', params: { tripId: tripId.value } }))

watch(home, (current) => {
  if (current && (!current.me.isHost || current.members.length < 2))
    void router.replace(manage.value)
})

const candidates = computed(() =>
  (home.value?.members ?? [])
    .map((m, index) => ({ memberId: m.memberId, name: m.name, colorIndex: index }))
    .filter((m) => m.memberId !== home.value?.me.memberId),
)
const myName = computed(
  () => home.value?.members.find((m) => m.memberId === home.value?.me.memberId)?.name ?? '',
)

const picked = ref<number | 'anyone' | null>(null)
const target = computed(() => candidates.value.find((m) => m.memberId === picked.value))
const confirming = ref(false)
const openButton = useTemplateRef('open-button')

/** 확인 시트를 닫고 연 버튼으로 포커스를 돌려준다. */
async function cancel() {
  confirming.value = false
  await nextTick()
  openButton.value?.focus()
}
const sending = ref(false)

async function transfer() {
  const next = target.value
  if (!next) return
  sending.value = true
  try {
    await call(
      api.PUT('/trips/{tripId}/host', {
        params: { path: { tripId: tripId.value } },
        body: { memberId: next.memberId },
      }),
    )
  } catch (error) {
    sending.value = false
    confirming.value = false
    if (!(error instanceof ApiError) || !BACK_ON.has(error.code)) return handleError(error)
    toast.show(error.message)
    return void router.replace(manage.value)
  }
  // 성공하면 홈으로 옮길 때까지 버튼을 꺼 둔다. 두 번째 넘기기는 403이라 엉뚱한 토스트가 뜬다.
  toast.show(`이제 ${next.name} 님이 방장이에요.`)
  await router.replace({ name: 'trip-home', params: { tripId: tripId.value } })
}
</script>

<template>
  <div class="flex min-h-dvh flex-col" :inert="confirming">
    <PageHeader title="방장 넘기기" :back="manage" />
    <template v-if="home?.me.isHost">
      <main class="flex flex-1 flex-col gap-4 px-5 pt-2">
        <p id="host-transfer-guide" class="text-16 text-ink-2">
          넘기면 나는 일반 멤버가 돼요. 여행 정보 수정과 멤버 내보내기를 할 수 없어요.
        </p>
        <h2 id="host-transfer-options" class="sr-only">다음 방장</h2>
        <HostOptions
          v-model="picked"
          :candidates="candidates"
          labelledby="host-transfer-options"
          describedby="host-transfer-guide"
        />
      </main>
      <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
        <Button ref="open-button" class="w-full" :disabled="!target" @click="confirming = true">
          방장 넘기기
        </Button>
      </footer>
    </template>
  </div>
  <ConfirmSheet
    v-if="confirming && target"
    :title="`${target.name} 님에게 방장을 넘길까요?`"
    :body="[
      `넘기면 ${myName} 님은 일반 멤버가 돼요. 여행 정보 수정과 멤버 내보내기는 ${target.name} 님만 할 수 있어요.`,
    ]"
    confirm-label="넘기기"
    :busy="sending"
    @confirm="transfer"
    @cancel="cancel"
  />
</template>
