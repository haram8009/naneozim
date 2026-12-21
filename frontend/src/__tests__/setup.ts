import { afterAll, afterEach, beforeAll, vi } from 'vitest'

// 라우터는 화면을 지연 로딩한다. 처음 이동하는 테스트가 화면 모듈 변환 시간을 떠안아
// 부하가 높을 때 제한 시간을 넘기므로, 테스트를 시작하기 전에 모두 불러 변환해 둔다(#177).
// 라우트 화면을 pages/·layouts/ 밖이나 하위 폴더에 두면 아래 glob에 더한다.
// 불러 둔 모듈은 비운다. 남겨 두면 테스트 파일의 vi.mock이 화면의 의존 모듈에 닿지 않는다.
const routeScreens = import.meta.glob(['../pages/*.vue', '../layouts/*.vue'])
await Promise.all(Object.values(routeScreens).map((load) => load()))
vi.resetModules()

// 테스트 파일과 같은 MSW 서버를 쓰도록 모듈을 비운 뒤에 불러온다.
const { server } = await import('../mocks/server')
const { resetMockState } = await import('../mocks/handlers')

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }))
afterEach(() => {
  server.resetHandlers()
  resetMockState()
})
afterAll(() => server.close())
