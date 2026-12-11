"""Run isolated SUMH VFS helper regressions against the actual C functions.

The small kernel API doubles make these runnable without a Linux kernel tree.
Use --cc with a native C compiler, or an NDK clang on Windows (no CRT needed).
These tests do not replace a kernel build or concurrent on-device validation.
"""

import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[2]


def function(path, marker):
    text = (ROOT / path).read_text(encoding="utf-8")
    start = text.index(marker)
    opening = text.index("{", start)
    depth = 1
    end = opening + 1
    while depth:
        depth += (text[end] == "{") - (text[end] == "}")
        end += 1
    return text[start:end]


COMMON = r"""
typedef __SIZE_TYPE__ size_t;
typedef __PTRDIFF_TYPE__ ssize_t;
typedef _Bool bool;
#define true 1
#define false 0
#define NULL ((void *)0)
#define SUMH_NOCFI
#define CHECK(test) do { if (!(test)) return __LINE__; } while (0)
#define offsetof(type, member) __builtin_offsetof(type, member)
#define container_of(ptr, type, member) \
    ((type *)((char *)(ptr) - offsetof(type, member)))
void *memset(void *dst, int value, size_t n) {
    char *d = dst; for (size_t i = 0; i < n; i++) d[i] = value; return dst;
}
void *memcpy(void *dst, const void *src, size_t n) {
    char *d = dst; const char *s = src;
    for (size_t i = 0; i < n; i++) d[i] = s[i];
    return dst;
}
static void *memmove(void *dst, const void *src, size_t n) {
    char *d = dst; const char *s = src;
    if (d < s) for (size_t i = 0; i < n; i++) d[i] = s[i];
    else for (size_t i = n; i > 0; i--) d[i - 1] = s[i - 1];
    return dst;
}
static size_t strlen(const char *s) { size_t n = 0; while (s[n]) n++; return n; }
static size_t strnlen(const char *s, size_t max) {
    size_t n = 0; while (n < max && s[n]) n++; return n;
}
static int strncmp(const char *a, const char *b, size_t n) {
    for (size_t i = 0; i < n; i++) {
        if (a[i] != b[i]) return (unsigned char)a[i] - (unsigned char)b[i];
        if (!a[i]) break;
    }
    return 0;
}
static int strcmp(const char *a, const char *b) {
    return strncmp(a, b, strlen(a) + 1);
}
"""


def projection_helpers():
    """Extract the shared identity-projection walk and its release helper."""
    proj = function("kernel/sumh/features/sumh_vfs_view.c",
                    "static void sumh_view_project(")
    put = function("kernel/sumh/features/sumh_vfs_view.c",
                   "static void sumh_view_proj_put(")
    return proj + put


# Hidden-ID set fakes shared by every wrapper test. The walk treats the set
# as an opaque classification oracle; the fakes drive it through hidden_ids
# and generation knobs. Requires struct path from the source preamble.
PROJECTION_FAKES = r"""
struct sumh_view_proj {
    struct path root;
    struct path projected;
    bool changed;
    bool hidden;
};
struct sumh_view_hidden_set { unsigned long long generation; };
static struct sumh_view_hidden_set fake_set;
static unsigned int hidden_ids[8];
static int hidden_count;
static int set_generation = 2;
static int set_available = 1;
static int flip_on_hit;
static unsigned long long ksu_mount_policy_generation(void) {
    return (unsigned long long)set_generation;
}
static struct sumh_view_hidden_set *sumh_view_hidden_set_get(void *ns,
                                                             const struct path *root) {
    (void)ns; (void)root;
    if (!set_available || (set_generation & 1)) return NULL;
    fake_set.generation = set_generation;
    return &fake_set;
}
static void sumh_view_hidden_set_put(struct sumh_view_hidden_set *s) { (void)s; }
static bool sumh_view_hidden_set_has(const struct sumh_view_hidden_set *s,
                                     unsigned int id) {
    (void)s;
    for (int i = 0; i < hidden_count; i++)
        if (hidden_ids[i] == id) return true;
    if (flip_on_hit) set_generation++;
    return false;
}
"""

# Mount model shared by the wrapper tests: vfsmount embeds the super block,
# the namespace root mount self-parents like the kernel, and refcounts live
# on the mount struct so path_get/path_put can validate lifetimes. Types and
# statics must precede each source preamble, whose functions already call the
# helpers; the helper definitions follow the preamble.
MOUNT_TYPES = r"""
struct super_block { unsigned long s_dev; };
struct vfsmount { void *mnt_root; struct super_block *mnt_sb; };
struct mount {
    struct vfsmount mnt;
    void *mnt_ns;
    struct mount *mnt_parent;
    void *mnt_mountpoint;
    int mnt_id;
    int mnt_id_unique;
    int refs;
};
static struct super_block sb_visible, sb_hidden, sb_nested;
static char allocation[65536];
static struct mount *real_mount(struct vfsmount *m);
static void path_get(struct path *p);
static void path_put(struct path *p);
"""
MOUNT_MODEL = r"""
static struct mount *real_mount(struct vfsmount *m) {
    return container_of(m, struct mount, mnt);
}
static void path_get(struct path *p) { real_mount(p->mnt)->refs++; }
static void path_put(struct path *p) {
    if (--real_mount(p->mnt)->refs < 1) bad_lifetime++;
}
"""


def xattr_policy_source():
    preamble = r"""
typedef unsigned int uid_t;
#define PER_USER_RANGE 100000
#define FIRST_APPLICATION_UID 10000
#define LAST_APPLICATION_UID 19999
#define FIRST_ISOLATED_UID 99000
#define FIRST_APP_ZYGOTE_ISOLATED_UID 90000
#define WEBVIEW_ZYGOTE_UID 1053
#define LAST_ISOLATED_UID 99999
#define READ_ONCE(v) (v)
#define smp_load_acquire(p) (*(p))
#define __kuid_val(v) (v)
#define task_uid(t) ((t)->uid)
#define ARRAY_SIZE(v) (sizeof(v) / sizeof((v)[0]))
enum sumh_policy_scope { SUMH_POLICY_SCOPE_NONE, SUMH_POLICY_SCOPE_VIEW, SUMH_POLICY_SCOPE_SPOOF };
struct task_struct { uid_t uid; } task;
static struct task_struct *current = &task;
struct super_block { int unused; };
struct dentry { struct super_block *d_sb; };
struct sumh_xattr_sb_entry { struct super_block *sb; };
static struct sumh_xattr_sb_entry registered;
static int sumh_enabled = 1, sumh_xattr_ready = 1;
static int allowed, umount_app, resolving, rcu_depth;
#define hash_for_each_possible_rcu(table, entry, node, key) \
    for ((entry) = &registered; (entry); (entry) = NULL)
static void rcu_read_lock(void) { rcu_depth++; }
static void rcu_read_unlock(void) { rcu_depth--; }
static bool sumh_hide_rules_resolving(void) { return resolving; }
static bool ksu_app_profile_should_umount(uid_t uid) { (void)uid; return umount_app; }
static bool ksu_is_webview_zygote_umount_enabled(void) { return false; }
static bool ksu_is_allow_uid(uid_t uid) { (void)uid; return allowed; }
"""
    policy = "\n".join(
        function("kernel/policy/allowlist.h", marker)
        for marker in ("static inline bool is_appuid", "static inline bool is_isolated_process")
    )
    policy += "\n".join(
        function("kernel/sumh/policy/sumh_path_policy.c", marker)
        for marker in ("bool sumh_policy_uid_should_umount",
                       "static enum sumh_policy_scope sumh_policy_scope_for_uid",
                       "enum sumh_policy_scope sumh_policy_current_scope",
                       "bool sumh_policy_current_is_spoof_target",
                       "bool sumh_policy_current_is_isolated",
                       "bool sumh_policy_current_is_mount_view_target")
    )
    target = function("kernel/sumh/features/sumh_vfs_view.c", "static bool sumh_xattr_target")
    body = r"""
int main(void) {
    struct super_block overlay, ordinary;
    struct dentry mounted = { &overlay }, unregistered = { &ordinary }, invalid = { NULL };
    const uid_t retained[] = { 10000, 12345, 19999, 110000, 212345 };
    const uid_t isolated[] = { 90000, 98999, 99000, 99999, 190000, 299999 };
    const uid_t excluded[] = { 0, 1000, 2000, 9999, 20000, 89999, 100000, 102000 };

    registered.sb = &overlay;
    for (size_t i = 0; i < ARRAY_SIZE(retained); i++) {
        task.uid = retained[i];
        umount_app = 0;
        CHECK(sumh_policy_current_scope() == SUMH_POLICY_SCOPE_VIEW);
        CHECK(sumh_xattr_target(&mounted));
        CHECK(!sumh_xattr_target(&unregistered));
        umount_app = 1;
        CHECK(sumh_policy_current_scope() == SUMH_POLICY_SCOPE_SPOOF);
        CHECK(sumh_xattr_target(&mounted));
        allowed = 1;
        CHECK(!sumh_xattr_target(&mounted));
        umount_app = 0;
        CHECK(!sumh_xattr_target(&mounted));
        allowed = 0;
    }
    for (size_t i = 0; i < ARRAY_SIZE(isolated); i++) {
        task.uid = isolated[i];
        CHECK(sumh_xattr_target(&mounted));
    }
    for (size_t i = 0; i < ARRAY_SIZE(excluded); i++) {
        task.uid = excluded[i];
        CHECK(!sumh_xattr_target(&mounted));
    }
    task.uid = retained[0]; umount_app = 0;
    CHECK(!sumh_xattr_target(NULL) && !sumh_xattr_target(&invalid));
    sumh_enabled = 0;
    CHECK(!sumh_xattr_target(&mounted));
    sumh_enabled = 1; resolving = 1;
    CHECK(!sumh_xattr_target(&mounted));
    resolving = 0; sumh_xattr_ready = 0;
    CHECK(!sumh_xattr_target(&mounted));
    CHECK(!rcu_depth);
    return 0;
}
"""
    return COMMON + preamble + policy + target + body


