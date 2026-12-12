#include "infra/mount_policy.h"
#include "sumh_vfs_view.h"
#include "sumh_entrypoints.h"
#include "sumh_fake_mountinfo.h"
#include "sumh_runtime.h"
#include "sumh_store.h"
#include "sumh_xattr_filter.h"

#include <linux/cred.h>
#include <linux/dcache.h>
#include <linux/err.h>
#include <linux/file.h>
#include <linux/fs.h>
#include <linux/fs_struct.h>
#include <linux/hashtable.h>
#include <linux/kprobes.h>
#include <linux/limits.h>
#include <linux/list.h>
#include <linux/mnt_namespace.h>
#include <linux/mount.h>
#include <linux/rbtree.h>
#include <linux/namei.h>
#include <linux/nsproxy.h>
#include <linux/rcupdate.h>
#include <linux/refcount.h>
#include <linux/rwsem.h>
#include <linux/seq_file.h>
#include <linux/slab.h>
#include <linux/sort.h>
#include <linux/stat.h>
#include <linux/statfs.h>
#include <linux/uaccess.h>
#include <linux/version.h>
#include <linux/vmalloc.h>
#include <linux/wait.h>
#include <linux/workqueue.h>
#include <linux/xattr.h>
#include <uapi/linux/magic.h>
#include <fs/mount.h>

#define SUMH_VIEW_STACK_SIZE 1024
#define SUMH_VIEW_LINE_MAX 65536
#define SUMH_VIEW_MAX_DEPTH 256

struct sumh_view_guard {
	struct task_struct *task;
	struct hlist_node node;
};

static DEFINE_HASHTABLE(sumh_view_guards, 6);
static DEFINE_SPINLOCK(sumh_view_guard_lock);
static atomic_t sumh_view_active = ATOMIC_INIT(0);
static atomic_t sumh_xattr_owned = ATOMIC_INIT(0);
static DECLARE_WAIT_QUEUE_HEAD(sumh_view_wait);
static bool sumh_view_stopped = true;
static bool sumh_view_drained;
static bool sumh_xattr_ready;
static bool sumh_statfs_ready;
static bool sumh_getattr_ready;
static bool sumh_view_ids_ready;
static struct workqueue_struct *sumh_xattr_wq;
static struct rw_semaphore *sumh_namespace_sem;
static int (*sumh_view_statfs_orig)(const struct path *, struct kstatfs *);
static int (*sumh_view_getattr_orig)(const struct path *, struct kstat *, u32,
				     unsigned int);
static int (*sumh_filename_lookup)(int, struct filename *, unsigned int,
				   struct path *, struct path *);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
static long (*sumh_view_sys_statx_orig)(const struct pt_regs *);
#else
static int (*sumh_view_statx_orig)(int, struct filename *, int, struct kstat *,
				   u32);
#endif
static ssize_t (*sumh_view_listxattr_orig)(struct dentry *, char *, size_t);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
static ssize_t (*sumh_view_getxattr_orig)(struct mnt_idmap *, struct dentry *,
					  const char *, void *, size_t);
#else
static ssize_t (*sumh_view_getxattr_orig)(struct user_namespace *,
					  struct dentry *, const char *, void *,
					  size_t);
#endif
static struct kprobe sumh_view_get_probe;
static struct kprobe sumh_view_list_probe;
static struct kprobe sumh_view_statfs_probe;
static struct kprobe sumh_view_getattr_probe;
static bool sumh_view_get_registered;
static bool sumh_view_list_registered;
static bool sumh_view_statfs_registered;
static bool sumh_view_getattr_registered;
static bool sumh_view_statx_ready;
static struct kprobe sumh_view_statx_probe;
static bool sumh_view_statx_registered;
static SUMH_NOCFI long sumh_view_sys_statmount(const struct pt_regs *regs);
static SUMH_NOCFI long sumh_view_sys_listmount(const struct pt_regs *regs);
static SUMH_NOCFI int sumh_view_do_statx(int dfd, struct filename *filename,
					 unsigned int flags, unsigned int mask,
					 struct statx __user *buffer);
static SUMH_NOCFI long
sumh_view_sys_name_to_handle_at(const struct pt_regs *regs);
static long (*sumh_view_sys_statmount_orig)(const struct pt_regs *);
static long (*sumh_view_sys_listmount_orig)(const struct pt_regs *);
static int (*sumh_view_do_statx_orig)(int, struct filename *, unsigned int,
				      unsigned int, struct statx __user *);
static long (*sumh_view_sys_name_to_handle_at_orig)(const struct pt_regs *);
static struct kprobe sumh_view_statmount_probe;
static struct kprobe sumh_view_listmount_probe;
static struct kprobe sumh_view_do_statx_probe;
static struct kprobe sumh_view_ntha_probe;
static bool sumh_view_statmount_registered;
static bool sumh_view_listmount_registered;
static bool sumh_view_do_statx_registered;
static bool sumh_view_ntha_registered;
static bool sumh_view_statmount_ready;
static bool sumh_view_listmount_ready;
static bool sumh_view_do_statx_ready;
static bool sumh_view_ntha_ready;

static bool sumh_view_guarded(void)
{
	struct sumh_view_guard *guard;
	unsigned long flags;
	bool found = false;

	/* The current task alone installs its markers. Empty buckets therefore
	 * need no lock; occupied buckets still require it before dereferencing
	 * stack-backed guards belonging to this or another task.
	 */
	if (!READ_ONCE(sumh_view_guards[hash_min((unsigned long)current,
						 HASH_BITS(sumh_view_guards))]
			   .first))
		return false;

	spin_lock_irqsave(&sumh_view_guard_lock, flags);
	hash_for_each_possible(sumh_view_guards, guard, node,
			       (unsigned long)current)
	{
		if (guard->task == current) {
			found = true;
			break;
		}
	}
	spin_unlock_irqrestore(&sumh_view_guard_lock, flags);
	return found;
}

static void sumh_view_enter(struct sumh_view_guard *guard)
{
	unsigned long flags;

	guard->task = current;
	spin_lock_irqsave(&sumh_view_guard_lock, flags);
	hash_add(sumh_view_guards, &guard->node, (unsigned long)current);
	spin_unlock_irqrestore(&sumh_view_guard_lock, flags);
}

static void sumh_view_leave(struct sumh_view_guard *guard)
{
	unsigned long flags;

	spin_lock_irqsave(&sumh_view_guard_lock, flags);
	hash_del(&guard->node);
	spin_unlock_irqrestore(&sumh_view_guard_lock, flags);
	if (atomic_dec_and_test(&sumh_view_active))
		wake_up_all(&sumh_view_wait);
}

