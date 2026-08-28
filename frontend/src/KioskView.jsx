import { useEffect, useState } from 'react'
import { getJoinInfo } from './api'
import { usePhotoSocket } from './usePhotoSocket'

/**
 * The big screen next to the booth. It shows one thing only: a QR that sends a
 * phone to the Guest app.
 *
 * It deliberately does NOT react to captured photos. The finished cover is
 * pushed to the guest's own phone over the same WebSocket; the kiosk stays an
 * open invitation so the next person in line always sees the QR, never a
 * stranger's photo.
 */
export default function KioskView() {
  const [join, setJoin] = useState(null)

  // The socket is still opened, but only for its health signal: guests' phones
  // receive their photo over this same /topic/photos channel, so a dark dot
  // warns the operator that deliveries have stopped — even though the kiosk
  // itself no longer displays them. The handler is intentionally a no-op.
  const connected = usePhotoSocket(() => {})

  useEffect(() => {
    // The join QR must come from the server: it has to encode the LAN address,
    // which this browser cannot know (it may well be running on localhost).
    getJoinInfo().then(setJoin).catch(console.error)
  }, [])

  return (
    <div className="kiosk">
      <div className="idle">
        <p className="kicker">Step right up</p>
        <h1 className="hero">
          YOU,
          <br />
          ON THE COVER
        </h1>
        {join ? (
          <>
            <img className="qr qr-large" src={join.qrDataUri} alt="QR code to start" />
            <p className="body">Scan to start · {join.url}</p>
          </>
        ) : (
          <p className="body">Waking up…</p>
        )}
      </div>

      {/* Quiet operator diagnostic — a dark dot means the push channel is down,
          so guests' phones will stop receiving their finished covers. */}
      <span className={`link-dot ${connected ? 'on' : 'off'}`} title={connected ? 'Connected' : 'Reconnecting…'} />
    </div>
  )
}
