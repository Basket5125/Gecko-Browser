/*
 * libcompat16.so - bionic functions that GeckoView 162 (built for API 26) needs and
 * Android 4.1 (API 16) does not have. 32-bit ARM and x86 only.
 *
 * Gecko's libraries link against this one before libc.so. Functions are defined through
 * asm labels, because the API 16 headers declare some of the names as static inlines.
 */
#define _GNU_SOURCE
#include <android/log.h>
#include <ctype.h>
#include <dlfcn.h>
#include <elf.h>
#include <errno.h>
#include <fcntl.h>
#include <link.h>
#include <locale.h>
#include <netinet/in.h>
#include <pthread.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/epoll.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/time.h>
#include <sys/uio.h>
#include <sys/vfs.h>
#include <time.h>
#include <unistd.h>
#include <wchar.h>
#include <wctype.h>

#define API __attribute__((visibility("default")))
#define FN(ret, name, ...) \
    API ret c16_##name(__VA_ARGS__) __asm__(#name); \
    API ret c16_##name(__VA_ARGS__)
#define VAR(type, name) API type c16_##name __asm__(#name)

static void die(const char *what) {
    __android_log_print(ANDROID_LOG_FATAL, "compat16", "%s: buffer overflow detected", what);
    abort();
}
#define CHECK(ok, what) do { if (__builtin_expect(!(ok), 0)) die(what); } while (0)

/* ---- stdio objects: bionic before 6.0 has only the __sF array ---- */
#undef stdin
#undef stdout
#undef stderr
extern struct __sFILE __sF[];
VAR(FILE *, stdin) = &__sF[0];
VAR(FILE *, stdout) = &__sF[1];
VAR(FILE *, stderr) = &__sF[2];

/* In asm: the headers define static variables with these names. */
__asm__(".section .rodata\n.balign 4\n"
        ".globl in6addr_any\n.type in6addr_any, %object\n.size in6addr_any, 16\nin6addr_any: .zero 16\n"
        ".globl in6addr_loopback\n.type in6addr_loopback, %object\n.size in6addr_loopback, 16\nin6addr_loopback: .zero 15\n.byte 1\n"
        ".text\n");

