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
  const cameraHelp = ref(false)
  let selection = 0
  function clear() {
    selection++
    cameraHelp.value = false
    if (preview.value) URL.revokeObjectURL(preview.value)
    preview.value = ''
    image = undefined
  }
  onScopeDispose(() => {
    controller.abort()
    clear()
  })
  function pick(input: HTMLInputElement | null) {
    selection++
    cameraHelp.value = false
    try {
      input?.click()
    } catch {
      if (input?.hasAttribute('capture')) cameraHelp.value = true
      else error.value = '갤러리를 열지 못했어요. 다시 시도해 주세요.'
    }
  }
  // 촬영을 거절해도 브라우저는 취소나 빈 파일 목록을 보낼 수 있다.
  async function cancel(event: Event) {
    const input = event.target as HTMLInputElement
    const current = ++selection
    if (!input.hasAttribute('capture')) return onCancel()
    let granted = false
    try {
      const permission = await navigator.permissions?.query({ name: 'camera' })
      granted = permission?.state === 'granted'
    } catch {
      // 카메라 권한 조회를 지원하지 않아도 갤러리는 쓸 수 있다.
    }
    if (signal.aborted || current !== selection) return
    if (granted) onCancel()
    else cameraHelp.value = true
  }
  async function select(event: Event) {
    const input = event.target as HTMLInputElement
    const file = input.files?.[0]
    input.value = ''
    if (!file) return cancel(event)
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
  return {
    signal,
    preview,
    busy,
    error,
    cameraHelp,
    clear,
    pick,
    cancel,
    select,
    getPhoto: () => image,
  }
}
