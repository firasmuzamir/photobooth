# Hardware setup — Nikon + router

Everything here happens on the **Windows booth laptop**. digiCamControl is Windows-only, so
the camera half of this project cannot run on a Mac.

Do the two halves in this order and test each on its own. Almost every "it doesn't work on
event day" traces back to skipping the standalone tests.

---

## Part 1 — Tether the Nikon

### What you need

| | |
|---|---|
| USB cable | **Data**-capable, not charge-only. Check your body's port: older Nikons (D3200, D5100, D7000) use Mini-B; newer (D3400, D5600) use Micro-B; D850 and Z-series use USB 3 Micro-B or USB-C |
| Power | **AC adapter or a dummy-battery coupler.** A booth runs for hours; a camera battery will not. This is the single most common way a booth dies mid-event |
| Tripod | The framing must not move — the overlay assumes a fixed composition |
| digiCamControl | Free, Windows only |

### Camera settings

This table is where most tethering failures actually live.

| Setting | Value | Why it matters |
|---|---|---|
| Image quality | **JPEG (Fine)** — not RAW/NEF | `FileWatcherService` only accepts `.jpg`/`.jpeg`. A `.NEF` is ignored by design and you'll see `Ignoring non-image file` in the log |
| Mode dial | **M** (or A/S/P) | Full Auto restricts remote control on many Nikon bodies |
| Focus | **Manual**, pre-focused where guests stand | Autofocus can fail to lock and abort the capture. A booth has a fixed subject distance, so MF is both more reliable and faster |
| Auto power off | Longest setting, or disabled | A sleeping camera will not answer `/capture` |
| Image review | Off | Shortens the cycle between guests |
| Built-in Wi-Fi / Bluetooth | Off | Can fight with USB tethering |

Set exposure manually once with your actual lighting and leave it. Consistent exposure matters
more than perfect exposure — every cover should look like it came from the same magazine.

### Install and configure digiCamControl

1. Install digiCamControl and reboot if it asks.
2. Connect the camera by USB and power it on. Let Windows finish installing drivers.
3. Open digiCamControl. The camera should appear in its device list.
   If it doesn't: charge-only cable, camera asleep, or the mode dial is somewhere it won't
   accept control.
4. Point its **session download folder** at `C:\photobooth\captures`.
   This must equal `photobooth.capture-dir` in the app config. They are configured
   independently — if they differ, the shutter fires and the watcher never sees a thing.
5. Optionally enable saving to the PC only, so the memory card doesn't fill up over an evening.

### Test the command line — this is the contract the app depends on

The app never talks to the camera directly. It shells out to exactly this:

```cmd
"C:\Program Files (x86)\digiCamControl\CameraControlCmd.exe" /capture
```

**Close the digiCamControl GUI before running it.** The GUI and `CameraControlCmd` both want
exclusive USB access to the camera, and running them together is a common cause of
"no camera detected".

You are looking for two things: the shutter fires, and a JPG appears in
`C:\photobooth\captures`. Do not move on until both happen reliably, several times in a row.

Expect a 2–5 second delay — the CLI re-initialises the camera on every invocation. The app
allows 30 seconds before giving up (`CameraService.CAPTURE_TIMEOUT_SECONDS`).

**If the shutter won't fire but the GUI works**, autofocus is the usual culprit. Run
`CameraControlCmd.exe /help` — there is a no-autofocus capture variant, which pairs naturally
with the manual-focus setup above. The command the app runs is the one argument in
`CameraService.triggerCapture()`; changing it is a one-line edit.

---

## Part 2 — The Wi-Fi router

A dedicated router beats the Windows Mobile Hotspot: better range, more simultaneous phones,
a stable address, and it leaves the laptop's Wi-Fi adapter alone.

**The router needs no internet.** Nothing in this app calls out. Leave the WAN port empty —
but read the "no internet" note below, because phones have opinions about that.

### Router configuration

1. Power up the router. Connect the laptop by **Ethernet** if you can — one less radio to
   troubleshoot. Wi-Fi works too.
