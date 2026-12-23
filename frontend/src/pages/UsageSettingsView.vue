<script setup lang="ts">
import { computed, nextTick, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import { Button } from '@/components/atoms/button'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import SwitchRow from '@/components/molecules/switch-row/SwitchRow.vue'
import { useBackTo } from '@/composables/useBackTo'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { betaAvailable, betaChecked, betaConsent, setBetaConsent } from '@/utils/betaEvents'

/**
 * 이용 분석 설정(Figma 12 동의 1471:58284, 13 철회 1471:58328, #743). 내 계정에서 연다.
 * 참여하기 전에는 무엇을 보내는지 알리고 묻고, 참여하는 동안에는 끄는 스위치를 보인다. 동의는 이 탭에만 적용한다(#686).
 * 보내는 항목이 바뀌면(utils/betaEvents.ts의 send) `sentInfo`도 함께 고친다.
 * 광고 차단기가 막지 않게 주소와 파일 이름에 analytics를 쓰지 않는다.
 */
const sentInfo =
  '여행 참여, 추천 선택, 짐 확인 등 직접 사용하거나 화면에서 본 기능의 기록과 가명 번호, 짐 작성 시간, 사진으로 체크한 짐 수, 모의 테스트 여행방인지, 앱 버전을 미국에 있는 PostHog로 보내요.'

const route = useRoute()
const backTo = useBackTo()
const account = computed(() =>
  route.params.tripId
    ? { name: 'my-account', params: { tripId: String(route.params.tripId) } }
    : { name: 'account' },
)
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('privacy'), { name: 'privacy' })

const question = useTemplateRef<HTMLElement>('question')
const toggle = useTemplateRef<{ $el: HTMLElement }>('toggle')
/** 누른 버튼이나 스위치가 사라지므로 바뀐 내용의 첫머리로 포커스를 옮긴다. */
async function choose(allow: boolean) {
  setBetaConsent(allow)
  await nextTick()
  if (betaConsent.value) toggle.value?.$el.focus()
  else question.value?.focus()
}
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="이용 분석 설정" center @back="backTo(account)" />
    <main class="flex-1 px-5 pt-3 pb-6">
      <p v-if="betaChecked && !betaAvailable" class="text-14 break-keep text-muted">
        지금은 이용 기록을 보내지 않아요. 이용 분석을 시작하면 여기에서 참여할지 정할 수 있어요.
      </p>
      <template v-else-if="betaAvailable">
        <SwitchRow
          v-if="betaConsent"
          ref="toggle"
          variant="plain"
          label="이용 기록 전송"
          :model-value="true"
          @update:model-value="choose"
        />
        <h2
          v-else
          ref="question"
          tabindex="-1"
          class="pt-3 pb-3 text-20 font-bold text-ink outline-none"
        >
          이용 분석에 참여할까요?
        </h2>
        <dl
          class="text-16 break-keep text-ink-2 [&_dd]:pt-2 [&_dt]:pt-6 [&_dt]:font-bold [&_dt]:text-ink"
        >
          <template v-if="betaConsent">
            <dt>전송 대상과 범위</dt>
            <dd>{{ sentInfo }}</dd>
            <dt>동의 철회</dt>
            <dd>
              스위치를 끄면 이 탭에서는 이후 기록을 전송하지 않아요. 다른 탭에서도 동의했다면 그
              탭에서 따로 꺼 주세요.
            </dd>
          </template>
          <template v-else>
            <dt>선택 사항</dt>
            <dd>동의하지 않아도 모든 기능을 쓸 수 있어요. 동의는 지금 연 탭에만 적용돼요.</dd>
            <dt>PostHog에 보내는 정보</dt>
            <dd>{{ sentInfo }}</dd>
            <dt>보내지 않는 정보</dt>
            <dd>초대 주소, 개인 짐 이름, 입력한 글, 화면 녹화와 전체 클릭 기록</dd>
          </template>
        </dl>
      </template>
      <MenuRow ref="privacy" class="mt-3" :to="{ name: 'privacy' }" chevron roomy flush>
        개인정보 처리방침
      </MenuRow>
    </main>
    <footer
      v-if="betaAvailable && !betaConsent"
      class="sticky bottom-0 flex gap-2.5 bg-paper px-5 pt-3 pb-safe-7"
    >
      <Button variant="secondary" class="flex-2" @click="backTo(account)">동의 안 함</Button>
      <Button class="flex-3" @click="choose(true)">동의하기</Button>
    </footer>
  </div>
</template>
