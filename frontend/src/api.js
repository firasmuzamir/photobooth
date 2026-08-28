/**
 * Thin wrapper over the booth REST API.
 *
 * All paths are relative: in development Vite proxies them to :8080, and in
 * production Spring serves this bundle from :8080 itself. Nothing here should
 * ever hardcode a host — the backend owns that (see LanUrlService).
 */

const TICKET_HEADER = 'X-Booth-Ticket'

export class ApiError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

async function request(path, { method = 'GET', ticket } = {}) {
  const response = await fetch(path, {
    method,
    headers: ticket ? { [TICKET_HEADER]: ticket } : {},
  })

  if (!response.ok) {
    // The backend returns { status, message } via GlobalExceptionHandler, but
    // fall back gracefully if something upstream (a proxy) returns plain text.
    let message = `Request failed (${response.status})`
    try {
      const body = await response.json()
      if (body?.message) message = body.message
    } catch {
      /* non-JSON error body — keep the generic message */
    }
    throw new ApiError(response.status, message)
  }

  // Read as text first. Several endpoints answer with an empty body (202 from
  // /capture, 204 from /leave), and calling response.json() on those throws
  // "Unexpected end of JSON input" — which previously surfaced to the guest as
  // a bogus error screen while their photo was still being developed.
  const text = await response.text()
  return text ? JSON.parse(text) : null
}

/** { url, qrDataUri } for the Kiosk's idle "scan to start" screen. */
export const getJoinInfo = () => request('/booth/join')

/** { busy, waiting } — booth-wide state, for screens with no ticket. */
export const getStatus = () => request('/booth/status')

/** Take a place in line → { ticket, ahead, yourTurn }. */
export const joinQueue = () => request('/booth/queue', { method: 'POST' })

/**
 * Heartbeat + position. Throws ApiError(404) once the server has dropped this
 * ticket, which is the signal to rejoin rather than wait forever.
 */
export const getPosition = (ticket) => request(`/booth/queue/${ticket}`)

/** Fires the shutter. Only valid at the front of the queue. */
export const capture = (ticket) => request('/booth/capture', { method: 'POST', ticket })

/** Give up your place so the next guest moves up. */
export const leaveQueue = (ticket) => request('/booth/leave', { method: 'POST', ticket })
