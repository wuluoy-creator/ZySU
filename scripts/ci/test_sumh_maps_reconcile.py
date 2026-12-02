#!/usr/bin/env python3
"""Exercise the production SUMH maps identity reconciliation with API doubles.

Extracts sumh_filter_maps_lines (plus its parser and rule lookup) from the
kernel source and drives it with host doubles for path resolution, allocation
and task identity. Covers rule precedence, detached-namespace dev/ino
rewrites, skip conditions, smaps metadata passthrough and fault handling.
These checks do not load a kernel or model real concurrency.
"""

import argparse
import os
from pathlib import Path
import shutil

from test_sumh_vfs_helpers import COMMON, function, run_test


def reconcile_source():
    root = Path(__file__).resolve().parents[2]
    hooks = "kernel/sumh/hooks/sumh_proc_read_hooks.c"
    uapi = (root / "uapi/sumh.h").read_text(encoding="utf-8")
    defines = "\n".join(line for line in uapi.splitlines()
                        if line.startswith("#define SUMH_MAX_LEN_PATHNAME "))
    structs = function("kernel/sumh/core/sumh_store.h",
                       "struct sumh_maps_rule_entry {") + ";"
    methods = "".join(
        function(hooks, marker)
        for marker in (
            "static int sumh_parse_maps_line(",
            "static bool sumh_maps_line_looks_like_header(",
        )
    )
    methods += "static struct sumh_maps_rule_entry *\n" + function(
        hooks, "sumh_maps_find_rule(")
    # The forward declaration differs only in the trailing `);`; anchor the
    # definition with its opening brace so the extractor picks the body.
    filter_marker = (
        "static int sumh_filter_maps_lines(const struct sumh_mount_file_proxy *proxy,\n"
        "\t\t\t\t  const char *src, size_t len, char *dst,\n"
        "\t\t\t\t  size_t dst_size, size_t *written,\n"
        "\t\t\t\t  bool *changed, bool *valid,\n"
        "\t\t\t\t  enum sumh_policy_scope scope)\n{")
    methods += function(hooks, filter_marker)

    preamble = r"""
typedef int pid_t;
#define GFP_KERNEL 0
#define PATH_MAX 4096
#define LOOKUP_FOLLOW 1
#define ENOSPC 28
#define EINVAL 22
#define MKDEV(ma, mi) (((ma) << 8) | ((mi) & 0xff))
#define MAJOR(dev) ((dev) >> 8)
#define MINOR(dev) ((dev) & 0xff)
#define STATX_BASIC_STATS 0x7ff
#define AT_STATX_SYNC_AS_STAT 0
#define min(a, b) ((a) < (b) ? (a) : (b))
#define ARRAY_SIZE(v) (sizeof(v) / sizeof((v)[0]))
enum sumh_policy_scope { SUMH_POLICY_SCOPE_NONE, SUMH_POLICY_SCOPE_VIEW, SUMH_POLICY_SCOPE_SPOOF };
struct sumh_mount_file_proxy { bool maps_reconcile; pid_t maps_install_tgid; };
struct list_head { struct list_head *next, *prev; };
#define LIST_HEAD(name) struct list_head name = { &(name), &(name) }
#define container_of(ptr, type, member) \
    ((type *)((char *)(ptr) - __builtin_offsetof(type, member)))
#define list_entry(ptr, type, member) container_of(ptr, type, member)
#define list_for_each_entry(pos, head, member) \
    for (pos = list_entry((head)->next, __typeof__(*pos), member); \
         &pos->member != (head); \
         pos = list_entry(pos->member.next, __typeof__(*pos), member))
static void list_add_tail(struct list_head *entry, struct list_head *head) {
    entry->prev = head->prev; entry->next = head;
    head->prev->next = entry; head->prev = entry;
}
static void list_del(struct list_head *entry) {
    entry->next->prev = entry->prev; entry->prev->next = entry->next;
}
static int memcmp(const void *a, const void *b, size_t n) {
    const unsigned char *x = a, *y = b;
    for (size_t i = 0; i < n; i++) if (x[i] != y[i]) return x[i] - y[i];
    return 0;
}
static int strscpy(char *dst, const char *src, size_t n) {
    size_t i = 0;
    if (!n) return -7;
    while (i + 1 < n && src[i]) { dst[i] = src[i]; i++; }
    dst[i] = 0;
    return src[i] ? -7 : (int)i;
}
static unsigned long simple_strtoul(const char *cp, char **endp, unsigned int base) {
    unsigned long result = 0;
    while (*cp == ' ') cp++;
    for (;;) {
        int c = *cp, digit;
        if (c >= '0' && c <= '9') digit = c - '0';
        else if (c >= 'a' && c <= 'f') digit = c - 'a' + 10;
        else if (c >= 'A' && c <= 'F') digit = c - 'A' + 10;
        else break;
        if (digit >= (int)base) break;
        result = result * base + digit;
        cp++;
    }
    if (endp) *endp = (char *)cp;
    return result;
}
static int isxdigit(int c) {
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') ||
           (c >= 'A' && c <= 'F');
}
/* Minimal formatter for the maps header format only. */
static int scnprintf(char *buf, size_t size, const char *fmt, ...) {
    __builtin_va_list ap;
    size_t used = 0, total = 0;
    __builtin_va_start(ap, fmt);
    if (size) buf[0] = 0;
    while (*fmt) {
        if (*fmt != '%') {
            total++;
            if (used + 1 < size) buf[used++] = *fmt;
            fmt++;
            continue;
        }
        fmt++;
        int zero = 0, width = 0;
        if (*fmt == '0') { zero = 1; fmt++; }
        while (*fmt >= '0' && *fmt <= '9') width = width * 10 + (*fmt++ - '0');
        int is_long = 0;
        if (*fmt == 'l') { is_long = 1; fmt++; }
        char conv = *fmt++;
        if (conv == 's') {
            const char *s = __builtin_va_arg(ap, const char *);
            if (!s) s = "(null)";
            while (*s) {
                total++;
                if (used + 1 < size) buf[used++] = *s;
                s++;
            }
            continue;
        }
        unsigned long v = is_long
                              ? __builtin_va_arg(ap, unsigned long)
                              : (unsigned long)__builtin_va_arg(ap,
                                                                unsigned int);
        char tmp[48];
        int n = 0;
        const char *digits = conv == 'x' ? "0123456789abcdef" : "0123456789";
        unsigned int base = conv == 'x' ? 16 : 10;
        do { tmp[n++] = digits[v % base]; v /= base; } while (v);
        int need = n > width ? n : width;
        for (int i = need; i > 0; i--) {
            char ch = i > n ? (zero ? '0' : ' ') : tmp[i - 1];
            total++;
            if (used + 1 < size) buf[used++] = ch;
        }
    }
    __builtin_va_end(ap);
    if (size) buf[used < size ? used : size - 1] = 0;
    return (int)total;
}
static int sumh_maps_mutex, lock_depth, lock_entries, bad_context;
static LIST_HEAD(sumh_maps_rules);
static void mutex_lock(int *mutex) {
    if (mutex != &sumh_maps_mutex || lock_depth) bad_context++;
    lock_depth++; lock_entries++;
}
static void mutex_unlock(int *mutex) {
    if (mutex != &sumh_maps_mutex || lock_depth != 1) bad_context++;
    lock_depth--;
}
static unsigned char blocks[64][768] __attribute__((aligned(16)));
static int blocks_used[64], live, alloc_calls, alloc_fail_at;
static void *kmalloc(size_t size, int flags) {
    (void)flags;
    if (lock_depth) bad_context++;
    if (++alloc_calls == alloc_fail_at) return NULL;
    if (size > sizeof(blocks[0])) { bad_context++; return NULL; }
    for (int i = 0; i < 64; i++) if (!blocks_used[i]) {
        blocks_used[i] = 1; live++; return blocks[i];
    }
    return NULL;
}
static void kfree(void *ptr) {
    if (!ptr) return;
    if (lock_depth) bad_context++;
    for (int i = 0; i < 64; i++) if (ptr == blocks[i] && blocks_used[i]) {
        blocks_used[i] = 0; live--; return;
    }
    bad_context++;
}
struct super_block { unsigned long s_dev; };
struct inode { struct super_block *i_sb; unsigned long i_ino; };
struct dentry { struct inode *d_inode; };
struct path { struct dentry *dentry; };
struct kstat { unsigned long dev; unsigned long long ino; };
struct task_struct { int unused; };
static struct task_struct task;
static struct task_struct *current = &task;
static int current_tgid;
static pid_t task_tgid_vnr(struct task_struct *t) { (void)t; return current_tgid; }
static struct super_block sb_line = { 0x710 }, sb_other = { 0xf28 };
static struct inode inode_line = { &sb_line, 123 }, inode_other = { &sb_other, 456 };
static struct inode inode_line_same = { &sb_line, 789 };
static struct inode inode_other_same_ino = { &sb_other, 789 };
static struct dentry dentry_line = { &inode_line }, dentry_other = { &inode_other };
static struct dentry dentry_line_same = { &inode_line_same };
static struct dentry dentry_other_same_ino = { &inode_other_same_ino };
static struct path path_line = { &dentry_line }, path_other = { &dentry_other };
static struct path path_line_same = { &dentry_line_same };
static struct path path_other_same_ino = { &dentry_other_same_ino };
static char long_path[300];
static struct super_block sb_long = { 0xab };
static struct inode inode_long = { &sb_long, 777 };
static struct dentry dentry_long = { &inode_long };
static struct path path_long = { &dentry_long };
struct resolve_entry {
    const char *path;
    struct path *resolved;
    unsigned long stat_dev;
    unsigned long stat_ino;
};
static struct resolve_entry resolves[] = {
    { "/system/framework/arm64/boot.oat", &path_other, 0xf28, 456 },
    { "/apex/com.android.runtime/lib64/bionic/libc.so", &path_line_same,
      0x710, 789 },
    { "/system/lib64/libandroid.so", &path_other_same_ino, 0xf28, 789 },
    { NULL, &path_long, 0xab, 777 },
};
static int path_calls, stat_calls, resolve_off, stat_fail;
static char last_kern_path[PATH_MAX];
static struct inode *d_inode(struct dentry *dentry) {
    return dentry ? dentry->d_inode : NULL;
}
static int kern_path(const char *pathname, unsigned int flags, struct path *out) {
    (void)flags;
    path_calls++;
    size_t i = 0;
    while (pathname[i] && i < sizeof(last_kern_path) - 1) {
        last_kern_path[i] = pathname[i];
        i++;
    }
    last_kern_path[i] = 0;
    if (resolve_off) return -2;
    for (size_t r = 0; r < ARRAY_SIZE(resolves); r++) {
        if (!resolves[r].path) continue;
        if (!strcmp(pathname, resolves[r].path)) {
            *out = *resolves[r].resolved;
            return 0;
        }
    }
    return -2;
}
static int vfs_getattr(struct path *p, struct kstat *k, unsigned int mask,
                       unsigned int flags) {
    (void)mask; (void)flags;
    stat_calls++;
    if (stat_fail) return -2;
    for (size_t r = 0; r < ARRAY_SIZE(resolves); r++) {
        if (!resolves[r].path) continue;
        if (resolves[r].resolved->dentry == p->dentry) {
            k->dev = resolves[r].stat_dev;
            k->ino = resolves[r].stat_ino;
            return 0;
        }
    }
    return -2;
}
static void path_put(struct path *p) { (void)p; }
static bool ksu_module_mounted;
static bool clean(void) { return !bad_context && !lock_depth; }
"""
    body = r"""
static int run_filter(struct sumh_mount_file_proxy *proxy, const char *input,
                      char *out, size_t out_size, size_t *written,
                      bool *changed, enum sumh_policy_scope scope) {
    bool valid = true;
    int ret = sumh_filter_maps_lines(proxy, input, strlen(input), out,
                                     out_size, written, changed, &valid,
                                     scope);
    if (ret) return ret;
    if (written && *written < out_size) out[*written] = 0;
    return valid ? 0 : -99;
}
static int parse_one(const char *line, unsigned long *dev, unsigned long *ino,
                     const char **path) {
    unsigned long start, end, pgoff;
    char flags[5];
    size_t len = 0;
    while (line[len] && line[len] != '\n') len++;
    if (sumh_parse_maps_line(line, len, &start, &end, flags, &pgoff, dev,
                             ino, path))
        return 1;
    return 0;
}
static int expect_line(const char *line, unsigned long dev, unsigned long ino,
                       const char *path) {
    unsigned long gdev, gino;
    const char *gpath;
    char gpathbuf[PATH_MAX];
    size_t n = 0;
    if (parse_one(line, &gdev, &gino, &gpath)) return 1;
    if (gdev != dev || gino != ino) return 2;
    while (gpath[n] && gpath[n] != '\n' && n < sizeof(gpathbuf) - 1) {
        gpathbuf[n] = gpath[n];
        n++;
    }
    gpathbuf[n] = 0;
    return strcmp(gpathbuf, path) ? 3 : 0;
}
static int build_line(char *buf, size_t size, unsigned long start,
                      unsigned long end, const char *flags, unsigned long dev,
                      unsigned long ino, const char *path) {
    return scnprintf(buf, size, "%08lx-%08lx %s %08lx %02x:%02x %lu %s\n",
                     start, end, flags, 0UL, (unsigned int)MAJOR(dev),
                     (unsigned int)MINOR(dev), ino, path);
}
int main(void) {
    static const char line_boot[] =
        "00001000-00002000 r--p 00000000 07:10 123 /system/framework/arm64/boot.oat\n";
    static const char line_libc[] =
        "00003000-00004000 r-xp 00001000 07:10 789 /apex/com.android.runtime/lib64/bionic/libc.so\n";
    static const char line_deleted[] =
        "00005000-00006000 r--p 00000000 07:10 999 /data/app/x/base.apk (deleted)\n";
    static const char line_anon[] =
        "00007000-00008000 ---p 00000000 00:00 0\n";
    static const char line_devonly[] =
        "00009000-0000a000 r--p 00000000 07:10 789 /system/lib64/libandroid.so\n";
    static const char meta[] = "Size:                  4 kB\n";
    char output[8192];
    char expected[1024];
    bool valid_holder;
    struct sumh_mount_file_proxy proxy = { 0 };
    struct sumh_maps_rule_entry rule;
    size_t written;
    bool changed;

    CHECK(sumh_filter_maps_lines(&proxy, NULL, 0, output, sizeof(output),
                                 &written, &changed, &valid_holder,
                                 SUMH_POLICY_SCOPE_SPOOF) == -EINVAL);

    /* VIEW scope: no rule lookup, no reconciliation, exact passthrough. */
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_VIEW));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1));
    CHECK(!changed && written == strlen(line_boot) && !path_calls &&
          !lock_entries && clean());

    /* VIEW reader on a module-mounted device: identity reconciliation
     * runs, explicit rules are never consulted. */
    ksu_module_mounted = true;
    proxy.maps_reconcile = true;
    proxy.maps_install_tgid = 17;
    current_tgid = 17;
    path_calls = 0;
    stat_calls = 0;
    lock_entries = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_VIEW));
    CHECK(!expect_line(output, 0xf28, 456,
                       "/system/framework/arm64/boot.oat"));
    CHECK(changed && written == strlen(output) && path_calls == 1 &&
          stat_calls == 1 && !lock_entries && clean());
    ksu_module_mounted = false;
    proxy.maps_reconcile = false;
    path_calls = 0;
    stat_calls = 0;

    /* SPOOF without reconcile: rule lookup runs, resolution does not. */
    output[0] = 0;
    proxy.maps_reconcile = false;
    proxy.maps_install_tgid = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1));
    CHECK(!changed && lock_entries == 1 && !path_calls && clean());

    /* Reconcile armed but reader tgid differs: resolution must not run. */
    proxy.maps_reconcile = true;
    proxy.maps_install_tgid = 42;
    current_tgid = 17;
    ksu_module_mounted = true;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1) && !path_calls);

    /* A proxy whose reconciliation is not armed passes lines through
     * unchanged (install-time arming no longer depends on mount state). */
    proxy.maps_reconcile = false;
    proxy.maps_install_tgid = 17;
    ksu_module_mounted = false;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1) && !path_calls);

    /* Armed and detached: dev/ino are rewritten to the stat() identity
     * (overlayfs pseudo device), not the raw inode fields. */
    proxy.maps_reconcile = true;
    ksu_module_mounted = true;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!expect_line(output, 0xf28, 456,
                       "/system/framework/arm64/boot.oat"));
    CHECK(changed && written == strlen(output) && path_calls == 1 &&
          stat_calls == 1);
    CHECK(!strcmp(last_kern_path, "/system/framework/arm64/boot.oat"));
    build_line(expected, sizeof(expected), 0x1000, 0x2000, "r--p", 0xf28, 456,
               "/system/framework/arm64/boot.oat");
    CHECK(!memcmp(output, expected, strlen(expected) + 1));

    /* Same identity: untouched line, resolution still consulted. */
    path_calls = 0;
    stat_calls = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_libc, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_libc, strlen(line_libc) + 1));
    CHECK(!changed && path_calls == 1 && stat_calls == 1 && clean());

    /* Deleted pathname fails resolution and is left unchanged. */
    path_calls = 0;
    stat_calls = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_deleted, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_deleted, strlen(line_deleted) + 1));
    CHECK(!changed && path_calls == 1 && !stat_calls);

    /* Empty pathname (anonymous mapping) skips resolution. */
    path_calls = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_anon, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_anon, strlen(line_anon) + 1));
    CHECK(!changed && !path_calls);

    /* Device-only change is still rewritten. */
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_devonly, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!expect_line(output, 0xf28, 789, "/system/lib64/libandroid.so"));
    CHECK(changed);

    /* Resolution failure leaves the line byte-identical. */
    resolve_off = 1;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1) && !changed);
    resolve_off = 0;

    /* getattr failure leaves the line byte-identical as well. */
    stat_fail = 1;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!memcmp(output, line_boot, strlen(line_boot) + 1) && !changed);
    stat_fail = 0;

    /* Mixed stream: changed line, identical line, smaps metadata. */
    {
        char mixed[4096];
        size_t mixed_len = 0, pos = 0;
        memcpy(mixed + mixed_len, line_boot, strlen(line_boot));
        mixed_len += strlen(line_boot);
        memcpy(mixed + mixed_len, meta, strlen(meta));
        mixed_len += strlen(meta);
        memcpy(mixed + mixed_len, line_libc, strlen(line_libc));
        mixed_len += strlen(line_libc);
        mixed[mixed_len] = 0;
        output[0] = 0;
        CHECK(!run_filter(&proxy, mixed, output, sizeof(output), &written,
                          &changed, SUMH_POLICY_SCOPE_SPOOF));
        build_line(expected, sizeof(expected), 0x1000, 0x2000, "r--p", 0xf28,
                   456, "/system/framework/arm64/boot.oat");
        CHECK(!memcmp(output, expected, strlen(expected)));
        pos += strlen(expected);
        CHECK(!memcmp(output + pos, meta, strlen(meta)));
        pos += strlen(meta);
        CHECK(!memcmp(output + pos, line_libc, strlen(line_libc)));
        pos += strlen(line_libc);
        CHECK(output[pos] == 0 && changed && written == pos);
    }

    /* Explicit rules take precedence: no resolution call, rule identity. */
    memset(&rule, 0, sizeof(rule));
    rule.target_ino = 123;
    rule.target_dev = 0x710;
    rule.spoofed_ino = 9999;
    rule.spoofed_dev = 0xabc;
    strscpy(rule.spoofed_pathname, "/system/lib64/library.so",
            sizeof(rule.spoofed_pathname));
    list_add_tail(&rule.list, &sumh_maps_rules);
    path_calls = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_SPOOF));
    CHECK(!expect_line(output, 0xabc, 9999, "/system/lib64/library.so"));
    CHECK(changed && !path_calls && clean());
    /* Explicit rules apply to SPOOF readers only: a VIEW reader still
     * reconciles identity but never consults the rule table. */
    path_calls = 0;
    lock_entries = 0;
    output[0] = 0;
    CHECK(!run_filter(&proxy, line_boot, output, sizeof(output), &written,
                      &changed, SUMH_POLICY_SCOPE_VIEW));
    CHECK(!expect_line(output, 0xf28, 456,
                       "/system/framework/arm64/boot.oat"));
    CHECK(changed && path_calls == 1 && !lock_entries && clean());
    list_del(&rule.list);

    /* Long pathname exercises the allocation path. */
    {
        size_t i;
        for (i = 0; i < sizeof(long_path) - 1; i++) long_path[i] = 'y';
        long_path[0] = '/';
        long_path[1] = 'd';
        long_path[2] = 'a';
        long_path[3] = 't';
        long_path[4] = 'a';
        long_path[5] = '/';
        long_path[sizeof(long_path) - 1] = 0;
        CHECK(strlen(long_path) >= 256);
        resolves[ARRAY_SIZE(resolves) - 1].path = long_path;
        build_line(expected, sizeof(expected), 0x1000, 0x2000, "r--p",
                   0x70a, 123, long_path);
        alloc_calls = 0;
        output[0] = 0;
        CHECK(!run_filter(&proxy, expected, output, sizeof(output), &written,
                          &changed, SUMH_POLICY_SCOPE_SPOOF));
        CHECK(changed && written == strlen(output));
        CHECK(expect_line(output, 0xab, 777, long_path) == 0);
        CHECK(alloc_calls == 1 && live == 0 && clean());

        /* Allocation failure leaves the line unchanged. */
        alloc_fail_at = 1;
        alloc_calls = 0;
        output[0] = 0;
        CHECK(!run_filter(&proxy, expected, output, sizeof(output), &written,
                          &changed, SUMH_POLICY_SCOPE_SPOOF));
        CHECK(!memcmp(output, expected, strlen(expected) + 1) && !changed);
        CHECK(alloc_calls == 1 && live == 0 && clean());
        alloc_fail_at = 0;
    }

    /* Output shorter than one line fails with -ENOSPC. */
    CHECK(run_filter(&proxy, line_boot, output, 8, &written, &changed,
                     SUMH_POLICY_SCOPE_SPOOF) == -ENOSPC);

    CHECK(clean());
    return 0;
}
"""
    return COMMON + preamble + defines + "\n" + structs + methods + body


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cc", default=os.environ.get("CC") or shutil.which("clang") or shutil.which("cc"))
    args = parser.parse_args()
    if not args.cc:
        parser.error("a C compiler is required; pass --cc")
    compiler = shutil.which(args.cc) or str(Path(args.cc).resolve())
    run_test(compiler, "maps-reconcile", reconcile_source())