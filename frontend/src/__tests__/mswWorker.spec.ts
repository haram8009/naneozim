import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { build, createServer } from 'vite'
import { afterAll, describe, expect, it } from 'vitest'

// MSW 워커는 가짜 응답을 켠 개발 서버에서만 쓴다. 운영 빌드에 들어가면 쓰지 않는 파일이 공개 주소로 열린다(#217).
// vitest는 frontend/에서 돈다(vitest.config.ts의 root)
const root = process.cwd()
const configFile = join(root, 'vite.config.ts')
const outDir = mkdtempSync(join(tmpdir(), 'naneozim-build-'))

afterAll(() => rmSync(outDir, { recursive: true, force: true }))

describe('MSW 워커 파일', () => {
  it('운영 빌드 결과에 넣지 않는다', async () => {
    await build({ root, configFile, mode: 'production', logLevel: 'silent', build: { outDir } })

    expect(existsSync(join(outDir, 'index.html'))).toBe(true)
    expect(existsSync(join(outDir, 'mockServiceWorker.js'))).toBe(false)
  }, 60_000)

  it('가짜 응답 개발 서버는 사이트 맨 위 주소로 내려 준다', async () => {
    const server = await createServer({
      root,
      configFile,
      mode: 'mock',
      logLevel: 'silent',
      server: { port: 0, hmr: false },
    })
    try {
      await server.listen()
      const res = await fetch(new URL('/mockServiceWorker.js', server.resolvedUrls!.local[0]))

      expect(res.status).toBe(200)
      expect(res.headers.get('content-type')).toMatch(/javascript/)
      expect(await res.text()).toContain('Mock Service Worker')
    } finally {
      await server.close()
    }
  }, 60_000)
})
