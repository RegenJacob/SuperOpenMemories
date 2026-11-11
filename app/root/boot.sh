#!/bin/sh
# Packaged as lib/armeabi/libboot.so and run as root (outside the Android chroot) by the app at
# every power-on, and from its Boot tab: `busybox sh libboot.so REASON`.
#
# Applies each enabled patch in libpatches.so (app/patches/*.patch) to the running process that
# maps its lib, and reverts disabled ones. Memory only, never flash. pokemem writes only if the
# current bytes are exactly the expected ones, so other firmware versions are left alone.
#
# The camera's busybox is 1.13.4 with a small applet set (no head, tr, awk or ps); the host
# tests (host/tests/test_boot_sh.py) only allow those applets.
B=${BUSYBOX:-/bin/busybox}
DIR=${0%/*}
POKE=$DIR/libpokemem.so
PATCHES=$DIR/libpatches.so
D=${A6K_DIR:-/android/data/local/a6000tweak}
PROC=${A6K_PROC:-/proc}
WAIT=${A6K_WAIT:-60}
CONF=$D/boot.conf
LOG=$D/boot.log
STATUS=$D/status
REASON=${1:-manual}

$B mkdir -p $D
log() { echo "$($B date '+%m-%d %H:%M:%S') [$REASON] $1" >> $LOG; }

# Keep the log short; it lives on flash.
[ -f $LOG ] && $B tail -n 100 $LOG > $LOG.tmp && $B mv $LOG.tmp $LOG
# The app (not root) appends its own power-on actions to the same log and writes android.env
# here, so the directory is world-writable. That exposes nothing new: any app can already run
# root commands through Sony's daemon.
$B touch $LOG
$B chmod 777 $D
$B chmod 666 $LOG

# enabled NAME DEFAULT: is patch_NAME on in boot.conf (else DEFAULT)?
enabled() {
	v=$($B sed -n "s/^patch_$1=//p" $CONF 2>/dev/null)
	[ "${v:-$2}" = 1 ]
}

# find_lib PATH: sets PID and BASE (hex, no 0x) of the first process with PATH mapped r-xp at
# offset 0. Target processes like im.elf are normally up long before Android, but wait up to 60 s
# (once per lib: later patches on a lib that never showed up fail at once).
FOUND_LIB= MISSING_LIB=
find_lib() {
	[ "$FOUND_LIB" = "$1" ] && return 0
	[ "$MISSING_LIB" = "$1" ] && return 1
	PID= BASE=
	i=0
	while [ $i -lt $WAIT ]; do
		for p in $PROC/[0-9]*; do
			# ${l%%-*} is the first line's start address even if grep matched several.
			l=$($B grep "r-xp 00000000 .*$1\$" $p/maps 2>/dev/null)
			[ -n "$l" ] && { PID=${p#$PROC/}; BASE=${l%%-*}; break; }
		done
		[ -n "$PID" ] && { FOUND_LIB=$1; return 0; }
		i=$((i + 1))
		$B sleep 1
	done
	MISSING_LIB=$1
	return 1
}

# apply: act on the patch whose fields were just read; appends NAME=STATE to the status file.
apply() {
	[ -n "$name" ] || return
	st=nolib
	if find_lib "$lib"; then
		addr=$((0x$BASE + $off))
		len=$((${#stock} / 2))
		if enabled "$name" "$default"; then want=$patched from=$stock; else want=$stock from=$patched; fi
		cur=$($POKE $PID $addr $len 2>&1)
		case "$cur" in
			$want)
				[ $want = $patched ] && st=patched || st=stock ;;
			$from)
				out=$($POKE $PID $addr $from $want 2>&1)
				if [ "$($POKE $PID $addr $len 2>&1)" = $want ]; then
					[ $want = $patched ] && st=patched || st=stock
					log "$name: pid $PID base 0x$BASE -> $st"
				else
					st=failed
					log "$name: pid $PID write FAILED: $out"
				fi ;;
			*)
				st=mismatch
				log "$name: pid $PID unexpected bytes '$cur', not touching (other firmware?)" ;;
		esac
	else
		log "$name: $lib not mapped, giving up"
	fi
	echo "$name=$st" >> $STATUS.tmp
}

: > $STATUS.tmp
name=
while read -r line; do
	case "$line" in
		name=*) apply; name=${line#name=} default=0 lib= off= stock= patched= ;;
		default=*) default=${line#default=} ;;
		lib=*) lib=${line#lib=} ;;
		off=*) off=${line#off=} ;;
		stock=*) stock=${line#stock=} ;;
		patched=*) patched=${line#patched=} ;;
	esac
done < $PATCHES
apply
$B mv $STATUS.tmp $STATUS
st=$($B cat $STATUS)
log "done: $(echo $st)"
