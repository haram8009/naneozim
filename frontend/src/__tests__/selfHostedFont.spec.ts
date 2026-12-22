import { mkdtempSync, readdirSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { build } from 'vite'
import { afterAll, beforeAll, describe, expect, it } from 'vitest'

// 로그인하거나 처리방침을 보기 전에 방문자의 IP가 다른 회사 서버로 가지 않게 글꼴도 앱에서 내린다(#401)
const outDir = mkdtempSync(join(tmpdir(), 'naneozim-font-'))
const read = (path: string) => readFileSync(join(outDir, path), 'utf8')
let page: Document
let assets: string[]

beforeAll(async () => {
  const root = process.cwd()
  await build({
    root,
    configFile: join(root, 'vite.config.ts'),
    mode: 'production',
    logLevel: 'silent',
    build: { outDir },
  })
  page = new DOMParser().parseFromString(read('index.html'), 'text/html')
  assets = readdirSync(join(outDir, 'assets'))
}, 60_000)

afterAll(() => rmSync(outDir, { recursive: true, force: true }))

const fontCss = () =>
  assets
    .filter((file) => file.endsWith('.css'))
    .filter((file) => read(`assets/${file}`).includes('@font-face'))

describe('글꼴', () => {
  it('첫 화면이 다른 도메인의 파일을 부르지 않는다', () => {
    const urls = [...page.querySelectorAll('link[href], script[src]')].map(
      (el) => el.getAttribute('href') ?? el.getAttribute('src'),
    )
    expect(urls.filter((url) => /^(https?:)?\/\//.test(url!))).toEqual([])
    expect(read('index.html')).not.toContain('fonts.g')
  })

  it('쓰는 글꼴을 같은 주소의 파일로 내려 준다', () => {
    const files = fontCss()
    expect(files).toHaveLength(1)
    const css = read(`assets/${files[0]}`)
    const family = /--font-sans:\s*["']([^"']+)["']/.exec(
      readFileSync(join(process.cwd(), 'src/assets/main.css'), 'utf8'),
    )![1]
    const faces = css.match(/@font-face\s*\{[^}]*\}/g)!
    // 글자 범위마다 파일을 나눠 화면에 있는 글자의 파일만 받는다
    expect(faces.length).toBeGreaterThan(100)
    for (const face of faces) {
      expect(face).toContain(family)
      expect(face).toMatch(/font-display:\s*swap/)
      const file = /url\((?:\.\/|\/assets\/)([^)]+\.woff2)\)/.exec(face)?.[1]
      expect(assets).toContain(file)
    }
  })

  it('글꼴 CSS를 기다리지 않고 입구 화면을 그린다', () => {
    const blocking = [...page.querySelectorAll('link[rel="stylesheet"]')].map((el) =>
      el.getAttribute('href')!.replace('/assets/', ''),
    )
    expect(blocking).not.toContain(fontCss()[0])
    expect(blocking.length).toBeGreaterThan(0)
  })
})
