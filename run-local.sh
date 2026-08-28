#!/usr/bin/env bash
#
# Start the photobooth for local testing with a REAL phone.
#
# The one thing this saves you from: photobooth.public-host is read once at
# startup, so if your machine's LAN address changes (new Wi-Fi, new hotspot,
# new DHCP lease) the QR keeps advertising the old one and silently sends
# phones nowhere. This detects the current address every time.
#
# Usage:  ./run-local.sh [ip-address]
set -euo pipefail

cd "$(dirname "$0")"

# Must be exported, not just set: ./mvnw reads JAVA_HOME from the environment,
# and this JDK is keg-only so `java` is not on PATH.
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
JAVA="$JAVA_HOME/bin/java"
[ -x "$JAVA" ] || { echo "No JDK at $JAVA_HOME — set JAVA_HOME."; exit 1; }

# --- work out which address a phone should dial -----------------------------
if [ $# -ge 1 ]; then
  HOST="$1"
else
  # Ask the OS which interface actually reaches the outside world, then take
  # that interface's address. Beats hardcoding en0, which is wrong the moment
  # you switch between Wi-Fi and a USB/iPhone hotspot.
  IFACE="$(route get default 2>/dev/null | awk '/interface:/{print $2}')"
  HOST="$(ipconfig getifaddr "${IFACE:-en0}" 2>/dev/null || true)"
fi

if [ -z "${HOST:-}" ]; then
  echo "Could not detect a LAN address — are you on Wi-Fi?"
  echo "Pass one explicitly:  ./run-local.sh 192.168.1.50"
  exit 1
fi

# --- refuse to start on top of a stale instance -----------------------------
# A killed `mvnw spring-boot:run` often orphans its JVM, which keeps serving
# the OLD host in its QR. Better to stop loudly than to look healthy and lie.
# -sTCP:LISTEN matters: without it this also matches things merely *connected*
# to 8080 (VS Code's port forwarder, a stray browser tab) and refuses to start
# when the port is actually free.
if lsof -ti:8080 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port 8080 is already in use. Stop it first:"
  echo "    lsof -ti:8080 -sTCP:LISTEN | xargs kill -9"
  exit 1
fi

# --- build the UI if it is missing or stale ---------------------------------
STATIC="demo/src/main/resources/static/index.html"
if [ ! -f "$STATIC" ] || [ -n "$(find frontend/src frontend/index.html -newer "$STATIC" 2>/dev/null)" ]; then
  echo "==> Building frontend"
  (cd frontend && npm install --silent && npm run build)
fi

echo "==> Building backend"
(cd demo && ./mvnw -B -q package -DskipTests)

cat <<EOF

  Kiosk   ->  http://localhost:8080/kiosk
  Guest   ->  http://$HOST:8080/          (this is what the QR encodes)

  Put your phone on the same network and scan the kiosk QR.
  Ctrl-C to stop.

EOF

# Run from demo/, NOT the repo root: the local profile's paths
# (assets/…, .local-photobooth/…) are relative to the module directory, and
# ImageProcessingService fails fast at startup if it cannot find the overlay.
cd demo
exec "$JAVA" -jar target/photobooth-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=local \
  --photobooth.public-host="$HOST"