/* ---- _FORTIFY_SOURCE entry points ---- */
FN(void *, __memcpy_chk, void *d, const void *s, size_t n, size_t dl) { CHECK(n <= dl, "memcpy"); return memcpy(d, s, n); }
FN(void *, __memmove_chk, void *d, const void *s, size_t n, size_t dl) { CHECK(n <= dl, "memmove"); return memmove(d, s, n); }
FN(void *, __memset_chk, void *d, int c, size_t n, size_t dl) { CHECK(n <= dl, "memset"); return memset(d, c, n); }
FN(void *, __memchr_chk, const void *s, int c, size_t n, size_t l) { CHECK(n <= l, "memchr"); return (void *) memchr(s, c, n); }
FN(size_t, __strlen_chk, const char *s, size_t l) { size_t n = strlen(s); CHECK(n < l, "strlen"); return n; }
FN(char *, __strcpy_chk, char *d, const char *s, size_t dl) { size_t n = strlen(s) + 1; CHECK(n <= dl, "strcpy"); return memcpy(d, s, n); }
FN(char *, __strcat_chk, char *d, const char *s, size_t dl) {
    size_t a = strlen(d), n = strlen(s) + 1;
    CHECK(a + n <= dl, "strcat");
    memcpy(d + a, s, n);
    return d;
}
FN(char *, __strncpy_chk, char *d, const char *s, size_t n, size_t dl) { CHECK(n <= dl, "strncpy"); return strncpy(d, s, n); }
FN(char *, __strncpy_chk2, char *d, const char *s, size_t n, size_t dl, size_t sl) {
    CHECK(n <= dl, "strncpy");
    CHECK(strnlen(s, n < sl ? n : sl) < sl || n <= sl, "strncpy read");
    return strncpy(d, s, n);
}
FN(char *, __strchr_chk, const char *s, int c, size_t l) { CHECK(strnlen(s, l) < l, "strchr"); return (char *) strchr(s, c); }
FN(char *, __strrchr_chk, const char *s, int c, size_t l) { CHECK(strnlen(s, l) < l, "strrchr"); return (char *) strrchr(s, c); }
FN(int, __vsnprintf_chk, char *d, size_t n, int f, size_t dl, const char *fmt, va_list ap) { (void) f; CHECK(n <= dl, "vsnprintf"); return vsnprintf(d, n, fmt, ap); }
FN(int, __vsprintf_chk, char *d, int f, size_t dl, const char *fmt, va_list ap) {
    (void) f;
    int n = vsnprintf(d, dl > 0x7fffffff ? 0x7fffffff : dl, fmt, ap);
    CHECK(n < 0 || (size_t) n < dl, "vsprintf");
    return n;
}
FN(ssize_t, __read_chk, int fd, void *b, size_t n, size_t l) { CHECK(n <= l, "read"); return read(fd, b, n); }
FN(ssize_t, __write_chk, int fd, const void *b, size_t n, size_t l) { CHECK(n <= l, "write"); return write(fd, b, n); }
FN(ssize_t, __pread_chk, int fd, void *b, size_t n, off_t o, size_t l) { CHECK(n <= l, "pread"); return pread(fd, b, n, o); }
FN(ssize_t, __readlink_chk, const char *p, char *b, size_t n, size_t l) { CHECK(n <= l, "readlink"); return readlink(p, b, n); }
FN(size_t, __fread_chk, void *b, size_t s, size_t n, FILE *f, size_t l) { CHECK(!s || n <= l / s, "fread"); return fread(b, s, n, f); }
FN(size_t, __fwrite_chk, const void *b, size_t s, size_t n, FILE *f, size_t l) { CHECK(!s || n <= l / s, "fwrite"); return fwrite(b, s, n, f); }
FN(mode_t, __umask_chk, mode_t m) { CHECK((m & 0777) == m, "umask"); return umask(m); }
static unsigned long *fdword(int fd, const fd_set *s, size_t l) {
    CHECK(fd >= 0 && fd < 1024 && l >= sizeof(fd_set), "FD_SET");
    return (unsigned long *) s + fd / 32;
}
FN(void, __FD_SET_chk, int fd, fd_set *s, size_t l) { *fdword(fd, s, l) |= 1UL << (fd % 32); }
FN(void, __FD_CLR_chk, int fd, fd_set *s, size_t l) { *fdword(fd, s, l) &= ~(1UL << (fd % 32)); }
FN(int, __FD_ISSET_chk, int fd, const fd_set *s, size_t l) { return (*fdword(fd, s, l) >> (fd % 32)) & 1; }

/* ---- files. On 32-bit bionic struct stat and struct stat64 are the same ---- */
FN(int, stat64, const char *p, void *st) { return stat(p, (struct stat *) st); }
FN(int, lstat64, const char *p, void *st) { return lstat(p, (struct stat *) st); }
FN(int, fstat64, int fd, void *st) { return fstat(fd, (struct stat *) st); }
FN(int, statfs64, const char *p, void *st) { return statfs(p, (struct statfs *) st); }
#define MODE_ARG(fl, m) mode_t m = 0; if ((fl) & O_CREAT) { va_list ap; va_start(ap, fl); m = (mode_t) va_arg(ap, int); va_end(ap); }
FN(int, open64, const char *p, int fl, ...) { MODE_ARG(fl, m) return open(p, fl | O_LARGEFILE, m); }
FN(int, openat64, int d, const char *p, int fl, ...) { MODE_ARG(fl, m) return openat(d, p, fl | O_LARGEFILE, m); }
FN(int, __open_2, const char *p, int fl) { CHECK(!(fl & O_CREAT), "open"); return open(p, fl | O_LARGEFILE, 0); }
FN(void *, mmap64, void *a, size_t n, int prot, int fl, int fd, int64_t off) {
    if (off & 4095) { errno = EINVAL; return MAP_FAILED; }
    return (void *) syscall(__NR_mmap2, a, n, prot, fl, fd, (unsigned long) (off >> 12));
}
FN(int, mkfifo, const char *p, mode_t m) { return mknod(p, (m & ~S_IFMT) | S_IFIFO, 0); }
FN(int, lutimes, const char *p, const struct timeval tv[2]) { (void) p; (void) tv; errno = ENOSYS; return -1; }
static int do_fallocate(int fd, int64_t off, int64_t len) {
    if (off < 0 || len <= 0) return EINVAL;
    int saved = errno, r;
    do {
        r = syscall(__NR_fallocate, fd, 0, (uint32_t) off, (uint32_t) (off >> 32), (uint32_t) len, (uint32_t) (len >> 32));
    } while (r < 0 && errno == EINTR);
    r = r < 0 ? errno : 0;
    errno = saved;
    return r;
}
FN(int, posix_fallocate, int fd, off_t off, off_t len) { return do_fallocate(fd, off, len); }
FN(int, posix_fallocate64, int fd, int64_t off, int64_t len) { return do_fallocate(fd, off, len); }
FN(int, posix_fadvise, int fd, off_t off, off_t len, int adv) {
    int64_t o = off, l = len;
    int saved = errno;
#ifdef __arm__
    int r = syscall(__NR_arm_fadvise64_64, fd, adv, (uint32_t) o, (uint32_t) (o >> 32), (uint32_t) l, (uint32_t) (l >> 32));
#else
    int r = syscall(__NR_fadvise64_64, fd, (uint32_t) o, (uint32_t) (o >> 32), (uint32_t) l, (uint32_t) (l >> 32), adv);
#endif
    r = r < 0 ? errno : 0;
    errno = saved;
    return r;
}
FN(int, posix_madvise, void *a, size_t n, int adv) {
    int saved = errno;
    if (adv == 4) return 0; /* POSIX_MADV_DONTNEED must not drop data */
    int r = madvise(a, n, adv) < 0 ? errno : 0;
    errno = saved;
    return r;
}

