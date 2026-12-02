#!/usr/bin/env python3
"""Exercise the SELinux inode_setxattr hide hook against production C code.

Kernel API doubles verify the native check order (capability, owner and
relabelfrom before parsing), the backup-policy validation, the -EAGAIN
fallback, the audit path and the helper resolution across the supported hook
signatures. This is not an on-device relabel test.
"""

import argparse
import os
from pathlib import Path
import shutil
import sys

sys.dont_write_bytecode = True
from test_sumh_vfs_helpers import COMMON, ROOT, function, run_test


def extract_at(source, marker, start):
    position = source.index(marker, start)
    opening = source.index("{", position)
    depth = 1
    end = opening + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[position:end]


def setxattr_source(minor):
    version = "#define LINUX_VERSION_CODE KERNEL_VERSION(6, %d, 0)\n" % minor
    version += "#define KERNEL_VERSION(a, b, c) (((a) << 16) | ((b) << 8) | (c))\n"
    source = (ROOT / "kernel/feature/selinux_hide.c").read_text(encoding="utf-8")
    start = source.index("#if LINUX_VERSION_CODE", source.index("static write_op_fn orig_context_write"))
    compat = source[start:source.index("static ssize_t my_write_context", start)]

    if minor >= 3:
        hook_params = ("struct mnt_idmap *idmap, struct dentry *dentry, "
                       "const char *name, const void *value, size_t size, int flags")
        call_arg = "&idmap_obj"
    else:
        hook_params = ("struct user_namespace *mnt_userns, struct dentry *dentry, "
                       "const char *name, const void *value, size_t size, int flags")
        call_arg = "&userns_obj"
    # Keep the whole #if/#elif/#else chain: the version macro picks the
    # signature, so every variant stays covered by one extraction.
    chain = "#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)"
    hook_impl = extract_at(source, chain, source.index(chain))
    hook_def = source[
        source.index("static struct ksu_lsm_hook selinux_inode_setxattr_hook ="):source.index(
            "static int selinux_hide_init_setxattr")]
    init_impl = function("kernel/feature/selinux_hide.c",
                         "static int selinux_hide_init_setxattr")
    # The runtime hook consumes the result of the init-only BTF probe.
    module_init = function("kernel/feature/selinux_hide.c",
                           "void __init ksu_selinux_hide_init")
    assert "selinux_hide_superblock_error = ksu_selinux_superblock_init();" in module_init
    typedef = "typedef int (*inode_setxattr_fn)(%s);" % hook_params

    basetypes = r"""
typedef unsigned int u32;
typedef unsigned short u16;
typedef int gfp_t;
struct mnt_idmap { int unused; };
struct user_namespace { int unused; };
struct selinux_state { int unused; };
"""

    preamble = (r"""
#define __nocfi
#define __ro_after_init
#define likely(x) (x)
#define READ_ONCE(v) (v)
#define IS_ERR(x) ((unsigned long)(x) >= (unsigned long)-4095)
#define IS_ERR_OR_NULL(x) (!(x) || IS_ERR(x))
#define PTR_ERR(x) ((int)(long)(x))
#define ERR_PTR(e) ((void *)(long)(e))
#define SECSID_NULL 0
#define GFP_KERNEL 1
#define GFP_ATOMIC 2
#define EACCES 13
#define EINVAL 22
#define EAGAIN 11
#define ENOMEM 12
#define ENOENT 2
#define EPERM 1
#define EOPNOTSUPP 95
#define SBLABEL_MNT 1
#define LABEL_INITIALIZED 1
#define XATTR_NAME_SELINUX "security.selinux"
#define CAP_MAC_ADMIN 33
#define CAP_OPT_NOAUDIT 1
#define FILE__RELABELFROM 1
#define FILE__RELABELTO 2
#define SECCLASS_FILESYSTEM 4
#define FILESYSTEM__ASSOCIATE 5
#define AUDIT_SELINUX_ERR 6
#define LSM_AUDIT_DATA_DENTRY 1

static struct selinux_state selinux_state;
struct selinux_policy { int unused; };
static struct selinux_policy backup_policy, *backup_sepolicy = &backup_policy;
struct inode_security_struct { u32 sid; u16 sclass; int initialized; };
struct superblock_security_struct { u32 sid; unsigned short flags; };
struct super_block { struct superblock_security_struct *s_security; };
struct inode { struct super_block *i_sb; struct inode_security_struct *security; };
struct dentry { struct inode *d_inode; };
struct cred { int unused; };
struct common_audit_data { int type; union { struct dentry *dentry; } u; };
struct audit_buffer { int unused; };
struct ksu_lsm_hook {
    const char *head_name;
    const char *target_name;
    size_t head_offset;
    size_t hook_offset;
    void *replacement;
    void *original;
    int offset;
};
static struct ksu_lsm_hook selinux_inode_setxattr_hook;
#define KSU_LSM_HOOK_INIT(member, target_symbol, replacement_fn, off)          \
    {                                                                          \
        .head_name = #member,                                                  \
        .target_name = target_symbol,                                          \
        .head_offset = 0,                                                      \
        .hook_offset = 0,                                                      \
        .replacement = (void *)(replacement_fn),                               \
        .offset = off,                                                         \
    }

static struct inode inode_obj, isec_err_inode;
static struct dentry dentry_obj;
static struct super_block sb_obj;
static struct superblock_security_struct sbsec_obj;
static struct inode_security_struct isec_obj, isec_pending_obj;
static struct cred cred_obj;
static struct user_namespace init_user_ns;
static struct audit_buffer ab_obj;
static struct mnt_idmap idmap_obj;
static struct user_namespace userns_obj;
static struct { u32 val; } uid;
#define current_uid() uid
#define current_cred() (&cred_obj)
static u32 current_sid(void) { return 77; }
static struct inode *d_backing_inode(struct dentry *dentry)
{
    return dentry->d_inode;
}
static struct inode_security_struct *ksu_selinux_inode(const struct inode *inode)
{
    return inode->security;
}
static struct superblock_security_struct *
ksu_selinux_superblock(const struct super_block *sb)
{
    return sb->s_security;
}

static int doinit_calls, doinit_last_inode_ok;
static int inode_doinit_impl(struct inode *inode, struct dentry *dentry)
{
    (void)dentry;
    doinit_calls++;
    doinit_last_inode_ok = (inode == &inode_obj);
    return 0;
}
static int (*inode_doinit_with_dentry_fn)(struct inode *, struct dentry *) =
    inode_doinit_impl;

static int cap_calls, has_cap_mac_admin, bad_call;
static int cap_capable_impl(const struct cred *cred, struct user_namespace *ns,
                            int cap, unsigned int opts)
{
    cap_calls++;
    if (cred != &cred_obj || ns != &init_user_ns || cap != CAP_MAC_ADMIN ||
        opts != CAP_OPT_NOAUDIT)
        bad_call++;
    return has_cap_mac_admin ? 0 : -EPERM;
}
static int (*cap_capable_fn)(const struct cred *, struct user_namespace *, int,
                             unsigned int) = cap_capable_impl;

static int untrusted_calls, format_calls, end_calls;
static void audit_log_n_untrustedstring_impl(struct audit_buffer *ab,
                                             const char *string, size_t len)
{
    (void)ab; (void)string; (void)len; untrusted_calls++;
}
static void (*audit_log_n_untrustedstring_fn)(struct audit_buffer *,
                                              const char *, size_t) =
    audit_log_n_untrustedstring_impl;
static void *audit_context(void) { return NULL; }
static struct audit_buffer *audit_start_result;
static struct audit_buffer *audit_log_start(void *ctx, gfp_t flags, int type)
{
    (void)ctx; (void)flags; (void)type;
    return audit_start_result;
}
static void audit_log_format(struct audit_buffer *ab, const char *fmt, ...)
{
    (void)ab; (void)fmt; format_calls++;
}
static void audit_log_end(struct audit_buffer *ab) { (void)ab; end_calls++; }

static int validate_calls, validate_error, validate_last_newsid;
static int validate_impl(
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 6, 0)
    struct selinux_state *state,
#endif
    u32 oldsid, u32 newsid, u32 tasksid, u16 tclass)
{
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 6, 0)
    if (state != &selinux_state) bad_call++;
#endif
    if (oldsid != 10 || tasksid != 77 || tclass != 42) bad_call++;
    validate_calls++;
    validate_last_newsid = newsid;
    return validate_error;
}

static int live_result, live_calls, with_result, with_live_error, with_calls;
static u32 with_live_sid;
static int security_context_to_sid_live(const char *scontext, u32 len, u32 *sid)
{
    (void)scontext; (void)len;
    live_calls++;
    if (!live_result) *sid = 103;
    return live_result;
}
static int security_context_to_sid_with_policy(struct selinux_policy *policy,
                                               const char *scontext, u32 len,
                                               u32 *sid, u32 def_sid,
                                               gfp_t flags, u32 *live_sid,
                                               int *live_rc)
{
    (void)scontext; (void)len; (void)def_sid;
    if (policy != &backup_policy || flags != GFP_KERNEL) bad_call++;
    with_calls++;
    *sid = 31;
    if (live_sid) *live_sid = with_live_sid;
    if (live_rc) *live_rc = with_live_error;
    return with_result;
}

static int relabelfrom_error, relabelto_error, associate_error;
static int perm_calls[3], relabelto_last_tsid;
static int avc_has_perm(
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 6, 0)
    struct selinux_state *state,
#endif
    u32 ssid, u32 tsid, u16 tclass, u32 requested,
    struct common_audit_data *auditdata)
{
#if LINUX_VERSION_CODE < KERNEL_VERSION(6, 6, 0)
    if (state != &selinux_state) bad_call++;
#endif
    if (tclass == 42 && requested == FILE__RELABELFROM) {
        if (ssid != 77 || tsid != 10 || !auditdata ||
            auditdata->type != LSM_AUDIT_DATA_DENTRY ||
            auditdata->u.dentry != &dentry_obj)
            bad_call++;
        perm_calls[0]++;
        return relabelfrom_error;
    }
    if (tclass == 42 && requested == FILE__RELABELTO) {
        if (ssid != 77) bad_call++;
        perm_calls[1]++;
        relabelto_last_tsid = tsid;
        return relabelto_error;
    }
    if (tclass == SECCLASS_FILESYSTEM && requested == FILESYSTEM__ASSOCIATE) {
        if (ssid != relabelto_last_tsid || tsid != 5) bad_call++;
        perm_calls[2]++;
        return associate_error;
    }
    bad_call++; return -EINVAL;
}

static int owner_ok, owner_calls;
static int inode_owner_or_capable(
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
    struct mnt_idmap *idmap,
#else
    struct user_namespace *mnt_userns,
#endif
    struct inode *inode)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
    (void)idmap;
#else
    (void)mnt_userns;
#endif
    if (inode != &inode_obj) bad_call++;
    owner_calls++;
    return owner_ok;
}

static int resolve_doinit, resolve_original;
static int orig_calls;
static int original_impl(""" + hook_params + r""");
static void *ksu_resolve_symbol_for_functable_hook(const char *name)
{
    if (!strcmp(name, "inode_doinit_with_dentry"))
        return resolve_doinit ? inode_doinit_impl : NULL;
    if (!strcmp(name, "selinux_inode_setxattr"))
        return resolve_original ? original_impl : NULL;
    bad_call++; return NULL;
}
static int original_impl(""" + hook_params + r""")
{
    orig_calls++;
    return 1337;
}
""")

    body = r"""
static void reset(void)
{
    uid.val = 10000;
    bad_call = doinit_calls = doinit_last_inode_ok = 0;
    cap_calls = has_cap_mac_admin = 0;
    untrusted_calls = format_calls = end_calls = 0;
    validate_calls = validate_error = validate_last_newsid = 0;
    live_result = live_calls = with_result = with_live_error = with_calls = 0;
    with_live_sid = 103;
    relabelfrom_error = relabelto_error = associate_error = 0;
    perm_calls[0] = perm_calls[1] = perm_calls[2] = 0;
    relabelto_last_tsid = 0;
    owner_ok = 1; owner_calls = 0;
    selinux_hide_superblock_error = 0; resolve_doinit = 1; resolve_original = 1;
    orig_calls = 0;
    inode_obj.i_sb = &sb_obj;
    inode_obj.security = &isec_obj;
    dentry_obj.d_inode = &inode_obj;
    sb_obj.s_security = &sbsec_obj;
    sbsec_obj.sid = 5; sbsec_obj.flags = SBLABEL_MNT;
    isec_obj.sid = 10; isec_obj.sclass = 42;
    isec_obj.initialized = LABEL_INITIALIZED;
    isec_pending_obj = isec_obj;
    isec_pending_obj.initialized = 0;
    audit_start_result = NULL;
    cap_capable_fn = cap_capable_impl;
    audit_log_n_untrustedstring_fn = audit_log_n_untrustedstring_impl;
    security_validate_transition_fn = validate_impl;
    inode_doinit_with_dentry_fn = inode_doinit_impl;
    selinux_inode_setxattr_hook.original = original_impl;
}

int main(void)
{
    reset(); uid.val = 9999;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(orig_calls == 1 && !cap_calls && !owner_calls && !bad_call);
    reset();
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, "user.test",
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(orig_calls == 1 && !cap_calls && !bad_call);

    /* A missing capability helper defers to the native hook. */
    reset(); cap_capable_fn = NULL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(orig_calls == 1 && !owner_calls && !bad_call);
    reset(); has_cap_mac_admin = 1;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(cap_calls == 1 && !owner_calls && !bad_call);

    /* Mount flags, owner and inode resolution precede any parsing. */
    reset(); sbsec_obj.flags = 0;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EOPNOTSUPP);
    CHECK(cap_calls == 1 && !owner_calls && !live_calls && !bad_call);
    reset(); owner_ok = 0;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EPERM);
    CHECK(owner_calls == 1 && !live_calls && !bad_call);
    reset(); inode_obj.security = ERR_PTR(-EINVAL);
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EINVAL);
    CHECK(!live_calls && !bad_call);
    reset(); inode_obj.security = NULL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EINVAL);
    CHECK(!live_calls && !bad_call);

    /* Pending labels are initialized before the permission checks. */
    reset(); inode_obj.security = &isec_pending_obj;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 0);
    CHECK(doinit_calls == 1 && doinit_last_inode_ok && perm_calls[0] == 1);
    CHECK(!bad_call);

    /* Relabelfrom gates parsing and every later permission. */
    reset(); relabelfrom_error = -EACCES;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EACCES);
    CHECK(perm_calls[0] == 1 && !live_calls && !perm_calls[1] && !bad_call);

    /* Invalid contexts audit and fail without touching relabelto. */
    reset(); live_result = -EINVAL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EINVAL);
    CHECK(live_calls == 1 && !with_calls && !format_calls && !perm_calls[1]);
    CHECK(!bad_call);
    reset(); live_result = -EINVAL; audit_start_result = &ab_obj;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EINVAL);
    CHECK(format_calls == 1 && untrusted_calls == 1 && end_calls == 1);
    CHECK(!bad_call);
    reset(); live_result = -EINVAL; audit_log_n_untrustedstring_fn = NULL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(orig_calls == 1 && !format_calls && !bad_call);

    /* Stale type metadata falls back to the dual parse and reuses its SID. */
    reset(); live_result = -EAGAIN; with_live_sid = 203;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 0);
    CHECK(live_calls == 1 && with_calls == 1 && perm_calls[0] == 1);
    CHECK(perm_calls[1] == 1 && relabelto_last_tsid == 203);
    CHECK(validate_calls == 1 && validate_last_newsid == 203);
    CHECK(perm_calls[2] == 1 && !bad_call);
    reset(); live_result = -EAGAIN; with_result = -EINVAL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EINVAL);
    CHECK(!perm_calls[1] && !bad_call);
    reset(); live_result = -EAGAIN; with_live_error = -ENOMEM;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -ENOMEM);
    CHECK(!perm_calls[1] && !bad_call);

    /* Post-parse permissions keep the native order and error values. */
    reset(); relabelto_error = -EACCES;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EACCES);
    CHECK(perm_calls[1] == 1 && !validate_calls && !perm_calls[2]);
    CHECK(!bad_call);
    reset(); security_validate_transition_fn = NULL;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 1337);
    CHECK(perm_calls[1] == 1 && !validate_calls && !bad_call);
    reset(); validate_error = -EPERM;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EPERM);
    CHECK(validate_calls == 1 && !perm_calls[2] && !bad_call);
    reset(); associate_error = -EACCES;
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == -EACCES);
    CHECK(perm_calls[2] == 1 && !bad_call);

    /* A successful relabel completes the full native sequence. */
    reset();
    CHECK(my_inode_setxattr(CALL_ARG, &dentry_obj, XATTR_NAME_SELINUX,
          "u:r:t:s0", 8, 0) == 0);
    CHECK(cap_calls == 1 && owner_calls == 1 && perm_calls[0] == 1);
    CHECK(live_calls == 1 && perm_calls[1] == 1 && validate_calls == 1);
    CHECK(validate_last_newsid == 103 && perm_calls[2] == 1);
    CHECK(!orig_calls && !bad_call);

    /* Hook helpers resolve everything before publish. */
    reset();
    CHECK(selinux_hide_init_setxattr() == 0);
    CHECK(selinux_inode_setxattr_hook.original == original_impl);
    CHECK(inode_doinit_with_dentry_fn == inode_doinit_impl && !bad_call);
    reset(); selinux_hide_superblock_error = -ENOMEM;
    CHECK(selinux_hide_init_setxattr() == -ENOMEM && !bad_call);
    reset(); resolve_doinit = 0;
    CHECK(selinux_hide_init_setxattr() == -ENOENT && !bad_call);
    reset(); resolve_original = 0;
    CHECK(selinux_hide_init_setxattr() == -ENOENT && !bad_call);
    return 0;
}
"""
    body = body.replace("CALL_ARG", call_arg)
    parts = [COMMON, version, basetypes, compat, preamble, typedef, hook_impl,
             hook_def, init_impl, body]
    return "\n".join(parts)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cc", default=os.environ.get("CC") or shutil.which("clang") or shutil.which("cc"))
    args = parser.parse_args()
    if not args.cc:
        parser.error("a C compiler is required; pass --cc")
    compiler = shutil.which(args.cc) or str(Path(args.cc).resolve())
    for minor in (1, 6, 12, 18):
        run_test(compiler, f"selinux-hide-setxattr-6.{minor}", setxattr_source(minor))