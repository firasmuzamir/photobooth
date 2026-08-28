import GuestView from './GuestView'
import KioskView from './KioskView'

/**
 * Two views, one bundle. A router library would be dead weight for exactly two
 * static routes that never change at runtime — /kiosk is opened once on the big
 * screen and left alone, and guests only ever land on /.
 *
 * Spring forwards /kiosk to index.html (see WebConfig) so a direct hit works.
 */
export default function App() {
  const isKiosk = window.location.pathname.startsWith('/kiosk')
  return isKiosk ? <KioskView /> : <GuestView />
}
