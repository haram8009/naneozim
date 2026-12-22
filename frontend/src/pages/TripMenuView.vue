<script setup lang="ts">
import { computed, useTemplateRef } from 'vue'
import { useRoute } from 'vue-router'
import bagIcon from '@/assets/icons/bag.svg'
import lockIcon from '@/assets/icons/lock.svg'
import settingsIcon from '@/assets/icons/settings.svg'
import usersIcon from '@/assets/icons/users.svg'
import Tag from '@/components/atoms/tag/Tag.vue'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { useReturnFocus } from '@/composables/useReturnFocus'

/**
 * 메뉴(Figma 방장 1399:7722, 멤버 1399:7939, #417). 홈 앱 바의 '메뉴'로 연다. 두 역할의 줄이 같다.
 * 내 계정과 내 여행은 API가 생길 때까지 숨긴다. 그동안 개인정보 처리방침을 여기 둔다(log 12/22).
 */
const route = useRoute()
const params = computed(() => ({ tripId: String(route.params.tripId) }))
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('guide'), {
  name: 'trip-guide',
  params: params.value,
})
useReturnFocus(useTemplateRef<{ $el: HTMLElement }>('privacy'), { name: 'privacy' })
</script>

<template>
  <div>
    <PageHeader title="메뉴" center :back="{ name: 'trip-home', params }" />
    <main class="border-t border-line pb-6">
      <MenuRow :icon="settingsIcon" :to="{ name: 'trip-info', params }" chevron>방 설정</MenuRow>
      <MenuRow :icon="usersIcon" :to="{ name: 'member-manage', params }" chevron>멤버 관리</MenuRow>
      <div class="h-2 bg-surface" />
      <MenuRow ref="guide" :icon="bagIcon" :to="{ name: 'trip-guide', params }" chevron>
        서비스 안내<Tag>BETA</Tag>
      </MenuRow>
      <MenuRow ref="privacy" :icon="lockIcon" :to="{ name: 'privacy' }" chevron
        >개인정보 처리방침</MenuRow
      >
    </main>
  </div>
</template>
