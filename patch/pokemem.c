/*
 * pokemem: verified write into another process's memory via /proc/PID/mem.
 *
 *   pokemem PID ADDR EXPECT_HEX NEW_HEX   write NEW only if current bytes == EXPECT
 *   pokemem PID ADDR LEN                  dump LEN bytes as hex
 *   pokemem PID scan START END WORD       print each aligned address in [START,END) holding
 *                                         32-bit WORD, followed by the 16 bytes there
 *
 * Freestanding (no libc) so it runs on the camera's old userland.
 * Build: arm-none-eabi-gcc -march=armv7-a -marm -Os -nostdlib -static
 *        -ffreestanding -fno-builtin -e _start -o pokemem pokemem.c
 */
#define SYS_exit    1
#define SYS_read    3
#define SYS_write   4
#define SYS_open    5
#define SYS_close   6
#define SYS_llseek  140
#define O_RDWR      2
#define MAXB        64

static long sc(long n, long a, long b, long c, long d, long e)
{
	register long r0 asm("r0") = a;
	register long r1 asm("r1") = b;
	register long r2 asm("r2") = c;
	register long r3 asm("r3") = d;
	register long r4 asm("r4") = e;
	register long r7 asm("r7") = n;
	asm volatile("svc 0" : "+r"(r0) : "r"(r1), "r"(r2), "r"(r3), "r"(r4), "r"(r7) : "memory");
	return r0;
}

static int slen(const char *s) { int n = 0; while (s[n]) n++; return n; }
static void out(const char *s) { sc(SYS_write, 1, (long)s, slen(s), 0, 0); }
static void die(const char *s) { out("ERR: "); out(s); out("\n"); sc(SYS_exit, 1, 0, 0, 0, 0); }

static int hexval(char c)
{
	if (c >= '0' && c <= '9') return c - '0';
	if (c >= 'a' && c <= 'f') return c - 'a' + 10;
	if (c >= 'A' && c <= 'F') return c - 'A' + 10;
	return -1;
}

static unsigned long parse_num(const char *s)
{
	unsigned long v = 0;
	int base = 10;
	if (s[0] == '0' && (s[1] == 'x' || s[1] == 'X')) { base = 16; s += 2; }
	for (; *s; s++) {
		int d = hexval(*s);
		if (d < 0 || d >= base) die("bad number");
		v = v * base + d;
	}
	return v;
}

static int parse_hex(const char *s, unsigned char *buf)
{
	int n = 0;
	while (s[0] && s[1]) {
		int hi = hexval(s[0]), lo = hexval(s[1]);
		if (hi < 0 || lo < 0 || n >= MAXB) die("bad hex");
		buf[n++] = (hi << 4) | lo;
		s += 2;
	}
	if (*s) die("odd hex length");
	return n;
}

static void dump(const unsigned char *b, int n)
{
	static const char hx[] = "0123456789abcdef";
	char line[MAXB * 2 + 2];
	int i;
	for (i = 0; i < n; i++) { line[2 * i] = hx[b[i] >> 4]; line[2 * i + 1] = hx[b[i] & 15]; }
	line[2 * n] = '\n';
	line[2 * n + 1] = 0;
	out(line);
}

static void seek_to(int fd, unsigned long addr)
{
	long long res;
	if (sc(SYS_llseek, fd, 0, (long)addr, (long)&res, 0) < 0) die("llseek");
}

static int mem_fd(const char *pid)
{
	static const char pre[] = "/proc/";
	char path[32];
	int i = 0, j = 0, fd;
	while (pre[i]) { path[i] = pre[i]; i++; }
	while (pid[j] && i < 24) path[i++] = pid[j++];
	path[i++] = '/'; path[i++] = 'm'; path[i++] = 'e'; path[i++] = 'm'; path[i] = 0;
	fd = sc(SYS_open, (long)path, O_RDWR, 0, 0, 0);
	if (fd < 0) die("open /proc/PID/mem");
	return fd;
}

static void hex32(unsigned long v)
{
	static const char hx[] = "0123456789abcdef";
	char s[12];
	int i;
	s[0] = '0'; s[1] = 'x';
	for (i = 0; i < 8; i++) s[2 + i] = hx[(v >> (28 - 4 * i)) & 15];
	s[10] = ' '; s[11] = 0;
	out(s);
}

static int scan(int fd, unsigned long start, unsigned long end, unsigned long word)
{
	static unsigned char buf[4096 + 16];
	unsigned long a, i;
	int hits = 0;

	if ((start | end) & 3 || end <= start) die("scan range must be 4-aligned and non-empty");
	for (a = start; a < end; a += 4096) {
		long n = end - a < 4096 ? end - a : 4096;
		long want = end - a < 4096 + 16 ? end - a : 4096 + 16;
		seek_to(fd, a);
		if (sc(SYS_read, fd, (long)buf, want, 0, 0) != want) die("read");
		for (i = 0; i < (unsigned long)n; i += 4) {
			if (*(unsigned long *)(buf + i) != word) continue;
			out("HIT "); hex32(a + i);
			dump(buf + i, want - (long)i < 16 ? want - (long)i : 16);
			hits++;
		}
	}
	return hits;
}

int __attribute__((used, noinline)) main_(int argc, char **argv)
{
	unsigned char cur[MAXB], exp[MAXB], new[MAXB];
	unsigned long addr;
	int fd, n, i;

	if (argc == 6 && argv[2][0] == 's' && argv[2][1] == 'c' && argv[2][2] == 'a' && argv[2][3] == 'n' && !argv[2][4]) {
		fd = mem_fd(argv[1]);
		n = scan(fd, parse_num(argv[3]), parse_num(argv[4]), parse_num(argv[5]));
		out(n ? "SCAN DONE\n" : "SCAN DONE (no hits)\n");
		return 0;
	}
	if (argc == 4) {
		fd = mem_fd(argv[1]);
		addr = parse_num(argv[2]);
		n = parse_num(argv[3]);
		if (n <= 0 || n > MAXB) die("bad length");
		seek_to(fd, addr);
		if (sc(SYS_read, fd, (long)cur, n, 0, 0) != n) die("read");
		dump(cur, n);
		return 0;
	}
	if (argc != 5) die("usage: pokemem PID ADDR LEN | pokemem PID ADDR EXPECT_HEX NEW_HEX | pokemem PID scan START END WORD");

	fd = mem_fd(argv[1]);
	addr = parse_num(argv[2]);
	n = parse_hex(argv[3], exp);
	if (parse_hex(argv[4], new) != n) die("EXPECT and NEW differ in length");

	seek_to(fd, addr);
	if (sc(SYS_read, fd, (long)cur, n, 0, 0) != n) die("read");
	out("before: "); dump(cur, n);
	for (i = 0; i < n; i++)
		if (cur[i] != exp[i]) die("current bytes do not match EXPECT, not writing");

	seek_to(fd, addr);
	if (sc(SYS_write, fd, (long)new, n, 0, 0) != n) die("write");

	seek_to(fd, addr);
	if (sc(SYS_read, fd, (long)cur, n, 0, 0) != n) die("read back");
	out("after:  "); dump(cur, n);
	for (i = 0; i < n; i++)
		if (cur[i] != new[i]) die("read-back mismatch");
	out("OK\n");
	sc(SYS_close, fd, 0, 0, 0, 0);
	return 0;
}

void __attribute__((naked, noreturn)) _start(void)
{
	asm volatile(
		"ldr r0, [sp]\n"      /* argc */
		"add r1, sp, #4\n"    /* argv */
		"bl main_\n"
		"mov r7, #1\n"        /* exit(r0) */
		"svc 0\n");
}
