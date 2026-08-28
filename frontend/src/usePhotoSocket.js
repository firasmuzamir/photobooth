import { useEffect, useRef, useState } from 'react'
import { Client } from '@stomp/stompjs'

/**
 * Subscribes to /topic/photos and calls onPhoto(photoMessage) whenever the
 * backend finishes compositing a photo.
 *
 * Used by BOTH views: the Kiosk to reveal the photo on the big screen, and the
 * guest's phone to know its photo is ready. One broadcast, two listeners — no
 * polling anywhere.
 */
export function usePhotoSocket(onPhoto) {
  const [connected, setConnected] = useState(false)

  // Keep the latest callback in a ref so re-renders don't tear down and rebuild
  // the WebSocket connection every time the parent re-renders.
  const handlerRef = useRef(onPhoto)
  handlerRef.current = onPhoto

  useEffect(() => {
    const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws'
    const client = new Client({
      brokerURL: `${protocol}://${window.location.host}/ws`,
      // The booth runs all evening on a flaky hotspot; reconnect quietly.
      reconnectDelay: 2000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        setConnected(true)
        client.subscribe('/topic/photos', (frame) => {
          handlerRef.current?.(JSON.parse(frame.body))
        })
      },
      onWebSocketClose: () => setConnected(false),
      onStompError: (frame) => console.error('STOMP error', frame.headers?.message),
    })

    client.activate()
    return () => {
      client.deactivate()
    }
  }, [])

  return connected
}