def xattr_source():
    preamble = r"""
#define EIO 5
#define ENOMEM 12
#define EFAULT 14
#define ERANGE 34
#define EOVERFLOW 75
#define GFP_KERNEL 0
#define XATTR_LIST_MAX 65536
struct dentry { int unused; };
struct sumh_view_guard { int unused; };
static struct { int xattr_spoofs; } sumh_hook_stats;
static char input[XATTR_LIST_MAX], allocated[XATTR_LIST_MAX];
static size_t input_len;
static int allocs, frees, reads, active, atomic_context, irq_context;
static int alloc_fail, native_error, invalid_count, wrong_free;
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return alloc_fail ? NULL : allocated;
}
static void kvfree(void *p) { frees++; if (p != allocated) wrong_free++; }
static ssize_t sumh_view_listxattr_orig(struct dentry *d, char *out, size_t n) {
    (void)d; reads++;
    if (native_error) return native_error;
    if (invalid_count) return n + 1;
    if (!n) return input_len;
    if (input_len > n) return -ERANGE;
    if (out) memcpy(out, input, input_len);
    return input_len;
}
static void reset(const char *data, size_t length) {
    if (data) memcpy(input, data, length);
    input_len = length;
    allocs = frees = reads = active = atomic_context = irq_context = 0;
    alloc_fail = native_error = invalid_count = wrong_free = 0;
    sumh_hook_stats.xattr_spoofs = 0;
}
"""
    body = r"""
int main(void) {
    static const char mixed[] = "security.selinux\0trusted.overlay.origin\0user.keep\0user.overlay.test\0";
    static const char kept[] = "security.selinux\0user.keep\0";
    char output[256];
    struct dentry d;
    reset(mixed, sizeof(mixed) - 1);
    CHECK(sumh_view_listxattr(&d, output, sizeof(output)) == sizeof(kept) - 1);
    CHECK(!strncmp(output, "security.selinux", 17));
    CHECK(!strncmp(output + 17, "user.keep", 10));
    CHECK(allocs == 0 && reads == 1 && active == 0 && frees == 0);
    CHECK(sumh_hook_stats.xattr_spoofs == 1);
    CHECK(sumh_view_listxattr(&d, NULL, 0) == sizeof(kept) - 1);
    CHECK(allocs == 0 && active == 0);
    CHECK(sumh_view_listxattr(&d, output, 1) == -ERANGE);
    CHECK(sumh_view_listxattr(&d, NULL, 100) == -EFAULT);
    reset("trusted.overlay.origin\0", 23);
    CHECK(sumh_view_listxattr(&d, NULL, 1) == 0);
    reset(NULL, 0);
    CHECK(sumh_view_listxattr(&d, output, sizeof(output)) == 0 && allocs == 0);
    reset(NULL, 400);
    for (size_t i = 0; i < 400; i += 10) memcpy(input + i, "user.keep\0", 10);
    CHECK(sumh_view_listxattr(&d, NULL, 0) == 400);
    CHECK(allocs == 1 && frees == 1 && reads == 2 && active == 0 && !wrong_free);
    CHECK(sumh_hook_stats.xattr_spoofs == 0);
    reset(NULL, 400); alloc_fail = 1;
    CHECK(sumh_view_listxattr(&d, NULL, 0) == -ENOMEM && active == 0 && !frees);
    reset(NULL, 0); native_error = -EIO;
    CHECK(sumh_view_listxattr(&d, NULL, 0) == -EIO && active == 0 && !allocs);
    reset("bad", 3);
    CHECK(sumh_view_listxattr(&d, output, sizeof(output)) == -EIO);
    reset(NULL, 0); invalid_count = 1;
    CHECK(sumh_view_listxattr(&d, NULL, 0) == -EOVERFLOW && active == 0);
    reset(mixed, sizeof(mixed) - 1); atomic_context = 1;
    CHECK(sumh_view_listxattr(&d, NULL, 0) == sizeof(mixed) - 1 && !allocs);
    CHECK(active == 0 && !wrong_free);
    return 0;
}
"""
    helpers = "\n".join(
        function("kernel/sumh/features/sumh_xattr_filter.h", marker)
        for marker in ("static inline bool sumh_overlay_name", "static inline ssize_t sumh_xattr_filter_list")
    )
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c", "static SUMH_NOCFI ssize_t sumh_view_listxattr")
    return COMMON + preamble + helpers + wrapper + body


def statfs_source():
    preamble = r"""
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define ELOOP 40
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 6, 0)
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct kstatfs {
    long f_type, f_bsize;
    unsigned long long f_blocks, f_bfree, f_bavail, f_files, f_ffree;
    struct { int val[2]; } f_fsid;
    long f_namelen, f_frsize, f_flags, f_spare[4];
};
struct file { void *f_cred; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct { int statfs_spoofs, statfs_entries, getattr_spoofs, getattr_entries, xattr_entries, xattr_spoofs; } sumh_hook_stats;
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static struct kstatfs backing_data, mounted_data;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error, backing_error;
static int atomic_context, irq_context, bad_lifetime;
struct kprobe { int unused; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[3], pc; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe, sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe, sumh_view_ntha_probe;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready, sumh_view_ntha_ready;
static long sumh_view_sys_name_to_handle_at(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_do_statx(int dfd, void *filename, unsigned int flags,
                             unsigned int mask, void *buffer) {
    (void)dfd; (void)filename; (void)flags; (void)mask; (void)buffer;
    return -22;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready, sumh_view_statx_ready, sumh_view_active;
static int sumh_feature_enabled_mask, mount_view_target = 1;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_getattr(void *path, void *stat, unsigned int mask,
                             unsigned int flags) {
    (void)path; (void)stat; (void)mask; (void)flags; return -EINVAL;
}
static int sumh_view_statx(int dfd, void *filename, int flags, void *stat,
                           unsigned int mask) {
    (void)dfd; (void)filename; (void)flags; (void)stat; (void)mask;
    return -EINVAL;
}
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static int sumh_view_statfs_orig(const struct path *p, struct kstatfs *out) {
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    if (reads > 1 && backing_error) return backing_error;
    *out = real_mount(p->mnt) == &visible ? backing_data : mounted_data;
    return 0;
}
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    backing_data = (struct kstatfs){ 0xe0f5e1e2, 4096, 100000, 1000, 999,
        5000, 4000, {{17, 42}}, 255, 4096, 1, {0, 0, 0, 0} };
    mounted_data = (struct kstatfs){ 0x01021994, 1024, 20000, 19999, 19999,
        1000, 999, {{63, 71}}, 127, 1024, 0, {1, 2, 3, 4} };
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = backing_error = 0;
    atomic_context = irq_context = sumh_hook_stats.statfs_spoofs = 0;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool same_statfs(const struct kstatfs *a, const struct kstatfs *b) {
    if (a->f_type != b->f_type || a->f_bsize != b->f_bsize ||
        a->f_blocks != b->f_blocks || a->f_bfree != b->f_bfree ||
        a->f_bavail != b->f_bavail || a->f_files != b->f_files ||
        a->f_ffree != b->f_ffree || a->f_fsid.val[0] != b->f_fsid.val[0] ||
        a->f_fsid.val[1] != b->f_fsid.val[1] || a->f_namelen != b->f_namelen ||
        a->f_frsize != b->f_frsize || a->f_flags != b->f_flags) return false;
    for (int i = 0; i < 4; i++) if (a->f_spare[i] != b->f_spare[i]) return false;
    return true;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    body = r"""
int main(void) {
    struct path path;
    struct kstatfs output;
    struct pt_regs regs = {0};

    /* Retaining modules must still dispatch the statfs view automatically.
     * Neither optional feature state nor module-content SPOOF scope gates it. */
    reset();
    sumh_feature_enabled_mask = SUMH_FEATURE_STATFS_SPOOF | SUMH_FEATURE_MOUNT_HIDE;
    CHECK(sumh_view_pre(&sumh_view_statfs_probe, &regs) == 1);
    CHECK(regs.pc == (__UINTPTR_TYPE__)sumh_view_statfs && sumh_view_active == 1);
    CHECK(sumh_hook_stats.statfs_entries == 1 && reads == 0);
    sumh_view_active = 0; regs.pc = 0;
    mount_view_target = 0;
    CHECK(sumh_view_pre(&sumh_view_statfs_probe, &regs) == 0 && !regs.pc);
    mount_view_target = 1;
    for (int flags = 0; flags < 3; flags++) {
        sumh_feature_enabled_mask = flags;
        CHECK(sumh_view_pre(&sumh_view_statfs_probe, &regs) == 1);
        CHECK(regs.pc == (__UINTPTR_TYPE__)sumh_view_statfs);
        sumh_view_active = 0; regs.pc = 0;
    }
    sumh_feature_enabled_mask = SUMH_FEATURE_STATFS_SPOOF | SUMH_FEATURE_MOUNT_HIDE;
    regs.pstate = PSR_I_BIT;
    CHECK(sumh_view_pre(&sumh_view_statfs_probe, &regs) == 0);
    regs.pstate = 0; sumh_statfs_ready = 0;
    CHECK(sumh_view_pre(&sumh_view_statfs_probe, &regs) == 0);
    sumh_statfs_ready = 1;
    CHECK(!sumh_view_active && !regs.pc);

    /* Mounted files remain in place, but statfs exposes the whole backing
     * partition identity, including read-only flags and capacity. */
    reset(); path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &backing_data));
    CHECK(path.mnt == &hidden.mnt && path.dentry == &hidden);
    CHECK(reads == 2 && sumh_hook_stats.statfs_spoofs == 1 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* A bind inside a tmpfs skeleton must cross both hidden mount layers. */
    reset(); path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &backing_data) && reads == 2 && clean());

    reset(); path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &backing_data));
    CHECK(reads == 1 && !sumh_hook_stats.statfs_spoofs && clean());

    /* Preserve EAGAIN when the native query itself fails. */
    reset(); path = (struct path){ &hidden.mnt, &hidden }; native_error = -EAGAIN;
    CHECK(sumh_view_statfs(&path, &output) == -EAGAIN);
    CHECK(!allocs && reads == 1 && clean());
    reset(); backing_error = -EIO;
    CHECK(sumh_view_statfs(&path, &output) == -EIO);
    CHECK(!sumh_hook_stats.statfs_spoofs && same_statfs(&output, &mounted_data));
    CHECK(reads == 2 && allocs == frees && clean());

    reset(); lock_fail = 1;
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &mounted_data) && reads == 1);
    CHECK(!sumh_hook_stats.statfs_spoofs && allocs == frees && clean());

    /* Discard a partial projection if the mount policy changes mid-walk. */
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &mounted_data) && reads == 1);
    CHECK(!sumh_hook_stats.statfs_spoofs && allocs == frees && clean());

    /* An fd outside the caller's mount namespace has no safe projection. */
    reset(); hidden.mnt_ns = NULL;
    CHECK(sumh_view_statfs(&path, &output) == 0);
    CHECK(same_statfs(&output, &mounted_data) && reads == 1 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_statfs(&path, &output) == 0 && !allocs && clean());
    CHECK(same_statfs(&output, &mounted_data));
    return 0;
}
"""
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c", "static SUMH_NOCFI int sumh_view_statfs(")
    ingress = function("kernel/sumh/features/sumh_vfs_view.c", "static int sumh_view_pre(")
    # Windows uses LLP64; model ARM64's pointer-width unsigned long for registers.
    ingress = ingress.replace("unsigned long", "__UINTPTR_TYPE__")
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + ingress + body


def getattr_source():
    preamble = r"""
