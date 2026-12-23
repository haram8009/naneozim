<script setup lang="ts">
import { trackBeta } from '@/utils/betaEvents'
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api, ApiError, call } from '@/api/client'
import { Button } from '@/components/atoms/button'
import { Chip, ChipGroup } from '@/components/molecules/chip-group'
import { Field, FieldHint, FieldLabel, FieldTextarea } from '@/components/molecules/field'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { goToLogin } from '@/router/goToLogin'
import { useToastStore } from '@/stores/useToastStore'
import { newIdempotencyKey } from '@/utils/expense'
import {
  APP_VERSION,
  FEEDBACK_CATEGORIES,
  FEEDBACK_MAX_LENGTH,
  readFeedbackDraft,
  storeFeedbackDraft,
  type FeedbackDraft,
} from '@/utils/feedback'

/**
 * 의견 보내기(Figma 1414:31151, #342 A안). 서비스 안내와 접속 오류 화면에서 연다.
 * 종류, 내용, 온 화면의 라우트 이름, 앱 버전만 보낸다. 주소에는 여행방 ID와 초대 토큰이 있어 보내지 않는다.
 * 쓴 내용은 보낼 때까지 이 탭에 둔다. 실패한 뒤 같은 내용이면 같은 멱등키로 보내 한 건만 남고,
 * 고쳤으면 새 키로 보낸다. 같은 키에는 서버가 처음 내용을 돌려주기 때문이다(log 12/22 '의견 접수 API').
 */
const router = useRouter()
const toast = useToastStore()

const back = router.options.history.state.back
const cameFrom = typeof back === 'string' ? router.resolve(back).name : undefined
const draft = reactive<FeedbackDraft>(
  readFeedbackDraft() ?? { category: null, text: '', screen: '', sent: null },
)
// 로그인하고 돌아오면 앞 화면이 없으므로 처음 온 화면을 그대로 쓴다.
if (cameFrom) draft.screen = String(cameFrom)
else draft.screen ||= 'feedback'

const stopStoring = watch(draft, (value) => storeFeedbackDraft(value), { deep: true })

/** 로그인했는지 모르는 동안은 null. 확인하지 못했으면 쓸 수 있게 두고 보낼 때 알린다. */
const loggedIn = ref<boolean | null>(null)
call(api.GET('/me')).then(
  () => (loggedIn.value = true),
  (error) => (loggedIn.value = !(error instanceof ApiError && error.code === 'UNAUTHENTICATED')),
)

const sending = ref(false)
/** 보내지 못한 이유. 입력이 틀렸으면(400) 서버 문구를, 그 밖에는 정한 문구를 보인다. */
const failure = ref<string | null>(null)
/** 보내는 중에 닫았는지. 닫은 뒤에 온 응답으로는 화면을 옮기지 않고 토스트로만 알린다. */
let left = false
onBeforeUnmount(() => (left = true))
const valid = computed(() => draft.category !== null && draft.text.trim() !== '')

function close() {
  if (back) router.back()
  else void router.replace({ name: 'entry' })
}

async function send() {
  const { category, screen, sent } = draft
  const text = draft.text.trim()
  if (category === null || text === '' || sending.value) return
  const key = sent?.category === category && sent.text === text ? sent.key : newIdempotencyKey()
  draft.sent = { key, category, text }
  sending.value = true
  failure.value = null
  try {
    await call(
      api.POST('/feedback', {
        params: { header: { 'Idempotency-Key': key } },
        body: { category, text, screen, version: APP_VERSION },
      }),
    )
    trackBeta({ name: 'feedback_saved' }, key)
  } catch (error) {
    sending.value = false
    if (!(error instanceof ApiError)) throw error
    if (left) return toast.show('의견을 보내지 못했어요. 쓴 내용은 그대로 있어요.')
    if (error.code === 'UNAUTHENTICATED') return goToLogin('/feedback')
    failure.value =
      error.code === 'INVALID_INPUT' ? error.message : '보내지 못했어요. 쓴 내용은 그대로 있어요.'
    return
  }
  // 화면을 떠날 때까지 버튼은 잠가 둔다.
  stopStoring()
  storeFeedbackDraft(null)
  toast.show('의견을 보냈어요. 고마워요.')
  if (!left) close()
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="의견 보내기" close @back="close" />
    <main v-if="loggedIn === false" class="flex flex-col gap-3 px-5 pt-1 text-16 break-keep">
      <p class="text-ink-2">
        로그인하면 여기서 바로 보낼 수 있어요. 로그인이 안 되면 메일로 알려 주세요.
      </p>
      <a
        href="mailto:haram8009@gmail.com"
        class="flex min-h-11 items-center self-start text-brand underline"
        >haram8009@gmail.com</a
      >
    </main>
    <form v-else-if="loggedIn" class="flex flex-1 flex-col" @submit.prevent="send">
      <main class="flex flex-1 flex-col gap-6 px-5 pt-1 pb-6" :inert="sending">
        <ChipGroup v-model="draft.category" legend="어떤 의견인가요?" layout="wrap">
          <Chip v-for="{ value, label } in FEEDBACK_CATEGORIES" :key="value" :value="value">
            {{ label }}
          </Chip>
        </ChipGroup>
        <Field>
          <FieldLabel>내용</FieldLabel>
          <FieldTextarea
            v-model="draft.text"
            :maxlength="FEEDBACK_MAX_LENGTH"
            placeholder="어떤 점이었는지 적어 주세요"
          />
          <FieldHint class="break-keep">
            보던 화면 이름과 앱 버전도 함께 보내요. 여행 내용과 초대 링크는 보내지 않아요.
          </FieldHint>
        </Field>
        <p v-if="failure" role="alert" class="text-14 text-danger">{{ failure }}</p>
      </main>
      <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
        <Button type="submit" class="w-full" :disabled="!valid || sending">
          {{ failure ? '다시 보내기' : '보내기' }}
        </Button>
      </footer>
    </form>
  </div>
</template>
