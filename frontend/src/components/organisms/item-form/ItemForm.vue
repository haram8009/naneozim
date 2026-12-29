<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue'
import type { components } from '@/api/schema'
import { Chip, ChipGroup } from '@/components/molecules/chip-group'
import { Field, FieldHint, FieldInput, FieldLabel } from '@/components/molecules/field'
import { Stepper } from '@/components/molecules/stepper'
import { formatG, gramsFromInput } from '@/utils/format'
import { isValidItemName, type ItemFormValue } from '@/utils/itemForm'

/** 화면들이 ItemForm과 함께 가져다 쓰도록 다시 내보낸다. 정의는 utils/itemForm. */
export type { ItemFormValue }

type Item = components['schemas']['ItemResponse']

/**
 * 짐 추가·수정의 이름·수량·무게·분류·위치 칸(Figma 내 짐 수정 1386:7143 · 1386:7218).
 * 공개(S17)는 내 짐 추가·수정 화면이 이 칸들 아래에 둔다. 반입 안내는 `location` 슬롯으로 위치 칸 바로 아래에, 이름 확인은 `name` 슬롯으로 이름 칸 아래에 받는다.
 * 무게 칸은 g로 받고 칸 안에 'g'·'예상'(weightEstimated)을 둔다(정책 3-A 8, Figma 1453:8118). 내 짐(shared가 아님)은 제목이 '무게 (1개)'이고 아래 '합계 N g',
 * 위치 칸 아래 '몸에 지니는 짐은 수하물 무게에서 빠져요.'를 둔다(Figma 1122:9111 · 1386:7143, S19).
 * categories가 비면 분류 칸을 두지 않는다. shared는 공용 짐 추가·수정(Figma 1114:14377 · 1122:7344):
 * 이름 칸 제목이 '무엇을 가져가나요?', 무게 칸 제목이 '무게'이고 수량 칸과 합계가 없다(log 12/10 '공용 짐 수량'). '몸에 지님'은
 * 위치가 이미 몸에 지님인 짐에만 보이고, 한 번 보이면 다른 칸을 골라도 남는다(log 12/10 '공용 짐 위치').
 */
const props = defineProps<{
  categories: Item['category'][]
  nameHint?: string[]
  shared?: boolean
  /** 무게 칸의 값이 예상 무게면 '예상'을 붙인다 */
  weightEstimated?: boolean
  /** 이름을 분석하는 중. 무게 칸에 '확인 중…'을 보인다(Figma 1453:8161) */
  analyzing?: boolean
  /** 이름 칸을 빨간 테두리로 보인다(분석 실패, Figma 1453:8340) */
  nameInvalid?: boolean
  /** 반입할 수 없는 위치. 고를 수는 있고 흐린 글자로 나눠 보인다(Figma 1453:8293) */
  blockedLocations?: NonNullable<Item['location']>[]
  /** 위험 품목이라 위치를 골라야 한다. 위치 칸 아래에 알린다(S10, #803) */
  locationNeeded?: boolean
  /** 합산 수량이 한도를 넘었을 때 수량 칸 아래에 두는 줄(Figma 1471:58860) */
  quantityHint?: string[]
}>()
/** 이름 입력을 마쳤다(칸을 떠나거나 Enter). 한글을 조합하는 Enter는 세지 않는다. */
const emit = defineEmits<{ nameDone: [] }>()
function onNameEnter(event: KeyboardEvent) {
  if (!event.isComposing) emit('nameDone')
}
const form = defineModel<ItemFormValue>({ required: true })

const categoryLabel: Record<Item['category'], string> = {
  SHARED: '공용',
  REQUIRED: '필수',
  PERSONAL: '개인',
}
const allLocations: { value: NonNullable<Item['location']>; label: string }[] = [
  { value: 'CABIN', label: '기내' },
  { value: 'CHECKED', label: '위탁' },
  { value: 'ON_BODY', label: '몸에 지님' },
]
const showOnBody = ref(!props.shared)
watch(
  () => form.value.location,
  (location) => {
    if (location === 'ON_BODY') showOnBody.value = true
  },
  { immediate: true },
)
/** 적은 이름이 공백뿐인지(20자는 칸이 막는다). 아직 비어 있는 칸은 알리지 않는다(log 12/23 '짐 이름 칸의 잘못된 값'). */
const nameUnusable = computed(() => form.value.name !== '' && !isValidItemName(form.value.name))
const weightG = computed(() => gramsFromInput(form.value.weightText))
/** g 정수가 아닌 값을 적었는지. 저장 버튼이 잠기는 이유라 칸 아래에 알린다(log 12/23 '무게 칸의 잘못된 값'). */
const weightInvalid = computed(() => Number.isNaN(weightG.value))
/** 무게 × 수량. 무게가 비었거나 맞지 않으면 null. */
const totalG = computed(() =>
  weightG.value === null || weightInvalid.value ? null : weightG.value * form.value.quantity,
)