2. Log into the admin page (usually `192.168.0.1` or `192.168.1.1`; it's printed on the label).
3. Set an SSID and password guests can actually type: `Photobooth` / `photobooth`.
4. **Disable AP isolation** (also called "client isolation", "guest mode", or "wireless
   isolation"). When it's on, phones can talk to the internet but *not to other devices on the
   LAN* — which means not to your laptop. This is a top-three cause of a booth that looks fine
   and serves nobody.
5. **Give the laptop a static IP or a DHCP reservation** — say `192.168.1.100`.
   This is not optional. `photobooth.public-host` is read once at startup, so if DHCP hands the
   laptop a different address after a reboot, every QR points somewhere dead.
6. Prefer **2.4 GHz** for range and wall penetration in a venue. Dual-band is fine; guests'
   phones will pick.

### Point the app at it

Edit `demo/src/main/resources/application-prod.properties`:

```properties
photobooth.public-host=192.168.1.100
```

Open the port once:

```cmd
netsh advfirewall firewall add rule name="Photobooth" dir=in action=allow protocol=TCP localport=8080
```

Confirm the address the laptop actually got:

```cmd
ipconfig
```

Then start with the prod profile:

```cmd
cd demo
java -jar target\photobooth-0.0.1-SNAPSHOT.jar --spring.profiles.active=prod
```

**Read the startup log.** The app now checks its own address and tells you:

```
Guests will be sent to http://192.168.1.100:8080/
public-host 192.168.1.100 matches a live network interface
```

If instead you see `is NOT one of this machine's addresses` or `is a loopback address`, stop and
fix it. That warning exists because a wrong `public-host` is the one failure the system cannot
otherwise detect — every endpoint returns 200, the kiosk renders a perfect QR, and no phone can
reach it.

### The "no internet" problem — plan for this

A Wi-Fi network with no internet makes phones misbehave:

- **Android** may silently switch back to mobile data ("switch to mobile data when Wi-Fi has no
  internet"), which breaks the booth for that guest.
- **iOS** shows a "no internet connection" warning and may deprioritise the network.

Options, best first:

1. **Give the router real internet** if the venue has any. Everything then behaves normally.
   The app still works entirely on the LAN — this is purely to keep phones happy.
2. Put it on the signage: *"Stay connected to Photobooth Wi-Fi even though it says no internet."*
3. Walk guests through it when they hit trouble.

### Getting guests onto the Wi-Fi

The kiosk QR opens the *web page* — it does not join the Wi-Fi. Two QR codes are better:
print a Wi-Fi QR next to the booth. Phones understand this format natively:

```
WIFI:T:WPA;S:Photobooth;P:photobooth;;
```

Encode that string with any QR generator and put it on a card: **scan 1 to join, scan 2 to start.**

---

## Part 3 — Dress rehearsal

Do this end to end, the day before, with the real router and real camera.

| # | Step | Passes when |
|---|---|---|
| 1 | `CameraControlCmd.exe /capture` with the GUI closed | JPG lands in `C:\photobooth\captures` |
| 2 | Start the app with `--spring.profiles.active=prod` | Log shows `matches a live network interface`, `Loaded magazine overlay`, `File watcher started` |
| 3 | `curl localhost:8080/booth/join` | `url` matches `ipconfig` |
| 4 | Open `/kiosk`, F11 | QR shows, status dot bottom-right is **green** |
| 5 | Join the Wi-Fi on a phone, scan the QR | Guest page loads |
| 6 | Tap Take Photo | Shutter fires, cover appears on kiosk **and** phone within a few seconds |
| 7 | Tap Download | JPG saves to the camera roll |
| 8 | Second phone during step 6 | Shows "1 guest ahead of you", advances automatically |

If step 1 or 3 fails, nothing after it can work — fix those before looking anywhere else.

### Bring to the event

- Spare USB cable (they fail more than anything else here)
- The AC adapter for the camera, not just batteries
- Gaffer tape for the tripod legs and the USB cable
- The router's admin password
- A printed copy of this checklist
