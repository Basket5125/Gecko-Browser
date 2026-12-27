/*
 * Debug aid: when /data/local/tmp/gv/crashlog exists, log fatal signals with the reason Gecko
 * recorded (gMozCrashReason) and the code addresses found on the stack. Android 4.1's debuggerd
 * often dies on Gecko's many threads and leaves no trace.
 */
#define _GNU_SOURCE
#include <android/log.h>
#include <dlfcn.h>
#include <signal.h>
#include <stdio.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/syscall.h>
#include <unistd.h>
#define L(...) __android_log_print(ANDROID_LOG_FATAL, "C16", __VA_ARGS__)
static const int sigs[] = {SIGSEGV, SIGBUS, SIGILL, SIGFPE, SIGABRT, SIGTRAP, SIGSTKFLT};
static struct sigaction old[32];
static struct { unsigned long lo, hi, base; char name[40]; } m[400];
static int nm;
static void maps(void) {
    FILE *f = fopen("/proc/self/maps", "r"); char l[400], p[5], path[200]; unsigned long a, b, o, base = 0; char last[200] = "";
    while (f && nm < 400 && fgets(l, sizeof l, f)) {
        path[0] = 0;
        if (sscanf(l, "%lx-%lx %4s %lx %*s %*s %199s", &a, &b, p, &o, path) < 4 || path[0] != '/') continue;
        if (strcmp(path, last)) { base = a - o; strcpy(last, path); }
        if (p[2] != 'x') continue;
        const char *s = strrchr(path, '/') + 1;
        m[nm].lo = a; m[nm].hi = b; m[nm].base = base; strlcpy(m[nm].name, s, sizeof m[nm].name); nm++;
    }
    if (f) fclose(f);
}
static void one(const char *tag, unsigned long v) {
    for (int i = 0; i < nm; i++) if (v >= m[i].lo && v < m[i].hi) { L("%s %s+%lx", tag, m[i].name, v - m[i].base); return; }
}
static void handler(int n, siginfo_t *si, void *uc) {
    static volatile int busy;
    if (!__sync_lock_test_and_set(&busy, 1)) {
        char tn[17] = ""; prctl(PR_GET_NAME, tn);
        L("signal %d code %d addr %p pid %d tid %d (%s)", n, si->si_code, si->si_addr, getpid(), gettid(), tn);
        void *g = dlopen("libmozglue.so", RTLD_LAZY); const char **r = g ? (const char **) dlsym(g, "gMozCrashReason") : NULL;
        L("reason: %s", r && *r ? *r : "(none)");
        maps();
        unsigned long *w = (unsigned long *) ((char *) uc + 20), pc, sp; /* mcontext after flags, link, stack_t */
#ifdef __arm__
        pc = w[3 + 15]; sp = w[3 + 13]; one("lr", w[3 + 14]);
#else
        pc = w[14]; sp = w[7]; L("eax %lx ecx %lx edx %lx", w[11], w[10], w[9]);
#endif
        one("pc", pc);
        for (int i = 0, k = 0; i < 1500 && k < 60; i++) {
            unsigned long v = ((unsigned long *) sp)[i];
            for (int j = 0; j < nm; j++) if (v >= m[j].lo && v < m[j].hi) { one("st", v); k++; break; }
        }
        L("end");
    }
    sigaction(n, &old[n], NULL);
    syscall(__NR_tgkill, getpid(), gettid(), n);
}
__attribute__((constructor)) static void init(void) {
    if (access("/data/local/tmp/gv/crashlog", F_OK)) return;
    struct sigaction sa; memset(&sa, 0, sizeof sa); sa.sa_sigaction = handler; sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    for (unsigned i = 0; i < sizeof sigs / sizeof *sigs; i++) sigaction(sigs[i], &sa, &old[sigs[i]]);
}
