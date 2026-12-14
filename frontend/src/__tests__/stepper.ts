import type { VueWrapper } from '@vue/test-utils'

/** 이름표가 `label`인 Stepper 묶음. */
function stepper(w: VueWrapper, label: string) {
  const id = w
    .findAll('span')
    .find((s) => s.text() === label)
    ?.attributes('id')
  if (!id) throw new Error(`'${label}' 스테퍼가 없다.`)
  return w.get(`[role="group"][aria-labelledby="${id}"]`)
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