typedef unsigned int u32;
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define ELOOP 40
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 6, 0)
#define STATX_BASIC_STATS 1
#define AT_STATX_SYNC_AS_STAT 2
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct kstat { unsigned long dev; unsigned int mnt_id; unsigned long ino; };
struct file { void *f_cred; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct { int getattr_spoofs, getattr_entries, statfs_spoofs, statfs_entries, xattr_entries, xattr_spoofs; } sumh_hook_stats;
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static struct kstat backing_data, mounted_data;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error;
static int atomic_context, irq_context, bad_lifetime;
struct kprobe { int unused; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[3], pc; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe, sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe, sumh_view_ntha_probe;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready, sumh_view_ntha_ready;
static long sumh_view_sys_name_to_handle_at(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_do_statx(int dfd, void *filename, unsigned int flags,
                             unsigned int mask, void *buffer) {
    (void)dfd; (void)filename; (void)flags; (void)mask; (void)buffer;
    return -22;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready = 1, sumh_view_statx_ready, sumh_view_active;
static int sumh_feature_enabled_mask, mount_view_target = 1;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_statfs(void *path, void *buf) { (void)path; (void)buf; return -EINVAL; }
static int sumh_view_statx(int dfd, void *filename, int flags, void *stat,
                           unsigned int mask) {
    (void)dfd; (void)filename; (void)flags; (void)stat; (void)mask;
    return -EINVAL;
}
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static int sumh_view_getattr_orig(const struct path *p, struct kstat *out,
                                  u32 mask, unsigned int flags) {
    (void)mask; (void)flags;
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    *out = real_mount(p->mnt) == &visible ? backing_data : mounted_data;
    return 0;
}
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    backing_data = (struct kstat){ 0xe0f5e1e2, 700, 17 };
    mounted_data = (struct kstat){ 0x01021994, 800, 63 };
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = 0;
    atomic_context = irq_context = sumh_hook_stats.getattr_spoofs = 0;
    sumh_hook_stats.getattr_entries = 0;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    body = r"""
int main(void) {
    struct path path;
    struct kstat output;
    struct pt_regs regs = {0};

    /* The getattr ingress dispatches like statfs, gated on the same view
     * target policy and the per-hook ready flag. */
    reset();
    sumh_feature_enabled_mask = SUMH_FEATURE_STATFS_SPOOF | SUMH_FEATURE_MOUNT_HIDE;
    CHECK(sumh_view_pre(&sumh_view_getattr_probe, &regs) == 1);
    CHECK(regs.pc == (__UINTPTR_TYPE__)sumh_view_getattr && sumh_view_active == 1);
    CHECK(sumh_hook_stats.getattr_entries == 1 && reads == 0);
    sumh_view_active = 0; regs.pc = 0;
    mount_view_target = 0;
    CHECK(sumh_view_pre(&sumh_view_getattr_probe, &regs) == 0 && !regs.pc);
    mount_view_target = 1;
    regs.pstate = PSR_I_BIT;
    CHECK(sumh_view_pre(&sumh_view_getattr_probe, &regs) == 0);
    regs.pstate = 0; sumh_getattr_ready = 0;
    CHECK(sumh_view_pre(&sumh_view_getattr_probe, &regs) == 0);
    sumh_getattr_ready = 1;
    CHECK(!sumh_view_active && !regs.pc);

    /* A covered file publishes the backing mount identity (dev, mnt_id)
     * while size/mode/ino keep the mounted file so open/read semantics
     * stay coherent. */
    reset(); path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_visible.s_dev && output.mnt_id == 700);
    CHECK(output.ino == mounted_data.ino);
    CHECK(path.mnt == &hidden.mnt && path.dentry == &hidden);
    CHECK(reads == 1 && sumh_hook_stats.getattr_spoofs == 1 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* A bind inside a tmpfs skeleton must cross the hidden ancestor. */
    reset(); path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_visible.s_dev && output.mnt_id == 700);
    CHECK(output.ino == mounted_data.ino);
    CHECK(reads == 1 && clean());

    reset(); path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_visible.s_dev && output.ino == backing_data.ino);
    CHECK(reads == 1 && !sumh_hook_stats.getattr_spoofs && clean());

    /* Preserve EAGAIN when the native query itself fails. */
    reset(); path = (struct path){ &hidden.mnt, &hidden }; native_error = -EAGAIN;
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == -EAGAIN);
    CHECK(!allocs && reads == 1 && clean());

    reset(); lock_fail = 1;
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_hidden.s_dev && reads == 1);
    CHECK(!sumh_hook_stats.getattr_spoofs && allocs == frees && clean());

    /* Discard a partial projection if the mount policy changes mid-walk. */
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_hidden.s_dev && reads == 1);
    CHECK(!sumh_hook_stats.getattr_spoofs && allocs == frees && clean());

    /* An fd outside the caller's mount namespace has no safe projection. */
    reset(); hidden.mnt_ns = NULL;
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0);
    CHECK(output.dev == sb_hidden.s_dev && reads == 1 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_getattr(&path, &output, STATX_BASIC_STATS,
                            AT_STATX_SYNC_AS_STAT) == 0 && !allocs && clean());
    CHECK(output.dev == sb_hidden.s_dev);
    return 0;
}
"""
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c", "static SUMH_NOCFI int sumh_view_getattr(")
    ingress = function("kernel/sumh/features/sumh_vfs_view.c", "static int sumh_view_pre(")
    # Windows uses LLP64; model ARM64's pointer-width unsigned long for registers.
    ingress = ingress.replace("unsigned long", "__UINTPTR_TYPE__")
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + ingress + body


def statx_path_source():
    preamble = r"""
typedef unsigned int u32;
#define __user
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define ENOENT 2
#define ELOOP 40
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 12, 0)
#define STATX_BASIC_STATS 1
#define AT_STATX_SYNC_AS_STAT 2
#define AT_EMPTY_PATH 0x1000
#define AT_SYMLINK_NOFOLLOW 0x100
#define AT_NO_AUTOMOUNT 0x800
#define LOOKUP_FOLLOW 1
#define LOOKUP_AUTOMOUNT 2
#define STATX_MNT_ID 0x1000
#define STATX_MNT_ID_UNIQUE 0x4000
#define IS_ERR(p) ((long)(p) == -1)
#define AT_FDCWD ((int)-100)
#define FDPUT_FPUT 1
#define FDPUT_POS_UNLOCK 2
#define fd_file(f) ((struct file *)((f).word & ~(FDPUT_FPUT | FDPUT_POS_UNLOCK)))
struct filename { int unused; };
struct fd { unsigned long word; };
static bool fd_empty(struct fd f) { return !f.word; }
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct statx { unsigned int stx_mask; __UINTPTR_TYPE__ stx_mnt_id; unsigned int stx_tail[6]; };
struct file { void *f_cred; struct path f_path; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct { int getattr_spoofs, getattr_entries, statfs_spoofs, statfs_entries, xattr_entries, xattr_spoofs; } sumh_hook_stats;
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static struct statx user_statx;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error;
static int atomic_context, irq_context, bad_lifetime, lookup_error, copy_fail;
static int lookup_calls, getname_calls, putname_calls;
struct kprobe { int unused; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[6], pc; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe;
static struct kprobe sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe, sumh_view_ntha_probe;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready, sumh_view_ntha_ready;
static long sumh_view_sys_name_to_handle_at(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_do_statx(int dfd, void *filename, unsigned int flags,
                             unsigned int mask, void *buffer) {
    (void)dfd; (void)filename; (void)flags; (void)mask; (void)buffer;
    return -22;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready = 1;
static int sumh_view_statx_ready = 1, sumh_view_active;
static int sumh_feature_enabled_mask, mount_view_target = 1;
static struct path lookup_path, fd_path;
static struct file opened_file;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_statfs(void *path, void *buf) { (void)path; (void)buf; return -EINVAL; }
static int sumh_view_getattr(void *path, void *stat, unsigned int mask,
                             unsigned int flags) {
    (void)path; (void)stat; (void)mask; (void)flags; return -EINVAL;
}
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static struct fd fdget_raw(int dfd) {
    (void)dfd;
    return (struct fd){ fd_path.dentry ? (unsigned long)&opened_file : 0 };
}
static void fdput(struct fd fd) { (void)fd; }
static struct filename *getname(const char __user *name) {
    (void)name; getname_calls++;
    return lookup_path.dentry ? (struct filename *)1 : (struct filename *)-1;
}
static void putname(struct filename *name) { (void)name; putname_calls++; }
static int filename_lookup(int dfd, struct filename *name, unsigned int flags,
                           struct path *path, struct path *root) {
    (void)dfd; (void)name; (void)flags; (void)root;
    lookup_calls++;
    if (lookup_error) return lookup_error;
    *path = lookup_path;
    path_get(path);
    return 0;
}
static int (*sumh_filename_lookup)(int, struct filename *, unsigned int,
                                   struct path *, struct path *) = filename_lookup;
static int copy_from_user(void *to, const void __user *from, size_t n) {
    (void)from;
    if (copy_fail) return 1;
    char *t = to; const char *s = (const char *)&user_statx;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static int copy_to_user(void __user *to, const void *from, size_t n) {
    (void)to;
    if (copy_fail) return 1;
    char *t = (char *)&user_statx; const char *s = from;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static long sumh_view_sys_statx_orig(const struct pt_regs *regs) {
    (void)regs;
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    user_statx.stx_mask = STATX_BASIC_STATS | STATX_MNT_ID | STATX_MNT_ID_UNIQUE;
    user_statx.stx_mnt_id = 800;
    return 0;
}
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    user_statx = (struct statx){ 0 };
    lookup_path = (struct path){ 0 };
    fd_path = (struct path){ 0 };
    opened_file = (struct file){ 0 };
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = 0;
    lookup_error = copy_fail = lookup_calls = 0;
    getname_calls = putname_calls = 0;
    atomic_context = irq_context = sumh_hook_stats.getattr_spoofs = 0;
    sumh_hook_stats.getattr_entries = 0;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    body = r"""
int main(void) {
    struct pt_regs regs = {0};

    /* The statx ingress dispatches like the other view hooks. */
    reset();
    sumh_feature_enabled_mask = SUMH_FEATURE_STATFS_SPOOF | SUMH_FEATURE_MOUNT_HIDE;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 1);
    CHECK(regs.pc == (__UINTPTR_TYPE__)sumh_view_sys_statx && sumh_view_active == 1);
    CHECK(sumh_hook_stats.getattr_entries == 1 && reads == 0);
    sumh_view_active = 0; regs.pc = 0;
    mount_view_target = 0;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 0 && !regs.pc);
    mount_view_target = 1;
    sumh_view_statx_ready = 0;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 0);
    sumh_view_statx_ready = 1;
    CHECK(!sumh_view_active && !regs.pc);

    /* A covered path republishes the visible backing mount's ID in the
     * copied user result; the other fields stay as the native call left. */
    reset();
    regs.regs[0] = AT_FDCWD;
    regs.regs[1] = 1; /* non-null user filename */
    regs.regs[2] = AT_STATX_SYNC_AS_STAT;
    regs.regs[3] = STATX_MNT_ID;
    regs.regs[4] = (__UINTPTR_TYPE__)&user_statx;
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 700);
    CHECK(reads == 1 && sumh_hook_stats.getattr_spoofs == 1 && clean());
    CHECK(allocs == 0 && frees == 0 && getname_calls == 1 && putname_calls == 1);

    /* STATX_MNT_ID_UNIQUE requests take the unique ID. */
    reset();
    regs.regs[3] = STATX_MNT_ID_UNIQUE;
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 701 && clean());

    /* A bind inside a skeleton must cross the hidden ancestor. */
    reset();
    regs.regs[3] = STATX_MNT_ID;
    lookup_path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 700 && reads == 1 && clean());

    /* The AT_EMPTY_PATH form resolves through the descriptor's file. */
    reset();
    regs.regs[0] = 3;
    regs.regs[1] = 1;
    regs.regs[2] = AT_STATX_SYNC_AS_STAT | AT_EMPTY_PATH;
    regs.regs[3] = STATX_MNT_ID;
    fd_path = (struct path){ &hidden.mnt, &hidden };
    opened_file.f_path = fd_path;
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 700 && reads == 1 && clean());

    /* A visible mount keeps the native mount ID untouched. */
    reset();
    regs.regs[0] = AT_FDCWD;
    regs.regs[2] = AT_STATX_SYNC_AS_STAT;
    regs.regs[3] = STATX_MNT_ID;
    lookup_path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && reads == 1);
    CHECK(!sumh_hook_stats.getattr_spoofs && clean());

    /* Native errors and degraded contexts keep the native result. */
    reset(); native_error = -EAGAIN;
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_sys_statx(&regs) == -EAGAIN);
    CHECK(!allocs && reads == 1 && clean());
    reset(); lock_fail = 1;
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && reads == 1 && !sumh_hook_stats.getattr_spoofs);
    CHECK(allocs == frees && clean());
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && reads == 1 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_sys_statx(&regs) == 0 && !allocs && clean());
    reset(); copy_fail = 1;
    CHECK(sumh_view_sys_statx(&regs) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && !sumh_hook_stats.getattr_spoofs && clean());

    /* A failed re-resolution keeps the native result as well. */
    reset(); lookup_error = -ENOENT;
    CHECK(sumh_view_sys_statx(&regs) == 0 && reads == 1 && clean());
    reset();
    CHECK(sumh_view_sys_statx(&regs) == 0 && reads == 1 && !allocs && clean());
    return 0;
}
"""
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c", "static SUMH_NOCFI long sumh_view_sys_statx(")
    ingress = function("kernel/sumh/features/sumh_vfs_view.c", "static int sumh_view_pre(")
    # Windows uses LLP64; model ARM64's pointer-width unsigned long for registers.
    ingress = ingress.replace("unsigned long", "__UINTPTR_TYPE__")
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + ingress + body


def projected_mnt_id_source():
    preamble = r"""
