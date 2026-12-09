import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'

export const mockMe = { lastTripId: null } satisfies components['schemas']['MeResponse']

export const handlers = [http.get('*/api/me', () => HttpResponse.json(mockMe))]
