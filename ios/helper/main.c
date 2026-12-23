// cubejava: el proceso aparte donde vive el servidor (Java) en el iPhone.
// Uso: cubejava <JAVA_HOME> <opciones de java…>
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <unistd.h>
#include <TargetConditionals.h>

typedef int (*JLI_Launch_t)(int argc, char **argv, int jargc, const char **jargv, int appclassc, const char **appclassv,
                            const char *fullversion, const char *dotversion, const char *pname, const char *lname,
                            unsigned char javaargs, unsigned char cpwildcard, unsigned char javaw, int ergo);

#if !TARGET_OS_SIMULATOR
extern int ptrace(int request, pid_t pid, caddr_t addr, int data);
#define PT_TRACE_ME 0
#define PT_DETACH 11
extern int csops(pid_t pid, unsigned int ops, void *useraddr, size_t usersize);
#define CS_DEBUGGED 0x10000000
static int jit_ready(void) {
    unsigned int flags = 0;
    return csops(getpid(), 0, &flags, sizeof(flags)) == 0 && (flags & CS_DEBUGGED);
}
#endif

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "uso: cubejava JAVA_HOME [opciones]\n"); return 64; }
#if !TARGET_OS_SIMULATOR
    // Java crea código mientras corre; iOS solo lo permite a procesos "en depuración".
    // Con jailbreak (sin sandbox) el proceso puede pedirlo él mismo.
    if (!jit_ready()) {
        if (ptrace(PT_TRACE_ME, 0, 0, 0) != 0) fprintf(stderr, "[cubejava] ptrace: %s\n", strerror(errno));
        // Que una señal no congele el proceso esperando a un depurador que no existe
        for (int s = 1; s < 32; s++) if (s != SIGKILL && s != SIGSTOP) signal(s, SIG_DFL);
    }
    fprintf(stderr, "[cubejava] JIT %s\n", jit_ready() ? "activo" : "NO disponible");
    if (!jit_ready() && !getenv("CUBE_FORCE")) return 77;
#endif
    char path[4096];
    snprintf(path, sizeof(path), "%s/lib/libjli.dylib", argv[1]);
    setenv("JAVA_HOME", argv[1], 1);
    setenv("INTERNAL_JLI_PATH", path, 1);
    setenv("HACK_IGNORE_START_ON_FIRST_THREAD", "1", 1);
    void *jli = dlopen(path, RTLD_GLOBAL | RTLD_NOW);
    if (!jli) { fprintf(stderr, "[cubejava] %s\n", dlerror()); return 70; }
    JLI_Launch_t launch = (JLI_Launch_t)dlsym(jli, "JLI_Launch");
    if (!launch) { fprintf(stderr, "[cubejava] falta JLI_Launch\n"); return 71; }
    char java[4096];
    snprintf(java, sizeof(java), "%s/bin/java", argv[1]);
    argv[1] = java;
    return launch(argc - 1, argv + 1, 0, NULL, 0, NULL, "25", "25", "java", "openjdk", 0, 1, 0, 0);
}
