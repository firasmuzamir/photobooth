import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError, capture, getPosition, joinQueue, leaveQueue } from './api'
import { usePhotoSocket } from './usePhotoSocket'

/**
 * The guest's phone. Walks one person through the booth:
 *
 *   joining -> waiting -> ready -> countdown -> capturing -> done -> finished
 *
 * The guest's ticket IS their session: hold the front of the queue and the
 * booth is yours. That is why there is no separate "claim" step — joining the
 * queue when nobody is ahead puts you straight into `ready`.
 *
 * There is no live preview by design, so the countdown is the only cue the
 * guest gets before the shutter fires — it has to be big and unmissable.
 */
const COUNTDOWN_FROM = 3

/**
 * How long a guest may admire their cover before the booth is handed on.
 * Without this, one person walking away mid-download stalls the whole queue.
 */
const AUTO_RELEASE_SECONDS = 20

/** Doubles as the server-side heartbeat that keeps our place in the queue. */
const POLL_INTERVAL_MS = 2000

/** Phases where we still hold a ticket and must keep polling. */
const ACTIVE_PHASES = new Set(['waiting', 'ready', 'countdown', 'capturing', 'done'])

export default function GuestView() {
  const [phase, setPhase] = useState('joining')
  const [ticket, setTicket] = useState(null)
  const [ahead, setAhead] = useState(0)
  const [count, setCount] = useState(COUNTDOWN_FROM)
  const [photo, setPhoto] = useState(null)
  const [secondsLeft, setSecondsLeft] = useState(null)
  const [error, setError] = useState(null)

  // Ignore photos that arrive when this phone isn't the one waiting for them
  // (e.g. the tail end of the previous guest's session).
  const awaitingPhoto = useRef(false)

  // Timers and the polling loop read these; the state values they captured in
  // a closure would be stale by the time they fire.
  const ticketRef = useRef(null)
  ticketRef.current = ticket
  const phaseRef = useRef(phase)
  phaseRef.current = phase

  usePhotoSocket(
    useCallback((message) => {
      if (!awaitingPhoto.current) return
      awaitingPhoto.current = false
      setPhoto(message)
      setSecondsLeft(AUTO_RELEASE_SECONDS)
      setPhase('done')
    }, []),
  )

  const join = useCallback(async () => {
    setError(null)
    setPhase('joining')
    try {
      const position = await joinQueue()
      setTicket(position.ticket)
      setAhead(position.ahead)
      setPhase(position.yourTurn ? 'ready' : 'waiting')
    } catch (e) {
      setError(e.message)
      setPhase('error')
    }
  }, [])

  useEffect(() => {
    join()
  }, [join])

  // One loop does double duty: it tells us when we reach the front, and it is
  // the heartbeat proving to the server that this phone is still here.
  useEffect(() => {
    if (!ACTIVE_PHASES.has(phase) || !ticket) return

    const timer = setInterval(async () => {
      try {
        const position = await getPosition(ticketRef.current)
        setAhead(position.ahead)
        // Only promote from `waiting`. Never drag a guest who is mid-countdown
        // or looking at their photo back to the start.
        if (position.yourTurn && phaseRef.current === 'waiting') {
          setPhase('ready')
        }
      } catch (e) {
        if (e instanceof ApiError && e.status === 404) {
          // We were dropped (lost the network for too long). Quietly rejoin
          // rather than sit on a dead ticket forever.
          if (phaseRef.current === 'waiting' || phaseRef.current === 'ready') {
            join()
          }
        }
        /* any other blip: just try again next tick */
      }
    }, POLL_INTERVAL_MS)

    return () => clearInterval(timer)
  }, [phase, ticket, join])

  // The countdown itself, then fire.
  useEffect(() => {
    if (phase !== 'countdown') return

    if (count <= 0) {
      awaitingPhoto.current = true
      setPhase('capturing')
      capture(ticketRef.current).catch((e) => {
        awaitingPhoto.current = false
        setError(e.message)
        setPhase('error')
      })
      return
    }

    const timer = setTimeout(() => setCount((c) => c - 1), 1000)
    return () => clearTimeout(timer)
  }, [phase, count])

  /**
   * Give up our place so the next guest moves up. Deliberately does NOT rejoin:
   * tapping "I'm done" used to release and immediately re-claim, so the same
   * phone bounced back to "Take Photo" and the queue never advanced.
   */
  const endSession = useCallback(async () => {
    const held = ticketRef.current
    setSecondsLeft(null)
    setTicket(null)
    setPhase('finished')
    if (held) {
      try {
        await leaveQueue(held)
      } catch {
        /* already dropped server-side — the queue moves on regardless */
      }
    }
  }, [])

  // Tick down to the automatic hand-off.
  useEffect(() => {
    if (phase !== 'done' || secondsLeft === null) return
    if (secondsLeft <= 0) {
      endSession()
      return
    }
    const timer = setTimeout(() => setSecondsLeft((s) => s - 1), 1000)
    return () => clearTimeout(timer)
  }, [phase, secondsLeft, endSession])

  const startCountdown = () => {
    setCount(COUNTDOWN_FROM)
    setPhase('countdown')
  }

  const downloadHref = photo ? `${photo.imageUrl}/download` : undefined

  return (
    <div className="guest">
      {phase === 'joining' && <Centered kicker="Photobooth" title="Getting ready…" />}

      {phase === 'waiting' && (
        <div className="stack">
          <p className="kicker">Please wait</p>
          <span className="queue-number">{ahead}</span>
          <h1 className="display">
            {ahead === 1 ? '1 guest ahead of you' : `${ahead} guests ahead of you`}
          </h1>
          <p className="body">
            You'll move up automatically — just keep this page open.
          </p>
        </div>
      )}

      {phase === 'ready' && (
        <div className="stack">
          <p className="kicker">You're up</p>
          <h1 className="display">Ready for your cover shot?</h1>
          <p className="body">
            Tap below, then look at the camera. You'll get a {COUNTDOWN_FROM}-second countdown.
          </p>
          <button className="cta" onClick={startCountdown}>
            Take Photo
          </button>
        </div>
      )}

      {phase === 'countdown' && (
        <div className="countdown">
          {/* key= restarts the CSS animation on every tick */}
          <span key={count} className="count">
            {count}
          </span>
          <p className="body">Look at the camera!</p>
        </div>
      )}

      {phase === 'capturing' && (
        <Centered kicker="Got it" title="Developing your cover…" body="This takes a second." spinner />
      )}

      {phase === 'done' && photo && (
        <div className="stack">
          <p className="kicker">Hot off the press</p>
          <img className="result" src={photo.imageUrl} alt="Your magazine cover" />
          <a className="cta" href={downloadHref} download>
            Download
          </a>
          <button className="ghost" onClick={endSession}>
            I'm done — next guest
          </button>
          <p className="note">
            Booth passes to the next guest in {secondsLeft}s · your photo stays on this page
          </p>
        </div>
      )}

      {phase === 'finished' && (
        <div className="stack">
          <p className="kicker">All done — thanks!</p>
          {photo && <img className="result" src={photo.imageUrl} alt="Your magazine cover" />}
          {photo && (
            <a className="cta" href={downloadHref} download>
              Download
            </a>
          )}
          <p className="note">
            The booth is free for the next guest. Your photo stays here — download it any time.
          </p>
        </div>
      )}

      {phase === 'error' && (
        <div className="stack">
          <p className="kicker error">Something went wrong</p>
          <h1 className="display">{error}</h1>
          <button className="cta" onClick={join}>
            Try again
          </button>
        </div>
      )}
    </div>
  )
}

function Centered({ kicker, title, body, spinner }) {
  return (
    <div className="stack">
      <p className="kicker">{kicker}</p>
      <h1 className="display">{title}</h1>
      {body && <p className="body">{body}</p>}
      {spinner && <div className="spinner" aria-hidden="true" />}
    </div>
  )
}
