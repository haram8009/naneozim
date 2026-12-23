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
 * 문안은 #745에서 쓴 처리방침의 PostHog 항목(커밋 b58b255b)과 맞춘다. 처리방침에는 운영에서 켜는 날 더한다(#756).
 * 보내는 항목이 바뀌면(utils/betaEvents.ts의 send) `sentInfo`도 함께 고친다. 광고 차단기가 막지 않게 주소와 파일 이름에 analytics를 쓰지 않는다.
 */
const sentInfo =
  '쓰거나 화면에서 본 기능의 이름(초대, 로그인, 여행방 만들기와 참여, 짐 추천과 품목 찾기, 짐 추가·수정·삭제·체크·확정, 담당과 자동 분배, 수하물, 지출과 정산, 의견 보내기, 사진으로 짐 확인), 동의할 때마다 새로 만드는 무작위 가명 번호, 짐을 작성한 시간, 사진으로 체크한 짐 수, 여행방이 실제 여행인지 모의 테스트인지, 앱 버전'
const keepInfo =
  'PostHog가 받은 날부터 6개월이에요. 지우는 것은 몇 주 늦어질 수 있고, 백업에는 지운 뒤에도 2주쯤 더 남아요.'
const remainInfo = '이미 보낸 기록은 바로 지워지지 않고 보관 기간이 지나면 지워요.'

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
            <dd>{{ sentInfo }}을 미국에 있는 PostHog로 보내요.</dd>
            <dt>보관 기간</dt>
            <dd>{{ keepInfo }}</dd>
            <dt>동의 철회</dt>
            <dd>
              스위치를 끄면 이 탭에서는 이후 기록을 보내지 않아요. 다른 탭에서도 동의했거나 이 탭을
              복제했다면 그 탭에서 따로 꺼 주세요. {{ remainInfo }}
            </dd>
          </template>
          <template v-else>
            <dt>선택 사항</dt>
            <dd>
              동의하지 않아도 모든 기능을 쓸 수 있어요. 동의는 지금 연 탭에만 적용돼요. 동의한 뒤
              탭을 복제하면 동의도 이어지니 그 탭에서 따로 꺼 주세요.
            </dd>
            <dt>쓰는 목적</dt>
            <dd>어떤 기능이 쓰이고 어디에서 막히는지 알아보고 서비스를 개선하는 데 써요.</dd>
            <dt>PostHog에 보내는 정보</dt>
            <dd>
              {{ sentInfo }}을 보내요. PostHog가 받은 시각도 함께 남아요. IP 주소와 브라우저 종류는
              통신하는 과정에서 전달되고, IP 주소는 저장하지 않도록 요청해요.
            </dd>
            <dt>보내지 않는 정보</dt>
            <dd>초대 주소, 짐 이름, 입력한 글, 화면 녹화와 전체 클릭 기록</dd>
            <dt>받는 곳과 보내는 방법</dt>
            <dd>
              미국에 있는 PostHog, Inc.에 저장과 집계를 맡겨요. 동의한 탭에서 기능을 쓰거나 볼
              때마다 암호화된 통신으로 보내요. PostHog가 일을 맡긴 업체를 통해 독일, 프랑스 등 다른
              나라에서도 처리될 수 있어요. 연락처는 privacy@posthog.com이에요.
            </dd>
            <dt>보관 기간</dt>
            <dd>{{ keepInfo }}</dd>
            <dt>동의 철회</dt>
            <dd>이 화면에서 언제든 끌 수 있고, 끄면 그 탭에서 바로 멈춰요. {{ remainInfo }}</dd>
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
