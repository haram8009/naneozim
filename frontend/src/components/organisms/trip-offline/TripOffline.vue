<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/atoms/button'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'

/** 여행방을 처음 불러오다 연결이 끊겼을 때(Figma 11 오프라인 복귀 1471:58269). 아래 탭 없이 화면을 채운다. */
const props = defineProps<{
  /** 뒤로를 대신한다. 이동하지 못해 앞 화면이 아직 지금 라우트일 때 쓴다(#730). */
  leave?: () => void
}>()
const emit = defineEmits<{ retry: [] }>()
const router = useRouter()

/** 앞 화면이 없으면(주소를 바로 열었거나 홈 화면에서 열었으면) 사이트 입구로 간다. */
function back() {
  if (props.leave) props.leave()
  else if (router.options.history.state.back) router.back()
  // 입구 화면도 받지 못하면 App이 이 안내를 그대로 둔다(#730).
  else router.replace({ name: 'entry' }).catch(() => undefined)
}

/** 저절로 바뀐 화면이고 다시 시도하면 버튼이 사라졌다 나타난다. 제목에 포커스를 두어 바뀐 것을 읽게 한다. */
const heading = useTemplateRef('heading')
onMounted(() => heading.value?.focus())
</script>

<template>
  <div class="flex min-h-dvh flex-col">
    <PageHeader title="여행방" center @back="back" />
    <main class="flex flex-1 flex-col items-center justify-center px-5">
      <div class="flex flex-col gap-3">
        <h2 ref="heading" tabindex="-1" class="text-20 font-bold text-ink outline-none">
          인터넷 연결을 확인해 주세요
        </h2>
        <p class="text-16 break-keep text-muted">연결되면 이 여행방을 다시 열 수 있어요.</p>
      </div>
    </main>
    <footer class="sticky bottom-0 bg-paper px-5 pt-3 pb-safe-7">
      <Button class="w-full" @click="emit('retry')">다시 시도</Button>
    </footer>
  </div>
</template>