static bool sumh_xattr_target(struct dentry *dentry)
{
	struct sumh_xattr_sb_entry *entry;
	bool found = false;

	if (!READ_ONCE(sumh_xattr_ready) || !dentry || !dentry->d_sb ||
	    !sumh_policy_current_is_mount_view_target())
		return false;
	rcu_read_lock();
	hash_for_each_possible_rcu(sumh_xattr_sbs, entry, node,
				   (unsigned long)dentry->d_sb)
	{
		if (entry->sb == dentry->d_sb) {
			found = true;
			break;
		}
	}
	rcu_read_unlock();
	return found;
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
static SUMH_NOCFI ssize_t sumh_view_getxattr(struct mnt_idmap *idmap,
					     struct dentry *dentry,
					     const char *name, void *value,
					     size_t size)
#else
static SUMH_NOCFI ssize_t sumh_view_getxattr(struct user_namespace *idmap,
					     struct dentry *dentry,
					     const char *name, void *value,
					     size_t size)
#endif
{
	struct sumh_view_guard guard;
	ssize_t ret;

	sumh_view_enter(&guard);
	ret = sumh_view_getxattr_orig(idmap, dentry, name, value, size);
	if ((ret >= 0 || ret == -ERANGE) && sumh_overlay_name(name) &&
	    sumh_xattr_target(dentry)) {
		ret = -ENODATA;
		atomic64_inc(&sumh_hook_stats.xattr_spoofs);
	}
	sumh_view_leave(&guard);
	return ret;
}

static SUMH_NOCFI ssize_t sumh_view_listxattr(struct dentry *dentry, char *list,
					      size_t size)
{
	struct sumh_view_guard guard;
	char small[256];
	char *buffer = small;
	size_t capacity = sizeof(small);
	size_t output;
	ssize_t ret;

	sumh_view_enter(&guard);
	if (in_atomic() || irqs_disabled()) {
		ret = sumh_view_listxattr_orig(dentry, list, size);
		goto out;
	}
	/* Most files only carry a few short attribute names. Avoid a 64 KiB
	 * allocation for those reads, including the size-only query. A single
	 * full-size retry also handles a list growing between the two calls.
	 */
	ret = sumh_view_listxattr_orig(dentry, buffer, capacity);
	if (ret == -ERANGE) {
		capacity = XATTR_LIST_MAX;
		buffer = kvmalloc(capacity, GFP_KERNEL);
		if (!buffer) {
			ret = -ENOMEM;
			goto out;
		}
		ret = sumh_view_listxattr_orig(dentry, buffer, capacity);
	}
	if (ret < 0)
		goto out_free;
	if (ret > capacity) {
		ret = -EOVERFLOW;
		goto out_free;
	}
	output = ret;
	ret = sumh_xattr_filter_list(buffer, output);
	if (ret < 0)
		goto out_free;
	if (ret != output)
		atomic64_inc(&sumh_hook_stats.xattr_spoofs);
	output = ret;
	if (size) {
		if (output > size)
			ret = -ERANGE;
		else if (output && list)
			memcpy(list, buffer, output);
		else if (output)
			ret = -EFAULT;
	}
out_free:
	if (buffer != small)
		kvfree(buffer);
out:
	sumh_view_leave(&guard);
	return ret;
}

/* Render the full mountinfo line for one mount with the same fields the
 * kernel's formatter emits and classify it with the same rules the filtered
 * mountinfo view uses. The identity projections must follow exactly the
 * mounts the view hides, so every hidden mount keeps the same classification
 * here (including super options such as overlay upperdir/lowerdir paths).
 * Mount options and optional fields do not take part in the classifier and
 * stay minimal. namespace_sem pins the topology while callers walk it.
 */
static SUMH_NOCFI int sumh_view_mount_hidden(struct seq_file *seq,
					     const struct path *path,
					     const struct path *root,
					     bool *hidden)
{
	struct mount *mnt = real_mount(path->mnt);
	struct super_block *sb = path->mnt->mnt_sb;
	struct path mount_root = {.mnt = path->mnt,
				  .dentry = path->mnt->mnt_root};
	u64 policy_generation = ksu_mount_policy_generation();
	int ret;

	if (policy_generation & 1)
		return -EAGAIN;
	seq->count = 0;
	seq_printf(seq, "%i %i %u:%u ", mnt->mnt_id, mnt->mnt_parent->mnt_id,
		   MAJOR(sb->s_dev), MINOR(sb->s_dev));
	if (sb->s_op->show_path) {
		ret = sb->s_op->show_path(seq, mount_root.dentry);
		if (ret)
			return ret;
	} else if (seq_dentry(seq, mount_root.dentry, " \t\n\\") < 0) {
		return -EOVERFLOW;
	}
	seq_putc(seq, ' ');
	ret = seq_path_root(seq, &mount_root, root, " \t\n\\");
	if (ret)
		return ret;
	seq_puts(seq, " rw - ");
	seq_puts(seq, sb->s_type->name);
	seq_putc(seq, ' ');
	if (sb->s_op->show_devname) {
		ret = sb->s_op->show_devname(seq, mount_root.dentry);
		if (ret)
			return ret;
	} else {
		seq_escape(seq, mnt->mnt_devname ? mnt->mnt_devname : "none",
			   " \t\n\\");
	}
	/* The classifier scans the super options for module paths such as
	 * overlay upperdir/lowerdir, mirroring the filtered mountinfo view. */
	seq_puts(seq, " rw");
	if (sb->s_op->show_options) {
		seq_putc(seq, ',');
		ret = sb->s_op->show_options(seq, mount_root.dentry);
		if (ret)
			return ret;
	}
	seq_putc(seq, '\n');
	if (seq_has_overflowed(seq))
		return -EOVERFLOW;
	ret = sumh_mi_line_hidden(seq->buf, seq->count, hidden);
	if (ret)
		return ret;
	return policy_generation == ksu_mount_policy_generation() ? 0 : -EAGAIN;
}

/* ======================================================================
 * Hidden mount ID set
 *
 * Every identity projection derives from the same question: which mounts
 * are absent from the filtered mountinfo view for the current reader?
 * The set lists each mount the filtered table drops, either because its
 * own line classifies hidden or because a hidden ancestor drops the whole
 * subtree with it. It is built once per (namespace, fs root, mount policy
 * generation) and cached; generation bumps on every module mount change
 * invalidate it. Mount IDs of dropped mounts never reappear as visible
 * without such a bump, so the cached IDs stay sound.
 * ====================================================================== */

struct sumh_view_hidden_set {
	refcount_t refs;
	struct rcu_head rcu;
	struct mnt_namespace *ns;
	const struct dentry *root;
	u64 generation;
	size_t count;
	u32 ids[];
};

struct sumh_view_row {
	u32 id;
	u32 parent;
	u8 state;
};

enum {
	SUMH_VIEW_UNVISITED,
	SUMH_VIEW_VISITING,
	SUMH_VIEW_VISIBLE,
	SUMH_VIEW_HIDDEN,
};

static struct sumh_view_hidden_set __rcu *sumh_view_hidden_cache;
static DEFINE_MUTEX(sumh_view_hidden_build_lock);

static void sumh_view_hidden_set_free_rcu(struct rcu_head *head)
{
	struct sumh_view_hidden_set *set =
	    container_of(head, struct sumh_view_hidden_set, rcu);

	kvfree(set);
}

static void sumh_view_hidden_set_put(struct sumh_view_hidden_set *set)
{
	if (set && refcount_dec_and_test(&set->refs))
		call_rcu(&set->rcu, sumh_view_hidden_set_free_rcu);
}

static bool sumh_view_hidden_set_has(const struct sumh_view_hidden_set *set,
				     u32 id)
{
	size_t low = 0, high = set->count;

	while (low < high) {
		size_t mid = low + (high - low) / 2;

		if (set->ids[mid] < id)
			low = mid + 1;
		else
			high = mid;
	}
	return low < set->count && set->ids[low] == id;
}

static size_t sumh_view_ns_mount_count(struct mnt_namespace *ns)
{
	size_t count = 0;

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	struct mount *mnt, *node;

	rbtree_postorder_for_each_entry_safe(mnt, node, &ns->mounts, mnt_node)
	    count++;
#else
	struct mount *mnt;

	list_for_each_entry (mnt, &ns->list, mnt_list)
		count++;
#endif
	return count;
}

/* Render and classify every mount line of the namespace into rows. Returns
 * the row count on success; a line exceeding the buffer reports 0 with
 * *overflowed set so the caller can retry with a larger buffer. */
static int sumh_view_classify_rows(struct mnt_namespace *ns,
				   const struct path *root,
				   struct sumh_view_row *rows, size_t capacity,
				   size_t line_max, bool *overflowed)
{
	struct file file = {.f_cred = current_cred()};
	struct seq_file seq = {.file = &file, .size = line_max};
	struct proc_mounts view = {.ns = ns, .root = *root};
	char stack[SUMH_VIEW_STACK_SIZE];
	char *heap = NULL;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	struct mount *node;
#endif
	struct mount *mnt;
	size_t count = 0;
	int ret;

	*overflowed = false;
	if (line_max > sizeof(stack)) {
		heap = kvmalloc(line_max, GFP_KERNEL);
		if (!heap)
			return -ENOMEM;
		seq.buf = heap;
	} else {
		seq.buf = stack;
	}
	seq.private = &view;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	rbtree_postorder_for_each_entry_safe(mnt, node, &ns->mounts, mnt_node)
#else
	list_for_each_entry (mnt, &ns->list, mnt_list)
#endif
	{
		struct path mpath = {.mnt = &mnt->mnt,
				     .dentry = mnt->mnt.mnt_root};
		bool hidden;

		if (count == capacity) {
			ret = -EINVAL;
			goto out;
		}
		ret = sumh_view_mount_hidden(&seq, &mpath, root, &hidden);
		if (ret == -EOVERFLOW) {
			*overflowed = true;
			ret = 0;
			goto out;
		}
		/* Mounts unreachable from the reader's root are absent from the
		 * native table as well; treat them visible so one odd mount
		 * never disables the whole projection. */
		if (ret == SEQ_SKIP) {
			rows[count].state = SUMH_VIEW_VISIBLE;
		} else if (ret) {
			goto out;
		} else {
			rows[count].state =
			    hidden ? SUMH_VIEW_HIDDEN : SUMH_VIEW_UNVISITED;
		}
		rows[count].id = mnt->mnt_id;
		rows[count].parent = mnt->mnt_parent->mnt_id;
		count++;
	}
	ret = count;
out:
	if (heap)
		kvfree(heap);
	return ret;
}

static int sumh_view_row_compare(const void *a, const void *b)
{
	u32 left = ((const struct sumh_view_row *)a)->id;
	u32 right = ((const struct sumh_view_row *)b)->id;

	return (left > right) - (left < right);
}

static struct sumh_view_row *sumh_view_row_find(struct sumh_view_row *rows,
						size_t count, u32 id)
{
	size_t low = 0, high = count;

	while (low < high) {
		size_t mid = low + (high - low) / 2;

		if (rows[mid].id < id)
			low = mid + 1;
		else
			high = mid;
	}
	return low < count && rows[low].id == id ? rows + low : NULL;
}

/* Propagate the subtree drop rule: every mount whose ancestor chain ends in
 * a hidden mount is absent from the filtered table too. */
static int sumh_view_propagate(struct sumh_view_row *rows, size_t count)
{
	size_t i;

	sort(rows, count, sizeof(*rows), sumh_view_row_compare, NULL);
	for (i = 1; i < count; i++)
		if (rows[i - 1].id == rows[i].id)
			return -EINVAL;
	for (i = 0; i < count; i++) {
		u8 state;
		struct sumh_view_row *row = rows + i;

		while (row && row->state == SUMH_VIEW_UNVISITED) {
			row->state = SUMH_VIEW_VISITING;
			row =
			    row->id == row->parent
				? NULL
				: sumh_view_row_find(rows, count, row->parent);
		}
		if (row && row->state == SUMH_VIEW_VISITING)
			return -EINVAL;
		state = row ? row->state : SUMH_VIEW_VISIBLE;
		row = rows + i;
		while (row && row->state == SUMH_VIEW_VISITING) {
			row->state = state;
			row = sumh_view_row_find(rows, count, row->parent);
		}
	}
	return 0;
}

static struct sumh_view_hidden_set *
sumh_view_hidden_set_build(struct mnt_namespace *ns, const struct path *root)
{
	struct sumh_view_hidden_set *set = NULL;
	struct sumh_view_row *rows = NULL;
	size_t capacity = 0, count, hidden, i;
	u64 generation;
	int attempt, ret;

	for (attempt = 0; attempt < 3; attempt++) {
		bool overflowed = false;

		generation = ksu_mount_policy_generation();
		if (generation & 1)
			continue;
		if (!down_read_trylock(sumh_namespace_sem))
			return NULL;
		count = sumh_view_ns_mount_count(ns);
		if (!count) {
			up_read(sumh_namespace_sem);
			return NULL;
		}
		if (count > capacity) {
			struct sumh_view_row *grown =
			    kvmalloc_array(count, sizeof(*rows), GFP_KERNEL);

			if (!grown) {
				up_read(sumh_namespace_sem);
				return NULL;
			}
			kvfree(rows);
			rows = grown;
			capacity = count;
		}
		ret =
		    sumh_view_classify_rows(ns, root, rows, capacity,
					    SUMH_VIEW_STACK_SIZE, &overflowed);
		/* A line exceeded the stack buffer; rerun the whole pass
		 * with the large buffer. */
		if (!ret && overflowed)
			ret = sumh_view_classify_rows(ns, root, rows, capacity,
						      SUMH_VIEW_LINE_MAX,
						      &overflowed);
		up_read(sumh_namespace_sem);
		if (ret <= 0 || overflowed)
			goto out_null;
		count = ret;
		if (sumh_view_propagate(rows, count))
			goto out_null;
		hidden = 0;
		for (i = 0; i < count; i++)
			if (rows[i].state == SUMH_VIEW_HIDDEN)
				hidden++;
		set = kvmalloc(sizeof(*set) + hidden * sizeof(set->ids[0]),
			       GFP_KERNEL);
		if (!set)
			goto out_null;
		refcount_set(&set->refs, 1);
		set->ns = ns;
		set->root = root->dentry;
		set->generation = generation;
		set->count = hidden;
		hidden = 0;
		for (i = 0; i < count; i++)
			if (rows[i].state == SUMH_VIEW_HIDDEN)
				set->ids[hidden++] = rows[i].id;
		if (generation != ksu_mount_policy_generation()) {
			kvfree(set);
			continue;
		}
		kvfree(rows);
		return set;
	}
out_null:
	kvfree(rows);
	return NULL;
}

/* Returns a refcounted set for the reader's namespace and fs root, or NULL
 * when classification is transiently unavailable (busy namespace lock,
 * policy update in progress); callers keep the native result then. */
static struct sumh_view_hidden_set *
sumh_view_hidden_set_get(struct mnt_namespace *ns, const struct path *root)
{
	struct sumh_view_hidden_set *set;
	u64 generation = ksu_mount_policy_generation();

	if (READ_ONCE(sumh_view_stopped) || !ns || !root || !root->mnt ||
	    !root->dentry || (generation & 1))
		return NULL;
	rcu_read_lock();
	set = rcu_dereference(sumh_view_hidden_cache);
	if (set && set->ns == ns && set->root == root->dentry &&
	    set->generation == generation &&
	    refcount_inc_not_zero(&set->refs)) {
		rcu_read_unlock();
		return set;
	}
	rcu_read_unlock();
	mutex_lock(&sumh_view_hidden_build_lock);
	set = rcu_dereference_protected(sumh_view_hidden_cache, true);
	if (set && set->ns == ns && set->root == root->dentry &&
	    set->generation == generation &&
	    refcount_inc_not_zero(&set->refs)) {
		mutex_unlock(&sumh_view_hidden_build_lock);
		return set;
	}
	set = sumh_view_hidden_set_build(ns, root);
	if (set) {
		struct sumh_view_hidden_set *old =
		    rcu_dereference_protected(sumh_view_hidden_cache, true);

		rcu_assign_pointer(sumh_view_hidden_cache, set);
		mutex_unlock(&sumh_view_hidden_build_lock);
		if (old)
			sumh_view_hidden_set_put(old);
		return set;
	}
	mutex_unlock(&sumh_view_hidden_build_lock);
	return NULL;
}

static void sumh_view_hidden_set_flush(void)
{
	struct sumh_view_hidden_set *set;

	mutex_lock(&sumh_view_hidden_build_lock);
	set = rcu_dereference_protected(sumh_view_hidden_cache, true);
	rcu_assign_pointer(sumh_view_hidden_cache, NULL);
	mutex_unlock(&sumh_view_hidden_build_lock);
	if (set)
		sumh_view_hidden_set_put(set);
}

/* ======================================================================
 * Identity projection walk
 *
 * The filtered mountinfo table drops a mount when its own line classifies
 * hidden or when a hidden ancestor drops the subtree. A path resolving to
 * such a mount must carry the identity of the visible mount covering it,
 * so statfs/getattr/statx/fdinfo mount IDs stay consistent with the table.
 * The walk locates the lowest dropped mount on the resolved mount's chain,
 * then climbs the covering chain to the first visible mount.
 * ====================================================================== */

struct sumh_view_proj {
	struct path root;
	struct path projected;
	bool changed;
	bool hidden;
};

/* Requires a validated current->fs and current->nsproxy. Leaves
 * proj->root and proj->projected referenced on return. Returns true when
 * the classification completed (either a projection or the finding that
 * nothing is hidden); false keeps the native identity because the set or
 * the namespace lock was transiently unavailable. */
static bool sumh_view_project(struct sumh_view_proj *proj,
			      const struct path *path)
{
	struct sumh_view_hidden_set *set;
	struct mnt_namespace *ns = current->nsproxy->mnt_ns;
	struct mount *mnt, *ancestor;
	int depth;

	proj->changed = false;
	proj->hidden = false;
	get_fs_root(current->fs, &proj->root);
	proj->projected = *path;
	path_get(&proj->projected);
	set = sumh_view_hidden_set_get(ns, &proj->root);
	if (!set)
		return false;
	/* The set lists every mount absent from the filtered table. The
	 * first hit walking up from the resolved mount is the lowest
	 * dropped mount. */
	ancestor = NULL;
	for (mnt = real_mount(proj->projected.mnt);
	     mnt && mnt->mnt_ns == ns && mnt != mnt->mnt_parent;
	     mnt = mnt->mnt_parent) {
		if (sumh_view_hidden_set_has(set, mnt->mnt_id)) {
			ancestor = mnt;
			break;
		}
	}
	if (!ancestor) {
		sumh_view_hidden_set_put(set);
		return true;
	}
	if (!down_read_trylock(sumh_namespace_sem)) {
		sumh_view_hidden_set_put(set);
		return false;
	}
	path_put(&proj->projected);
	proj->projected.mnt = &ancestor->mnt;
	proj->projected.dentry = ancestor->mnt.mnt_root;
	path_get(&proj->projected);
	for (depth = 0; depth < SUMH_VIEW_MAX_DEPTH; depth++) {
		struct mount *covering;

		mnt = real_mount(proj->projected.mnt);
		if (mnt->mnt_ns != ns || mnt->mnt_parent == mnt)
			break;
		covering = mnt->mnt_parent;
		path_put(&proj->projected);
		proj->projected.dentry = mnt->mnt_mountpoint;
		proj->projected.mnt = &covering->mnt;
		path_get(&proj->projected);
		proj->changed = true;
		if (!sumh_view_hidden_set_has(set, covering->mnt_id)) {
			proj->hidden = false;
			break;
		}
		proj->hidden = true;
	}
	up_read(sumh_namespace_sem);
	/* A policy update invalidates the set mid-walk. */
	if (proj->changed && ksu_mount_policy_generation() != set->generation) {
		proj->changed = false;
		proj->hidden = false;
		sumh_view_hidden_set_put(set);
		return false;
	}
	sumh_view_hidden_set_put(set);
	return true;
}

static void sumh_view_proj_put(struct sumh_view_proj *proj)
{
	path_put(&proj->projected);
	path_put(&proj->root);
}

static SUMH_NOCFI int sumh_view_statfs(const struct path *path,
				       struct kstatfs *buf)
{
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	struct kstatfs backing;
	int ret;

	sumh_view_enter(&guard);
	ret = sumh_view_statfs_orig(path, buf);
	if (ret || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy)
		goto out;
	sumh_view_project(&proj, path);
	if (proj.changed && !proj.hidden) {
		ret = sumh_view_statfs_orig(&proj.projected, &backing);
		if (!ret) {
			/* Keep one coherent filesystem view. Replacing only
			 * f_type still exposes the hidden mount through its
			 * fsid, capacity, inode counts and mount flags
			 * (notably a writable tmpfs skeleton above a
			 * read-only system partition).
			 */
			*buf = backing;
			atomic64_inc(&sumh_hook_stats.statfs_spoofs);
		}
	}
	sumh_view_proj_put(&proj);
out:
	sumh_view_leave(&guard);
	return ret;
}

/* Identity projection for stat-family calls on paths covered by hidden
 * mounts. Only dev and the kernel mount ID follow the visible covering
 * mount; content attributes keep the real file so open/read, size and
 * timestamps stay coherent with the data the caller actually accesses. */
static SUMH_NOCFI int sumh_view_getattr(const struct path *path,
					struct kstat *stat, u32 request_mask,
					unsigned int query_flags)
{
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	int ret;

	sumh_view_enter(&guard);
	ret = sumh_view_getattr_orig(path, stat, request_mask, query_flags);
	if (ret || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy)
		goto out;
	sumh_view_project(&proj, path);
	if (proj.changed && !proj.hidden) {
		stat->dev = proj.projected.mnt->mnt_sb->s_dev;
		/* vfs_getattr() does not publish the mount ID; take it
		 * straight from the visible covering mount. */
		stat->mnt_id = real_mount(proj.projected.mnt)->mnt_id;
		atomic64_inc(&sumh_hook_stats.getattr_spoofs);
	}
	sumh_view_proj_put(&proj);
out:
	sumh_view_leave(&guard);
	return ret;
}

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
/* statx publishes the resolved mount's ID inside the static vfs_statx_path()
 * after vfs_getattr() returned, so the getattr projection above cannot fix
 * statx's mnt_id and that symbol is not reliably present in kallsyms. Wrap
 * the syscall instead: its arm64 wrapper is referenced from the syscall
 * table and cannot be inlined away. Replace only the mount ID in the
 * already-copied user result with the visible covering mount's one. */
static SUMH_NOCFI long sumh_view_sys_statx(const struct pt_regs *regs)
{
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	struct statx kbuf;
	struct filename *name = NULL;
	struct path resolved;
	unsigned int lookup_flags = LOOKUP_FOLLOW;
	bool have_resolved = false;
	int dfd = (int)regs->regs[0];
	const char __user *filename = (const char __user *)regs->regs[1];
	unsigned int flags = (unsigned int)regs->regs[2];
	unsigned int mask = (unsigned int)regs->regs[3];
	struct statx __user *buffer = (struct statx __user *)regs->regs[4];
	long error;

	sumh_view_enter(&guard);
	error = sumh_view_sys_statx_orig(regs);
	if (error || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy)
		goto out;
	/* Re-resolve the path the native call used. A failed re-resolution
	 * keeps the native statx result; the lookup is only an identity
	 * source supplement. */
	if (flags & AT_EMPTY_PATH) {
		struct fd fd = fdget_raw(dfd);

		if (fd_empty(fd)) {
			fdput(fd);
			goto out;
		}
		resolved = fd_file(fd)->f_path;
		path_get(&resolved);
		fdput(fd);
		have_resolved = true;
	} else {
		if (!sumh_filename_lookup)
			goto out;
		name = getname(filename);
		if (IS_ERR(name))
			goto out;
		if (!(flags & AT_SYMLINK_NOFOLLOW))
			lookup_flags |= LOOKUP_FOLLOW;
		else
			lookup_flags &= ~LOOKUP_FOLLOW;
		if (!(flags & AT_NO_AUTOMOUNT))
			lookup_flags |= LOOKUP_AUTOMOUNT;
		if (sumh_filename_lookup(dfd, name, lookup_flags, &resolved,
					 NULL)) {
			putname(name);
			goto out;
		}
		putname(name);
		have_resolved = true;
	}
	sumh_view_project(&proj, &resolved);
	if (proj.changed && !proj.hidden) {
		if (copy_from_user(&kbuf, buffer, sizeof(kbuf)))
			goto out_paths;
		if ((mask & STATX_MNT_ID_UNIQUE) &&
		    (kbuf.stx_mask & STATX_MNT_ID_UNIQUE))
			kbuf.stx_mnt_id =
			    real_mount(proj.projected.mnt)->mnt_id_unique;
		else if ((mask & STATX_MNT_ID) &&
			 (kbuf.stx_mask & STATX_MNT_ID))
			kbuf.stx_mnt_id =
			    real_mount(proj.projected.mnt)->mnt_id;
		else
			goto out_paths;
		if (copy_to_user(buffer, &kbuf, sizeof(kbuf)))
			goto out_paths;
		atomic64_inc(&sumh_hook_stats.getattr_spoofs);
	}
out_paths:
	sumh_view_proj_put(&proj);
	if (have_resolved)
		path_put(&resolved);
out:
	sumh_view_leave(&guard);
	return error;
}
#else
/* Pre-6.12 vfs_statx sets the resolved mount's ID inline after vfs_getattr()
 * returned, so the getattr projection cannot fix statx's mnt_id there. Wrap
 * vfs_statx itself, re-resolve the path the native call used, and republish
 * the visible covering mount's ID. */
static SUMH_NOCFI int sumh_view_statx(int dfd, struct filename *filename,
				      int flags, struct kstat *stat,
				      u32 request_mask)
{
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	struct path resolved;
	unsigned int lookup_flags = LOOKUP_FOLLOW;
	int ret;

	sumh_view_enter(&guard);
	ret = sumh_view_statx_orig(dfd, filename, flags, stat, request_mask);
	if (ret || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy)
		goto out;
	if (flags & AT_EMPTY_PATH) {
		struct fd fd = fdget_raw(dfd);

		if (!fd.file) {
			/* The native call already succeeded; keep its result
			 * rather than contradicting it. */
			fdput(fd);
			goto out;
		}
		resolved = fd.file->f_path;
		path_get(&resolved);
		fdput(fd);
	} else {
		if (!sumh_filename_lookup || !filename)
			goto out;
		if (!(flags & AT_SYMLINK_NOFOLLOW))
			lookup_flags |= LOOKUP_FOLLOW;
		else
			lookup_flags &= ~LOOKUP_FOLLOW;
		if (!(flags & AT_NO_AUTOMOUNT))
			lookup_flags |= LOOKUP_AUTOMOUNT;
		/* A failed re-resolution keeps the native statx result; the
		 * lookup is only an identity-source supplement. */
		if (sumh_filename_lookup(dfd, filename, lookup_flags, &resolved,
					 NULL))
			goto out;
	}
	sumh_view_project(&proj, &resolved);
	if (proj.changed && !proj.hidden) {
		stat->mnt_id = real_mount(proj.projected.mnt)->mnt_id;
		atomic64_inc(&sumh_hook_stats.getattr_spoofs);
	}
	sumh_view_proj_put(&proj);
	path_put(&resolved);
out:
	sumh_view_leave(&guard);
	return ret;
}
#endif // #if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)

/* Only redirect here. Allocation, native VFS calls and topology inspection
 * run after the exception has returned to the original sleepable context.
 */
static int sumh_view_pre(struct kprobe *probe, struct pt_regs *regs)
{
	unsigned long target;
	struct dentry *dentry;
	const char *name;

	if (READ_ONCE(sumh_view_stopped) || !current->mm || sumh_view_guarded())
		return 0;
#if defined(CONFIG_ARM64)
	if (regs->pstate & PSR_I_BIT)
		return 0;
	if (probe == &sumh_view_statfs_probe) {
		if (!READ_ONCE(sumh_statfs_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		atomic64_inc(&sumh_hook_stats.statfs_entries);
		target = (unsigned long)sumh_view_statfs;
	} else if (probe == &sumh_view_getattr_probe) {
		if (!READ_ONCE(sumh_getattr_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		atomic64_inc(&sumh_hook_stats.getattr_entries);
		target = (unsigned long)sumh_view_getattr;
	} else if (probe == &sumh_view_statx_probe) {
		if (!READ_ONCE(sumh_view_statx_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		atomic64_inc(&sumh_hook_stats.getattr_entries);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
		target = (unsigned long)sumh_view_sys_statx;
#else
		target = (unsigned long)sumh_view_statx;
#endif
	} else if (probe == &sumh_view_statmount_probe) {
		if (!READ_ONCE(sumh_view_statmount_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		target = (unsigned long)sumh_view_sys_statmount;
	} else if (probe == &sumh_view_listmount_probe) {
		if (!READ_ONCE(sumh_view_listmount_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		target = (unsigned long)sumh_view_sys_listmount;
	} else if (probe == &sumh_view_do_statx_probe) {
		if (!READ_ONCE(sumh_view_do_statx_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		atomic64_inc(&sumh_hook_stats.getattr_entries);
		target = (unsigned long)sumh_view_do_statx;
	} else if (probe == &sumh_view_ntha_probe) {
		if (!READ_ONCE(sumh_view_ntha_ready) ||
		    !sumh_policy_current_is_mount_view_target())
			return 0;
		target = (unsigned long)sumh_view_sys_name_to_handle_at;
	} else if (probe == &sumh_view_list_probe) {
		dentry = (void *)regs->regs[0];
		if (!sumh_xattr_target(dentry))
			return 0;
		atomic64_inc(&sumh_hook_stats.xattr_entries);
		target = (unsigned long)sumh_view_listxattr;
	} else {
		dentry = (void *)regs->regs[1];
		name = (void *)regs->regs[2];
		if (!sumh_overlay_name(name) || !sumh_xattr_target(dentry))
			return 0;
		atomic64_inc(&sumh_hook_stats.xattr_entries);
		target = (unsigned long)sumh_view_getxattr;
	}
	atomic_inc(&sumh_view_active);
	instruction_pointer_set(regs, target);
	return 1;
#else
	return 0;
#endif
}

static void sumh_xattr_free_work(struct work_struct *work)
{
	struct sumh_xattr_sb_entry *entry =
	    container_of(work, struct sumh_xattr_sb_entry, free_work);

	deactivate_super(entry->sb);
	kfree(entry);
	if (atomic_dec_and_test(&sumh_xattr_owned))
		wake_up_all(&sumh_view_wait);
}

void sumh_overlay_xattr_retire(struct sumh_xattr_sb_entry *entry)
{
	queue_work(sumh_xattr_wq, &entry->free_work);
}

SUMH_NOCFI int sumh_overlay_xattr_mark(const char *name)
{
	struct sumh_xattr_sb_entry *entry, *existing;
	struct hlist_node *tmp;
	struct path path;
	int ret, bucket;

	if (!name)
		return -EINVAL;
	if (!*name) {
		mutex_lock(&sumh_config_mutex);
		hash_for_each_safe(sumh_xattr_sbs, bucket, tmp, entry, node)
		{
			hash_del_rcu(&entry->node);
			call_rcu(&entry->rcu, sumh_xattr_sb_entry_free_rcu);
		}
		mutex_unlock(&sumh_config_mutex);
		return 0;
	}
	if (!sumh_overlay_xattr_available())
		return -EOPNOTSUPP;
	ret = kern_path(name, LOOKUP_FOLLOW, &path);
	if (ret)
		return ret;
	if (path.dentry->d_sb->s_magic != OVERLAYFS_SUPER_MAGIC) {
		ret = -EINVAL;
		goto out_path;
	}
	entry = kzalloc(sizeof(*entry), GFP_KERNEL);
	if (!entry) {
		ret = -ENOMEM;
		goto out_path;
	}
	entry->sb = path.dentry->d_sb;
	INIT_WORK(&entry->free_work, sumh_xattr_free_work);
	mutex_lock(&sumh_config_mutex);
	if (!sumh_overlay_xattr_available()) {
		ret = -ESHUTDOWN;
		goto out_unlock;
	}
	hash_for_each_possible(sumh_xattr_sbs, existing, node,
			       (unsigned long)entry->sb)
	{
		if (existing->sb == entry->sb)
			goto out_unlock;
	}
	if (!atomic_inc_not_zero(&entry->sb->s_active)) {
		ret = -ESHUTDOWN;
		goto out_unlock;
	}
	atomic_inc(&sumh_xattr_owned);
	hash_add_rcu(sumh_xattr_sbs, &entry->node, (unsigned long)entry->sb);
	mutex_unlock(&sumh_config_mutex);
	path_put(&path);
	return 0;
out_unlock:
	mutex_unlock(&sumh_config_mutex);
	kfree(entry);
out_path:
	path_put(&path);
	return ret;
}

bool sumh_overlay_xattr_available(void)
{
	return READ_ONCE(sumh_xattr_ready);
}

bool sumh_statfs_view_available(void)
{
	return READ_ONCE(sumh_statfs_ready);
}

bool sumh_getattr_view_available(void)
{
	return READ_ONCE(sumh_getattr_ready);
}

/* statmount/listmount request header: stable uapi since 6.8, defined
 * locally so pre-6.8 build trees without the header still compile. */
struct sumh_mnt_id_req {
	u32 size;
	u32 spare;
	u64 mnt_id;
	u64 param;
};

/* Classify one mount by its ID in the reader's namespace with the same
 * rules the filtered mountinfo view uses. Returns false when the ID is
 * unknown or the classification fails, keeping the native syscall view. */
bool sumh_view_mount_id_hidden(u64 mnt_id)
{
	struct sumh_view_hidden_set *set;
	struct path root;
	bool hidden;

	if (!mnt_id || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy || !READ_ONCE(sumh_view_ids_ready) ||
	    !sumh_policy_current_is_mount_view_target())
		return false;
	get_fs_root(current->fs, &root);
	set = sumh_view_hidden_set_get(current->nsproxy->mnt_ns, &root);
	path_put(&root);
	if (!set)
		return false;
	hidden = sumh_view_hidden_set_has(set, (u32)mnt_id);
	sumh_view_hidden_set_put(set);
	return hidden;
}

/* statmount resolves a mount by ID; a hidden mount must not resolve in the
 * filtered view, so reject it like an unknown ID. listmount enumerates
 * mount IDs; hidden mounts must not appear in the enumeration. */
static SUMH_NOCFI long sumh_view_sys_statmount(const struct pt_regs *regs)
{
	const struct sumh_mnt_id_req __user *req =
	    (const struct sumh_mnt_id_req __user *)regs->regs[0];
	struct sumh_mnt_id_req kreq;

	if (!sumh_policy_current_is_mount_view_target())
		return sumh_view_sys_statmount_orig(regs);
	if (copy_from_user(&kreq, req, sizeof(kreq)))
		return sumh_view_sys_statmount_orig(regs);
	if (kreq.mnt_id && sumh_view_mount_id_hidden(kreq.mnt_id))
		return -ENOENT;
	return sumh_view_sys_statmount_orig(regs);
}

static SUMH_NOCFI long sumh_view_sys_listmount(const struct pt_regs *regs)
{
	u64 __user *mnt_ids = (u64 __user *)regs->regs[1];
	size_t nr = (size_t)regs->regs[2];
	struct sumh_view_hidden_set *set;
	struct path root;
	u64 *ids;
	long ret;
	size_t i, kept;

	ret = sumh_view_sys_listmount_orig(regs);
	if (ret <= 0 || !sumh_policy_current_is_mount_view_target())
		return ret;
	if (nr > 4096)
		nr = 4096;
	if (ret > (long)nr)
		ret = (long)nr;
	ids = kvmalloc(ret * sizeof(u64), GFP_KERNEL);
	if (!ids)
		return ret;
	if (copy_from_user(ids, mnt_ids, ret * sizeof(u64))) {
		kvfree(ids);
		return ret;
	}
	if (in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy || !READ_ONCE(sumh_view_ids_ready)) {
		kvfree(ids);
		return ret;
	}
	get_fs_root(current->fs, &root);
	set = sumh_view_hidden_set_get(current->nsproxy->mnt_ns, &root);
	path_put(&root);
	if (!set) {
		kvfree(ids);
		return ret;
	}
	kept = 0;
	for (i = 0; i < (size_t)ret; i++) {
		if (!sumh_view_hidden_set_has(set, (u32)ids[i]))
			ids[kept++] = ids[i];
	}
	sumh_view_hidden_set_put(set);
	if (kept != (size_t)ret &&
	    copy_to_user(mnt_ids, ids, kept * sizeof(u64))) {
		kvfree(ids);
		return -EFAULT;
	}
	kvfree(ids);
	return (long)kept;
}

/* io_uring statx and other non-syscall users enter through do_statx(),
 * which is not static and stable in kallsyms. Wrap it like the syscall
 * form so statx mount IDs stay projected on every entry path. The
 * syscall wrapper's guard keeps nested do_statx calls from double
 * projection. */
static SUMH_NOCFI int sumh_view_do_statx(int dfd, struct filename *filename,
					 unsigned int flags, unsigned int mask,
					 struct statx __user *buffer)
{
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	struct path resolved;
	struct statx kbuf;
	unsigned int lookup_flags = LOOKUP_FOLLOW;
	int error;

	sumh_view_enter(&guard);
	error = sumh_view_do_statx_orig(dfd, filename, flags, mask, buffer);
	if (error || in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy)
		goto out;
	if (!sumh_filename_lookup || !filename)
		goto out;
	if (!(flags & AT_SYMLINK_NOFOLLOW))
		lookup_flags |= LOOKUP_FOLLOW;
	else
		lookup_flags &= ~LOOKUP_FOLLOW;
	if (!(flags & AT_NO_AUTOMOUNT))
		lookup_flags |= LOOKUP_AUTOMOUNT;
	/* A failed re-resolution keeps the native result. */
	if (sumh_filename_lookup(dfd, filename, lookup_flags, &resolved, NULL))
		goto out;
	sumh_view_project(&proj, &resolved);
	if (proj.changed && !proj.hidden) {
		if (copy_from_user(&kbuf, buffer, sizeof(kbuf)))
			goto out_paths;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
		if ((mask & STATX_MNT_ID_UNIQUE) &&
		    (kbuf.stx_mask & STATX_MNT_ID_UNIQUE))
			kbuf.stx_mnt_id =
			    real_mount(proj.projected.mnt)->mnt_id_unique;
		else
#endif
		    if ((mask & STATX_MNT_ID) && (kbuf.stx_mask & STATX_MNT_ID))
			kbuf.stx_mnt_id =
			    real_mount(proj.projected.mnt)->mnt_id;
		else
			goto out_paths;
		if (copy_to_user(buffer, &kbuf, sizeof(kbuf)))
			goto out_paths;
		atomic64_inc(&sumh_hook_stats.getattr_spoofs);
	}
out_paths:
	sumh_view_proj_put(&proj);
	path_put(&resolved);
out:
	sumh_view_leave(&guard);
	return error;
}

/* name_to_handle_at publishes the resolved mount's ID to userspace and
 * bypasses every other projection. Project it the same way. */
int sumh_view_projected_mount_ids(struct path *path, u64 *mnt_id_out,
				  u64 *mnt_id_unique_out)
{
	struct sumh_view_proj proj;

	if (!path || !path->mnt || !mnt_id_out ||
	    !sumh_policy_current_is_mount_view_target())
		return -EINVAL;
	if (in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy || !READ_ONCE(sumh_view_ids_ready))
		return -EOPNOTSUPP;
	if (!sumh_view_project(&proj, path) || proj.hidden) {
		sumh_view_proj_put(&proj);
		return -EOPNOTSUPP;
	}
	*mnt_id_out = real_mount(proj.projected.mnt)->mnt_id;
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	if (mnt_id_unique_out)
		*mnt_id_unique_out =
		    real_mount(proj.projected.mnt)->mnt_id_unique;
#endif
	sumh_view_proj_put(&proj);
	return 0;
}

static SUMH_NOCFI long
sumh_view_sys_name_to_handle_at(const struct pt_regs *regs)
{
	int dfd = (int)regs->regs[0];
	const char __user *name = (const char __user *)regs->regs[1];
	void __user *mnt_id_ptr = (void __user *)regs->regs[3];
	unsigned int flag = (unsigned int)regs->regs[4];
	struct sumh_view_guard guard;
	struct sumh_view_proj proj;
	struct path resolved;
	struct filename *fname = NULL;
	unsigned int lookup_flags = LOOKUP_FOLLOW;
	long error;

	sumh_view_enter(&guard);
	error = sumh_view_sys_name_to_handle_at_orig(regs);
	if (error || !mnt_id_ptr || in_atomic() || irqs_disabled() ||
	    !current->fs || !current->nsproxy)
		goto out;
	if (!sumh_policy_current_is_mount_view_target())
		goto out;
	if (flag & AT_EMPTY_PATH) {
		struct fd fd = fdget_raw(dfd);

#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
		if (fd_empty(fd)) {
			fdput(fd);
			goto out;
		}
#else
		if (!fd.file) {
			fdput(fd);
			goto out;
		}
#endif
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
		resolved = fd_file(fd)->f_path;
#else
		resolved = fd.file->f_path;
#endif
		path_get(&resolved);
		fdput(fd);
	} else {
		if (!sumh_filename_lookup)
			goto out;
		fname = getname(name);
		if (IS_ERR(fname))
			goto out;
		if (flag & AT_SYMLINK_FOLLOW)
			lookup_flags |= LOOKUP_FOLLOW;
		else
			lookup_flags &= ~LOOKUP_FOLLOW;
		if (sumh_filename_lookup(dfd, fname, lookup_flags, &resolved,
					 NULL)) {
			putname(fname);
			goto out;
		}
		putname(fname);
	}
	sumh_view_project(&proj, &resolved);
	if (proj.changed && !proj.hidden) {
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0) &&                          \
    defined(AT_HANDLE_MNT_ID_UNIQUE)
		if (flag & AT_HANDLE_MNT_ID_UNIQUE) {
			if (put_user((u64)real_mount(proj.projected.mnt)
					 ->mnt_id_unique,
				     (u64 __user *)mnt_id_ptr))
				goto out_paths;
		} else
#endif
		{
			if (put_user(
				(int)real_mount(proj.projected.mnt)->mnt_id,
				(int __user *)mnt_id_ptr))
				goto out_paths;
		}
	}
out_paths:
	sumh_view_proj_put(&proj);
	path_put(&resolved);
out:
	sumh_view_leave(&guard);
	return error;
}

bool sumh_statx_view_available(void)
{
	return READ_ONCE(sumh_view_statx_ready);
}

bool sumh_statmount_view_available(void)
{
	return READ_ONCE(sumh_view_statmount_ready);
}

bool sumh_dostatx_view_available(void)
{
	return READ_ONCE(sumh_view_do_statx_ready);
}

bool sumh_ntha_view_available(void)
{
	return READ_ONCE(sumh_view_ntha_ready);
}

/* Project a mount-view reader's path to the visible mount the filtered
 * mountinfo view attributes it to, and publish that mount's ID.
 * Used by the fdinfo proxy: /proc/self/fdinfo/<fd> prints the mount ID of
 * the open file's own mount, which leaks hidden mounts that the filtered
 * mount table no longer lists. */
int sumh_view_projected_mnt_id(const struct path *path, u64 *mnt_id_out)
{
	struct sumh_view_proj proj;

	if (!path || !path->mnt || !mnt_id_out ||
	    !sumh_policy_current_is_mount_view_target())
		return -EINVAL;
	if (in_atomic() || irqs_disabled() || !current->fs ||
	    !current->nsproxy || !READ_ONCE(sumh_view_ids_ready))
		return -EOPNOTSUPP;
	if (!sumh_view_project(&proj, path) || proj.hidden) {
		sumh_view_proj_put(&proj);
		return -EOPNOTSUPP;
	}
	/* When nothing was hidden the walk leaves the resolved path in
	 * place, so this publishes the native ID just like the old
	 * contract. */
	*mnt_id_out = real_mount(proj.projected.mnt)->mnt_id;
	sumh_view_proj_put(&proj);
	return 0;
}

static int sumh_view_register(struct kprobe *probe, const char *name)
{
	probe->symbol_name = name;
	probe->pre_handler = sumh_view_pre;
	return register_kprobe(probe);
}

static SUMH_NOCFI bool sumh_view_mount_layout_valid(void)
{
	long (*read_kernel)(void *dst, const void *src, size_t size);
	struct path root;
	struct mnt_namespace *ns;
	struct mount *mnt;
	int mount_id = 0;
	bool valid;

	if (!current->fs || !current->nsproxy)
		return false;
	/* Trust the per-KMI build offsets when the fault-safe reader is not
	 * available; the layout check is a runtime safety net only. */
	read_kernel =
	    (void *)sumh_lookup_callable_quiet("copy_from_kernel_nofault");
	if (!read_kernel)
		return true;
	get_fs_root(current->fs, &root);
	mnt = real_mount(root.mnt);
	valid = !read_kernel(&mount_id, &mnt->mnt_id, sizeof(mount_id)) &&
		mount_id && !read_kernel(&ns, &mnt->mnt_ns, sizeof(ns)) &&
		ns == current->nsproxy->mnt_ns;
	path_put(&root);
	return valid;
}

int sumh_vfs_view_init(void)
{
	int ret;

#ifndef CONFIG_ARM64
	return -EOPNOTSUPP;
#endif
	sumh_xattr_wq =
	    alloc_workqueue("sumh_xattr_free", WQ_UNBOUND | WQ_MEM_RECLAIM, 1);
	if (!sumh_xattr_wq)
		return -ENOMEM;
	sumh_view_getxattr_orig = sumh_vfs_getxattr_addr;
	sumh_view_listxattr_orig = sumh_vfs_listxattr_addr;
	sumh_view_statfs_orig =
	    (void *)sumh_lookup_callable_quiet("vfs_statfs");
	sumh_view_getattr_orig =
	    (void *)sumh_lookup_callable_quiet("vfs_getattr");
	sumh_filename_lookup =
	    (void *)sumh_lookup_callable_quiet("filename_lookup");
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	sumh_view_sys_statx_orig =
	    (void *)sumh_lookup_callable_quiet("__arm64_sys_statx");
#else
	sumh_view_statx_orig = (void *)sumh_lookup_callable_quiet("vfs_statx");
#endif
	sumh_namespace_sem = (void *)sumh_lookup_name("namespace_sem");
	WRITE_ONCE(sumh_view_stopped, false);
	if (sumh_view_getxattr_orig && sumh_view_listxattr_orig) {
		ret = sumh_view_register(&sumh_view_get_probe, "vfs_getxattr");
		sumh_view_get_registered = !ret;
		if (!ret) {
			ret = sumh_view_register(&sumh_view_list_probe,
						 "vfs_listxattr");
			sumh_view_list_registered = !ret;
		}
		WRITE_ONCE(sumh_xattr_ready, !ret);
	}
	if (sumh_view_statfs_orig && sumh_namespace_sem &&
	    sumh_proc_proxy_registered && sumh_fake_mi_active() &&
	    sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_statfs_probe, "vfs_statfs");
		sumh_view_statfs_registered = !ret;
		WRITE_ONCE(sumh_statfs_ready, !ret);
	}
	if (sumh_view_getattr_orig && sumh_namespace_sem &&
	    sumh_proc_proxy_registered && sumh_fake_mi_active() &&
	    sumh_view_mount_layout_valid()) {
		ret =
		    sumh_view_register(&sumh_view_getattr_probe, "vfs_getattr");
		sumh_view_getattr_registered = !ret;
		WRITE_ONCE(sumh_getattr_ready, !ret);
	}
	WRITE_ONCE(sumh_view_ids_ready, READ_ONCE(sumh_statfs_ready) ||
					    READ_ONCE(sumh_getattr_ready));
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 12, 0)
	if (sumh_view_sys_statx_orig && sumh_filename_lookup &&
	    sumh_namespace_sem && sumh_proc_proxy_registered &&
	    sumh_fake_mi_active() && sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_statx_probe,
					 "__arm64_sys_statx");
		sumh_view_statx_registered = !ret;
		WRITE_ONCE(sumh_view_statx_ready, !ret);
	}
#else
	if (sumh_view_statx_orig && sumh_filename_lookup &&
	    sumh_namespace_sem && sumh_proc_proxy_registered &&
	    sumh_fake_mi_active() && sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_statx_probe, "vfs_statx");
		sumh_view_statx_registered = !ret;
		WRITE_ONCE(sumh_view_statx_ready, !ret);
	}
#endif
	sumh_view_sys_statmount_orig =
	    (void *)sumh_lookup_callable_quiet("__arm64_sys_statmount");
	sumh_view_sys_listmount_orig =
	    (void *)sumh_lookup_callable_quiet("__arm64_sys_listmount");
	if (sumh_view_sys_statmount_orig && sumh_namespace_sem &&
	    sumh_proc_proxy_registered && sumh_fake_mi_active() &&
	    sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_statmount_probe,
					 "__arm64_sys_statmount");
		sumh_view_statmount_registered = !ret;
		WRITE_ONCE(sumh_view_statmount_ready, !ret);
	}
	if (sumh_view_sys_listmount_orig && sumh_namespace_sem &&
	    sumh_proc_proxy_registered && sumh_fake_mi_active() &&
	    sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_listmount_probe,
					 "__arm64_sys_listmount");
		sumh_view_listmount_registered = !ret;
		WRITE_ONCE(sumh_view_listmount_ready, !ret);
	}
	sumh_view_do_statx_orig =
	    (void *)sumh_lookup_callable_quiet("do_statx");
	if (sumh_view_do_statx_orig && sumh_filename_lookup &&
	    sumh_namespace_sem && sumh_proc_proxy_registered &&
	    sumh_fake_mi_active() && sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_do_statx_probe, "do_statx");
		sumh_view_do_statx_registered = !ret;
		WRITE_ONCE(sumh_view_do_statx_ready, !ret);
	}
	sumh_view_sys_name_to_handle_at_orig =
	    (void *)sumh_lookup_callable_quiet("__arm64_sys_name_to_handle_at");
	if (sumh_view_sys_name_to_handle_at_orig && sumh_filename_lookup &&
	    sumh_namespace_sem && sumh_proc_proxy_registered &&
	    sumh_fake_mi_active() && sumh_view_mount_layout_valid()) {
		ret = sumh_view_register(&sumh_view_ntha_probe,
					 "__arm64_sys_name_to_handle_at");
		sumh_view_ntha_registered = !ret;
		WRITE_ONCE(sumh_view_ntha_ready, !ret);
	}
	pr_info("sumh: VFS views: overlay xattrs=%d statfs=%d getattr=%d "
		"statx=%d statmount=%d dostatx=%d ntha=%d ids=%d\n",
		sumh_xattr_ready, sumh_statfs_ready, sumh_getattr_ready,
		READ_ONCE(sumh_view_statx_ready),
		READ_ONCE(sumh_view_statmount_ready),
		READ_ONCE(sumh_view_do_statx_ready),
		READ_ONCE(sumh_view_ntha_ready),
		READ_ONCE(sumh_view_ids_ready));
	return 0;
}

void sumh_vfs_view_stop(void)
{
	WRITE_ONCE(sumh_view_stopped, true);
	WRITE_ONCE(sumh_xattr_ready, false);
	WRITE_ONCE(sumh_statfs_ready, false);
	WRITE_ONCE(sumh_getattr_ready, false);
	WRITE_ONCE(sumh_view_ids_ready, false);
	WRITE_ONCE(sumh_view_statx_ready, false);
	WRITE_ONCE(sumh_view_statmount_ready, false);
	WRITE_ONCE(sumh_view_listmount_ready, false);
	WRITE_ONCE(sumh_view_do_statx_ready, false);
	WRITE_ONCE(sumh_view_ntha_ready, false);
	if (sumh_view_get_registered) {
		unregister_kprobe(&sumh_view_get_probe);
		sumh_view_get_registered = false;
	}
	if (sumh_view_list_registered) {
		unregister_kprobe(&sumh_view_list_probe);
		sumh_view_list_registered = false;
	}
	if (sumh_view_statfs_registered) {
		unregister_kprobe(&sumh_view_statfs_probe);
		sumh_view_statfs_registered = false;
	}
	if (sumh_view_getattr_registered) {
		unregister_kprobe(&sumh_view_getattr_probe);
		sumh_view_getattr_registered = false;
	}
	if (sumh_view_statx_registered) {
		unregister_kprobe(&sumh_view_statx_probe);
		sumh_view_statx_registered = false;
	}
	if (sumh_view_statmount_registered) {
		unregister_kprobe(&sumh_view_statmount_probe);
		sumh_view_statmount_registered = false;
	}
	if (sumh_view_listmount_registered) {
		unregister_kprobe(&sumh_view_listmount_probe);
		sumh_view_listmount_registered = false;
	}
	if (sumh_view_do_statx_registered) {
		unregister_kprobe(&sumh_view_do_statx_probe);
		sumh_view_do_statx_registered = false;
	}
	if (sumh_view_ntha_registered) {
		unregister_kprobe(&sumh_view_ntha_probe);
		sumh_view_ntha_registered = false;
	}
}

void sumh_vfs_view_drain(void)
{
	wait_event(sumh_view_wait, !atomic_read(&sumh_view_active));
	synchronize_rcu_tasks();
}

void sumh_vfs_view_exit(void)
{
	sumh_vfs_view_stop();
	sumh_vfs_view_drain();
	sumh_view_hidden_set_flush();
	rcu_barrier();
	if (sumh_xattr_wq) {
		flush_workqueue(sumh_xattr_wq);
		destroy_workqueue(sumh_xattr_wq);
		sumh_xattr_wq = NULL;
	}
}
