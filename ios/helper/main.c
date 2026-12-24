// cubejava: el proceso aparte donde vive el servidor (Java) en el iPhone.
//   cubejava --check                         → 0 si este iPhone deja correr Java a toda velocidad
//   cubejava <JAVA_HOME> <MB límite> <opciones de java…>
#include <dlfcn.h>
#include <errno.h>
#include <signal.h>
#include <spawn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/sysctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#include <TargetConditionals.h>

typedef int (*JLI_Launch_t)(int argc, char **argv, int jargc, const char **jargv, int appclassc, const char **appclassv,
                            const char *fullversion, const char *dotversion, const char *pname, const char *lname,
                            unsigned char javaargs, unsigned char cpwildcard, unsigned char javaw, int ergo);
extern char **environ;

#if TARGET_OS_SIMULATOR
static int jit_ready(void) { return 1; }
static void enable_jit(const char *self, int own) { (void)self; (void)own; }
static void raise_memory(int mb) { (void)mb; }
static int trace_child(void) { return 0; }
void cube_keep_app(void) {}
#else
#define PT_TRACE_ME 0
#define PT_DETACH 11
#define CS_DEBUGGED 0x10000000
extern int ptrace(int request, pid_t pid, caddr_t addr, int data);
extern int csops(pid_t pid, unsigned int ops, void *useraddr, size_t usersize);
extern int memorystatus_control(uint32_t command, int32_t pid, uint32_t flags, void *buffer, size_t buffersize);

static int jit_ready(void) {
    uint32_t flags = 0;
    return csops(getpid(), 0, &flags, sizeof(flags)) == 0 && (flags & CS_DEBUGGED);
}
static int trace_child(void) { return ptrace(PT_TRACE_ME, 0, 0, 0); }

// Java crea código mientras corre y iOS solo lo permite a procesos "en depuración".
// Sin sandbox (jailbreak) basta con que un hijo nuestro pida ser depurado: los dos quedan marcados.
static void enable_jit(const char *self, int own) {
    if (jit_ready()) return;
    pid_t pid = 0;
    char *direct[] = {(char *)self, "--trace", NULL}, *through[] = {(char *)self, "--cubejava", "--trace", NULL};
    char **args = own ? through : direct;
    int r = posix_spawn(&pid, self, NULL, NULL, args, environ);
    if (r != 0) { fprintf(stderr, "[cubejava] posix_spawn: %s\n", strerror(r)); return; }
    waitpid(pid, NULL, WUNTRACED);
    ptrace(PT_DETACH, pid, NULL, 0);
    kill(pid, SIGKILL);
    waitpid(pid, NULL, 0);
}

// iOS cierra primero los procesos con prioridad baja y los que pasan su límite de memoria.
// Desde iOS 16 (Darwin 22) la escala de prioridades va de 10 en 10: lo que antes era 10 (app al frente)
// ahora es 100, y un 10 significa "casi sin uso", el primero que se cierra.
static void raise_memory(int mb) {
    char rel[32] = ""; size_t n = sizeof(rel) - 1;
    sysctlbyname("kern.osrelease", rel, &n, NULL, 0);
    int scale = atoi(rel) >= 22 ? 10 : 1;
    struct { int32_t priority; uint64_t user_data; } prio = {14 * scale, 0};
    int a = 0, b = 0;
    if (mb > 0 && memorystatus_control(6, getpid(), (uint32_t)mb, NULL, 0) != 0) a = errno;
    if (memorystatus_control(2, getpid(), 0, &prio, sizeof(prio)) != 0) b = errno;
    printf("[cubejava] Darwin %s: límite %d MB (%s), prioridad %d (%s)\n", rel, mb, a ? strerror(a) : "bien", prio.priority, b ? strerror(b) : "bien");
    fflush(stdout);
}

// La app comparte la RAM con el servidor: con poca memoria libre, iOS la cerraba a ella primero.
void cube_keep_app(void) {
    char rel[32] = ""; size_t n = sizeof(rel) - 1;
    sysctlbyname("kern.osrelease", rel, &n, NULL, 0);
    struct { int32_t priority; uint64_t user_data; } prio = {13 * (atoi(rel) >= 22 ? 10 : 1), 0};
    memorystatus_control(2, getpid(), 0, &prio, sizeof(prio));
}
#endif

static JLI_Launch_t g_launch;
static int g_argc;
static char **g_argv;
static int go(void) { return g_launch(g_argc, g_argv, 0, NULL, 0, NULL, "25", "25", "java", "openjdk", 0, 1, 0, 0); }

// own: 1 si se llama desde el ejecutable de la app (CubeHost --cubejava …), 0 si es el programa aparte.
int cube_main(int argc, char **argv, int own) {
    // En los sistemas de Apple, Java abre un hilo nuevo y vuelve a llamar a main() desde ahí
    if (g_launch) return go();
    char *self = argv[0];
    argc -= own; argv += own;
    if (argc >= 2 && strcmp(argv[1], "--trace") == 0) return trace_child();
    enable_jit(self, own);
    if (argc >= 2 && strcmp(argv[1], "--check") == 0) return jit_ready() ? 0 : 77;
    if (argc < 4) { fprintf(stderr, "uso: cubejava JAVA_HOME MB [opciones]\n"); return 64; }
    if (!jit_ready()) { fprintf(stderr, "[cubejava] iOS no dio permiso para correr Java (hace falta jailbreak)\n"); return 77; }
    raise_memory(atoi(argv[2]));
    const char *cwd = getenv("CUBE_CWD");
    if (cwd && chdir(cwd) != 0) fprintf(stderr, "[cubejava] %s: %s\n", cwd, strerror(errno));
    for (int s = 1; s < 32; s++) if (s != SIGKILL && s != SIGSTOP) signal(s, s == SIGPIPE ? SIG_IGN : SIG_DFL);

    static char path[4096], java[4096];
    snprintf(path, sizeof(path), "%s/lib/libjli.dylib", argv[1]);
    snprintf(java, sizeof(java), "%s/bin/java", argv[1]);
    setenv("JAVA_HOME", argv[1], 1);
    setenv("INTERNAL_JLI_PATH", path, 1);
    void *jli = dlopen(path, RTLD_GLOBAL | RTLD_NOW);
    if (!jli) { fprintf(stderr, "[cubejava] %s\n", dlerror()); return 70; }
    g_launch = (JLI_Launch_t)dlsym(jli, "JLI_Launch");
    if (!g_launch) { fprintf(stderr, "[cubejava] falta JLI_Launch\n"); return 71; }
    argv[2] = java;
    g_argc = argc - 2; g_argv = argv + 2;
    return go();
}

#ifdef STANDALONE
int main(int argc, char **argv) { return cube_main(argc, argv, 0); }
#endif
