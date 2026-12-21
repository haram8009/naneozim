import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import CatalogCandidateSheet from './CatalogCandidateSheet.vue'

const candidates = [
  { catalogItemId: 2301, name: '보조배터리' },
  { catalogItemId: 2302, name: '카메라 배터리' },
]

let wrapper: VueWrapper | undefined
afterEach(() => wrapper?.unmount())

function sheet(name = '배터리', keepsDetail = false, chosenId?: number) {
  wrapper = mount(CatalogCandidateSheet, {
    props: { name, candidates, keepsDetail, chosenId },
    attachTo: document.body,
  })
  return wrapper
}

function radio(w: VueWrapper, label: string) {
  return w
    .findAll('label')
    .find((l) => l.text() === label)!
    .get<HTMLInputElement>('input')
}

function button(w: VueWrapper, text: string) {
  return w.findAll('button').find((b) => b.text() === text)!
}

const renameBox = (w: VueWrapper) => w.find('input[type="checkbox"]')

describe('후보 고르기 시트', () => {
  it('이름으로 묻고 후보 뒤에 잘 모르겠어요를 두며 첫 후보를 골라 둔다', () => {
    const w = sheet()
    expect(w.get('h2').text()).toBe('어떤 배터리인가요?')
    expect(
      w.findAll('input[type="radio"]').map((r) => r.element.parentElement!.textContent),
    ).toEqual(['보조배터리', '카메라 배터리', '잘 모르겠어요'])
    expect(radio(w, '보조배터리').element.checked).toBe(true)
    expect(document.activeElement).toBe(radio(w, '보조배터리').element)
  })

  it('전에 고른 후보가 있으면 그 후보를 골라 두고 포커스를 둔다', () => {
    const w = sheet('배터리', false, 2302)
    expect(radio(w, '카메라 배터리').element.checked).toBe(true)
    expect(document.activeElement).toBe(radio(w, '카메라 배터리').element)
  })

  it('전에 고른 후보가 지금 후보에 없으면 첫 후보를 골라 둔다', () => {
    const w = sheet('배터리', false, 9999)
    expect(radio(w, '보조배터리').element.checked).toBe(true)
  })

  it('이름 바꾸기는 기본으로 꺼 두고 고른 후보 이름으로 묻는다', async () => {
    const w = sheet()
    expect(renameBox(w).attributes('aria-label')).toBe("이름도 '보조배터리'로 바꾸기")
    expect((renameBox(w).element as HTMLInputElement).checked).toBe(false)
    await radio(w, '카메라 배터리').setValue(true)
    expect(renameBox(w).attributes('aria-label')).toBe("이름도 '카메라 배터리'로 바꾸기")
  })

  it('이름 바꾸기 글자를 눌러도 체크가 바뀐다', async () => {
    const w = sheet()
    await w
      .findAll('span')
      .find((span) => span.text() === "이름도 '보조배터리'로 바꾸기")!
      .trigger('click')
    expect((renameBox(w).element as HTMLInputElement).checked).toBe(true)
  })

  it('이 품목으로 확인을 누르면 고른 후보와 이름 바꾸기 동의를 알린다', async () => {
    const w = sheet()
    await button(w, '이 품목으로 확인').trigger('click')
    await renameBox(w).setValue(true)
    await button(w, '이 품목으로 확인').trigger('click')
    expect(w.emitted('confirm')).toEqual([
      [{ candidate: candidates[0], rename: false }],
      [{ candidate: candidates[0], rename: true }],
    ])
  })

  it('잘 모르겠어요를 고르면 이름 바꾸기를 숨기고 후보 없이 알린다', async () => {
    const w = sheet()
    await renameBox(w).setValue(true)
    await radio(w, '잘 모르겠어요').setValue(true)
    expect(renameBox(w).exists()).toBe(false)
    await button(w, '이 품목으로 확인').trigger('click')
    expect(w.emitted('confirm')).toEqual([[{ candidate: null, rename: false }]])
  })

  it('NT105 숫자가 있는 이름은 물건으로 묻고 이름 바꾸기를 묻지 않는다', async () => {
    const w = sheet('샤오미 배터리 20000mAh', true)
    expect(w.get('h2').text()).toBe('어떤 물건인가요?')
    expect(renameBox(w).exists()).toBe(false)
    await button(w, '이 품목으로 확인').trigger('click')
    expect(w.emitted('confirm')).toEqual([[{ candidate: candidates[0], rename: false }]])
  })

  it('취소를 누르면 닫는다', async () => {
    const w = sheet()
    await button(w, '취소').trigger('click')
    expect(w.emitted('close')).toHaveLength(1)
  })
})
