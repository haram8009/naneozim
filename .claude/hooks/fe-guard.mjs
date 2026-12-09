#!/usr/bin/env node
// PreToolUse 가드(프론트): 도구가 잡을 수 있는 프론트 컨벤션 위반을 막는다.
// 공통 규칙(main push, .env, 비밀)은 be-guard.py가 맡는다. 여기에는 frontend/ 규칙만 둔다.
// 막으면 exit 2와 stderr 메시지. 판단할 수 없으면 막지 않는다(exit 0).
import { readFileSync } from 'node:fs'
import path from 'node:path'

function block(msg) {
  process.stderr.write(`[fe-guard] ${msg}\n`)
  process.exit(2)
}

// 직접 고치지 않는 파일: 경로 끝 → 다시 만드는 방법
const GENERATED = [
  ['frontend/src/api/schema.d.ts', 'openapi.yaml에서 생성한 타입이다. 명세를 고친 뒤 `pnpm api:generate`로 다시 만든다 (컨벤션 5장).'],
  ['frontend/public/mockServiceWorker.js', 'MSW가 만든 워커다. MSW를 올렸으면 `pnpm exec msw init public --save`로 다시 만든다 (frontend/README).'],
  ['frontend/pnpm-lock.yaml', '잠금 파일은 `pnpm add`·`pnpm install`로만 바꾼다 (frontend/README).'],
]
const FOREIGN_LOCKS = ['package-lock.json', 'yarn.lock', 'npm-shrinkwrap.json']

// 화면 코드에서 색·간격을 직접 쓰는 것 (컨벤션 6장: Tailwind 테마 토큰만)
const ARBITRARY_VALUE = /[\w:-]+-\[(?:#[0-9a-fA-F]{3,8}|(?:rgba?|hsla?|oklch|oklab|lab|lch|color-mix)\(|-?\d*\.?\d+(?:px|rem|em)\])/
const RAW_HEX = /(?<![\w&/-])#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3,4})\b/
const RAW_COLOR_FN = /(?<![\w-])(?:rgba?|hsla?|oklch)\(\s*\d/

function stripComments(text) {
  return text
    .replace(/<!--[\s\S]*?-->/g, '')
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/(^|[^:'"`])\/\/.*$/gm, '$1')
}

function isScreenCode(norm) {
  if (!/\/frontend\/src\//.test(norm)) return false
  if (!/\.(vue|ts|tsx)$/.test(norm)) return false
  if (/\/__tests__\/|\/mocks\/|\.spec\.ts$|\.test\.ts$|\.d\.ts$/.test(norm)) return false
  return true
}

function checkEdit(absPath, added) {
  const norm = absPath.replace(/\\/g, '/')
  for (const [suffix, why] of GENERATED) {
    if (norm.endsWith('/' + suffix)) block(`${suffix}는 직접 고치지 않는다. ${why}`)
  }
  if (/\/frontend\//.test(norm) && FOREIGN_LOCKS.includes(path.basename(norm))) {
    block(`${path.basename(norm)}는 만들지 않는다. 프론트는 pnpm만 쓰고 pnpm-lock.yaml을 커밋한다 (frontend/README).`)
  }
  if (isScreenCode(norm) && added) {
    const text = stripComments(added)
    const hit = text.match(ARBITRARY_VALUE) || text.match(RAW_HEX) || text.match(RAW_COLOR_FN)
    if (hit) {
      block(
        `'${hit[0]}': 색·간격 값을 화면 코드에 직접 쓰지 않는다 (컨벤션 6장). ` +
          `Figma 변수에 맞는 토큰을 src/assets/main.css의 @theme에 두고 그 클래스를 쓴다. ` +
          `토큰이 아직 없으면 먼저 토큰을 더한다.`,
      )
    }
  }
}

function checkBash(cmd) {
  // npm·yarn으로 의존성을 바꾸면 다른 잠금 파일이 생긴다. 전역 설치(pnpm 설치 등)는 둔다.
  const npm = /\bnpm\s+(?:install|i|add|ci|uninstall|remove|rm|update|up)\b(?![^;&|]*\s(?:-g|--global)\b)/
  const yarn = /\byarn\s+(?:add|install|remove|upgrade)\b|(?:^|[;&|]\s*)yarn\s*(?:$|[;&|])/
  if (npm.test(cmd) || yarn.test(cmd)) {
    block('프론트 의존성은 pnpm으로만 바꾼다: `pnpm add <패키지>`, 개발 의존성은 `pnpm add -D` (frontend/README).')
  }
}

function main() {
  let data
  try {
    data = JSON.parse(readFileSync(0, 'utf8'))
  } catch {
    process.exit(0)
  }
  const tool = data.tool_name || ''
  const input = data.tool_input || {}
  const cwd = data.cwd || process.cwd()

  if (tool === 'Edit' || tool === 'Write' || tool === 'MultiEdit') {
    const file = input.file_path
    if (!file) process.exit(0)
    let added = ''
    if (tool === 'Write') added = input.content || ''
    else if (tool === 'Edit') added = input.new_string || ''
    else added = (input.edits || []).map((e) => e.new_string || '').join('\n')
    checkEdit(path.resolve(cwd, file), added)
  } else if (tool === 'Bash' || tool === 'PowerShell') {
    checkBash(input.command || '')
  }
  process.exit(0)
}

main()