typedef unsigned int u32;
typedef unsigned long long u64;
#define EINVAL 22
#define ENOMEM 12
#define EAGAIN 11
#define EOPNOTSUPP 95
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define READ_ONCE(v) (v)
#define CONFIG_ARM64
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct file { void *f_cred; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static int *sumh_namespace_sem, lock_depth, allocs, frees;
static int lock_fail;
static int atomic_context, irq_context, bad_lifetime;
static int mount_view_target = 1, sumh_view_ids_ready = 1;
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    lock_depth = allocs = frees = bad_lifetime = 0;
    lock_fail = 0;
    atomic_context = irq_context = 0;
    mount_view_target = 1;
    sumh_view_ids_ready = 1;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c",
                       "int sumh_view_projected_mnt_id(")
    body = r"""
int main(void) {
    struct path path;
    u64 mnt_id = 0;

    /* A hidden mount projects to its visible covering mount. */
    reset(); path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == 0);
    CHECK(mnt_id == 700 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* Binds inside a skeleton cross the hidden ancestor. */
    reset(); path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == 0);
    CHECK(mnt_id == 700 && clean());

    /* A visible mount keeps its own ID. */
    reset(); path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == 0);
    CHECK(mnt_id == 700 && clean());

    /* Non-target readers are rejected without touching anything. */
    reset(); mount_view_target = 0;
    path = (struct path){ &hidden.mnt, &hidden };
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EINVAL);
    CHECK(!allocs && clean());
    mount_view_target = 1;

    /* Degraded contexts and failed walks keep -EOPNOTSUPP. */
    reset(); sumh_view_ids_ready = 0;
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EOPNOTSUPP && clean());
    sumh_view_ids_ready = 1;
    reset(); atomic_context = 1;
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EOPNOTSUPP && clean());
    reset(); lock_fail = 1;
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EOPNOTSUPP);
    CHECK(allocs == frees && clean());
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EOPNOTSUPP);
    CHECK(allocs == frees && clean());
    reset(); set_generation = 3;
    CHECK(sumh_view_projected_mnt_id(&path, &mnt_id) == -EOPNOTSUPP && clean());
    return 0;
}
"""
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + body


def statmount_source():
    preamble = r"""
typedef unsigned int u32;
typedef unsigned long long u64;
#define __user
#define EINVAL 22
#define ENOMEM 12
#define EAGAIN 11
#define ENOENT 2
#define EFAULT 14
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define READ_ONCE(v) (v)
#define CONFIG_ARM64
#define STATX_MNT_ID 0x1000
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 12, 0)
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct sumh_mnt_id_req { unsigned int size; unsigned int spare; u64 mnt_id; u64 param; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[6], pc; };
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static int allocs, frees, bad_lifetime;
static int alloc_fail;
static int atomic_context, irq_context;
static int mount_view_target = 1, sumh_view_ids_ready = 1;
static int orig_calls, enoent_calls;
static u64 user_ids[8];
static struct sumh_mnt_id_req kreq_user;
static int copy_fail, copy_to_fail;
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return alloc_fail ? NULL : allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static int copy_from_user(void *to, const void __user *from, size_t n) {
    if (copy_fail) return 1;
    const char *s = (from == (const void *)&kreq_user) ? (const char *)&kreq_user
                                                       : (const char *)user_ids;
    char *t = to;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static int copy_to_user(void __user *to, const void *from, size_t n) {
    (void)to;
    if (copy_to_fail) return 1;
    char *t = (char *)user_ids; const char *s = from;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static long statmount_orig_stub(const struct pt_regs *regs) {
    (void)regs; orig_calls++; return 55;
}
static long listmount_orig_stub(const struct pt_regs *regs) {
    (void)regs; orig_calls++;
    /* Native enumeration publishes every mount ID. */
    user_ids[0] = 800; user_ids[1] = 700; user_ids[2] = 900; user_ids[3] = 42;
    return 4;
}
static long (*sumh_view_sys_statmount_orig)(const struct pt_regs *) = statmount_orig_stub;
static long (*sumh_view_sys_listmount_orig)(const struct pt_regs *) = listmount_orig_stub;
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    allocs = frees = bad_lifetime = 0;
    alloc_fail = orig_calls = enoent_calls = copy_fail = copy_to_fail = 0;
    atomic_context = irq_context = 0;
    mount_view_target = 1;
    sumh_view_ids_ready = 1;
    for (int i = 0; i < 8; i++) user_ids[i] = 0;
    kreq_user = (struct sumh_mnt_id_req){ 24, 0, 0, 0 };
    hidden_count = 2; hidden_ids[0] = 800; hidden_ids[1] = 900;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    bodies = function("kernel/sumh/features/sumh_vfs_view.c",
                      "bool sumh_view_mount_id_hidden(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "long sumh_view_sys_statmount(const struct pt_regs *regs)\n{")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "long sumh_view_sys_listmount(const struct pt_regs *regs)\n{")
    body = r"""
int main(void) {
    struct pt_regs regs = {0};

    /* Classification by ID in the reader's namespace. */
    reset();
    CHECK(sumh_view_mount_id_hidden(800) == true);
    CHECK(sumh_view_mount_id_hidden(900) == true);
    CHECK(sumh_view_mount_id_hidden(700) == false);
    CHECK(sumh_view_mount_id_hidden(42) == false);   /* unknown ID */
    CHECK(sumh_view_mount_id_hidden(0) == false);
    CHECK(allocs == frees && clean());

    /* Non-target readers never classify. */
    reset(); mount_view_target = 0;
    CHECK(sumh_view_mount_id_hidden(800) == false);
    CHECK(!allocs && clean());
    mount_view_target = 1;

    /* Degraded contexts and an unavailable set classify nothing. */
    reset(); sumh_view_ids_ready = 0;
    CHECK(sumh_view_mount_id_hidden(800) == false && clean());
    sumh_view_ids_ready = 1;
    reset(); set_available = 0;
    CHECK(sumh_view_mount_id_hidden(800) == false && clean());
    set_available = 1;
    reset(); set_generation = 3;
    CHECK(sumh_view_mount_id_hidden(800) == false && clean());

    /* statmount rejects hidden IDs without calling the native syscall. */
    reset(); kreq_user.mnt_id = 800;
    regs.regs[0] = (__UINTPTR_TYPE__)&kreq_user;
    CHECK(sumh_view_sys_statmount(&regs) == -ENOENT);
    CHECK(!orig_calls && clean());
    reset(); kreq_user.mnt_id = 700;
    CHECK(sumh_view_sys_statmount(&regs) == 55);
    CHECK(orig_calls == 1 && clean());
    reset(); kreq_user.mnt_id = 800; mount_view_target = 0;
    CHECK(sumh_view_sys_statmount(&regs) == 55);
    CHECK(orig_calls == 1 && clean());
    mount_view_target = 1;
    reset(); kreq_user.mnt_id = 800; copy_fail = 1;
    CHECK(sumh_view_sys_statmount(&regs) == 55);
    CHECK(orig_calls == 1 && clean());

    /* listmount filters hidden IDs out of the enumeration. */
    reset();
    regs.regs[1] = (__UINTPTR_TYPE__)user_ids;
    regs.regs[2] = 8;
    CHECK(sumh_view_sys_listmount(&regs) == 2);
    CHECK(user_ids[0] == 700 && user_ids[1] == 42 && orig_calls == 1 && clean());
    reset(); mount_view_target = 0;
    CHECK(sumh_view_sys_listmount(&regs) == 4);
    CHECK(orig_calls == 1 && clean());
    mount_view_target = 1;
    reset(); alloc_fail = 1;
    CHECK(sumh_view_sys_listmount(&regs) == 4);
    CHECK(!frees && clean());
    reset(); copy_fail = 1;
    CHECK(sumh_view_sys_listmount(&regs) == 4);
    CHECK(clean());
    reset(); copy_to_fail = 1;
    CHECK(sumh_view_sys_listmount(&regs) == -EFAULT);
    CHECK(clean());
    reset(); set_available = 0;
    CHECK(sumh_view_sys_listmount(&regs) == 4);
    CHECK(clean());
    return 0;
}
"""
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + bodies + body


def do_statx_source():
    preamble = r"""
