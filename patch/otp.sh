#!/bin/bash
# otp.sh: per-session in-memory fix for the a6000 v3.21 HDMI -> playback jump.
#
#   otp.sh check   show im.elf PID, viewUnified2.so base and the bytes at the patch site
#   otp.sh apply   patch DefRootView::ActionOneTouchPlay (cbnz -> b), verified before/after
#   otp.sh diag    read ActionOneTouchPlay's "already fired" flag from im.elf's heap
#                  (run after powering on with HDMI connected, before any replug)
#   otp.sh shot F  save one frame of the camera's HDMI output (capture card $VIDEO) to F
#
# Needs CAM=<camera-ip> with root telnet :23 and adb :5555 running on the camera.
# Nothing is written to flash; a power cycle undoes the patch.
set -euo pipefail

WAIT=${WAIT:-4}
POKE=/data/local/tmp/pokemem
HERE=$(cd "$(dirname "$0")" && pwd)

OFF_SITE=0x17912C            # file offset == vaddr; 4 bytes before/after the patched cbnz
OFF_PATCH=0x17912E
STOCK=237a73b9fff7baff        # ldrb r3,[r4,#8] ; cbnz r3,0x17914e ; bl 0x1790a8
PATCHED=237a0ee0fff7baff      # ldrb r3,[r4,#8] ; b 0x17914e      ; bl 0x1790a8
VPTR_OFF=0x451748            # ActionOneTouchPlay vtable (0x451740) + 8, as stored in objects

# Run a command line over telnet and print only lines tagged "@@ ". The tag is
# spelled '@''@' in the command so the echoed input line never matches.
tn() (
	: "${CAM:?set CAM=<camera-ip>}"
	set +o pipefail  # nc may close before the writer finishes; that's not an error here
	{ sleep 1; printf '%s\r\n' "$1"; sleep "${2:-$WAIT}"; printf 'exit\r\n'; sleep 1; } |
		nc -w 5 "$CAM" 23 | tr -d '\r' | sed -n 's/^@@ //p'
)

# pokemem lives in /data, which survives power cycles; adb is only needed for the first push
# (and adb drops out whenever the camera leaves the Tweak app, while telnet stays up).
need_pokemem() {
	: "${CAM:?set CAM=<camera-ip>}"
	[ "$(tn "[ -x $POKE ] && echo '@''@ ok'" 2)" = ok ] && return
	adb connect "$CAM:5555" >/dev/null 2>&1 || true
	adb -s "$CAM:5555" push "$HERE/../build/apk/lib/armeabi/libpokemem.so" "$POKE" >/dev/null
	adb -s "$CAM:5555" shell "chmod 755 $POKE"
}

# Sets PID and BASE from the single r-xp offset-0 mapping of viewUnified2.so.
locate() {
	local lines
	lines=$(tn 'for p in /proc/[0-9]*; do l=$(busybox grep "r-xp 00000000 .*/usr/lib/viewUnified2.so" $p/maps 2>/dev/null); [ -n "$l" ] && echo "@""@ ${p#/proc/} ${l%%-*}"; done')
	if [ "$(printf '%s\n' "$lines" | grep -c .)" != 1 ]; then
		echo "expected exactly one process mapping viewUnified2.so, got:" >&2
		printf '%s\n' "$lines" >&2
		exit 1
	fi
	read -r PID BASE <<<"$lines"
	BASE=$((16#$BASE))
	echo "im.elf pid=$PID viewUnified2.so base=$(printf 0x%x "$BASE")"
}

site_bytes() {
	tn "$POKE $PID $(printf 0x%x $((BASE + OFF_SITE))) 8 2>&1 | busybox sed 's/^/@''@ /'" | tail -1
}

cmd_check() {
	locate
	local b; b=$(site_bytes)
	case "$b" in
		"$STOCK")   echo "patch site: $b (stock, not patched)" ;;
		"$PATCHED") echo "patch site: $b (patched)" ;;
		*)          echo "patch site: $b (UNEXPECTED, not v3.21 code?)"; exit 1 ;;
	esac
}

cmd_apply() {
	need_pokemem
	locate
	local b; b=$(site_bytes)
	if [ "$b" = "$PATCHED" ]; then echo "already patched"; return; fi
	if [ "$b" != "$STOCK" ]; then echo "unexpected bytes at patch site: $b, not writing" >&2; exit 1; fi
	tn "$POKE $PID $(printf 0x%x $((BASE + OFF_PATCH))) 73b9 0ee0 2>&1 | busybox sed 's/^/@''@ /'"
	b=$(site_bytes)
	[ "$b" = "$PATCHED" ] && echo "patched ($b)" || { echo "verify failed: $b" >&2; exit 1; }
}

cmd_diag() {
	need_pokemem
	locate
	local vptr out i
	vptr=$(printf 0x%x $((BASE + VPTR_OFF)))
	# The camera builds the list of writable anonymous regions itself ([heap] first, where
	# small startup allocations live) and scans them in the background into /tmp/otpdiag.
	# This busybox has no awk, so regions come from sed.
	tn "busybox rm -f /tmp/otpdiag; ( for r in \$(busybox sed -n 's/^\\([0-9a-f]*-[0-9a-f]*\\) rw-p 00000000 00:00 0 *\\[heap\\] *\$/\\1/p' /proc/$PID/maps) \$(busybox sed -n 's/^\\([0-9a-f]*-[0-9a-f]*\\) rw-p 00000000 00:00 0 *\$/\\1/p' /proc/$PID/maps); do echo R \$r; $POKE $PID scan 0x\${r%-*} 0x\${r#*-} $vptr 2>&1 | busybox grep -E '^(HIT|ERR)'; done; echo END ) > /tmp/otpdiag 2>&1 & echo '@''@ started'" 3
	echo "scanning im.elf rw regions for vptr $vptr (on camera, polling)"
	for i in $(seq 1 40); do
		out=$(tn "busybox sed 's/^/@''@ /' /tmp/otpdiag" 3)
		printf '%s\n' "$out" | grep -q '^END' && break
		printf '\r  %s regions done, %s hits' "$(printf '%s\n' "$out" | grep -c '^R ')" "$(printf '%s\n' "$out" | grep -c '^HIT' || true)"
	done
	echo
	printf '%s\n' "$out" | grep -q '^END' || echo "warning: scan still running after polling; rerun diag later"
	printf '%s\n' "$out" | grep -E '^(HIT|ERR)' || true
	local hits; hits=$(printf '%s\n' "$out" | grep -c '^HIT' || true)
	if [ "$hits" = 0 ]; then echo "no ActionOneTouchPlay object found"; exit 1; fi
	# Object layout: +0 vptr, +4 ViewFunctionImplIf*, +8 fired flag (byte).
	printf '%s\n' "$out" | awk '/^HIT/ { f=substr($3,17,2); print "object " $2 ": fired flag = " f (f=="01" ? "  -> OneTouchPlay ran (HDMI seen since boot)" : "  -> OneTouchPlay has not fired") }'
}

cmd_shot() {
	# The capture card needs ~1 s of frames after opening before the picture is valid; keep the 30th.
	ffmpeg -loglevel error -f v4l2 -input_format mjpeg -video_size 1920x1080 -i "${VIDEO:-/dev/video0}" \
		-frames:v 30 -update 1 -y "$1" 2>/dev/null
	echo "saved $1"
}

case "${1:-}" in
	check) cmd_check ;;
	apply) cmd_apply ;;
	diag)  cmd_diag ;;
	shot)  cmd_shot "${2:?usage: otp.sh shot FILE.jpg}" ;;
	*) sed -n '2,11p' "$0"; exit 2 ;;
esac
