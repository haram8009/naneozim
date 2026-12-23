import type { Meta, StoryObj } from '@storybook/vue3-vite'
import type { Middleware } from 'openapi-fetch'
import { api } from '@/api/client'
import type { components } from '@/api/schema'
import CatalogSearchSheet from './CatalogSearchSheet.vue'

const items: components['schemas']['CatalogSearchItem'][] = [
  { catalogItemId: 2251, name: '휴대폰 충전기', matchedAlias: '충전기', unitWeightG: 100 },
  { catalogItemId: 2651, name: '노트북 충전기', matchedAlias: null, unitWeightG: 300 },
]

const meta = {
  title: 'Organisms/CatalogSearchSheet',
  component: CatalogSearchSheet,
  args: { name: '여행용 충전기' },
  beforeEach({ parameters }) {
    let fail = parameters.catalogState === 'failed'
    const mock: Middleware = {
      onRequest({ request, schemaPath }) {
        if (schemaPath !== '/catalog/items') return
        const query = new URL(request.url).searchParams.get('q') ?? ''
        if (parameters.catalogState === 'loading' && query === '충전기') {
          return new Promise<void>((resolve) =>
            request.signal.addEventListener('abort', () => resolve(), { once: true }),
          )
        }
        if (fail) {
          fail = false
          return Response.json(
            { code: 'INTERNAL_ERROR', message: '연결을 확인하고 다시 시도해 주세요.' },
            { status: 500 },
          )
        }
        return Response.json({ items: items.filter((item) => item.name.includes(query)) })
      },
    }
    api.use(mock)
    return () => api.eject(mock)
  },
} satisfies Meta<typeof CatalogSearchSheet>

export default meta
type Story = StoryObj<typeof meta>
export const Default: Story = {}
export const Results: Story = { args: { initialQuery: '충전기' } }
export const KeepsDetail: Story = { args: { initialQuery: '충전기', name: '충전기 65W' } }
export const Loading: Story = { args: Results.args, parameters: { catalogState: 'loading' } }
export const Empty: Story = { args: { initialQuery: '여행용 충전기' } }
export const Failed: Story = { args: Results.args, parameters: { catalogState: 'failed' } }
