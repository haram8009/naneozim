<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { Button } from '@/components/atoms/button'
import MenuRow from '@/components/molecules/menu-row/MenuRow.vue'
import { Sheet, SheetTitle } from '@/components/molecules/sheet'

/**
 * 여행방 메뉴(Figma 1471:57762, #496). 홈 위에 뜨고 두 역할 모두 방 설정만 보인다. 개인 기능은 내 정보 탭에 있다.
 * 방 설정은 메뉴 자리를 바꿔 연다. 그래서 거기서 뒤로 가면 시트가 아니라 홈이 나온다.
 * 뒤 화면을 막고 닫힌 뒤 포커스를 돌려주는 것은 연 쪽이 한다.
 */
defineProps<{ tripId: string }>()
defineEmits<{ close: [] }>()

const first = useTemplateRef<{ $el: HTMLElement }>('first')
onMounted(() => first.value?.$el.focus())
</script>

<template>
  <Sheet @close="$emit('close')">
    <SheetTitle class="sr-only">메뉴</SheetTitle>
    <MenuRow
      ref="first"
      :to="{ name: 'trip-info', params: { tripId } }"
      replace
      chevron
      roomy
      flush
    >
      방 설정
    </MenuRow>
    <Button variant="secondary" class="mt-7 w-full" @click="$emit('close')">취소</Button>
  </Sheet>
</template>
