import { ref } from 'vue'

type InstallPlatform = 'standalone' | 'kakaotalk' | 'ios' | 'android' | 'other'

/** 이 기기에서 설치 안내를 이미 띄웠는지. 브라우저마다 따로 기억한다. */
const SEEN_KEY = 'naneozim:install-guide-seen'

/** 홈 화면 아이콘으로 열었는지. iOS는 `navigator.standalone`으로도 알린다. */
export function isStandalone(): boolean {
  return (
    ('standalone' in navigator && navigator.standalone === true) ||
    window.matchMedia?.('(display-mode: standalone)').matches === true
  )
}

/** 어떤 설치 안내를 보일지. 카카오톡 안에서는 홈 화면에 추가할 수 없어 기기보다 먼저 본다. */
export function installPlatform(): InstallPlatform {
  const { userAgent, maxTouchPoints } = navigator
  if (isStandalone()) return 'standalone'
  if (/KAKAOTALK/i.test(userAgent)) return 'kakaotalk'
  // iPad의 Safari는 Mac으로 알린다. 터치가 되는 Mac은 없으므로 그것으로 가른다.
  if (/iPhone|iPad|iPod/.test(userAgent) || (/Macintosh/.test(userAgent) && maxTouchPoints > 1))
    return 'ios'
  return /Android/.test(userAgent) ? 'android' : 'other'
}

/** 처음이면 봤다고 기억하고 true. 기억할 수 없으면 만들거나 참여할 때마다 뜨므로 띄우지 않는다. */
function firstTime(): boolean {
  try {
    if (localStorage.getItem(SEEN_KEY) !== null) return false
    localStorage.setItem(SEEN_KEY, '1')
    return true
  } catch {
    return false
  }
}

/**
 * 여행방을 만들거나 참여한 뒤 한 번 띄우는 설치 안내(#348). `offer`를 부르면 휴대폰에서 처음일 때만 연다.
 * 이미 홈 화면에서 열었거나 컴퓨터면 띄우지 않는다. 다시 보는 곳은 서비스 안내다.
 */
export function useInstallGuide() {
  const platform = installPlatform()
  const open = ref(false)
  function offer() {
    if (platform !== 'standalone' && platform !== 'other' && firstTime()) open.value = true
  }
  return { kakaotalk: platform === 'kakaotalk', open, offer }
}
