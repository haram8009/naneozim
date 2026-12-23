<script setup lang="ts">
import { RouterLink, useRoute } from 'vue-router'
import bag from '@/assets/icons/bag.svg'
import coins from '@/assets/icons/coins.svg'
import user from '@/assets/icons/user.svg'
import users from '@/assets/icons/users.svg'
import AppIcon from '@/components/atoms/app-icon/AppIcon.vue'

/** Figma TabBar. 여행방 / 내 짐 / 경비 / 내 정보(#496). */
defineProps<{ tripId: string }>()

const tabs = [
  { name: 'trip-home', label: '여행방', icon: users },
  { name: 'my-items', label: '내 짐', icon: bag },
  { name: 'expenses', label: '경비', icon: coins },
  { name: 'my-info', label: '내 정보', icon: user },
] as const

const route = useRoute()
/** 메뉴 시트는 홈 위에 떠서 주소가 달라도 여행방 탭에 있다. */
const isCurrent = (name: string, exact: boolean) =>
  exact || (name === 'trip-home' && route.name === 'trip-menu')
</script>

<template>
  <nav
    aria-label="여행방 메뉴"
    class="fixed inset-x-0 bottom-0 mx-auto flex max-w-app border-t border-line bg-paper px-2 pt-1 pb-safe-1"
  >
    <RouterLink
      v-for="tab in tabs"
      :key="tab.name"
      v-slot="{ href, navigate, isExactActive }"
      :to="{ name: tab.name, params: { tripId } }"
      custom
    >
      <a
        :href="href"
        :aria-current="isCurrent(tab.name, isExactActive) ? 'page' : undefined"
        class="flex min-h-14 flex-1 flex-col items-center justify-center gap-0.5"
        :class="isCurrent(tab.name, isExactActive) ? 'text-brand' : 'text-ink-2'"
        @click="navigate"
      >
        <AppIcon :src="tab.icon" class="size-6.5" />
        <span class="text-12 font-medium">{{ tab.label }}</span>
        <span v-if="isCurrent(tab.name, isExactActive)" class="h-0.75 w-11 rounded-pill bg-brand" />
      </a>
    </RouterLink>
  </nav>
</template>