/* ---- syscalls ---- */
FN(int, epoll_create1, int fl) { return syscall(__NR_epoll_create1, fl); }
FN(ssize_t, process_vm_readv, pid_t p, const struct iovec *l, unsigned long ln, const struct iovec *r, unsigned long rn, unsigned long fl) { return syscall(__NR_process_vm_readv, p, l, ln, r, rn, fl); }
FN(ssize_t, process_vm_writev, pid_t p, const struct iovec *l, unsigned long ln, const struct iovec *r, unsigned long rn, unsigned long fl) { return syscall(__NR_process_vm_writev, p, l, ln, r, rn, fl); }
FN(int, recvmmsg, int fd, void *v, unsigned n, int fl, const struct timespec *t) { return syscall(__NR_recvmmsg, fd, v, n, fl, t); }
FN(int, setfsuid, uid_t u) { return syscall(__NR_setfsuid32, u); }
FN(int, setfsgid, gid_t g) { return syscall(__NR_setfsgid32, g); }
FN(int, getpagesize, void) { return 4096; }
FN(int, sync_merge, const char *n, int a, int b) { (void) n; (void) a; (void) b; errno = ENOSYS; return -1; }

FN(struct cmsghdr *, __cmsg_nxthdr, struct msghdr *m, struct cmsghdr *c) {
    char *end = (char *) m->msg_control + m->msg_controllen;
    struct cmsghdr *n = (struct cmsghdr *) ((char *) c + CMSG_ALIGN(c->cmsg_len));
    if ((char *) (n + 1) > end || (char *) n + CMSG_ALIGN(n->cmsg_len) > end) return NULL;
    return n;
}

/* getgr*_r: Android has no group file, report "no such group" */
FN(int, getgrgid_r, gid_t g, void *gr, char *b, size_t n, void **res) { (void) g; (void) gr; (void) b; (void) n; *res = NULL; return 0; }
FN(int, getgrnam_r, const char *g, void *gr, char *b, size_t n, void **res) { (void) g; (void) gr; (void) b; (void) n; *res = NULL; return 0; }

FN(unsigned long, getauxval, unsigned long type) {
    int saved = errno;
    int fd = open("/proc/self/auxv", O_RDONLY | O_CLOEXEC);
    unsigned long e[2], r = 0;
    int found = 0;
    while (fd >= 0 && read(fd, e, sizeof(e)) == (ssize_t) sizeof(e) && e[0]) {
        if (e[0] == type) { r = e[1]; found = 1; break; }
    }
    if (fd >= 0) close(fd);
    errno = found ? saved : ENOENT;
    return r;
}

