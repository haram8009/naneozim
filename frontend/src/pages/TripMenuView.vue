<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import bagIcon from '@/assets/icons/bag.svg'
import editIcon from '@/assets/icons/edit.svg'
import pinIcon from '@/assets/icons/pin.svg'
import settingsIcon from '@/assets/icons/settings.svg'
import userIcon from '@/assets/icons/user.svg'
import usersIcon from '@/assets/icons/users.svg'
import Tag from '@/components/atoms/tag/Tag.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'
import { useTripHome } from '@/composables/useTripHome'

/**
 * 메뉴(Figma 방장 1399:7722, 멤버 1399:7939, #417). 홈 앱 바의 '메뉴'로 연다. 두 역할의 줄이 같다.
 */
const route = useRoute()
const tripId = computed(() => String(route.params.tripId))
const params = computed(() => ({ tripId: tripId.value }))
// 보일 값은 없지만 로그인이 풀렸거나 내보내진 사람을 로그인·내 여행으로 보낸다.
useTripHome(tripId, { poll: true })
type Row = { $el: HTMLElement }
useReturnFocus(useTemplateRef<Row>('account'), { name: 'my-account', params: params.value })
useReturnFocus(useTemplateRef<Row>('trips'), { name: 'my-trips', params: params.value })
useReturnFocus(useTemplateRef<Row>('info'), { name: 'trip-info', params: params.value })
useReturnFocus(useTemplateRef<Row>('members'), { name: 'member-manage', params: params.value })
useReturnFocus(useTemplateRef<Row>('guide'), { name: 'trip-guide', params: params.value })
useReturnFocus(useTemplateRef<Row>('feedback'), { name: 'feedback' })
</script>

<template>
  <div>
    <PageHeader title="메뉴" center :back="{ name: 'trip-home', params }" />
    <main class="border-t border-line pb-6">
      <MenuRow ref="account" :icon="userIcon" :to="{ name: 'my-account', params }" chevron
        >내 계정</MenuRow
      >
      <MenuRow ref="trips" :icon="pinIcon" :to="{ name: 'my-trips', params }" chevron
        >내 여행</MenuRow
      >
      <MenuRow ref="info" :icon="settingsIcon" :to="{ name: 'trip-info', params }" chevron
        >방 설정</MenuRow
      >
      <MenuRow ref="members" :icon="usersIcon" :to="{ name: 'member-manage', params }" chevron
        >멤버 관리</MenuRow
      >
      <div class="h-2 bg-surface" />
      <MenuRow ref="guide" :icon="bagIcon" :to="{ name: 'trip-guide', params }" chevron>
        서비스 안내<Tag>BETA</Tag>
      </MenuRow>
      <MenuRow ref="feedback" :icon="editIcon" :to="{ name: 'feedback' }" chevron
        >의견 보내기</MenuRow
      >
    </main>
  </div>
</template>
