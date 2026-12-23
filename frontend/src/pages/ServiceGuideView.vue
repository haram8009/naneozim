<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import InstallSheet from '@/components/organisms/install-sheet/InstallSheet.vue'
import { useBackTo } from '@/composables/useBackTo'
import { installPlatform } from '@/composables/useInstallGuide'
import { useReturnFocus } from '@/composables/useReturnFocus'

/**
 * 여행방 안의 서비스 안내 목록(Figma 1471:57900, #496). 내 정보에서 연다. 서버에서 받는 것은 없다.
 * '홈 화면에 추가'는 카카오톡 안이면 외부 브라우저 안내를 열고, 이미 홈 화면에서 열었으면 두지 않는다(#348).
 */
const route = useRoute()
const backTo = useBackTo()
const params = computed(() => ({ tripId: String(route.params.tripId) }))
const platform = installPlatform()

type Row = { $el: HTMLElement }
const installRow = useTemplateRef<Row>('install')
useReturnFocus(useTemplateRef<Row>('intro'), { name: 'trip-intro', params: params.value })
useReturnFocus(installRow, { name: 'install-guide', params: params.value })
useReturnFocus(useTemplateRef<Row>('feedback'), { name: 'feedback' })
useReturnFocus(useTemplateRef<Row>('privacy'), { name: 'privacy' })

const kakaoSheet = ref(false)
function closeKakaoSheet() {
  kakaoSheet.value = false
  void nextTick(() => installRow.value?.$el.focus())
}
</script>

<template>
  <div :inert="kakaoSheet">
    <PageHeader title="서비스 안내" center @back="backTo({ name: 'my-info', params })" />
    <main class="pb-6">
      <MenuRow ref="intro" :to="{ name: 'trip-intro', params }" chevron roomy>나너짐 소개</MenuRow>
      <MenuRow
        v-if="platform !== 'standalone'"
        ref="install"
        :to="platform === 'kakaotalk' ? undefined : { name: 'install-guide', params }"
        :button="platform === 'kakaotalk'"
        chevron
        roomy
        @click="kakaoSheet = true"
      >
        홈 화면에 추가
      </MenuRow>
      <MenuRow ref="feedback" :to="{ name: 'feedback' }" chevron roomy>의견 보내기</MenuRow>
      <MenuRow ref="privacy" :to="{ name: 'privacy' }" chevron roomy>개인정보 처리방침</MenuRow>
    </main>
  </div>
  <InstallSheet v-if="kakaoSheet" :trip-id="params.tripId" kakaotalk @close="closeKakaoSheet" />
</template>