/* ---- ASharedMemory (API 26) on top of the ashmem driver, as the NDK does before API 29 ---- */
#include <sys/ioctl.h>
#define ASHMEM_SET_NAME _IOW(0x77, 1, char[256])
#define ASHMEM_SET_SIZE _IOW(0x77, 3, size_t)
#define ASHMEM_GET_SIZE _IO(0x77, 4)
#define ASHMEM_SET_PROT_MASK _IOW(0x77, 5, unsigned long)
FN(int, ASharedMemory_create, const char *name, size_t size) {
    if (!size) { errno = EINVAL; return -1; }
    int fd = open("/dev/ashmem", O_RDWR | O_CLOEXEC);
    if (fd < 0) return -1;
    if (name) {
        char buf[256];
        strlcpy(buf, name, sizeof(buf));
        ioctl(fd, ASHMEM_SET_NAME, buf);
    }
    if (ioctl(fd, ASHMEM_SET_SIZE, size) < 0) {
        int e = errno;
        close(fd);
        errno = e;
        return -1;
    }
    return fd;
}
FN(size_t, ASharedMemory_getSize, int fd) {
    int r = ioctl(fd, ASHMEM_GET_SIZE, NULL);
    return r < 0 ? 0 : (size_t) r;
}
FN(int, ASharedMemory_setProt, int fd, int prot) { return ioctl(fd, ASHMEM_SET_PROT_MASK, prot); }

/* ---- signals: sigset_t is one 32-bit word ---- */
FN(int, sigemptyset, sigset_t *s) { memset(s, 0, sizeof(*s)); return 0; }
FN(int, sigfillset, sigset_t *s) { memset(s, 0xff, sizeof(*s)); return 0; }
FN(int, sigaddset, sigset_t *s, int n) {
    if (n < 1 || n > (int) (8 * sizeof(*s))) { errno = EINVAL; return -1; }
    ((unsigned long *) s)[(n - 1) / 32] |= 1UL << ((n - 1) % 32);
    return 0;
}
FN(sighandler_t, signal, int n, sighandler_t h) {
    struct sigaction sa, old;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = h;
    sa.sa_flags = SA_RESTART;
    return sigaction(n, &sa, &old) < 0 ? SIG_ERR : old.sa_handler;
}

/* ---- functions that exist but are wrong ---- */
#ifdef __i386__
/* 4.1's x86 syscall() passes only five arguments; mmap2, fallocate and futex take six. */
__asm__(".text\n.balign 16\n.globl syscall\n.type syscall, %function\nsyscall:\n"
        "push %ebx\npush %esi\npush %edi\npush %ebp\n"
        "mov 20(%esp), %eax\nmov 24(%esp), %ebx\nmov 28(%esp), %ecx\nmov 32(%esp), %edx\n"
        "mov 36(%esp), %esi\nmov 40(%esp), %edi\nmov 44(%esp), %ebp\n"
        "int $0x80\n"
        "pop %ebp\npop %edi\npop %esi\npop %ebx\n"
        "cmp $-4095, %eax\njb 1f\nneg %eax\npush %eax\ncall c16_set_errno\nadd $4, %esp\n"
        "1: ret\n.size syscall, .-syscall\n");
__attribute__((used, visibility("hidden"))) long c16_set_errno(int e) { errno = e; return -1; }
#endif

/* Bionic 4.x computes s + n, which wraps for huge n; Gecko passes SIZE_MAX for "no limit". */
FN(size_t, strnlen, const char *s, size_t n) {
    size_t i = 0;
    while (i < n && s[i]) i++;
    return i;
}

