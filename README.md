# Magazine Photobooth

An offline, LAN-only photobooth. Guests join a local Wi-Fi network, fire a tethered Nikon DSLR
from their phone, and the backend composites a magazine-cover PNG over the shot. The finished
cover appears instantly on a kiosk screen, and the guest downloads it by scanning a QR code.

No internet. No database. No accounts.

```
phone ──POST /booth/capture──► Spring ──CameraControlCmd.exe /capture──► Nikon
                                                                          │
                                                              writes JPG  ▼
                                                                    capture-dir
                                                                          │
                                                          WatchService    ▼
                                            Graphics2D overlay ──► processed-dir
                                                                          │
                                              STOMP /topic/photos         ▼
                                        kiosk + phone ◄── photo URL + QR data URI
```

## Requirements

| | |
|---|---|
| Java | 21 |
| Node | 20+ (frontend build only) |
| digiCamControl | Windows only — drives the DSLR |

On this Mac the JDK is keg-only, so `java` is not on `PATH`. The scripts below handle it; if you
run Maven by hand, export it first:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
```

---

# Turning it on and off (macOS)

## ▶ START

```bash
cd /Users/firas/PersonalProject/photobooth
./run-local.sh
```

That's the whole thing. It detects your current LAN IP, rebuilds the UI if you changed it,
builds the backend, and starts the server. It prints the two addresses you need:

```
  Kiosk   ->  http://localhost:8080/kiosk
  Guest   ->  http://192.168.1.50:8080/      (this is what the QR encodes)
```

First run takes a minute or two (Maven downloads dependencies); after that it's seconds.

**Then:**

1. Open **<http://localhost:8080/kiosk>** on this machine — the QR appears
2. Put your phone **on the same Wi-Fi** as this Mac
3. Scan the QR with the phone's camera → the guest page opens
4. Tap **Take Photo** → 3-2-1 → the photo appears on both the kiosk and your phone
5. Tap **Download** to save it

## ✅ CHECK IT'S HEALTHY

One command, and the only one that catches the failure that matters:

```bash
curl -s localhost:8080/booth/join
```

The `url` it returns **must match** your machine's current IP (`ipconfig getifaddr en0`).
If it says `127.0.0.1` or an old address, the QR is dead — restart. Nothing else will warn
you: the server looks perfectly healthy while handing out an address no phone can reach.

## ⏹ STOP

```bash
./stop-local.sh
```

Safe to run twice; it says so if nothing was running. Use this rather than just closing the
terminal — `spring-boot:run` forks a child JVM that often survives, keeps port 8080, and
carries on serving the *old* QR address.

If you started it in the foreground, `Ctrl-C` works too — but run `./stop-local.sh` afterwards
to be sure nothing was orphaned.

## 🔄 RESTART (after changing networks or code)

```bash
./stop-local.sh && ./run-local.sh
```

**You must restart after joining a different Wi-Fi network.** `public-host` is read once at
startup, so the QR keeps advertising the old address until you do.

---

## Running it by hand

`static/` is generated and gitignored, so a fresh clone has no UI until you build it.

```bash
# 1. build the UI (writes demo/src/main/resources/static/)
cd frontend && npm install && npm run build

# 2. run the backend — the cd matters: the local profile's paths are relative to demo/
cd ../demo && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local \
  -Dspring-boot.run.arguments=--photobooth.public-host=192.168.1.50