typedef unsigned int u32;
typedef unsigned long long u64;
#define __user
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define ENOENT 2
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 12, 0)
#define STATX_BASIC_STATS 1
#define AT_STATX_SYNC_AS_STAT 2
#define AT_SYMLINK_NOFOLLOW 0x100
#define AT_NO_AUTOMOUNT 0x800
#define LOOKUP_FOLLOW 1
#define LOOKUP_AUTOMOUNT 2
#define STATX_MNT_ID 0x1000
#define STATX_MNT_ID_UNIQUE 0x4000
struct filename { int unused; };
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct statx { unsigned int stx_mask; __UINTPTR_TYPE__ stx_mnt_id; unsigned int stx_tail[6]; };
struct file { void *f_cred; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct { int getattr_spoofs, getattr_entries, statfs_spoofs, statfs_entries, xattr_entries, xattr_spoofs; } sumh_hook_stats;
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static struct statx user_statx;
static struct filename filename;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error;
static int atomic_context, irq_context, bad_lifetime, lookup_error, copy_fail;
static int lookup_calls;
struct kprobe { int unused; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[6], pc; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe;
static struct kprobe sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe;
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready = 1;
static int sumh_view_statx_ready = 1, sumh_view_active;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready = 1;
static int sumh_feature_enabled_mask, mount_view_target = 1;
static struct path lookup_path;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_statfs(void *path, void *buf) { (void)path; (void)buf; return -EINVAL; }
static int sumh_view_getattr(void *path, void *stat, unsigned int mask,
                             unsigned int flags) {
    (void)path; (void)stat; (void)mask; (void)flags; return -EINVAL;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static int (*sumh_filename_lookup)(int, struct filename *, unsigned int,
                                   struct path *, struct path *) = NULL;
static int filename_lookup(int dfd, struct filename *name, unsigned int flags,
                           struct path *path, struct path *root) {
    (void)dfd; (void)name; (void)flags; (void)root;
    lookup_calls++;
    if (lookup_error) return lookup_error;
    *path = lookup_path;
    path_get(path);
    return 0;
}
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static int copy_from_user(void *to, const void __user *from, size_t n) {
    (void)from;
    if (copy_fail) return 1;
    char *t = to; const char *s = (const char *)&user_statx;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static int copy_to_user(void __user *to, const void *from, size_t n) {
    (void)to;
    if (copy_fail) return 1;
    char *t = (char *)&user_statx; const char *s = from;
    for (size_t i = 0; i < n; i++) t[i] = s[i];
    return 0;
}
static int do_statx_orig_stub(int dfd, struct filename *name, unsigned int flags,
                              unsigned int mask, struct statx __user *buffer) {
    (void)dfd; (void)name; (void)flags; (void)mask; (void)buffer;
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    user_statx.stx_mask = STATX_BASIC_STATS | STATX_MNT_ID | STATX_MNT_ID_UNIQUE;
    user_statx.stx_mnt_id = 800;
    return 0;
}
static int (*sumh_view_do_statx_orig)(int, struct filename *, unsigned int,
                                      unsigned int, struct statx __user *) =
    do_statx_orig_stub;
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    user_statx = (struct statx){ 0 };
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    sumh_filename_lookup = filename_lookup;
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = 0;
    lookup_error = copy_fail = lookup_calls = 0;
    atomic_context = irq_context = sumh_hook_stats.getattr_spoofs = 0;
    sumh_hook_stats.getattr_entries = 0;
    mount_view_target = 1;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    wrapper = ("static int sumh_view_do_statx(int dfd, struct filename *filename,\n"
               "                             unsigned int flags, unsigned int mask,\n"
               + function("kernel/sumh/features/sumh_vfs_view.c",
                          "struct statx __user *buffer)\n{"))
    body = r"""
int main(void) {
    /* A covered path republishes the visible backing mount's ID. */
    reset();
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 700);
    CHECK(reads == 1 && sumh_hook_stats.getattr_spoofs == 1 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* STATX_MNT_ID_UNIQUE requests take the unique ID. */
    reset();
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID_UNIQUE, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 701 && clean());

    /* A bind inside a skeleton crosses the hidden ancestor. */
    reset(); lookup_path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 700 && clean());

    /* A visible mount keeps the native mount ID. */
    reset(); lookup_path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && !sumh_hook_stats.getattr_spoofs && clean());

    /* Degraded inputs keep the native result. */
    reset();
    CHECK(sumh_view_do_statx(-100, 0, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && !sumh_hook_stats.getattr_spoofs && clean());
    reset(); native_error = -EAGAIN;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == -EAGAIN);
    CHECK(!allocs && clean());
    reset(); lock_fail = 1;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && clean());
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0 && !allocs && clean());
    reset(); copy_fail = 1;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0);
    CHECK(user_statx.stx_mnt_id == 800 && !sumh_hook_stats.getattr_spoofs && clean());
    reset(); lookup_error = -ENOENT;
    CHECK(sumh_view_do_statx(-100, &filename, AT_STATX_SYNC_AS_STAT,
                             STATX_MNT_ID, &user_statx) == 0 && reads == 1 && clean());
    return 0;
}
"""
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + body


def ntha_source():
    preamble = r"""
typedef unsigned int u32;
typedef unsigned long long u64;
#define __user
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define EOPNOTSUPP 95
#define ENOENT 2
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 12, 0)
#define AT_EMPTY_PATH 0x1000
#define AT_SYMLINK_FOLLOW 0x400
#define LOOKUP_FOLLOW 1
#define AT_HANDLE_MNT_ID_UNIQUE 0x001
#define IS_ERR(p) ((long)(p) == -1)
#define FDPUT_FPUT 1
#define FDPUT_POS_UNLOCK 2
#define fd_file(f) ((struct file *)((f).word & ~(FDPUT_FPUT | FDPUT_POS_UNLOCK)))
struct filename { int unused; };
struct fd { unsigned long word; };
static bool fd_empty(struct fd f) { return !f.word; }
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct file { void *f_cred; struct path f_path; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[6], pc; };
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error;
static int atomic_context, irq_context, bad_lifetime, lookup_error, put_fail;
static int lookup_calls, put_calls, getname_calls, putname_calls;
static int mount_view_target = 1, sumh_view_ids_ready = 1;
static int user_mnt_id;
static struct path lookup_path, fd_path;
static struct file opened_file;
struct kprobe { int unused; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe;
static struct kprobe sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe, sumh_view_ntha_probe;
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready = 1;
static int sumh_view_statx_ready = 1, sumh_view_active;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready, sumh_view_ntha_ready = 1;
static int sumh_feature_enabled_mask;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_statfs(void *path, void *buf) { (void)path; (void)buf; return -EINVAL; }
static int sumh_view_getattr(void *path, void *stat, unsigned int mask,
                             unsigned int flags) {
    (void)path; (void)stat; (void)mask; (void)flags; return -EINVAL;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_do_statx(int dfd, void *filename, unsigned int flags,
                              unsigned int mask, void *buffer) {
    (void)dfd; (void)filename; (void)flags; (void)mask; (void)buffer;
    return -22;
}
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static struct fd fdget_raw(int dfd) {
    (void)dfd;
    return (struct fd){ fd_path.dentry ? (unsigned long)&opened_file : 0 };
}
static void fdput(struct fd fd) { (void)fd; }
static struct filename *getname(const char __user *name) {
    (void)name; getname_calls++;
    return lookup_path.dentry ? (struct filename *)1 : (struct filename *)-1;
}
static void putname(struct filename *name) { (void)name; putname_calls++; }
static int (*sumh_filename_lookup)(int, struct filename *, unsigned int,
                                   struct path *, struct path *) = NULL;
static int filename_lookup(int dfd, struct filename *name, unsigned int flags,
                           struct path *path, struct path *root) {
    (void)dfd; (void)name; (void)flags; (void)root;
    lookup_calls++;
    if (lookup_error) return lookup_error;
    *path = lookup_path;
    path_get(path);
    return 0;
}
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static int put_user_int(int v, int __user *p) {
    if (put_fail) return -1;
    *p = v; put_calls++; return 0;
}
static int put_user_u64(u64 v, u64 __user *p) {
    if (put_fail) return -1;
    *p = v; put_calls++; return 0;
}
#define put_user(x, ptr) \
    _Generic((ptr), int __user *: put_user_int((int)(x), (int __user *)(ptr)), \
             default: put_user_u64((u64)(x), (u64 __user *)(ptr)))
static long ntha_orig_stub(const struct pt_regs *regs) {
    (void)regs;
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    user_mnt_id = 800;
    return 0;
}
static long (*sumh_view_sys_name_to_handle_at_orig)(const struct pt_regs *) = ntha_orig_stub;
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    user_mnt_id = 0;
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    fd_path = (struct path){ 0 };
    opened_file = (struct file){ 0 };
    sumh_filename_lookup = filename_lookup;
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = 0;
    lookup_error = put_fail = lookup_calls = put_calls = 0;
    getname_calls = putname_calls = 0;
    atomic_context = irq_context = 0;
    mount_view_target = 1;
    sumh_view_ids_ready = 1;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    bodies = function("kernel/sumh/features/sumh_vfs_view.c",
                      "int sumh_view_projected_mount_ids(")
    bodies += ("static SUMH_NOCFI long sumh_view_sys_name_to_handle_at("
               + function("kernel/sumh/features/sumh_vfs_view.c",
                          "const struct pt_regs *regs)\n{\n\tint dfd = (int)regs->regs[0];"))
    body = r"""
int main(void) {
    struct pt_regs regs = {0};
    int dfd = -100;

    /* A hidden mount republishes the visible covering mount's ID. */
    reset();
    regs.regs[0] = dfd;
    regs.regs[1] = 1; /* user name */
    regs.regs[3] = (__UINTPTR_TYPE__)&user_mnt_id;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 700 && put_calls == 1 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* The unique variant takes the unique backing ID. */
    reset();
    regs.regs[4] = AT_HANDLE_MNT_ID_UNIQUE;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 701 && put_calls == 1 && clean());
    regs.regs[4] = 0;

    /* A visible mount keeps the native ID. */
    reset(); lookup_path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 800 && !put_calls && clean());

    /* A bind inside a skeleton crosses the hidden ancestor. */
    reset(); lookup_path = (struct path){ &nested.mnt, &nested };
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 700 && clean());

    /* The AT_EMPTY_PATH form resolves through the descriptor. */
    reset();
    regs.regs[0] = 3;
    regs.regs[4] = AT_EMPTY_PATH;
    fd_path = (struct path){ &hidden.mnt, &hidden };
    opened_file.f_path = fd_path;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 700 && clean());
    regs.regs[0] = dfd; regs.regs[4] = 0;

    /* Non-target readers and missing pointers keep the native result. */
    reset(); mount_view_target = 0;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 800 && !put_calls && clean());
    mount_view_target = 1;
    reset(); regs.regs[3] = 0;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 800 && !put_calls && clean());
    regs.regs[3] = (__UINTPTR_TYPE__)&user_mnt_id;

    /* Degraded paths keep the native result. */
    reset(); native_error = -EAGAIN;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == -EAGAIN);
    CHECK(!allocs && clean());
    reset(); lock_fail = 1;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 800 && clean());
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0);
    CHECK(user_mnt_id == 800 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0 && !allocs && clean());
    reset(); lookup_error = -ENOENT;
    CHECK(sumh_view_sys_name_to_handle_at(&regs) == 0 && reads == 1 && clean());

    /* projected_mount_ids exposes both IDs for the backing mount. */
    reset();
    {
        struct path path = (struct path){ &hidden.mnt, &hidden };
        u64 id = 0, unique = 0;
        CHECK(sumh_view_projected_mount_ids(&path, &id, &unique) == 0);
        CHECK(id == 700 && unique == 701 && clean());
    }
    return 0;
}
"""
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + bodies + body


def statx_source():
    preamble = r"""