/* ---- stdlib, math, locale ---- */
FN(double, atof, const char *s) { return strtod(s, NULL); }
FN(float, strtof, const char *s, char **e) { return (float) strtod(s, e); }
FN(long double, strtold, const char *s, char **e) { return strtod(s, e); }
FN(long double, wcstold, const wchar_t *s, wchar_t **e) { return wcstod(s, e); }
FN(int, rand, void) { return (int) lrand48(); }
FN(long, random, void) { return lrand48(); }
FN(void, srand, unsigned s) { srand48((long) s); }
FN(void, srandom, unsigned s) { srand48((long) s); }
FN(size_t, __ctype_get_mb_cur_max, void) { return 4; }
FN(int, fegetround, void) {
#ifdef __arm__
    unsigned f;
    __asm__ volatile(".fpu vfpv3-d16\n\tvmrs %0, fpscr" : "=r"(f));
    return (f >> 22) & 3;
#else
    unsigned short cw;
    __asm__ volatile("fnstcw %0" : "=m"(cw));
    return cw & 0xc00;
#endif
}
FN(char *, __gnu_strerror_r, int e, char *b, size_t n) { strerror_r(e, b, n); return b; }
#define ISW(name) FN(int, name##_l, wint_t c, void *l) { (void) l; return name(c); }
ISW(iswalpha) ISW(iswblank) ISW(iswcntrl) ISW(iswdigit) ISW(iswlower) ISW(iswprint)
ISW(iswpunct) ISW(iswspace) ISW(iswupper) ISW(iswxdigit)
FN(wint_t, towlower_l, wint_t c, void *l) { (void) l; return towlower(c); }
FN(wint_t, towupper_l, wint_t c, void *l) { (void) l; return towupper(c); }
FN(int, strcoll_l, const char *a, const char *b, void *l) { (void) l; return strcmp(a, b); }
FN(int, wcscoll_l, const wchar_t *a, const wchar_t *b, void *l) { (void) l; return wcscmp(a, b); }
FN(size_t, strxfrm_l, char *d, const char *s, size_t n, void *l) { (void) l; return strlcpy(d, s, n); }
FN(size_t, wcsxfrm_l, wchar_t *d, const wchar_t *s, size_t n, void *l) {
    (void) l;
    size_t len = wcslen(s);
    if (n) { size_t c = len < n - 1 ? len : n - 1; wmemcpy(d, s, c); d[c] = 0; }
    return len;
}
FN(size_t, strftime_l, char *d, size_t n, const char *f, const struct tm *t, void *l) { (void) l; return strftime(d, n, f, t); }

/* ---- Android ---- */
FN(void, android_set_abort_message, const char *m) { __android_log_print(ANDROID_LOG_FATAL, "libc", "%s", m ? m : "(null)"); }
FN(void, __system_property_read_callback, const prop_info *pi, void (*cb)(void *, const char *, const char *, uint32_t), void *cookie) {
    char name[PROP_NAME_MAX], value[PROP_VALUE_MAX];
    __system_property_read(pi, name, value);
    cb(cookie, name, value, 0);
}

/* ---- dl_iterate_phdr from /proc/self/maps: 4.1's ARM linker does not have it ---- */
FN(int, dl_iterate_phdr, int (*cb)(struct dl_phdr_info *, size_t, void *), void *data) {
    FILE *f = fopen("/proc/self/maps", "re");
    char line[600];
    int r = 0;
    if (!f) return 0;
    while (!r && fgets(line, sizeof(line), f)) {
        unsigned long start, end, off;
        char perm[5];
        int pos = 0;
        if (sscanf(line, "%lx-%lx %4s %lx %*s %*s %n", &start, &end, perm, &off, &pos) < 4) continue;
        /* Device mappings can fault or have side effects when read. */
        if (off || perm[0] != 'r' || !pos || line[pos] != '/' || !strncmp(line + pos, "/dev/", 5)) continue;
        if (end - start < sizeof(ElfW(Ehdr))) continue;
        const ElfW(Ehdr) *eh = (const ElfW(Ehdr) *) start;
        if (memcmp(eh->e_ident, ELFMAG, SELFMAG) || (eh->e_type != ET_DYN && eh->e_type != ET_EXEC)) continue;
        if (eh->e_phoff + eh->e_phnum * sizeof(ElfW(Phdr)) > end - start) continue;
        line[strcspn(line, "\n")] = 0;
        const ElfW(Phdr) *ph = (const ElfW(Phdr) *) (start + eh->e_phoff);
        struct dl_phdr_info info;
        memset(&info, 0, sizeof(info));
        int loads = 0, dyn = 0;
        for (int i = 0; i < eh->e_phnum; i++) {
            if (ph[i].p_type == PT_LOAD && !loads++) info.dlpi_addr = start - (ph[i].p_vaddr & ~4095UL);
            if (ph[i].p_type == PT_DYNAMIC) dyn = 1;
        }
        /* A library that is only mapped as a file (not loaded) has no executable mapping
         * at its first executable segment; such files are read by the crash tools. */
        if (!loads || !dyn) continue;
        info.dlpi_name = line + pos;
        info.dlpi_phdr = ph;
        info.dlpi_phnum = eh->e_phnum;
        r = cb(&info, sizeof(info), data);
    }
    fclose(f);
    return r;
}

