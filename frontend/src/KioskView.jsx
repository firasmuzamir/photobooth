import { useCallback, useEffect, useRef, useState } from 'react'
import { getJoinInfo } from './api'
import { usePhotoSocket } from './usePhotoSocket'

/**
 * The big screen next to the booth. Two states:
 *
 *   idle   — a QR that sends a phone to the Guest app
 *   reveal — the finished cover, plus a QR to download it
 *
 * After a while it drops back to idle so the next guest sees the invitation
 * rather than a stranger's photo.
 */
const REVEAL_DURATION_MS = 45000

export default function KioskView() {
  const [join, setJoin] = useState(null)
  const [photo, setPhoto] = useState(null)
  const revealTimer = useRef(null)

  const connected = usePhotoSocket(
    useCallback((message) => {
      setPhoto(message)
      clearTimeout(revealTimer.current)
      revealTimer.current = setTimeout(() => setPhoto(null), REVEAL_DURATION_MS)
    }, []),
  )

  useEffect(() => {
    // The join QR must come from the server: it has to encode the LAN address,
    // which this browser cannot know (it may well be running on localhost).
    getJoinInfo().then(setJoin).catch(console.error)
    return () => clearTimeout(revealTimer.current)
  }, [])

  return (
    <div className="kiosk">
      {photo ? (
        <div className="reveal" key={photo.photoId}>
          <img className="reveal-photo" src={photo.imageUrl} alt="The latest magazine cover" />
          <div className="reveal-side">
            <p className="kicker">Your cover is ready</p>
            <h1 className="display">Scan to download</h1>
            <img className="qr" src={photo.qrDataUri} alt="QR code to download this photo" />
            <p className="body">Point your camera at the code.</p>
          </div>
        </div>
      ) : (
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
      )}

      {/* Quiet operator diagnostic — a dark dot means the kiosk has gone deaf
          and photos will silently stop appearing. */}
      <span className={`link-dot ${connected ? 'on' : 'off'}`} title={connected ? 'Connected' : 'Reconnecting…'} />
    </div>
  )
}
