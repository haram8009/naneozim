<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import bagIcon from '@/assets/icons/bag.svg'
import favoriteIcon from '@/assets/icons/check-circle.svg'
import editIcon from '@/assets/icons/edit.svg'
import infoIcon from '@/assets/icons/info.svg'
import userIcon from '@/assets/icons/user.svg'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripHome } from '@/composables/useTripHome'

/**
 * 내 정보(Figma 1471:57708, #496). 맨 오른쪽 탭으로 연다. 두 역할의 줄이 같다.
 * '의견 보내기'는 서비스 안내가 확정 화면(1471:57900)의 목록이 되면 그리로 옮긴다.
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const params = computed(() => ({ tripId: tripId.value }))
// 보일 값은 없지만 로그인이 풀렸거나 내보내진 사람을 로그인·내 여행으로 보낸다.
useTripHome(tripId, { poll: true })
type Row = { $el: HTMLElement }
useReturnFocus(useTemplateRef<Row>('account'), { name: 'my-account', params: params.value })
useReturnFocus(useTemplateRef<Row>('trips'), { name: 'my-trips', params: params.value })
useReturnFocus(useTemplateRef<Row>('favorites'), { name: 'favorite-items', params: params.value })
useReturnFocus(useTemplateRef<Row>('guide'), { name: 'trip-guide', params: params.value })
useReturnFocus(useTemplateRef<Row>('feedback'), { name: 'feedback' })
</script>

<template>
  <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center bg-paper px-5">
    <h1 class="text-26 font-bold text-ink">내 정보</h1>
  </header>
  <main class="pb-6">
    <MenuRow ref="account" :icon="userIcon" :to="{ name: 'my-account', params }" chevron roomy>
      내 계정
    </MenuRow>
    <MenuRow ref="trips" :icon="bagIcon" :to="{ name: 'my-trips', params }" chevron roomy>
      내 여행
    </MenuRow>
    <MenuRow
      ref="favorites"
      :icon="favoriteIcon"
      :to="{ name: 'favorite-items', params }"
      chevron
      roomy
    >
      자주 챙기는 짐
    </MenuRow>
    <MenuRow ref="guide" :icon="infoIcon" :to="{ name: 'trip-guide', params }" chevron roomy>
      서비스 안내
    </MenuRow>
    <MenuRow ref="feedback" :icon="editIcon" :to="{ name: 'feedback' }" chevron roomy>
      의견 보내기
    </MenuRow>
  </main>
</template>
