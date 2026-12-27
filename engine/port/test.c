#include <dlfcn.h>
/* Runs on the device: checks the parts of libcompat16 that can go wrong silently. */
#include <errno.h>
#include <link.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include <sys/auxv.h>
#include <sys/syscall.h>
#include <android/sharedmem.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <fcntl.h>
#include <stdlib.h>
#include <unistd.h>
#include <time.h>
#include <locale.h>
#include <math.h>
#include <wchar.h>
#include <netinet/in.h>
static int fails;
#define T(x) do { int ok = !!(x); fprintf(stderr, "%s %s\n", ok ? "ok  " : "FAIL", #x); fails += !ok; } while (0)
static pthread_mutex_t m = PTHREAD_MUTEX_INITIALIZER; static pthread_cond_t c; static int flag;
static double now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec + t.tv_nsec / 1e9; }
static void *waker(void *a) { usleep(50000); pthread_mutex_lock(&m); flag = 1; pthread_cond_broadcast(&c); pthread_mutex_unlock(&m); return a; }
static int cb(struct dl_phdr_info *i, size_t s, void *d) { (void) s;
  for (int k = 0; k < i->dlpi_phnum; k++) { const ElfW(Phdr) *p = &i->dlpi_phdr[k]; unsigned long a = i->dlpi_addr + p->p_vaddr;
    if (p->p_type == PT_LOAD && (unsigned long) cb >= a && (unsigned long) cb < a + p->p_memsz) *(int *) d = 1; } return 0; }
int main(void) {
  pthread_condattr_t a; pthread_condattr_init(&a); T(!pthread_condattr_setclock(&a, CLOCK_MONOTONIC)); pthread_cond_init(&c, &a);
  struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); t.tv_nsec += 200000000; if (t.tv_nsec >= 1000000000) { t.tv_nsec -= 1000000000; t.tv_sec++; }
  double s = now(); pthread_mutex_lock(&m); int r; do r = pthread_cond_timedwait(&c, &m, &t); while (!r); double e = now() - s;
  T(r == ETIMEDOUT); T(e > 0.15 && e < 1.0);
  pthread_t th; pthread_create(&th, 0, waker, 0); while (!flag) pthread_cond_wait(&c, &m); pthread_mutex_unlock(&m); pthread_join(th, 0); T(flag);
  int found = 0; dl_iterate_phdr(cb, &found); T(found);
  T(getauxval(AT_PAGESZ) == 4096);
  T(strtof("1.5", 0) == 1.5f); T(strtold("2.25", 0) == 2.25L);
  T(log2(8.0) == 3.0); locale_t lc = newlocale(LC_ALL_MASK, "C", 0); T(lc); T(strtoll_l("-77", 0, 10, lc) == -77); T(!strcmp(localeconv()->decimal_point, "."));
  wchar_t w[4]; const char *mb = "\xc4\x85x"; mbstate_t ms; memset(&ms, 0, sizeof ms); T(mbsnrtowcs(w, &mb, 3, 4, &ms) == 2 && w[0] == 0x105);
  T(in6addr_loopback.s6_addr[15] == 1 && !in6addr_any.s6_addr[15]);
  { int f = open("/data/local/tmp/c16.bin", O_RDWR | O_CREAT | O_TRUNC, 0600); struct stat64 q; T(!posix_fallocate(f, 0, 65536)); T(!fstat64(f, &q) && q.st_size == 65536);
    pwrite64(f, "Z", 1, 40960); char *a = mmap64(0, 4096, PROT_READ, MAP_SHARED, f, 40960); T(a != MAP_FAILED && a[0] == 'Z'); close(f); unlink("/data/local/tmp/c16.bin"); }
  errno = 0; T(syscall(__NR_close, 9999) == -1 && errno == EBADF);
  { Dl_info di; extern int posix_fallocate(int, off_t, off_t); T(dladdr((void *)&posix_fallocate, &di) && di.dli_fname[0] == '/' && !access(di.dli_fname, R_OK)); printf("dladdr: %s\n", di.dli_fname); }
  volatile size_t big = (size_t) -1; T(strnlen("abc", big) == 3); T(strnlen("abc", 2) == 2);
  struct stat64 st; T(!stat64("/system/build.prop", &st) && st.st_size > 100);
  int fd = open64("/system/build.prop", O_RDONLY); void *p = mmap64(0, 4096, PROT_READ, MAP_PRIVATE, fd, 0); T(p != MAP_FAILED);
  int sm = ASharedMemory_create("t", 8192); T(sm >= 0); T(ASharedMemory_getSize(sm) == 8192);
  char *w1 = mmap(0, 8192, PROT_READ | PROT_WRITE, MAP_SHARED, sm, 0); T(w1 != MAP_FAILED); w1[5000] = 7;
  T(!ASharedMemory_setProt(sm, PROT_READ)); T(mmap(0, 8192, PROT_READ | PROT_WRITE, MAP_SHARED, sm, 0) == MAP_FAILED);
  char *r1 = mmap(0, 8192, PROT_READ, MAP_SHARED, sm, 0); T(r1 != MAP_FAILED && r1[5000] == 7);
  pthread_key_t k[200]; int n = 0, ke = 0; while (n < 200 && !(ke = pthread_key_create(&k[n], 0))) n++; fprintf(stderr, "keys=%d err=%d last=%x\n", n, ke, n ? (unsigned) k[n-1] : 0); T(n == 200);
  int good = 1; for (int i = 0; i < n; i++) pthread_setspecific(k[i], (void *) (long) (i + 1)); for (int i = 0; i < n; i++) good &= pthread_getspecific(k[i]) == (void *) (long) (i + 1); T(good);
  fprintf(stderr, "fails=%d\n", fails); return fails; }
