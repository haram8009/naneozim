import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import type { components } from '@/api/schema'
import { handlers } from './handlers'

export const server = setupServer(
  ...handlers,
  http.get('*/api/me/favorite-items', () =>
    HttpResponse.json({ items: [] } satisfies components['schemas']['FavoriteItemsResponse']),
  ),
  http.get('*/api/me/recommendation-exclusions', () =>
    HttpResponse.json({
      items: [],
    } satisfies components['schemas']['RecommendationExclusionsResponse']),
  ),
)
