import { http, HttpResponse } from 'msw'
import { server } from '@/mocks/server'
import { configureBeta, setBetaConsent } from '@/utils/betaEvents'

export function collectEvents(allow = true, payloads: unknown[] = []) {
  configureBeta('phc_fixture')
  setBetaConsent(allow)
  const events: string[] = []
  server.use(
    http.post('https://us.i.posthog.com/i/v0/e/', async ({ request }) => {
      const body = (await request.json()) as { event: string; properties: object }
      events.push(body.event)
      payloads.push(body)
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return events
}
