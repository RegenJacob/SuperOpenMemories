#!/bin/sh
# Packaged as lib/armeabi/libotpboot.so and run as root (outside the Android chroot) by the
# HDMI Fix app on Android boot/resume and when the app is opened.
#
# Skips DefRootView::ActionOneTouchPlay's fake Playback key in im.elf (ILCE-6000 v3.21
# /usr/lib/viewUnified2.so, file offset 0x17912E: cbnz r3 -> b). Memory only, never flash.
B=/bin/busybox
DIR=${0%/*}
POKE=$DIR/libpokemem.so
LOG=/android/data/local/tmp/hdmifix.log
STOCK=237a73b9fff7baff
PATCHED=237a0ee0fff7baff

log() { echo "$($B date '+%m-%d %H:%M:%S') [$1] $2" >> $LOG; }

# Keep the log short; it lives on flash.
[ -f $LOG ] && $B tail -n 40 $LOG > $LOG.tmp && $B mv $LOG.tmp $LOG

# im.elf is normally up long before Android, but wait up to 60 s just in case.
i=0
while [ $i -lt 60 ]; do
	for p in /proc/[0-9]*; do
		l=$($B grep 'r-xp 00000000 .*/usr/lib/viewUnified2.so' $p/maps 2>/dev/null)
		[ -n "$l" ] && { PID=${p#/proc/}; BASE=${l%%-*}; break; }
	done
	[ -n "$PID" ] && break
	i=$((i + 1))
	$B sleep 1
done
if [ -z "$PID" ]; then log "$1" "viewUnified2.so not mapped, giving up"; exit 1; fi

SITE=$((0x$BASE + 0x17912C))
cur=$($POKE $PID $SITE 8 2>&1)
case "$cur" in
	$PATCHED)
		log "$1" "pid $PID already patched" ;;
	$STOCK)
		out=$($POKE $PID $((0x$BASE + 0x17912E)) 73b9 0ee0 2>&1)
		[ "$($POKE $PID $SITE 8 2>&1)" = $PATCHED ] \
			&& log "$1" "pid $PID base 0x$BASE patched" \
			|| log "$1" "pid $PID patch FAILED: $out" ;;
	*)
		log "$1" "pid $PID unexpected bytes '$cur', not touching (firmware not v3.21?)"
		exit 1 ;;
esac
