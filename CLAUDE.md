# Magazine Photobooth — Project Context

## What this is
An **offline, LAN-only** "magazine cover" photobooth web app (summer portfolio project, ~1 month timeline). Guests connect to a local Wi-Fi network, take a photo on a tethered Nikon DSLR from their phone, the backend composites a magazine-cover PNG over it, and the guest downloads the result via a QR code.

**Guiding principle: bias toward simplicity and shipping.** This is a time-boxed portfolio build, not production infrastructure. Do not gold-plate. Prefer the simplest correct approach and call out tradeoffs.

## Tech stack
- **Backend:** Java 21, Spring Boot 4.1.0, Maven. Uses Spring Web, WebSocket (STOMP), `java.nio.WatchService`, `java.awt`/`Graphics2D`, and ZXing (`com.google.zxing:core` + `:javase`, 3.5.3).
- **Frontend:** React + Vite — **not started yet.** Two views: a Kiosk display and a mobile Guest page.
- **External tools:** digiCamControl (DSLR tethering via `CameraControlCmd.exe /capture`), ZXing (QR).
- **Hardware:** Nikon DSLR, Windows laptop (acts as server + Wi-Fi hotspot), guests' smartphones.

## Network architecture
- Entirely offline on a LAN. Dev uses Windows Mobile Hotspot at **192.168.137.1**; production will use a dedicated router (different IP).
- Server runs on **port 8080**, bound to `0.0.0.0`.
- **CRITICAL:** any URL a guest's phone will open (i.e. QR-code targets) must use the LAN IP (`photobooth.public-host`), **never `localhost`** — the scanning device is a different machine.

## Application flow (state machine)
No live video feed by design — a "blind remote" with an `isBoothBusy` lock avoids race conditions and complexity.
1. Guest scans QR → web app. Backend sets `isBoothBusy = true`; other guests see "Please Wait".
2. Guest taps "Take Photo" → 3-second countdown on their phone.
3. React POSTs to the backend → Java runs `CameraControlCmd.exe /capture` → fires the Nikon.
4. digiCamControl saves a **JPG** to the capture folder. A `WatchService` detects it, `Graphics2D` overlays the magazine PNG, and the composite is saved to the processed folder.
5. Backend generates a QR (pointing at the LAN photo URL) and pushes QR + image to the Kiosk via WebSocket (STOMP).
6. Guest downloads the photo on their phone → backend resets `isBoothBusy = false`.

## Architecture conventions — FOLLOW THESE
- **Layered: Controller → Service → Repository.**
- **The "repository" is the filesystem. There is NO database, by design** — nothing persists across runs; state is ephemeral. **Do not add JPA, H2, or any DB.**
- **No Spring Security** (offline LAN) and **no Thymeleaf** (React is the UI).
- **Config is a typed `PhotoboothProperties` record** (`@ConfigurationProperties(prefix = "photobooth")`), injected everywhere. Do **not** scatter `@Value` annotations.
- Constructor injection; SLF4J logging; modern Java (records for DTOs, immutability).
- Use correct stereotypes (`@Repository`, `@Service`, `@RestController`).
- **Fail fast at startup** on misconfiguration (e.g. missing overlay PNG throws in `@PostConstruct`).
- **Don't add layers with no logic.** e.g. `PhotoController` reads the repository directly because it's a pure pass-through. Introduce a service only when real logic exists.
- Guard against path traversal anywhere a request-supplied id becomes a file path.

## Config (application.properties + dev/prod profiles)
- `photobooth.capture-dir`, `photobooth.processed-dir`, `photobooth.overlay-path`, `photobooth.camera-control-cmd-path`, `photobooth.public-host`.
- Capture and processed dirs MUST be separate folders (otherwise the watcher fires on its own output).
- `public-host` is the main value that differs between dev (`192.168.137.1`) and prod profiles.
- Use forward slashes in Windows paths.

## Current state — BACKEND AND FRONTEND ARE COMPLETE
The full guest journey works end-to-end and is verified: claim → countdown → capture → watch →
composite → QR → WebSocket push → download → release. `./mvnw test` is green (12 tests).

Run it: `cd frontend && npm run build`, then `cd demo && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local`.
Guest at `/`, Kiosk at `/kiosk`. See README.md for the full picture.

**The `local` profile** (`application-local.properties`) is what makes this developable off-Windows:
relative paths under `demo/.local-photobooth/` and `photobooth.camera-simulation=true`, which fakes
the shutter by copying a bundled `sample-capture.jpg` into the capture folder. The WatchService can't
tell the difference, so the whole pipeline runs for real with no Nikon attached.

**`LanUrlService` owns every guest-facing URL.** The "never localhost" rule lives in exactly one
place now — don't rebuild `http://host:port/...` strings anywhere else.

**The overlay PNG is a generated placeholder**, not real artwork. Swap it out; output is sized to
the overlay and the photo is scaled to cover + centre-cropped.

