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
 * 문구와 배치는 Figma와 아직 대조하지 못했다(open.md '화면').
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
    <PageHeader title="AI 전송 설정" center :back="back" />
    <main class="flex flex-col gap-3 px-5 pt-3.5 pb-safe-7">
      <template v-if="preferences">
        <p class="text-14 break-keep text-muted">
          <template v-if="on.text && on.photo">
            짐 이름과 사진을 AI에 보낼지 따로 정해요. 모두 꺼도 짐은 직접 입력할 수 있어요.
          </template>
          <template v-else-if="on.text || on.photo">
            AI에 보낼지 정해요. 꺼도 짐은 직접 입력할 수 있어요.
          </template>
          <template v-else>
            지금은 짐 이름과 사진을 AI로 보내지 않아요. AI 기능을 켜게 되면 여기에서 보낼지 정할 수
            있어요.
          </template>
        </p>
        <SwitchRow
          v-if="on.text"
          label="짐 이름 보내기"
          :description="textDescription"
          :model-value="preferences.textEnabled === true"
          :aria-disabled="saving"
          @update:model-value="choose('TEXT', $event)"
        />
        <SwitchRow
          v-if="on.photo"
          label="사진 보내기"
          :description="photoDescription"
          :model-value="preferences.photoAcknowledged === true"
          :aria-disabled="saving"
          @update:model-value="choose('PHOTO', $event)"
        />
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
