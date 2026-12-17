# B4 分组新增字符串 key（en / zh）

格式：`key | en | zh`。带 `%1$d` / `%2$s` 等占位符，供 `stringResource` 格式化。
C 组统一写入 `res/values/strings.xml` 与 `res/values-zh/strings.xml`。

| key | en | zh |
| --- | --- | --- |
| app_profile_user_tag | USER %1$d | USER %1$d |
| app_profile_uid_tag | UID %1$d | UID %1$d |
| builtin_zygisk_pid_tag | PID %1$d | PID %1$d |
| dynamic_manager_uid_tag | UID %1$d | UID %1$d |
| dynamic_manager_signature_bytes | %1$d bytes · %2$s | %1$d 字节 · %2$s |
| dynamic_manager_signature_unknown | unknown | 未知 |
| template_badge_local | LOCAL | 本地 |
| template_badge_remote | REMOTE | 远程 |
| template_uid_chip | UID: %1$d | UID: %1$d |
| template_gid_chip | GID: %1$d | GID: %1$d |
| script_subtitle_id_only | ID: %1$s | ID: %1$s |
| script_subtitle_version | ID: %1$s · %2$s | ID: %1$s · %2$s |
| script_subtitle_full | ID: %1$s · %2$s (%3$d) | ID: %1$s · %2$s (%3$d) |
| script_author_line | %1$s: %2$s | %1$s：%2$s |
| umount_flag_label | %1$s: %2$s | %1$s：%2$s |
