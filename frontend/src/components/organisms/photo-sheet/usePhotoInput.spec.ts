import { expect, it, vi, onTestFinished } from 'vitest'
import { effectScope } from 'vue'
import { usePhotoInput } from './usePhotoInput'

it('지원하지 않는 사진은 미리보기를 만들지 않고 취소하면 목록으로 돌아간다', async () => {
  const close = vi.fn<() => void>()
  const scope = effectScope()
  const input = scope.run(() => usePhotoInput(close, vi.fn<() => void>()))!
  onTestFinished(() => scope.stop())
  const gallery = document.createElement('input')
  const select = (files: File[]) => {
    Object.defineProperty(gallery, 'files', { configurable: true, value: files })
    return input.select({ target: gallery } as unknown as Event)
  }
  await select([new File(['data'], 'test.gif', { type: 'image/gif' })])
  expect(input.error.value).toContain('JPEG')
  expect(input.getPhoto()).toBeUndefined()
  await select([])
  expect(close).toHaveBeenCalledOnce()
})

it('기기 방향대로 축소한 합성 사진만 남기고 시트를 닫으면 해제한다', async () => {
  const bitmap = { width: 3200, height: 1600, close: vi.fn<() => void>() }
  const decode = vi.fn<() => Promise<typeof bitmap>>(async () => bitmap)
  vi.stubGlobal('createImageBitmap', decode)
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:preview')
  const revoke = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
  const drawImage = vi.fn<CanvasRenderingContext2D['drawImage']>()
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
    drawImage,
  } as unknown as CanvasRenderingContext2D)
  const clean = new Blob(['clean'], { type: 'image/jpeg' })
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((cb) => cb(clean))
  onTestFinished(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })
  const scope = effectScope()
  const noop = () => undefined
  const input = scope.run(() => usePhotoInput(noop, noop))!
  const file = new File(['original'], 'secret.jpg', { type: 'image/jpeg' })
  await input.select({ target: { files: [file] } } as unknown as Event)
  expect(decode).toHaveBeenCalledWith(file, { imageOrientation: 'from-image' })
  expect(drawImage).toHaveBeenCalledWith(bitmap, 0, 0, 1600, 800)
  expect(bitmap.close).toHaveBeenCalled()
  expect(input.getPhoto()).toBe(clean)
  scope.stop()
  expect(input.getPhoto()).toBeUndefined()
  expect(input.signal.aborted).toBe(true)
  expect(revoke).toHaveBeenCalledWith('blob:preview')
})