### Components (all under `com.photobooth`)
- `config/PhotoboothProperties.java` — typed config record. ✅
- `service/FileWatcherService.java` — watches capture dir on a daemon thread; waits for each new file to stop changing (size + last-modified poll) before processing, because `ENTRY_CREATE` fires before the write finishes; calls `ImageProcessingService.process()`. ✅
- `repository/PhotoStorageRepository.java` (interface) + `repository/FileSystemPhotoStorageRepository.java` — `save(BufferedImage)` writes `{uuid}.jpg` to processed dir and returns the id; `findById(id)` returns `Optional<Resource>`; `exists(id)`; includes a `resolveSafely` path-traversal guard. ✅
- `service/ImageProcessingService.java` — loads the overlay once at startup (fail-fast if missing); `process(Path)` reads the capture, draws it onto a `TYPE_INT_RGB` canvas using a "cover" fit (`Math.max` scale + center), draws the overlay on top, saves via the repository, returns the id. `TYPE_INT_RGB` flattens the image so JPEG (no alpha) saves cleanly. ✅
- `service/QrCodeService.java` — ZXing; `generatePng(String)` → PNG bytes, `generatePngDataUri(String)` → `data:image/png;base64,...`. Intentionally "dumb": encodes any string, knows nothing about photos/URLs. ✅
- `controller/PhotoController.java` — `GET /photo/{id}` (inline image for the Kiosk), `GET /photo/{id}/download` (attachment for the guest phone). Reads the repository directly. ✅
- `service/FileWatcherService.java` — watches capture dir on a daemon thread; waits for each new file to stop changing (size + last-modified poll) before processing, because `ENTRY_CREATE` fires before the write finishes; calls `ImageProcessingService.process()`. ✅
- `service/LanUrlService.java` — the single source of every guest-facing URL (`guestApp`, `photo`, `photoDownload`). ✅
- `service/PhotoNotificationService.java` — builds the `PhotoMessage` and pushes it to `/topic/photos`. ✅
- `service/BoothQueueService.java` — an ordered FIFO queue; **the guest at the front IS the booth
  holder**, so there is no separate session concept. Synchronized `LinkedHashMap` (insertion order =
  queue order; re-putting a key does not reorder, which is what lets a heartbeat refresh a guest
  without losing their place). Replaced the original CAS lock, which could answer "is it busy?" but
  not "how many are ahead of me?" and left waiting phones racing to claim. ✅
- `service/CameraService.java` — `ProcessBuilder` + exit code + 30s timeout; honours `camera-simulation`. Validates the exe path **at capture time, not startup**, so non-Windows machines still boot. ✅
- `config/WebSocketConfig.java` — STOMP, simple broker on `/topic`, `/ws` registered **twice**: raw (so the frontend needs no sockjs-client polyfill) and SockJS (fallback). ✅
- `config/WebConfig.java` — CORS for LAN origins + forwards `/kiosk` to `index.html`. ✅
- `controller/BoothController.java` — `/booth/join|status|queue|queue/{ticket}|capture|leave`. ✅
- `exception/` — `BoothBusyException` (409), `TicketExpiredException` (404), `CaptureFailedException`
  (500), `GlobalExceptionHandler`. ✅
- `model/` — `PhotoMessage`, `BoothStatus`, `QueuePosition`, `JoinInfo`, `ApiError`. ✅
- Tests (16, all green): QR encode+decode round-trip, queue ordering + promotion + 32 concurrent
  joins yielding distinct positions, full REST lifecycle via MockMvc, and a real STOMP client
  receiving a live broadcast. ✅

**Three timers keep the queue moving** — change one, remember the others: 20s client-side
auto-handoff after a photo; 30s server-side drop for a phone that stops polling; 2min server-side
cap on time at the front. Losing the booth never costs the guest their photo, because `/photo/{id}`
needs no ticket.

## Frontend (`frontend/`, React 19 + Vite 6) ✅
- `GuestView.jsx` — claiming → ready → countdown → capturing → done, plus waiting/error.
- `KioskView.jsx` — idle join-QR, animated reveal, download QR, connection dot.
- `usePhotoSocket.js` — STOMP over native WebSocket; used by **both** views (one broadcast, two listeners, no polling).
- `api.js` — REST wrapper. **Note:** it reads responses via `text()` then parses, because `/capture`
  (202) and `/release` (204) return empty bodies and `response.json()` throws on those.
- Builds into `demo/src/main/resources/static/` (gitignored — run `npm run build` after cloning).

## Ideas if you keep going
- Publish a Spring `ApplicationEvent` from `ImageProcessingService` instead of calling
  `PhotoNotificationService` directly — worth it only once a second consumer exists (printing, archiving).
- The `8080` in `LanUrlService` mirrors `server.port` by hand; bind it if the port ever becomes configurable.
- Kiosk currently shows the newest photo for 45s. A short gallery of recent covers would fill idle time.
- Nothing cleans up `processed/` — fine for one evening, worth a sweep for a permanent install.

## Working style
Plan before large changes. Make small, verifiable increments. After each backend piece, give a concrete way to test it (browser hit, folder-drop test, or unit test) with no hardware/frontend required where possible.
