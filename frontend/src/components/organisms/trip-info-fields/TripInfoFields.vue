<script setup lang="ts">
import { useId } from 'vue'
import type { components } from '@/api/schema'
import DateRangeField from '@/components/molecules/date-range-field/DateRangeField.vue'
import { Field, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Segment, SegmentOption } from '@/components/molecules/segment'

type Route = components['schemas']['Route']

/**
 * 여행 정보 칸: 목적지, 국내·국제, 날짜. 여행방 만들기(Figma 1122:5542)와 여행 정보 수정(1436:7606)이 같이 쓴다.
 * `routeHint`는 국내·국제 아래 안내, `departed`는 이미 지난 지금 출발일이다(고칠 때 그대로 둘 수 있다).
 */
defineProps<{ today: string; routeHint: string; dateError?: string; departed?: string }>()
const destination = defineModel<string>('destination', { required: true })
const route = defineModel<Route | null>('route', { required: true })
const startDate = defineModel<string | null>('startDate', { required: true })
const endDate = defineModel<string | null>('endDate', { required: true })
/** 출발일만 고르고 종료일을 고르는 중. 이때는 저장하지 못하게 한다. */
const choosingDates = defineModel<boolean>('choosingDates', { default: false })

const id = useId()
const routes: { value: Route; label: string }[] = [
  { value: 'DOMESTIC', label: '국내' },
  { value: 'INTERNATIONAL', label: '국제' },
]
</script>

<template>
  <Field>
    <FieldLabel>어디로 가나요?</FieldLabel>
    <FieldInput
      v-model="destination"
      maxlength="20"
      autocomplete="off"
      placeholder="예: 도쿄, 제주"
    />
  </Field>

  <div class="flex flex-col gap-2">
    <Segment
      v-model="route"
      legend="국내와 국제 중 어디인가요?"
      :aria-describedby="`${id}-route-hint`"
    >
      <SegmentOption v-for="option in routes" :key="option.value" :value="option.value">
        {{ option.label }}
      </SegmentOption>
    </Segment>
    <p :id="`${id}-route-hint`" class="text-14 text-muted" aria-live="polite">{{ routeHint }}</p>
  </div>

  <DateRangeField
    v-model:start-date="startDate"
    v-model:end-date="endDate"
    v-model:choosing="choosingDates"
    :today="today"
    :departed="departed"
    :error="dateError"
  />
</template>
