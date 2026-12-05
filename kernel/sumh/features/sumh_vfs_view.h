#ifndef SUMH_VFS_VIEW_H
#define SUMH_VFS_VIEW_H

#include <linux/types.h>

struct sumh_xattr_sb_entry;
struct path;

int sumh_vfs_view_init(void);
void sumh_vfs_view_stop(void);
void sumh_vfs_view_drain(void);
void sumh_vfs_view_exit(void);
bool sumh_overlay_xattr_available(void);
bool sumh_statfs_view_available(void);
bool sumh_getattr_view_available(void);
bool sumh_statx_view_available(void);
bool sumh_statmount_view_available(void);
bool sumh_dostatx_view_available(void);
bool sumh_ntha_view_available(void);
int sumh_view_projected_mnt_id(const struct path *path, u64 *mnt_id_out);
int sumh_view_projected_mount_ids(struct path *path, u64 *mnt_id_out,
				  u64 *mnt_id_unique_out);
bool sumh_view_mount_id_hidden(u64 mnt_id);
int sumh_overlay_xattr_mark(const char *path);
void sumh_overlay_xattr_retire(struct sumh_xattr_sb_entry *entry);

#endif