```

Do not omit `--photobooth.public-host`. Without it the `local` profile defaults to `127.0.0.1`
and every QR points a phone at itself.

### Frontend dev loop

`npm run dev` gives hot reload on `:5173` and proxies the API and WebSocket to `:8080`, so
run the backend alongside it. `server.host` is on, so guest phones on the hotspot can reach
the dev server too.

---

# Event day (Windows + the real Nikon)

`run-local.sh` is macOS-only. On the booth laptop, run the steps directly.

> **Setting up the camera and router for the first time?** See **[HARDWARE.md](HARDWARE.md)** —
> camera settings, digiCamControl, router config, and a dress-rehearsal checklist.

### 1. Prove digiCamControl works on its own

Before the app is involved at all:

```cmd
"C:\Program Files (x86)\digiCamControl\CameraControlCmd.exe" /capture
```

A JPG must land in `C:\photobooth\captures`. If it doesn't, stop and fix that first — nothing
downstream can work. The two usual causes:

- digiCamControl's **session download folder** must equal `photobooth.capture-dir`. They are
  configured independently, and if they differ the shutter fires and the watcher sees nothing.
- The camera must shoot **JPEG, not RAW**. A `.NEF` is ignored by design; you'll see
  `Ignoring non-image file` in the log.

### 2. Network

Start Windows Mobile Hotspot (this gives you `192.168.137.1`), then open the port:

```cmd
netsh advfirewall firewall add rule name="Photobooth" dir=in action=allow protocol=TCP localport=8080
```

### 3. Build and start

```cmd
cd frontend && npm install && npm run build
cd ..\demo && mvnw package
java -jar target\photobooth-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev
```

Run it from `demo\`, and prefer the packaged jar over `mvnw spring-boot:run` — one process,
nothing to orphan. `dev` uses `192.168.137.1` and leaves simulation off, so the real shutter fires.

For a permanent router instead of the hotspot, set `public-host` in `application-prod.properties`
to the router's IP and use `--spring.profiles.active=prod`.

### 4. Open the kiosk

<http://localhost:8080/kiosk>, then F11 for fullscreen.

### 5. Stop

`Ctrl-C` in that window. To confirm the port is free:

```cmd
netstat -ano | findstr :8080
taskkill /PID <pid> /F
```

### Startup checklist

| Check | Expected |
|---|---|
| `curl localhost:8080/booth/join` | `url` matches the laptop's hotspot IP |
| App log | `Loaded magazine overlay …` and `File watcher started on …` |
| Kiosk screen | QR visible, status dot bottom-right is **green** |
| Test shot | Composite appears on the kiosk within ~2s |
| Phone scan | Guest page opens, download saves a JPG |

---

## Profiles

| Profile | `public-host` | Paths | Camera |
|---|---|---|---|
| `local` | `127.0.0.1` | `demo/.local-photobooth/` | **simulated** |
| `dev` | `192.168.137.1` (Windows Mobile Hotspot) | `C:/photobooth/` | real |
| `prod` | your router's IP — **set this on event day** | `C:/photobooth/` | real |

`local` exists so the entire pipeline can be developed on a machine with no Nikon and no `C:\`
drive. `photobooth.camera-simulation=true` makes "fire the shutter" copy a bundled sample JPG
into the capture folder; the WatchService can't tell the difference, so everything downstream
runs for real.

### The one setting that matters

`photobooth.public-host` must be the **LAN IP of the server**, never `localhost`. Every URL
built from it is opened by a *different device* — a guest's phone. `localhost` in a QR code
means the phone tries to reach itself and the download fails. All URL construction lives in
`LanUrlService` so there is exactly one place to get this right.

Capture and processed directories must also be **separate folders**, or the watcher fires on
its own output in a loop.

## API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/booth/join` | QR + URL for the kiosk's idle screen |
| `GET` | `/booth/status` | `{ busy, waiting }` — booth-wide state |
| `POST` | `/booth/queue` | Take a place in line → `{ ticket, ahead, yourTurn }` |
| `GET` | `/booth/queue/{ticket}` | Heartbeat + position; **404** once dropped |
| `POST` | `/booth/capture` | Fire the shutter (needs `X-Booth-Ticket`) → **202**, **409** if not your turn |
| `POST` | `/booth/leave` | Give up your place → **204** |
| `GET` | `/photo/{id}` | The composite, inline (kiosk `<img>`) |
| `GET` | `/photo/{id}/download` | The composite, as a download (what the QR encodes) |
| `WS` | `/ws` → `/topic/photos` | Push: `{ photoId, imageUrl, qrDataUri }` |

### The queue

Guests join an ordered queue, and **the guest at the front is the booth holder** — there is no
separate session, because "front of the queue" and "holding the booth" are the same thing. That
ordering is what makes a camera with no live preview safe, and it lets a waiting phone show
*"2 guests ahead of you"* instead of an indefinite "please wait".

`GET /booth/queue/{ticket}` doubles as a heartbeat. Three timers keep the line moving:

| Timer | Where | Purpose |
|---|---|---|
| 20s | phone | Auto-hands the booth on after a photo, so nobody has to remember to tap "done" |
| 30s | server | Drops a ticket that stops polling — closed tab, phone asleep, walked away |
| 2min | server | Caps time at the front, for a guest who claims the booth and then just stands there |

Releasing the booth never costs a guest their photo: `/photo/{id}` needs no ticket, so the
download stays live long after the next person is posing.

## Test

```bash
cd demo && ./mvnw test
```

Covers the QR (encoded *and* decoded again), the booth lock under 32 concurrent claims, the
full REST lifecycle, and a real STOMP client receiving a broadcast over a live WebSocket.
No camera or frontend required.

To exercise the image pipeline by hand, drop any JPG into the capture folder and watch the
log — the watcher will composite it and push it to the kiosk.

## Troubleshooting

**Phone scans the QR but the page won't load.**
Almost always the QR holds the wrong address. Run `curl -s localhost:8080/booth/join` and compare
to `ipconfig getifaddr en0`. If they differ, `./stop-local.sh && ./run-local.sh`. Then confirm the
phone is on the *same* network — not cellular, not a guest SSID. To separate a QR problem from a
network problem, type the URL into the phone's browser by hand.

**"Port 8080 is already in use" when starting.**
An orphaned JVM from a previous run. `./stop-local.sh` clears it.

**App won't start: `Overlay PNG not found`.**
You launched from the wrong directory. The `local` profile's paths are relative to `demo/`.
Use `./run-local.sh`, or `cd demo` first.

**Kiosk shows the QR but photos never appear.**
Check the status dot bottom-right. Red means the WebSocket dropped — reload the page. If it's
green, check the log for `Pushed photo … to /topic/photos`; if that line is missing the pipeline
stopped earlier, so work backwards through the log lines in the checklist above.

**A guest is stuck on "please wait" and nobody is in the booth.**
Shouldn't outlast the timers (30s drop, 2min max hold). If it does, restarting clears all queue
state — it's in memory only, so nothing is lost.

**Everything works on the Mac but not on Windows.**
Almost certainly step 1 of the event-day section: digiCamControl's folder, or RAW vs JPEG.

## Swapping in the real cover art

Replace the overlay PNG (`photobooth.overlay-path`) with your artwork. It should be a
**portrait, transparent PNG**; the output is sized to the overlay, and the photo is scaled to
*cover* that canvas and centre-cropped. The bundled one is a placeholder generated for testing.
