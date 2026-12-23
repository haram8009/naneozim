<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import { oldPrivacyVersions } from '@/pages/privacy-versions'

/** 이전 처리방침(#502). 로그인 없이 열린다. 문안은 그때 공개한 그대로 두고 고치지 않는다. */
const props = defineProps<{ version: string }>()
// 없는 버전은 라우터가 먼저 거른다.
const old = computed(() => oldPrivacyVersions.find((v) => v.version === props.version)!)

const router = useRouter()
/** 링크로 왔으면 온 화면으로, 주소로 바로 열었으면 지금 처리방침으로 간다. */
function back() {
  if (router.options.history.state.back) router.back()
  else void router.replace({ name: 'privacy' })
}
</script>

<template>
  <PageHeader title="이전 개인정보 처리방침" @back="back" />
  <main class="flex flex-col gap-7 px-5 pt-3.5 pb-safe-7 text-14 break-keep text-ink-2">
    <p class="font-bold text-ink">
      이전 처리방침이에요. 적용 기간은 {{ old.period ?? `${old.applied} 하루예요.` }}
    </p>
    <component :is="old.body" />
  </main>
</template>
