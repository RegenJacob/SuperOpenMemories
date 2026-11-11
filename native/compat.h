/*
 * Force-included (-include) into all native code for the camera. NDK 26 headers dropped the
 * pre-API-21 fallbacks; these restore what Android 2.3 bionic had, so the code links against
 * native/stubs (the camera's real exports).
 */
#pragma once
#include <signal.h>
#include <stdlib.h>
#include <sys/select.h>

/* 2.3 libc has no signal(); its <signal.h> mapped it to bsd_signal. */
sighandler_t bsd_signal(int, sighandler_t);
#define signal bsd_signal

/* 2.3 <stdlib.h>: static inline no-op. */
#define grantpt(fd) 0

/* NDK 26 always routes these through __FD_*_chk (API 21). */
#undef FD_CLR
#undef FD_SET
#undef FD_ISSET
#define FD_CLR(fd, set) __FD_CLR(fd, set)
#define FD_SET(fd, set) __FD_SET(fd, set)
#define FD_ISSET(fd, set) __FD_ISSET(fd, set)
