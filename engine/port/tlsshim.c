/*
 * More pthread keys for Gecko on Android 4.3 and older (part of libcompat16.so).
 *
 * Bionic before Android 4.4 has only 64 TLS slots per process. Gecko's Rust code creates one
 * pthread key per thread_local! it touches and runs out of slots. Gecko's libraries link
 * against libcompat16.so ahead of libc.so, so their pthread_key_create, pthread_key_delete,
 * pthread_getspecific and pthread_setspecific resolve here. The first MAX_REAL_KEYS keys are
 * real; after that, keys are emulated inside one real key that holds a per-thread, growable
 * array of values.
 *
 * No system headers are used here.
 */

typedef int pthread_key_t;
typedef volatile int pthread_once_t;
typedef unsigned int size_t;

extern int pthread_once(pthread_once_t *once, void (*fn)(void));
extern void *dlopen(const char *name, int flags);
extern void *dlsym(void *handle, const char *name);
extern void *realloc(void *p, size_t size);
extern void free(void *p);

#define EXPORT __attribute__((visibility("default")))
/* Emulated keys are EMU_BASE + index. Real bionic keys are small numbers (or have bit 31
 * set on Android 7+), so the two never collide. Index 0 is never used: Rust treats key 0
 * as "not created yet". */
#define EMU_BASE 0x10000000
#define MAX_KEYS 4096
#define EAGAIN 11
#define ENOMEM 12
#define EINVAL 22
#define DESTRUCTOR_ROUNDS 4

typedef struct {
    int cap;
    void *v[];
} slots_t;

static int (*real_key_create)(pthread_key_t *, void (*)(void *));
static int (*real_key_delete)(pthread_key_t);
static void *(*real_getspecific)(pthread_key_t);
static int (*real_setspecific)(pthread_key_t, const void *);

static pthread_once_t init_once = 0;
static pthread_key_t master;
static int master_ok;
static int next_key = 1;
/* Real keys handed out. The rest stays free for the system: the GL driver is loaded later, needs
 * keys of its own and may crash without them (4.3 and older have about 60 per process). */
#define MAX_REAL_KEYS 16
static int real_keys;
static void (*volatile dtors[MAX_KEYS])(void *);
static volatile char live[MAX_KEYS];

static void run_dtors(void *arg) {
    slots_t *s = (slots_t *) arg;
    for (int round = 0; round < DESTRUCTOR_ROUNDS; round++) {
        int again = 0;
        for (int k = 1; k < s->cap; k++) {
            void *val = s->v[k];
            void (*dtor)(void *) = dtors[k];
            if (val && dtor && live[k]) {
                s->v[k] = 0;
                dtor(val);
                again = 1;
            }
        }
        if (!again) {
            break;
        }
    }
    /* Values stored by the destructors above went into a fresh array (the real key reads
     * NULL while its destructor runs); bionic calls run_dtors again for that one. */
    free(s);
}

static void init(void) {
    void *libc = dlopen("libc.so", 0);
    if (!libc) {
        return;
    }
    real_key_create = (int (*)(pthread_key_t *, void (*)(void *))) dlsym(libc, "pthread_key_create");
    real_key_delete = (int (*)(pthread_key_t)) dlsym(libc, "pthread_key_delete");
    real_getspecific = (void *(*)(pthread_key_t)) dlsym(libc, "pthread_getspecific");
    real_setspecific = (int (*)(pthread_key_t, const void *)) dlsym(libc, "pthread_setspecific");
    if (real_key_create && real_key_delete && real_getspecific && real_setspecific) {
        /* Taken now, before libxul's static constructors use up the slots. */
        master_ok = real_key_create(&master, run_dtors) == 0;
    }
}

__attribute__((constructor)) static void tlsshim_init(void) {
    pthread_once(&init_once, init);
}

static int emulated(pthread_key_t key) {
    return key > EMU_BASE && key < EMU_BASE + MAX_KEYS;
}

EXPORT int pthread_key_create(pthread_key_t *key, void (*dtor)(void *)) {
    pthread_once(&init_once, init);
    if (!real_key_create) {
        return EAGAIN;
    }
    int err = EAGAIN;
    if (!master_ok || __sync_fetch_and_add(&real_keys, 1) < MAX_REAL_KEYS) {
        err = real_key_create(key, dtor);
    }
    /* Android 4.1 reports "no free key" as ENOMEM, later versions as EAGAIN. */
    if ((err != EAGAIN && err != ENOMEM) || !master_ok) {
        return err;
    }
    int k = __sync_fetch_and_add(&next_key, 1);
    if (k >= MAX_KEYS) {
        return EAGAIN;
    }
    dtors[k] = dtor;
    live[k] = 1;
    __sync_synchronize();
    *key = EMU_BASE + k;
    return 0;
}

EXPORT int pthread_key_delete(pthread_key_t key) {
    if (!emulated(key)) {
        return real_key_delete ? real_key_delete(key) : EINVAL;
    }
    int k = key - EMU_BASE;
    if (!live[k]) {
        return EINVAL;
    }
    live[k] = 0;
    dtors[k] = 0;
    return 0;
}

EXPORT void *pthread_getspecific(pthread_key_t key) {
    if (!emulated(key)) {
        return real_getspecific ? real_getspecific(key) : 0;
    }
    int k = key - EMU_BASE;
    slots_t *s = (slots_t *) real_getspecific(master);
    return (s && k < s->cap) ? s->v[k] : 0;
}

EXPORT int pthread_setspecific(pthread_key_t key, const void *value) {
    if (!emulated(key)) {
        return real_setspecific ? real_setspecific(key, value) : EINVAL;
    }
    int k = key - EMU_BASE;
    if (!live[k]) {
        return EINVAL;
    }
    slots_t *s = (slots_t *) real_getspecific(master);
    if (!s || k >= s->cap) {
        if (!value) {
            return 0;
        }
        int cap = s ? s->cap : 0;
        int ncap = cap ? cap : 64;
        while (ncap <= k) {
            ncap *= 2;
        }
        slots_t *n = (slots_t *) realloc(s, sizeof(slots_t) + ncap * sizeof(void *));
        if (!n) {
            return ENOMEM;
        }
        for (int i = cap; i < ncap; i++) {
            n->v[i] = 0;
        }
        n->cap = ncap;
        s = n;
        real_setspecific(master, s);
    }
    s->v[k] = (void *) value;
    return 0;
}