typedef unsigned int u32;
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define ENOENT 2
#define ELOOP 40
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define CONFIG_ARM64
#define PSR_I_BIT 128
#define SUMH_FEATURE_STATFS_SPOOF 1
#define SUMH_FEATURE_MOUNT_HIDE 2
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 6, 0)
#define STATX_BASIC_STATS 1
#define AT_STATX_SYNC_AS_STAT 2
#define AT_EMPTY_PATH 0x1000
#define AT_SYMLINK_NOFOLLOW 0x100
#define AT_NO_AUTOMOUNT 0x800
#define LOOKUP_FOLLOW 1
#define LOOKUP_AUTOMOUNT 2
struct filename { const char *name; };
struct fd { struct file *file; };
struct sumh_view_guard { int unused; };
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct kstat { unsigned long dev; unsigned int mnt_id; unsigned long ino; };
struct file { void *f_cred; struct path f_path; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct { int getattr_spoofs, getattr_entries, statfs_spoofs, statfs_entries, xattr_entries, xattr_spoofs; } sumh_hook_stats;
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static struct kstat backing_data, mounted_data;
static int *sumh_namespace_sem, lock_depth, active, reads, allocs, frees;
static int lock_fail, native_error, lookup_error;
static int atomic_context, irq_context, bad_lifetime, lookup_calls;
struct kprobe { int unused; };
struct pt_regs { __UINTPTR_TYPE__ pstate, regs[3], pc; };
struct dentry { int unused; };
static struct kprobe sumh_view_statfs_probe, sumh_view_list_probe, sumh_view_getattr_probe;
static struct kprobe sumh_view_statx_probe;
static struct kprobe sumh_view_statmount_probe, sumh_view_listmount_probe, sumh_view_do_statx_probe, sumh_view_ntha_probe;
static int sumh_view_statmount_ready, sumh_view_listmount_ready, sumh_view_do_statx_ready, sumh_view_ntha_ready;
static long sumh_view_sys_name_to_handle_at(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_do_statx(int dfd, void *filename, unsigned int flags,
                             unsigned int mask, void *buffer) {
    (void)dfd; (void)filename; (void)flags; (void)mask; (void)buffer;
    return -22;
}
static long sumh_view_sys_statmount(const struct pt_regs *regs) { (void)regs; return -22; }
static long sumh_view_sys_listmount(const struct pt_regs *regs) { (void)regs; return -22; }
static int sumh_view_stopped, sumh_statfs_ready = 1, sumh_getattr_ready = 1;
static int sumh_view_statx_ready = 1, sumh_view_active;
static int sumh_feature_enabled_mask, mount_view_target = 1;
static struct path lookup_path, fd_path;
static struct file opened_file;
static bool sumh_view_guarded(void) { return false; }
static bool sumh_policy_current_is_mount_view_target(void) { return mount_view_target; }
static bool sumh_policy_current_is_spoof_target(void) { return false; }
static bool sumh_xattr_target(struct dentry *d) { (void)d; return false; }
static bool sumh_overlay_name(const char *s) { (void)s; return false; }
static void sumh_view_listxattr(void) {}
static void sumh_view_getxattr(void) {}
static int sumh_view_statfs(void *path, void *buf) { (void)path; (void)buf; return -EINVAL; }
static int sumh_view_getattr(void *path, void *stat, unsigned int mask,
                             unsigned int flags) {
    (void)path; (void)stat; (void)mask; (void)flags; return -EINVAL;
}
static int sumh_view_statx_path(void *path, int flags, void *stat,
                                unsigned int mask) {
    (void)path; (void)flags; (void)stat; (void)mask; return -EINVAL;
}
static void atomic_inc(int *value) { (*value)++; }
static void instruction_pointer_set(struct pt_regs *r, __UINTPTR_TYPE__ pc) { r->pc = pc; }
static void *current_cred(void) { return NULL; }
static int in_atomic(void) { return atomic_context; }
static int irqs_disabled(void) { return irq_context; }
static void sumh_view_enter(struct sumh_view_guard *g) { (void)g; active++; }
static void sumh_view_leave(struct sumh_view_guard *g) { (void)g; active--; }
static void atomic64_inc(int *v) { (*v)++; }
static struct fd fdget_raw(int dfd) {
    (void)dfd;
    return (struct fd){ fd_path.dentry ? &opened_file : NULL };
}
static void fdput(struct fd fd) { (void)fd; }
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static int sumh_view_statx_orig(int dfd, struct filename *filename, int flags,
                                struct kstat *out, u32 mask) {
    (void)dfd; (void)filename; (void)flags; (void)mask;
    reads++;
    if (active != 1 || lock_depth) bad_lifetime++;
    if (reads == 1 && native_error) return native_error;
    *out = (fd_path.dentry ? &fd_path : &lookup_path)->mnt == &visible.mnt
               ? backing_data
               : mounted_data;
    return 0;
}
static int (*sumh_filename_lookup)(int, struct filename *, unsigned int,
                                   struct path *, struct path *);
static int sumh_filename_lookup_impl(int dfd, struct filename *filename,
                                     unsigned int flags, struct path *path,
                                     struct path *root) {
    (void)dfd; (void)filename; (void)flags; (void)root;
    lookup_calls++;
    if (lookup_error) return lookup_error;
    *path = lookup_path;
    path_get(path);
    return 0;
}
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    backing_data = (struct kstat){ 0xe0f5e1e2, 700, 17 };
    mounted_data = (struct kstat){ 0x01021994, 800, 63 };
    lookup_path = (struct path){ &hidden.mnt, &hidden };
    fd_path = (struct path){ NULL, NULL };
    opened_file = (struct file){ NULL, { NULL, NULL } };
    sumh_filename_lookup = sumh_filename_lookup_impl;
    lock_depth = active = reads = allocs = frees = bad_lifetime = 0;
    lock_fail = native_error = lookup_error = 0;
    atomic_context = irq_context = lookup_calls = 0;
    sumh_hook_stats.getattr_spoofs = 0;
    sumh_hook_stats.getattr_entries = 0;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !active && !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    body = r"""
int main(void) {
    struct kstat output;
    struct filename name = {"target"};
    struct pt_regs regs = {0};

    /* The statx ingress dispatches like the other view hooks. */
    reset();
    sumh_feature_enabled_mask = SUMH_FEATURE_STATFS_SPOOF | SUMH_FEATURE_MOUNT_HIDE;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 1);
    CHECK(regs.pc == (__UINTPTR_TYPE__)sumh_view_statx && sumh_view_active == 1);
    CHECK(sumh_hook_stats.getattr_entries == 1 && reads == 0);
    sumh_view_active = 0; regs.pc = 0;
    mount_view_target = 0;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 0 && !regs.pc);
    mount_view_target = 1;
    sumh_view_statx_ready = 0;
    CHECK(sumh_view_pre(&sumh_view_statx_probe, &regs) == 0);
    sumh_view_statx_ready = 1;
    CHECK(!sumh_view_active && !regs.pc);

    /* A covered path-based statx republishes the visible backing mount's
     * ID after the native call overwrote it. */
    reset();
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 700 && lookup_calls == 1);
    CHECK(output.dev == mounted_data.dev && output.ino == mounted_data.ino);
    CHECK(reads == 1 && sumh_hook_stats.getattr_spoofs == 1 && clean());
    CHECK(allocs == 0 && frees == 0);

    /* AT_EMPTY_PATH resolves the opened file instead of the name. */
    reset(); fd_path = (struct path){ &nested.mnt, &nested };
    opened_file.f_path = fd_path;
    CHECK(sumh_view_statx(3, NULL, AT_EMPTY_PATH, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 700 && !lookup_calls);
    CHECK(reads == 1 && sumh_hook_stats.getattr_spoofs == 1 && clean());

    /* A visible mount needs no projection. */
    reset(); lookup_path = (struct path){ &visible.mnt, &visible };
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 700 && reads == 1);
    CHECK(!sumh_hook_stats.getattr_spoofs && clean());

    /* A failed re-resolution keeps the native result untouched. */
    reset(); lookup_error = -ENOENT;
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 800 && reads == 1 && !allocs && clean());
    lookup_error = 0;
    reset(); native_error = -EAGAIN;
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == -EAGAIN);
    CHECK(!allocs && reads == 1 && clean());
    reset(); lock_fail = 1;
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 800 && reads == 1 && !sumh_hook_stats.getattr_spoofs);
    CHECK(allocs == frees && clean());
    reset(); flip_on_hit = 1;
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0);
    CHECK(output.mnt_id == 800 && reads == 1 && clean());
    reset(); atomic_context = 1;
    CHECK(sumh_view_statx(-100, &name, 0, &output, STATX_BASIC_STATS) == 0 &&
          !allocs && clean());
    CHECK(output.mnt_id == 800);
    return 0;
}
"""
    wrapper = function("kernel/sumh/features/sumh_vfs_view.c", "static SUMH_NOCFI int sumh_view_statx(")
    ingress = function("kernel/sumh/features/sumh_vfs_view.c", "static int sumh_view_pre(")
    # Windows uses LLP64; model ARM64's pointer-width unsigned long for registers.
    ingress = ingress.replace("unsigned long", "__UINTPTR_TYPE__")
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + wrapper + ingress + body


def project_source():
    """Direct unit tests for the shared identity-projection walk."""
    preamble = r"""
typedef unsigned int u32;
#define EAGAIN 11
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define READ_ONCE(v) (v)
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mount visible, hidden, nested;
static int *sumh_namespace_sem, lock_depth, bad_lifetime;
static int lock_fail;
static void get_fs_root(struct fs_struct *f, struct path *p) {
    *p = f->root; path_get(p);
}
static bool down_read_trylock(int *sem) {
    (void)sem; if (lock_fail) return false; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static void reset(void) {
    ns.mnt_ns = &ns;
    sb_visible = (struct super_block){ 0xe0f5e1e2 };
    sb_hidden = (struct super_block){ 0x01021994 };
    sb_nested = (struct super_block){ 0x01021995 };
    visible = (struct mount){ { &visible, &sb_visible }, &ns, &visible, &visible, 700, 701, 1 };
    hidden = (struct mount){ { &hidden, &sb_hidden }, &ns, &visible, &visible, 800, 801, 1 };
    nested = (struct mount){ { &nested, &sb_nested }, &ns, &hidden, &hidden, 900, 901, 1 };
    fs.root = (struct path){ &visible.mnt, &visible };
    task = (struct task_struct){ &fs, &ns, &task };
    lock_depth = bad_lifetime = 0;
    lock_fail = 0;
    hidden_count = 1; hidden_ids[0] = 800;
    set_generation = 2; set_available = 1; flip_on_hit = 0;
}
static bool clean(void) {
    return !lock_depth && !bad_lifetime &&
        visible.refs == 1 && hidden.refs == 1 && nested.refs == 1;
}
"""
    body = r"""
int main(void) {
    struct path path;
    struct sumh_view_proj proj;
    static char interior;

    /* A visible resolved mount needs no projection. */
    reset(); path = (struct path){ &visible.mnt, &visible };
    sumh_view_project(&proj, &path);
    CHECK(!proj.changed && !proj.hidden);
    CHECK(proj.projected.mnt == &visible.mnt);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A path on the hidden mount root projects to the covering mount. */
    reset(); path = (struct path){ &hidden.mnt, &hidden.mnt.mnt_root };
    sumh_view_project(&proj, &path);
    CHECK(proj.changed && !proj.hidden);
    CHECK(proj.projected.mnt == &visible.mnt);
    CHECK(proj.projected.dentry == hidden.mnt_mountpoint);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A path inside the hidden mount projects too: follow_up() would stop
     * at the interior dentry, the walk must not. */
    reset(); path = (struct path){ &hidden.mnt, &interior };
    sumh_view_project(&proj, &path);
    CHECK(proj.changed && !proj.hidden);
    CHECK(proj.projected.mnt == &visible.mnt);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A child of a hidden mount with a visible own line is dropped from
     * the filtered table by the subtree rule and must project through the
     * hidden ancestor. */
    reset(); hidden_ids[0] = 800; hidden_count = 1;
    path = (struct path){ &nested.mnt, &nested };
    sumh_view_project(&proj, &path);
    CHECK(proj.changed && !proj.hidden);
    CHECK(proj.projected.mnt == &visible.mnt);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* Two stacked hidden layers cross both on the covering chain. */
    reset(); hidden_ids[0] = 800; hidden_ids[1] = 900; hidden_count = 2;
    path = (struct path){ &nested.mnt, &nested };
    sumh_view_project(&proj, &path);
    CHECK(proj.changed && !proj.hidden);
    CHECK(proj.projected.mnt == &visible.mnt);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A busy namespace lock keeps the native identity. */
    reset(); lock_fail = 1;
    path = (struct path){ &hidden.mnt, &hidden };
    sumh_view_project(&proj, &path);
    CHECK(!proj.changed && !proj.hidden);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A policy update mid-walk invalidates the projection. */
    reset(); flip_on_hit = 1;
    path = (struct path){ &hidden.mnt, &hidden };
    sumh_view_project(&proj, &path);
    CHECK(!proj.changed && !proj.hidden);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A mount outside the reader's namespace has no projection. */
    reset(); hidden.mnt_ns = NULL;
    path = (struct path){ &hidden.mnt, &hidden };
    sumh_view_project(&proj, &path);
    CHECK(!proj.changed && !proj.hidden);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* An unavailable set (policy update in progress) keeps native. */
    reset(); set_generation = 3;
    path = (struct path){ &hidden.mnt, &hidden };
    sumh_view_project(&proj, &path);
    CHECK(!proj.changed && !proj.hidden);
    sumh_view_proj_put(&proj);
    CHECK(clean());

    /* A covering chain that never leaves hidden mounts reports hidden so
     * callers keep the native result. */
    reset(); hidden_ids[0] = 800; hidden_ids[1] = 700; hidden_count = 2;
    path = (struct path){ &hidden.mnt, &hidden };
    sumh_view_project(&proj, &path);
    CHECK(proj.changed && proj.hidden);
    sumh_view_proj_put(&proj);
    CHECK(clean());
    return 0;
}
"""
    return COMMON + MOUNT_TYPES + preamble + MOUNT_MODEL + PROJECTION_FAKES + projection_helpers() + body


def hidden_set_source():
    """Direct unit tests for the hidden mount ID set build and propagation."""
    preamble = r"""
typedef unsigned int u32;
typedef unsigned char u8;
typedef unsigned long long u64;
#define EIO 5
#define ENOMEM 12
#define EAGAIN 11
#define EINVAL 22
#define EOVERFLOW 75
#define SEQ_SKIP 1
#define GFP_KERNEL 0
#define SUMH_VIEW_STACK_SIZE 64
#define SUMH_VIEW_LINE_MAX 128
#define SUMH_VIEW_MAX_DEPTH 8
#define READ_ONCE(v) (v)
#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))
#define LINUX_VERSION_CODE KERNEL_VERSION(6, 12, 0)
#define offsetof(type, member) __builtin_offsetof(type, member)
#define container_of(ptr, type, member) \
    ((type *)((char *)(ptr) - offsetof(type, member)))
struct rb_node { struct rb_node *rb_left; struct rb_node *rb_right; };
struct rb_root { struct rb_node *rb_node; };
#define rbtree_postorder_for_each_entry_safe(pos, n, root, field) \
    for ((pos) = container_of((root)->rb_node, typeof(*(pos)), field); \
         (pos) != NULL; \
         (pos) = ((pos)->field.rb_left \
                      ? container_of((pos)->field.rb_left, typeof(*(pos)), field) \
                      : NULL))
typedef int refcount_t;
#define refcount_set(r, v) (*(r) = (v))
struct rcu_head { int unused; };
struct sumh_view_hidden_set {
    refcount_t refs;
    struct rcu_head rcu;
    void *ns;
    const void *root;
    u64 generation;
    size_t count;
    u32 ids[];
};
struct sumh_view_row { u32 id; u32 parent; u8 state; };
enum {
    SUMH_VIEW_UNVISITED,
    SUMH_VIEW_VISITING,
    SUMH_VIEW_VISIBLE,
    SUMH_VIEW_HIDDEN,
};
struct mnt_namespace { struct rb_root mounts; };
struct super_block { unsigned long s_dev; };
struct vfsmount { void *mnt_root; struct super_block *mnt_sb; };
struct mount {
    struct vfsmount mnt;
    void *mnt_ns;
    struct mount *mnt_parent;
    void *mnt_mountpoint;
    int mnt_id;
    int refs;
    struct rb_node mnt_node;
    bool hidden;
};
struct path { struct vfsmount *mnt; void *dentry; };
struct fs_struct { struct path root; };
struct nsproxy { void *mnt_ns; };
struct task_struct { struct fs_struct *fs; struct nsproxy *nsproxy; void *mm; };
struct file { void *f_cred; };
struct seq_file { struct file *file; size_t size; void *buf, *private; };
struct proc_mounts { void *ns; struct path root; };
static struct task_struct task, *current = &task;
static struct fs_struct fs;
static struct nsproxy ns;
static struct mnt_namespace mns;
static struct mount root_mnt, hidden_mnt, child_mnt, leaf_mnt;
static struct path reader_root;
static int *sumh_namespace_sem, lock_depth;
static int allocs, frees, bad_lifetime, alloc_fail;
static int set_generation = 2, flip_on_call, classify_calls;
static int overflow_calls;
static char allocation[4096];
static unsigned long long ksu_mount_policy_generation(void) {
    return (unsigned long long)set_generation;
}
static void *current_cred(void) { return NULL; }
static void *kvmalloc(size_t n, int flags) {
    (void)n; (void)flags; allocs++; return alloc_fail ? NULL : allocation;
}
static void *kvmalloc_array(size_t n, size_t size, int flags) {
    (void)n; (void)size; (void)flags; allocs++; return alloc_fail ? NULL : allocation;
}
static void kvfree(void *p) { (void)p; frees++; }
static void sort(void *base, size_t num, size_t size,
                 int (*cmp)(const void *, const void *),
                 void (*swap)(void *, void *, int)) {
    char *b = base;
    for (size_t i = 1; i < num; i++) {
        for (size_t j = i; j > 0; j--) {
            if (cmp(b + (j - 1) * size, b + j * size) <= 0) break;
            if (swap) {
                swap(b + (j - 1) * size, b + j * size, size);
            } else {
                for (size_t k = 0; k < size; k++) {
                    char t = b[(j - 1) * size + k];
                    b[(j - 1) * size + k] = b[j * size + k];
                    b[j * size + k] = t;
                }
            }
        }
    }
}
static bool down_read_trylock(int *sem) {
    (void)sem; lock_depth++; return true;
}
static void up_read(int *sem) { (void)sem; lock_depth--; }
static struct mount *real_mount(struct vfsmount *m) {
    return container_of(m, struct mount, mnt);
}
static int sumh_view_mount_hidden(struct seq_file *s, const struct path *p,
                                  const struct path *r, bool *is_hidden) {
    (void)s; (void)r;
    if (lock_depth != 1) bad_lifetime++;
    classify_calls++;
    if (flip_on_call && classify_calls == flip_on_call) set_generation++;
    if (overflow_calls && classify_calls <= overflow_calls) return -EOVERFLOW;
    *is_hidden = real_mount(p->mnt)->hidden;
    return 0;
}
static void reset(void) {
    ns.mnt_ns = &mns;
    root_mnt = (struct mount){ { &root_mnt, 0 }, &mns, &root_mnt, &root_mnt, 700, 1, { 0, 0 }, false };
    hidden_mnt = (struct mount){ { &hidden_mnt, 0 }, &mns, &root_mnt, &root_mnt, 800, 1, { 0, 0 }, true };
    child_mnt = (struct mount){ { &child_mnt, 0 }, &mns, &hidden_mnt, &hidden_mnt, 900, 1, { 0, 0 }, false };
    leaf_mnt = (struct mount){ { &leaf_mnt, 0 }, &mns, &root_mnt, &root_mnt, 1000, 1, { 0, 0 }, false };
    root_mnt.mnt.mnt_root = &root_mnt;
    hidden_mnt.mnt.mnt_root = &hidden_mnt;
    child_mnt.mnt.mnt_root = &child_mnt;
    leaf_mnt.mnt.mnt_root = &leaf_mnt;
    root_mnt.mnt_node = (struct rb_node){ &hidden_mnt.mnt_node, 0 };
    hidden_mnt.mnt_node = (struct rb_node){ &child_mnt.mnt_node, 0 };
    child_mnt.mnt_node = (struct rb_node){ &leaf_mnt.mnt_node, 0 };
    leaf_mnt.mnt_node = (struct rb_node){ 0, 0 };
    mns.mounts = (struct rb_root){ &root_mnt.mnt_node };
    fs.root = (struct path){ &root_mnt.mnt, &root_mnt };
    task = (struct task_struct){ &fs, &ns, &task };
    reader_root = fs.root;
    lock_depth = allocs = frees = bad_lifetime = 0;
    alloc_fail = 0;
    set_generation = 2;
    flip_on_call = classify_calls = overflow_calls = 0;
}
static bool set_has(const struct sumh_view_hidden_set *set, u32 id) {
    for (size_t i = 0; i < set->count; i++)
        if (set->ids[i] == id) return true;
    return false;
}
"""
    bodies = function("kernel/sumh/features/sumh_vfs_view.c",
                      "static size_t sumh_view_ns_mount_count(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "static int sumh_view_row_compare(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "static struct sumh_view_row *sumh_view_row_find(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "static int sumh_view_classify_rows(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "static int sumh_view_propagate(")
    bodies += function("kernel/sumh/features/sumh_vfs_view.c",
                       "static struct sumh_view_hidden_set *\nsumh_view_hidden_set_build(")
    body = r"""
int main(void) {
    struct sumh_view_hidden_set *set;

    /* The set collects the hidden mount and its subtree, sorted by ID. */
    reset();
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(set);
    CHECK(set->count == 2);
    CHECK(set->ids[0] == 800 && set->ids[1] == 900);
    CHECK(set->generation == 2 && lock_depth == 0);
    CHECK(classify_calls == 4);
    CHECK(set_has(set, 800) && set_has(set, 900));
    CHECK(!set_has(set, 700) && !set_has(set, 1000));
    kvfree(set);
    CHECK(clean_check());

    /* A line overflowing the stack buffer retries with the large one. */
    reset(); overflow_calls = 1;
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(set && set->count == 2 && classify_calls == 5);
    kvfree(set);

    /* A line exceeding even the large buffer fails the build. */
    reset(); overflow_calls = 100;
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(!set);

    /* A policy update in progress fails the build. */
    reset(); set_generation = 3;
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(!set && !classify_calls);

    /* A policy flip mid-build retries until the generation settles. */
    reset(); flip_on_call = 2;
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(set && set->generation == 3 && set->count == 2);
    kvfree(set);

    /* A duplicate mount ID fails propagation. */
    reset(); child_mnt.mnt_id = 800;
    set = sumh_view_hidden_set_build(&mns, &reader_root);
    CHECK(!set);
    return 0;
}
"""
    # The harness has no separate clean() helper; validate refs inline.
    return (COMMON + preamble + bodies + body).replace(
        "CHECK(clean_check());",
        "CHECK(!lock_depth && !bad_lifetime && root_mnt.refs == 1 && "
        "hidden_mnt.refs == 1 && child_mnt.refs == 1 && leaf_mnt.refs == 1);")


def directory_source():
    preamble = r"""
typedef long long loff_t;
typedef unsigned int u32;
#define ENOENT 2
#define GFP_ATOMIC 0
#define SUMH_ITERATE_PATH_BUF 128
#define SUMH_MAX_MERGE_TARGETS 8
#define SUMH_HASH_BITS 4
#define SUMH_MAGIC_POS 0x1000000000000000ULL
#define AS_FLAGS_SUMH_DIR_HAS_HIDDEN 0
#define AS_FLAGS_SUMH_DIR_HAS_INJECT 1
#define READ_ONCE(v) (v)
#define ERR_PTR(v) ((void *)(ssize_t)(v))
#define IS_ERR(v) ((ssize_t)(v) < 0)
#define IS_ERR_OR_NULL(v) (!(v) || IS_ERR(v))
enum sumh_policy_scope { SUMH_POLICY_SCOPE_NONE, SUMH_POLICY_SCOPE_VIEW, SUMH_POLICY_SCOPE_SPOOF };
struct mapping { unsigned long flags; };
struct inode { struct mapping *i_mapping; };
struct qstr { char *name; };
struct dentry { struct inode *inode; struct qstr d_name; int refs; };
struct path { struct dentry *dentry; const char *name; };
struct file { struct path f_path; };
struct dir_context { bool (*actor)(void); loff_t pos; };
struct sumh_filldir_wrapper {
    struct dir_context wrap_ctx, *orig_ctx;
    struct dentry *parent_dentry;
    int dir_path_len;
    bool dir_has_hidden;
    const char *dir_path;
    bool dir_has_inject, inject_done, inject_pending, has_iterate_client, stopped;
    loff_t inject_pos;
    unsigned int emitted;
    bool view_allowed, spoof_allowed;
    int merge_target_count;
    struct dentry *merge_target_dentries[SUMH_MAX_MERGE_TARGETS];
    char dir_path_buf[SUMH_ITERATE_PATH_BUF];
};
struct sumh_inject_entry { const char *dir; };
struct sumh_merge_entry { const char *src, *resolved_src; struct dentry *target_dentry; };
static struct sumh_merge_entry merge;
static int sumh_ioctl_tgid, sumh_rule_count = 1, sumh_enabled = 1;
static int sumh_filldir_cache, current;
static int rcu_depth, bad_dget, freed, allocated_count, allocation_attempts;
static int policy_scope = SUMH_POLICY_SCOPE_VIEW, allow_hide, hide_checks;
static int allocation_fails, path_calls, path_fails;
static struct sumh_filldir_wrapper allocated[16], *nested_wrapper;
static struct file *nested_file;
static struct dir_context *nested_ctx;
static int nest;
#define atomic_long_read(v) (*(v))
#define atomic_read(v) (*(v))
#define task_tgid_vnr(v) (17)
#define test_bit(bit, flags) ((*(flags) >> (bit)) & 1)
#define hash_min(hash, bits) (0)
#define full_name_hash(p, name, len) ((u32)(len))
#define hlist_for_each_entry_rcu(ie, table, node) for ((ie) = NULL; (ie); (ie) = NULL)
#define hash_for_each_rcu(table, bucket, me, node) for ((bucket) = 0, (me) = &merge; (bucket) < 1; (bucket)++)
static void rcu_read_lock(void) { rcu_depth++; }
static void rcu_read_unlock(void) { rcu_depth--; }
static struct dentry *dget(struct dentry *d) { if (!rcu_depth) bad_dget++; d->refs++; return d; }
static void dput(struct dentry *d) { d->refs--; }
static struct inode *d_inode(struct dentry *d) { return d->inode; }
static int sumh_policy_current_scope(void) { return policy_scope; }
static bool sumh_policy_current_is_hide_target(struct inode *i) { (void)i; hide_checks++; return allow_hide; }
static bool sumh_filldir_filter(void) { return true; }
static bool sumh_merge_filldir(void) { return true; }
static bool ordinary_actor(void) { return true; }
static void *kmem_cache_zalloc(int cache, int flags) {
    (void)cache; (void)flags;
    allocation_attempts++;
    if (allocation_fails) return NULL;
    struct sumh_filldir_wrapper *w = &allocated[allocated_count++];
    char *p = (char *)w; for (size_t i = 0; i < sizeof(*w); i++) p[i] = 0;
    return w;
}
static void kmem_cache_free(int cache, void *ptr) { (void)cache; (void)ptr; freed++; }
struct sumh_filldir_wrapper *sumh_iterate_prepare_wrapper(struct file *, struct dir_context *);
void sumh_iterate_finish_wrapper(struct sumh_filldir_wrapper *);
static char *absolute_path(const struct path *path, char *buffer, size_t size) {
    path_calls++;
    if (path_fails) return ERR_PTR(-ENOENT);
    size_t len = strlen(path->name);
    char *out = buffer + size - len - 1;
    memcpy(out, path->name, len + 1);
    if (nest) {
        nest = 0;
        nested_wrapper = sumh_iterate_prepare_wrapper(nested_file, nested_ctx);
    }
    return out;
}
static char *(*sumh_d_absolute_path)(const struct path *, char *, size_t) = absolute_path;
static char *dentry_path_raw(struct dentry *d, char *buffer, size_t size) {
    (void)d; (void)buffer; (void)size; return ERR_PTR(-ENOENT);
}
"""
    body = r"""
int main(void) {
    struct mapping mapping = { 0 };
    struct inode inode = { &mapping };
    struct dentry parent = { &inode, { "system" }, 1 };
    struct dentry target = { &inode, { "module" }, 1 };
    struct file first = { { &parent, "/system" } }, second = { { &parent, "/vendor" } };
    struct dir_context ctx = { ordinary_actor, 0 }, second_ctx = { ordinary_actor, 0 };
    struct dir_context internal = { sumh_merge_filldir, 0 };
    struct dir_context filtered = { sumh_filldir_filter, 0 };
    struct dir_context missing_actor = { NULL, 0 };
    struct sumh_filldir_wrapper *w;
    merge = (struct sumh_merge_entry){ "/system", NULL, &target };
    CHECK(sumh_is_merge_context(&internal));
    CHECK(!sumh_is_merge_context(&ctx) && !sumh_is_merge_context(NULL));
    CHECK(!sumh_iterate_prepare_wrapper(&first, &internal) && allocated_count == 0);
    CHECK(!sumh_iterate_prepare_wrapper(&first, &filtered));
    CHECK(!sumh_iterate_prepare_wrapper(&first, &missing_actor));
    CHECK(!sumh_iterate_prepare_wrapper(&first, NULL));
    CHECK(!sumh_iterate_prepare_wrapper(NULL, &ctx));
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    CHECK(!allocation_attempts && !freed && !path_calls && !hide_checks);
    CHECK(ctx.pos == 0 && target.refs == 1 && !rcu_depth);

    /* A hidden flag still needs the per-process hide policy. */
    mapping.flags = 1;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    CHECK(!allocation_attempts && hide_checks == 1);
    allow_hide = 1;
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && w->dir_has_hidden && !w->dir_has_inject);
    CHECK(w->view_allowed && !w->spoof_allowed && !path_calls);
    sumh_iterate_finish_wrapper(w);

    /* Injection is restricted to the view scope, even with the flag set. */
    mapping.flags = 2;
    policy_scope = SUMH_POLICY_SCOPE_SPOOF;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    CHECK(allocation_attempts == 1 && freed == 1);
    mapping.flags = 1;
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && w->dir_has_hidden && w->spoof_allowed && !w->view_allowed);
    sumh_iterate_finish_wrapper(w);

    /* The stealth /dev exception is fixed and still scope-restricted. */
    mapping.flags = 0;
    parent.d_name.name = "dev";
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && w->spoof_allowed && w->dir_path_len == 4);
    CHECK(!w->dir_has_hidden && !w->dir_has_inject && !path_calls);
    sumh_iterate_finish_wrapper(w);
    parent.d_name.name = "device";
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    parent.d_name.name = "dev";
    policy_scope = SUMH_POLICY_SCOPE_VIEW;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    CHECK(allocation_attempts == 3 && allocated_count == 3 && freed == 3);

    parent.d_name.name = "system";
    mapping.flags = 3;
    policy_scope = SUMH_POLICY_SCOPE_NONE;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    policy_scope = SUMH_POLICY_SCOPE_VIEW;
    sumh_enabled = 0;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    sumh_enabled = 1;
    sumh_ioctl_tgid = 17;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    sumh_ioctl_tgid = 0;
    CHECK(allocation_attempts == 3 && !path_calls);
    allocation_fails = 1;
    CHECK(!sumh_iterate_prepare_wrapper(&first, &ctx));
    CHECK(allocation_attempts == 4 && allocated_count == 3 && !path_calls);
    allocation_fails = 0;
    mapping.flags = 2;
    allocated_count = allocation_attempts = freed = 0;

    nested_file = &second; nested_ctx = &second_ctx; nest = 1;
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && nested_wrapper);
    CHECK(!strcmp(w->dir_path, "/system"));
    CHECK(!strcmp(nested_wrapper->dir_path, "/vendor"));
    CHECK(w->merge_target_count == 1 && target.refs == 2 && !bad_dget);
    CHECK(rcu_depth == 0);
    dput(&target); /* Simulate CLEAR releasing the rule after an RCU grace period. */
    CHECK(target.refs == 1);
    w->wrap_ctx.pos = 42;
    sumh_iterate_finish_wrapper(w);
    CHECK(target.refs == 0 && ctx.pos == 42 && freed == 1);
    sumh_iterate_finish_wrapper(nested_wrapper);
    CHECK(freed == 2);
    sumh_iterate_finish_wrapper(NULL);
    CHECK(freed == 2);

    /* Keep affected directories wrapped when path lookup cannot complete,
     * or rules change between the inode flag read and rule-count read. */
    path_fails = 1;
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && w->dir_has_inject && !w->dir_path && w->inject_done);
    CHECK(w->wrap_ctx.pos == 42 && !w->merge_target_count);
    sumh_iterate_finish_wrapper(w);
    path_fails = 0;
    sumh_rule_count = 0;
    int previous_path_calls = path_calls;
    w = sumh_iterate_prepare_wrapper(&first, &ctx);
    CHECK(w && w->dir_has_inject && path_calls == previous_path_calls);
    sumh_iterate_finish_wrapper(w);
    CHECK(allocated_count == freed && !rcu_depth);
    return 0;
}
"""
    guard = function("kernel/sumh/overlay/sumh_overlay.c", "bool sumh_is_merge_context")
    position = function("kernel/sumh/hooks/sumh_vfs_hooks.c", "static bool sumh_iterate_injected_pos(")
    prepare = function("kernel/sumh/hooks/sumh_vfs_hooks.c", "SUMH_NOCFI struct sumh_filldir_wrapper *")
    finish = function("kernel/sumh/hooks/sumh_vfs_hooks.c", "void sumh_iterate_finish_wrapper")
    return COMMON + preamble + guard + position + prepare + finish + body


def run_test(compiler, name, source):
    with tempfile.TemporaryDirectory(prefix=f"sumh-{name}-") as temporary:
        directory = Path(temporary)
        src = directory / "test.c"
        exe = directory / ("test.exe" if os.name == "nt" else "test")
        src.write_text(source, encoding="utf-8")
        flags = ["-std=gnu11", "-ffreestanding", "-fno-builtin", "-fno-stack-protector", "-Werror", "-Wno-unused-function", "-Wno-unused-variable"]
        if os.name == "nt":
            obj = directory / "test.obj"
            subprocess.run([compiler, "--target=x86_64-pc-windows-msvc", *flags, "-c", str(src), "-o", str(obj)], check=True)
            linker = Path(compiler).with_name("ld.lld.exe")
            subprocess.run([str(linker), "-flavor", "link", "/entry:main", "/subsystem:console", "/nodefaultlib", f"/out:{exe}", str(obj)], check=True)
        else:
            subprocess.run([compiler, *flags, str(src), "-o", str(exe)], check=True)
        result = subprocess.run([str(exe)], check=False)
        if result.returncode:
            lines = source.splitlines()
            candidates = [f"{i}: {line.strip()}" for i, line in enumerate(lines, 1)
                          if "CHECK(" in line and i % 256 == result.returncode % 256]
            raise AssertionError(f"{name}: exit {result.returncode}; " + "; ".join(candidates))
        print(f"PASS {name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cc", default=os.environ.get("CC") or shutil.which("clang") or shutil.which("cc"))
    args = parser.parse_args()
    if not args.cc:
        parser.error("a C compiler is required; pass --cc")
    compiler = shutil.which(args.cc) or str(Path(args.cc).resolve())
    run_test(compiler, "xattr-policy", xattr_policy_source())
    run_test(compiler, "xattr", xattr_source())
    run_test(compiler, "statfs", statfs_source())
    run_test(compiler, "getattr", getattr_source())
    run_test(compiler, "statx-path", statx_path_source())
    run_test(compiler, "projected-mnt-id", projected_mnt_id_source())
    run_test(compiler, "statmount-listmount", statmount_source())
    run_test(compiler, "do-statx", do_statx_source())
    run_test(compiler, "name-to-handle-at", ntha_source())
    run_test(compiler, "statx", statx_source())
    run_test(compiler, "project", project_source())
    run_test(compiler, "hidden-set", hidden_set_source())
    run_test(compiler, "directory", directory_source())
