#!/usr/bin/env bash
#
# Stop the photobooth.
#
# Worth having as a script because `spring-boot:run` forks a second JVM, and
# killing the terminal or the Maven wrapper often leaves that child alive —
# still holding port 8080 and still serving the OLD LAN address in its QR.
# A booth that looks healthy while handing out a dead link is the worst
# failure mode this app has, so stopping needs to be unambiguous.
set -uo pipefail

listeners() { lsof -ti:8080 -sTCP:LISTEN 2>/dev/null; }

PIDS="$(listeners)"
if [ -z "$PIDS" ]; then
  echo "Nothing is listening on port 8080 — already stopped."
  exit 0
fi

echo "Stopping photobooth (pid: $(echo "$PIDS" | tr '\n' ' '))…"
# shellcheck disable=SC2086
kill $PIDS 2>/dev/null

# Give Spring a moment to shut down cleanly before resorting to force.
for _ in $(seq 1 10); do
  sleep 1
  [ -z "$(listeners)" ] && { echo "Stopped."; exit 0; }
done

echo "Did not exit cleanly — forcing."
# shellcheck disable=SC2086
kill -9 $(listeners) 2>/dev/null
sleep 1

if [ -n "$(listeners)" ]; then
  echo "Could not free port 8080. Still held by:"
  lsof -nP -iTCP:8080 -sTCP:LISTEN
  exit 1
fi

echo "Stopped."
