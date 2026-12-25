#ifndef Bridge_h
#define Bridge_h
#include <spawn.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/sysctl.h>
#include <sys/wait.h>
#include <zlib.h>
int cube_main(int argc, char **argv, int own);
void cube_keep_app(void);
int proc_pid_rusage(int pid, int flavor, void *buffer);
static inline int cube_usage(int pid, unsigned long long *mem, unsigned long long *cpu) {
    struct rusage_info_v2 r;
    if (proc_pid_rusage(pid, RUSAGE_INFO_V2, &r) != 0) return -1;
    *mem = r.ri_phys_footprint; *cpu = r.ri_user_time + r.ri_system_time;
    return 0;
}
static inline int cube_exited(int status) { return WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status); }
#endif
