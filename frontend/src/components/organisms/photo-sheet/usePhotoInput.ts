import { onScopeDispose, ref } from 'vue'

export async function prepare(file: File) {
  if (!['image/jpeg', 'image/png'].includes(file.type)) throw new Error()
  const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
  const canvas = document.createElement('canvas')
  try {
    const scale = Math.min(1, 1600 / Math.max(bitmap.width, bitmap.height))
    canvas.width = Math.max(1, Math.round(bitmap.width * scale))
    canvas.height = Math.max(1, Math.round(bitmap.height * scale))
    canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
  } finally {
    bitmap.close()
  }
  const image = await new Promise<Blob | null>((done) => canvas.toBlob(done, 'image/jpeg', 0.85))
  if (!image || image.size > 5 * 1024 * 1024) throw new Error()
  return image
}

export function usePhotoInput(onCancel: () => void, onReady: () => void) {
  const controller = new AbortController()
  const { signal } = controller
  const preview = ref('')
  let image: Blob | undefined
  const busy = ref('')
  const error = ref('')
  function clear() {
    if (preview.value) URL.revokeObjectURL(preview.value)
    preview.value = ''
    image = undefined
  }
  onScopeDispose(() => {
    controller.abort()
    clear()
  })
  function pick(input: HTMLInputElement | null) {
    try {
      input?.click()
    } catch {
      error.value = '카메라 권한을 확인하거나 갤러리에서 골라 주세요.'
    }
  }
  async function select(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file) return onCancel()
    clear()
    error.value = ''
    busy.value = '사진을 준비하고 있어요.'
    try {
      const photo = await prepare(file)
      if (signal.aborted) return
      onReady()
      image = photo
      preview.value = URL.createObjectURL(photo)
    } catch {
      error.value = '사진을 읽지 못했어요. JPEG 또는 PNG 사진을 골라 주세요.'
    } finally {
      busy.value = ''
    }
  }
  return { signal, preview, busy, error, clear, pick, select, getPhoto: () => image }
}