/* ---- pthread ---- */
FN(int, __register_atfork, void (*pre)(void), void (*par)(void), void (*chi)(void), void *dso) {
    (void) dso;
    extern int pthread_atfork(void (*)(void), void (*)(void), void (*)(void));
    return pthread_atfork(pre, par, chi);
}
FN(pid_t, pthread_gettid_np, pthread_t t) {
    static pid_t (*get)(pthread_t);
    if (pthread_equal(t, pthread_self())) return gettid();
    if (!get) get = (pid_t (*)(pthread_t)) dlsym(RTLD_DEFAULT, "__pthread_gettid"); /* 4.2+ */
    /* 4.1 pthread_internal_t: next, prev, pthread_attr_t (6 words), kernel_id */
    return get ? get(t) : ((pid_t *) t)[8];
}

/*
 * Condition variables. Bionic before 5.0 ignores the clock, so a deadline on
 * CLOCK_MONOTONIC would always be in the past. pthread_cond_t is one word:
 * bit 0 = process-shared, bit 1 = monotonic, the rest = sequence number.
 */
#define C_SHARED 1
#define C_MONO 2
#define C_STEP 4
#define COND(c) ((volatile int *) (c))
FN(int, pthread_condattr_init, long *a) { *a = 0; return 0; }
FN(int, pthread_condattr_destroy, long *a) { *a = 0; return 0; }
FN(int, pthread_condattr_setpshared, long *a, int s) { *a = (*a & ~C_SHARED) | (s ? C_SHARED : 0); return 0; }
FN(int, pthread_condattr_getpshared, const long *a, int *s) { *s = *a & C_SHARED; return 0; }
FN(int, pthread_condattr_setclock, long *a, clockid_t c) {
    if (c != CLOCK_MONOTONIC && c != CLOCK_REALTIME) return EINVAL;
    *a = (*a & ~C_MONO) | (c == CLOCK_MONOTONIC ? C_MONO : 0);
    return 0;
}
FN(int, pthread_condattr_getclock, const long *a, clockid_t *c) { *c = *a & C_MONO ? CLOCK_MONOTONIC : CLOCK_REALTIME; return 0; }
FN(int, pthread_cond_init, void *c, const long *a) { *COND(c) = a ? (int) (*a & (C_SHARED | C_MONO)) : 0; return 0; }
FN(int, pthread_cond_destroy, void *c) { (void) c; return 0; }
#define FUTEX(op, c) ((op) | (*COND(c) & C_SHARED ? 0 : 128 /* PRIVATE */))
static int cond_wake(void *c, int n) {
    int saved = errno;
    __sync_fetch_and_add(COND(c), C_STEP);
    syscall(__NR_futex, c, FUTEX(1 /* WAKE */, c), n, NULL, NULL, 0);
    errno = saved;
    return 0;
}
FN(int, pthread_cond_signal, void *c) { return cond_wake(c, 1); }
FN(int, pthread_cond_broadcast, void *c) { return cond_wake(c, 0x7fffffff); }
static int cond_wait(void *c, pthread_mutex_t *m, const struct timespec *rel) {
    int seq = *COND(c), saved = errno, r;
    pthread_mutex_unlock(m);
    r = syscall(__NR_futex, c, FUTEX(0 /* WAIT */, c), seq, rel, NULL, 0) < 0 ? errno : 0;
    pthread_mutex_lock(m);
    errno = saved;
    return r == ETIMEDOUT ? ETIMEDOUT : 0;
}
static int cond_until(void *c, pthread_mutex_t *m, const struct timespec *abs, clockid_t clk) {
    struct timespec now, rel;
    if (!abs) return cond_wait(c, m, NULL);
    if (abs->tv_nsec < 0 || abs->tv_nsec >= 1000000000) return EINVAL;
    clock_gettime(clk, &now);
    rel.tv_sec = abs->tv_sec - now.tv_sec;
    rel.tv_nsec = abs->tv_nsec - now.tv_nsec;
    if (rel.tv_nsec < 0) { rel.tv_nsec += 1000000000; rel.tv_sec--; }
    if (rel.tv_sec < 0) return ETIMEDOUT;
    return cond_wait(c, m, &rel);
}
FN(int, pthread_cond_wait, void *c, pthread_mutex_t *m) { return cond_wait(c, m, NULL); }
FN(int, pthread_cond_timedwait, void *c, pthread_mutex_t *m, const struct timespec *t) { return cond_until(c, m, t, *COND(c) & C_MONO ? CLOCK_MONOTONIC : CLOCK_REALTIME); }
FN(int, pthread_cond_timedwait_monotonic_np, void *c, pthread_mutex_t *m, const struct timespec *t) { return cond_until(c, m, t, CLOCK_MONOTONIC); }

