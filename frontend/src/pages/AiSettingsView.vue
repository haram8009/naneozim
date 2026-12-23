<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import SwitchRow from '@/components/molecules/switch-row/SwitchRow.vue'
import { useAiPreferences } from '@/composables/useAiPreferences'

/**
 * AI 전송 설정(Figma 1471:53897, S23 #437). 내 계정에서 연다. 짐 이름과 사진을 따로 허용하거나 거절한다.
 * 서버에서 꺼 둔 항목은 보이지 않고, 둘 다 꺼져 있으면 보내지 않는다고 알린다(#528).
 * 고르지 않은 항목은 꺼진 모습에 '아직 선택하지 않았어요.'를 붙인다. 무엇을 보내는지는 줄 설명에 둔다.
 * 하루 이용 한도는 서버 설정과 같은 고정 문구다(계정당 물품명 30회·사진 10회, KST 자정 초기화).
 */
const route = useRoute()
const back = computed(() =>
  route.params.tripId
    ? { name: 'my-account', params: { tripId: String(route.params.tripId) } }
    : { name: 'account' },
)

const { preferences, loading, failed, saving, load, choose } = useAiPreferences()
void load()

// 서버가 먼저 배포되지 않아 값이 없으면 꺼짐으로 본다.
const on = computed(() => preferences.value?.available ?? { text: false, photo: false })
const textDescription = computed(() => {
  const chosen = preferences.value?.textEnabled
  if (chosen) return '짐 이름을 적으면 자동으로 AI에 보내 예상 무게와 비슷한 품목을 찾아요.'
  if (chosen === false) return '짐 이름을 AI에 보내지 않아요.'
  return '아직 선택하지 않았어요. 저장된 정보가 없는 짐 이름을 처음 적을 때 물어봐요.'
})
const photoDescription = computed(() => {
  const chosen = preferences.value?.photoAcknowledged
  if (chosen) return '사진을 AI에 보내기 전에 매번 다시 확인해요.'
  if (chosen === false) return '사진을 AI에 보내지 않아요.'
  return '아직 선택하지 않았어요. 켜도 사진을 보내기 전에 매번 다시 확인해요.'
})
</script>

<template>
  <div>
    <PageHeader title="AI 전송 설정" close :back="back" />
    <main class="flex flex-col gap-3 px-5 pt-7 pb-safe-7">
      <template v-if="preferences">
        <p v-if="!on.text && !on.photo" class="text-14 break-keep text-muted">
          지금은 짐 이름과 사진을 AI로 보내지 않아요. AI 기능을 켜게 되면 여기에서 보낼지 정할 수
          있어요.
        </p>
        <template v-else>
          <section>
            <h2 class="text-20 font-bold text-ink">AI에 보낼 정보</h2>
            <p class="mt-3 text-14 break-keep text-muted">
              여기서 허용한 정보는 OpenAI로 보내요. 여행지별 짐 추천은 이 설정과 별개예요.
              {{ on.text && on.photo ? '모두 꺼도' : '꺼도' }} 짐은 직접 입력할 수 있어요.
            </p>
            <div class="mt-4 divide-y divide-line border-b border-line">
              <SwitchRow
                v-if="on.text"
                variant="plain"
                class="py-5"
                label="물품명 자동 분석"
                :description="textDescription"
                :model-value="preferences.textEnabled === true"
                :aria-disabled="saving"
                @update:model-value="choose('TEXT', $event)"
              />
              <SwitchRow
                v-if="on.photo"
                variant="plain"
                class="py-5"
                label="사진으로 짐 확인"
                :description="photoDescription"
                :model-value="preferences.photoAcknowledged === true"
                :aria-disabled="saving"
                @update:model-value="choose('PHOTO', $event)"
              />
            </div>
          </section>
          <section class="mt-5">
            <h2 class="text-16 font-bold text-ink">하루 이용 한도</h2>
            <dl class="mt-7 flex flex-col gap-8 text-14">
              <div v-if="on.text" class="flex justify-between gap-4">
                <dt class="font-bold text-ink">물품명 분석</dt>
                <dd class="text-muted">30회</dd>
              </div>
              <div v-if="on.photo" class="flex justify-between gap-4">
                <dt class="font-bold text-ink">사진 확인</dt>
                <dd class="text-muted">10회</dd>
              </div>
            </dl>
            <p class="mt-6.5 text-14 text-muted">한국 시간 자정에 초기화돼요.</p>
          </section>
        </template>
      </template>
      <template v-else-if="failed">
        <p role="alert" class="text-16 text-ink-2">설정을 불러오지 못했어요.</p>
        <Button :disabled="loading" @click="load">
          {{ loading ? '불러오는 중…' : '다시 불러오기' }}
        </Button>
      </template>
    </main>
  </div>
</template>
