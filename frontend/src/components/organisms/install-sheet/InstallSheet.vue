<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/atoms/button'
import { Sheet, SheetDescription, SheetFooter, SheetTitle } from '@/components/molecules/sheet'
import { useCopyLink } from '@/composables/useCopyLink'

/**
 * 홈 화면 추가 안내(Figma 07 1471:58025). `kakaotalk`이면 홈 화면에 추가할 수 없어 외부 브라우저로
 * 열도록 안내하고 여행방 링크를 복사한다(10 1471:58186). 뒤 화면 inert는 연 쪽이 한다.
 */
const props = defineProps<{ tripId: string; kakaotalk?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const router = useRouter()
const copyLink = useCopyLink()

const title = useTemplateRef<InstanceType<typeof SheetTitle>>('title')
onMounted(() => (title.value?.$el as HTMLElement | undefined)?.focus())

/** 초대 링크가 아니라 이 여행방의 주소다. 열면 로그인한 뒤 같은 방으로 온다. 못 복사했으면 다시 누르게 열어 둔다. */
async function copyTripLink() {
  const { href } = router.resolve({ name: 'trip-home', params: { tripId: props.tripId } })
  if (await copyLink(new URL(href, window.location.origin).href)) emit('close')
}
</script>

<template>
  <Sheet @close="emit('close')">
    <SheetTitle ref="title" tabindex="-1" class="outline-none">
      {{ kakaotalk ? '기본 브라우저에서 열어 주세요' : '홈 화면에서 바로 열까요?' }}
    </SheetTitle>
    <SheetDescription class="pt-3">
      <template v-if="kakaotalk">
        카카오톡 메뉴에서 외부 브라우저로 열거나<br />
        아래 링크를 복사해 붙여 넣으세요.
      </template>
      <template v-else>
        아이콘을 누르면 나너짐을 바로 열 수 있어요.<br />
        설치 안내는 서비스 안내에서 다시 볼 수 있어요.
      </template>
    </SheetDescription>
    <SheetFooter class="gap-2.5 pt-7">
      <Button variant="secondary" class="w-34 shrink-0" @click="emit('close')">나중에</Button>
      <Button v-if="kakaotalk" class="flex-1" @click="copyTripLink">여행방 링크 복사</Button>
      <Button
        v-else
        class="flex-1"
        @click="router.push({ name: 'install-guide', params: { tripId } })"
      >
        설치 방법 보기
      </Button>
    </SheetFooter>
  </Sheet>
</template>
