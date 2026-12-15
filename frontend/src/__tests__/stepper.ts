import type { VueWrapper } from '@vue/test-utils'

/** 묶음 이름(aria-labelledby가 가리키는 글자)이 `label`인 Stepper. 없으면 undefined. */
export function findStepper(w: VueWrapper, label = '수량') {
  return w.findAll('[role="group"]').find((group) => {
    const id = group.attributes('aria-labelledby')
    return id !== undefined && w.find(`[id="${id}"]`).text() === label
  })
}

function stepper(w: VueWrapper, label: string) {
  const group = findStepper(w, label)
  if (!group) throw new Error(`'${label}' 스테퍼가 없다.`)
  return group
}

/** 스테퍼 가운데의 수(글자). */
export function stepperValue(w: VueWrapper, label = '수량') {
  return stepper(w, label).get('output').text()
}

/** 사람이 하듯 하나 늘리기·줄이기를 눌러 스테퍼를 `target`으로 맞춘다. */
export async function setStepper(w: VueWrapper, target: number, label = '수량') {
  for (;;) {
    const current = Number(stepperValue(w, label))
    if (current === target) return
    const name = current < target ? '하나 늘리기' : '하나 줄이기'
    await stepper(w, label).get(`button[aria-label="${name}"]`).trigger('click')
  }
}
