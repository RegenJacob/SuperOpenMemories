#!/bin/sh
# Packaged as lib/armeabi/libwatch.so and run as root, outside the Android chroot, by the app:
#   busybox sh libwatch.so [start] &   start unless one is already running
#   busybox sh libwatch.so restart &   replace a running one (after an app upgrade)
#   busybox sh libwatch.so stop
#
# A normal power-on resumes Android ("SyncAndroidService :Resume: im_type=4") without any
# broadcast an app can receive, so the app's power-on actions (Wi-Fi, telnet, ADB) would wait
# until the app menu is opened. Root processes keep running across power-off, so this one
# follows the Android log and, at each :Resume:, sends the app's BootReceiver a broadcast.
# It stops at a battery pull; the app restarts it the next time the app menu opens.
B=${BUSYBOX:-/bin/busybox}
D=${A6K_DIR:-/android/data/local/a6000tweak}
PIDF=$D/watch.pid
SEEN=$D/watch.seen
ENVF=$D/android.env
LOG=$D/boot.log
CHROOT="$B chroot /android"

log() { echo "$($B date '+%m-%d %H:%M:%S') [watch] $1" >> $LOG; }

# stop: kill other watcher processes (the main shell, its loop subshell and its logcat).
stop() {
	for p in /proc/[0-9]*; do
		pid=${p#/proc/}
		[ $pid = $$ ] && continue
		$B grep -q -e libwatch -e SyncAndroidService:V $p/cmdline 2>/dev/null && $B kill $pid 2>/dev/null
	done
}

case "$1" in
	stop) stop; $B rm -f $PIDF; exit 0 ;;
	restart) stop ;;
	*)
		old=$($B cat $PIDF 2>/dev/null)
		[ -n "$old" ] && $B grep -q libwatch /proc/$old/cmdline 2>/dev/null && exit 0 ;;
esac
echo $$ > $PIDF
trap '' HUP

# poweron: run `am broadcast` inside the chroot with the app's environment (saved by the app as
# android.env) and system_server's property workspace fd, like Shell.execAndroid.
poweron() {
	[ -f $ENVF ] || { log "power-on: no $ENVF yet, open the app menu once"; return; }
	. $ENVF
	sp=
	for p in /proc/[0-9]*; do
		$B grep -q '^system_server' $p/cmdline 2>/dev/null && { sp=${p#/proc/}; break; }
	done
	f=${ANDROID_PROPERTY_WORKSPACE%%,*}
	[ -n "$sp" ] && [ -n "$f" ] && eval "exec $f< /proc/$sp/fd/$f"
	# am is a script without #!; Android's sh runs it.
	out=$($CHROOT /system/bin/sh /system/bin/am broadcast -n io.github.a6000.tweak/.BootReceiver \
		-a io.github.a6000.tweak.POWER_ON 2>&1 | $B tail -n 1)
	log "power-on: $out"
}

# seen LINE: is LINE already in $SEEN? (This busybox's grep -x/-F don't work.)
seen() {
	while read -r s; do
		[ "$s" = "$1" ] && return 0
	done < $SEEN
	return 1
}

# The log buffer already holds earlier power-ons' :Resume: lines (logcat replays them on every
# start); remember them all and only act on new ones.
$CHROOT /system/bin/logcat -d -v time -s SyncAndroidService:V 2>/dev/null | $B grep ':Resume:' > $SEEN
log "started (pid $$)"

# logcat may be killed when Android suspends; restart it.
while true; do
	$CHROOT /system/bin/logcat -v time -s SyncAndroidService:V 2>/dev/null | while read -r line; do
		case "$line" in
			*:Resume:*)
				seen "$line" && continue
				echo "$line" >> $SEEN
				poweron ;;
		esac
	done
	$B sleep 2
done