/*
 * libmediandk / libnativewindow (API 21-26): the libraries do not exist on 4.x. Creation
 * fails, so callers take their fallback path and never reach the other functions.
 */
#define NOPTR(n) FN(void *, n, void) { return NULL; }
#define NOERR(n) FN(int, n, void) { return -10002; /* AMEDIA_ERROR_UNSUPPORTED */ }
#define FALSE_(n) FN(int, n, void) { return 0; }
#include "media_stubs.h"

/* C++ allocation for libandroid_support.a only (not exported). */
void *cxx_new(size_t n) __asm__("_Znwj");
void *cxx_new(size_t n) { void *p = malloc(n ? n : 1); if (!p) abort(); return p; }
void *cxx_newa(size_t n) __asm__("_Znaj");
void *cxx_newa(size_t n) { return cxx_new(n); }
void cxx_del(void *p) __asm__("_ZdlPv");
void cxx_del(void *p) { free(p); }
void cxx_dela(void *p) __asm__("_ZdaPv");
void cxx_dela(void *p) { free(p); }

/*
 * Exported names for the hidden functions of libandroid_support.a. build.sh renames those to
 * as_<name>; a plain jump keeps arguments and return values as they are.
 */
#ifdef __arm__
#define JUMP(n) __asm__(".text\n.balign 4\n.arm\n.globl " #n "\n.type " #n ", %function\n" #n ": b as_" #n "\n.size " #n ", .-" #n "\n");
#else
#define JUMP(n) __asm__(".text\n.globl " #n "\n.type " #n ", %function\n" #n ": jmp as_" #n "\n.size " #n ", .-" #n "\n");
#endif
#include "support_jumps.h"

/* Before 4.3 the linker keeps only the base name of a library, so dladdr()
 * reports "libnss3.so" without a directory and NSS can't find its neighbours.
 * Fill in the full path from /proc/self/maps, as newer systems do. */
#include <dlfcn.h>
API int dladdr(const void *addr, Dl_info *info) {
  static int (*real)(const void *, Dl_info *);
  static struct { void *base; char *path; } cache[64];
  static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
  if (!real) {
    void *h = dlopen("libdl.so", RTLD_NOW);
    int (*f)(const void *, Dl_info *) = h ? (int (*)(const void *, Dl_info *))dlsym(h, "dladdr") : 0;
    if (!f || f == dladdr) return 0;
    real = f;
  }
  int r = real(addr, info);
  if (!r || !info->dli_fname || strchr(info->dli_fname, '/')) return r;
  pthread_mutex_lock(&lock);
  int i = 0;
  while (i < 64 && cache[i].path && cache[i].base != info->dli_fbase) i++;
  if (i < 64 && !cache[i].path) {
    FILE *m = fopen("/proc/self/maps", "re");
    if (!m && errno == EINVAL) m = fopen("/proc/self/maps", "r");
    char line[600];
    while (m && fgets(line, sizeof line, m)) {
      unsigned long lo, hi;
      char *p = strchr(line, '/');
      if (!p || sscanf(line, "%lx-%lx", &lo, &hi) != 2) continue;
      if ((unsigned long)addr < lo || (unsigned long)addr >= hi) continue;
      p[strcspn(p, "\n")] = 0;
      char *copy = strdup(p);
      if (copy) { cache[i].base = info->dli_fbase; cache[i].path = copy; }
      break;
    }
    if (m) fclose(m);
  }
  if (i < 64 && cache[i].path) info->dli_fname = cache[i].path;
  pthread_mutex_unlock(&lock);
  return r;
}
