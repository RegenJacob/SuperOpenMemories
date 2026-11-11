/*
 * Program entry for executables run by the camera's Android 2.3 dynamic linker.
 *
 * The NDK's crtbegin_dynamic.o targets newer bionic. Gingerbread's dynamic __libc_init takes a
 * 4-entry structors array (preinit, init, fini, ctors) but only reads fini, and skips it when
 * NULL; the linker itself runs DT_PREINIT_ARRAY/DT_INIT_ARRAY. Our programs are C without
 * destructors, so pass all zeros.
 */
    .syntax unified
    .arm
    .text
    .globl _start
    .type _start, %function
_start:
    mov r0, sp
    mov r1, #0
    ldr r2, =main
    adr r3, 1f
    b __libc_init

    .align 2
1:  .long 0, 0, 0, 0

    .section .note.GNU-stack, "", %progbits