const locations = computed(() =>
  showOnBody.value ? allLocations : allLocations.filter(({ value }) => value !== 'ON_BODY'),
)

const weightField = useTemplateRef<HTMLElement>('weight-field')
const nameField = useTemplateRef<InstanceType<typeof Field>>('name-field')
defineExpose({
  focusName: () => nameField.value?.$el.querySelector('input')?.focus(),
  focusWeight: () => weightField.value?.querySelector('input')?.focus(),
})
</script>

<template>
  <div class="flex flex-col gap-6">
    <Field ref="name-field">
      <FieldLabel>{{ props.shared ? '무엇을 가져가나요?' : '무엇을 챙기나요?' }}</FieldLabel>
      <FieldInput
        v-model="form.name"
        maxlength="20"
        autocomplete="off"
        :aria-invalid="props.nameInvalid || nameUnusable || undefined"
        @blur="emit('nameDone')"
        @keydown.enter="onNameEnter"
      />
      <!-- 알림 자리는 무게 칸처럼 늘 둔다. -->
      <div aria-live="polite" class="contents">
        <FieldHint v-if="nameUnusable" error class="break-keep">
          이름을 1~20자로 적어 주세요
        </FieldHint>
      </div>
      <slot name="name" />
      <FieldHint v-if="props.nameHint && !nameUnusable">
        <template v-for="(line, index) in props.nameHint" :key="line">
          <br v-if="index > 0" />{{ line }}
        </template>
      </FieldHint>
    </Field>
    <div class="flex gap-3">
      <Field class="min-w-0 flex-1">
        <FieldLabel
          >{{ props.shared ? '무게' : '무게 (1개)' }}<span class="sr-only"> g</span></FieldLabel
        >
        <div ref="weight-field" class="relative">
          <FieldInput
            v-model="form.weightText"
            inputmode="numeric"
            :placeholder="props.analyzing ? '확인 중…' : '직접 입력'"
            autocomplete="off"
            :aria-invalid="weightInvalid || undefined"
            :class="props.weightEstimated ? 'pr-24' : 'pr-12'"
          />
          <span
            aria-hidden="true"
            class="pointer-events-none absolute inset-y-0 right-3 flex items-center gap-2 text-16 text-ink-2"
          >
            g
            <span
              v-if="props.weightEstimated"
              class="rounded-pill bg-surface px-2 py-0.5 text-12 font-bold text-ink-2"
            >
              예상
            </span>
          </span>
        </div>
        <!-- 알림 자리는 늘 둔다. 글과 함께 생기면 낭독기가 읽지 않을 수 있다. 빈 자리가 간격을 만들지 않게 contents로 둔다. -->
        <div aria-live="polite" class="contents">
          <FieldHint v-if="weightInvalid" error class="break-keep">
            g 단위 숫자만 넣어 주세요
          </FieldHint>
        </div>
        <FieldHint v-if="!props.shared && totalG !== null">
          합계 {{ formatG(totalG)
          }}<span v-if="props.weightEstimated" class="sr-only"> · 예상 무게</span>
        </FieldHint>
      </Field>
      <Stepper v-if="!props.shared" v-model="form.quantity" label="수량" />
    </div>
    <!-- 무게·수량 줄에 붙여 보인다. 알림 자리는 늘 두고, 비면 간격을 만들지 않는다. -->
    <div v-if="!props.shared" aria-live="polite" class="contents">
      <div v-if="props.quantityHint" class="-mt-4 text-14 break-keep text-warn-ink">
        <p v-for="line in props.quantityHint" :key="line">{{ line }}</p>
      </div>
    </div>
    <ChipGroup v-if="props.categories.length > 0" v-model="form.category" legend="어떤 짐인가요?">
      <Chip v-for="category in props.categories" :key="category" :value="category">
        {{ categoryLabel[category] }}
      </Chip>
    </ChipGroup>
    <div class="flex flex-col">
      <ChipGroup v-model="form.location" legend="어디에 넣나요?">
        <Chip v-for="location in locations" :key="location.value" :value="location.value">
          <span v-if="props.blockedLocations?.includes(location.value)" class="opacity-80"
            >{{ location.label }}<span class="sr-only"> (넣을 수 없음)</span></span
          >
          <template v-else>{{ location.label }}</template>
        </Chip>
      </ChipGroup>
      <!-- 알림 자리는 무게 칸처럼 늘 둔다. 문구는 내 짐 줄과 같다(log 12/13). -->
      <div aria-live="polite" class="contents">
        <p v-if="props.locationNeeded" class="mt-3 text-12 text-danger">
          어디에 넣을지 골라 주세요
        </p>
      </div>
      <slot name="location" />
      <p v-if="!props.shared" class="mt-3 text-14 text-muted">
        몸에 지니는 짐은 수하물 무게에서 빠져요.
      </p>
    </div>
  </div>
</template>
