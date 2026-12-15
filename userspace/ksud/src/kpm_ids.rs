//! KPM 模块 id 与文件路径的纯逻辑。
//!
//! 本文件只依赖 `std`：`kpm.rs`（仅在 aarch64 上编译）通过
//! `#[path = "kpm_ids.rs"] mod kpm_ids;` 引入同一份实现，宿主机上也可以直接
//! `rustc --test userspace/ksud/src/kpm_ids.rs` 运行这里的单元测试。

/// 内核 `KPM_NAME_LEN`。`copy_string()` 对 `len >= size` 返回 `-ENAMETOOLONG`，
/// 所以模块 id 必须严格短于 32 字节（按 UTF-8 字节数，不是字符数）。
pub const KPM_NAME_LEN: usize = 32;

fn validate_common(id: &str, max_len: usize, too_long: &'static str) -> Result<(), &'static str> {
    if id.is_empty() {
        return Err("KPM module id must not be empty");
    }
    if id.len() > max_len {
        return Err(too_long);
    }
    if id == "." || id == ".." {
        return Err("KPM module id must not be '.' or '..'");
    }
    if id.contains('/') || id.contains('\\') {
        return Err("KPM module id must not contain a path separator");
    }
    if id.chars().any(char::is_control) {
        return Err("KPM module id must not contain control characters");
    }
    Ok(())
}

/// 校验要传给内核 ioctl 的模块名，`Err` 里是可以直接展示给用户的英文原因。
///
/// 内核 `copy_string()` 对 `len >= KPM_NAME_LEN` 返回 `-ENAMETOOLONG`，
/// 所以这里必须严格短于 32 字节。
pub fn check_id(id: &str) -> Result<(), &'static str> {
    validate_common(
        id,
        KPM_NAME_LEN - 1,
        "KPM module id must be shorter than 32 bytes",
    )
}

/// 校验 manifest/磁盘身份使用的模块 id。
///
/// 基线版本允许恰好 32 字节的 id：这类模块虽然无法通过名字 ioctl 管理，
/// 但可以按路径在开机阶段加载，并且可能已经存在于用户设备上。
/// 读取/清理磁盘时必须保留这一兼容范围，避免升级后模块静默消失且无法卸载。
pub fn check_disk_id(id: &str) -> Result<(), &'static str> {
    validate_common(
        id,
        KPM_NAME_LEN,
        "KPM module id must not be longer than 32 bytes",
    )
}

#[allow(dead_code)] // 供 kpm.rs 的 manifest/磁盘路径使用
pub fn is_safe_id(id: &str) -> bool {
    check_disk_id(id).is_ok()
}

/// 文件真正归属的模块 id：`.kpm.info` 的 name 优先，缺失/空白时回退文件名主干。
pub fn file_owner(file_name: &str, info_name: Option<&str>) -> String {
    if let Some(name) = info_name.map(str::trim).filter(|name| !name.is_empty()) {
        return name.to_string();
    }
    file_name
        .strip_suffix(".kpm")
        .unwrap_or(file_name)
        .to_string()
}

/// 安装时应写入的文件名：同一 id 已有文件就复用（优先 `{id}.kpm`），
/// 否则才新建 `{id}.kpm`；若规范名已被其它 id 占用，则使用 `{id}.N.kpm`，
/// 绝不覆盖不属于本 id 的文件。
pub fn select_install_target(id: &str, existing: &[String], occupied: &[String]) -> String {
    let canonical = format!("{id}.kpm");
    if existing.iter().any(|name| name == &canonical) {
        return canonical;
    }
    if let Some(name) = existing.iter().min() {
        return name.clone();
    }
    if !occupied.iter().any(|name| name == &canonical) {
        return canonical;
    }
    for index in 1u32.. {
        let candidate = format!("{id}.{index}.kpm");
        if !occupied.iter().any(|name| name == &candidate) {
            return candidate;
        }
    }
    unreachable!("u32 index space exhausted")
}

/// 同一 id 有多个文件时挑选主文件：`{id}.kpm` 优先，其次字典序最小。
pub fn preferred_file_name(id: &str, files: &[String]) -> String {
    let canonical = format!("{id}.kpm");
    if files.iter().any(|name| name == &canonical) {
        return canonical;
    }
    files.iter().min().cloned().unwrap_or(canonical)
}

/// 卸载 `id` 时需要删除的文件名：所有权按 `file_owner` 判定，
/// 因此 `foo.kpm` 里装的是 `bar` 时，只有 `uninstall bar` 会删它。
pub fn owned_files(id: &str, files: &[(&str, Option<&str>)]) -> Vec<String> {
    files
        .iter()
        .filter(|(name, info)| file_owner(name, *info) == id)
        .map(|(name, _)| (*name).to_string())
        .collect()
}

/// 损坏 manifest 的备份文件名。后缀明确（`.corrupt-<时间戳>`），
/// 同一秒内重复损坏时用序号避免覆盖。
pub fn manifest_backup_name(manifest: &str, stamp: u64, attempt: u32) -> String {
    if attempt == 0 {
        format!("{manifest}.corrupt-{stamp}")
    } else {
        format!("{manifest}.corrupt-{stamp}-{attempt}")
    }
}

/// `config set --apply` 是否应该真正加载模块：禁用模块只保存配置。
pub const fn should_load_config(enabled: bool, apply: bool) -> bool {
    enabled && apply
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn id_length_counts_utf8_bytes() {
        assert!(check_id(&"a".repeat(31)).is_ok());
        assert_eq!(
            check_id(&"a".repeat(32)),
            Err("KPM module id must be shorter than 32 bytes")
        );
        assert!(check_id(&"a".repeat(33)).is_err());
        // 10 个汉字 = 30 字节，允许；11 个 = 33 字节，拒绝。
        assert!(check_id(&"模".repeat(10)).is_ok());
        assert_eq!(
            check_id(&"模".repeat(11)),
            Err("KPM module id must be shorter than 32 bytes")
        );
    }

    #[test]
    fn disk_ids_keep_legacy_32_byte_compatibility() {
        assert!(check_disk_id(&"a".repeat(31)).is_ok());
        assert!(check_disk_id(&"a".repeat(32)).is_ok());
        assert!(check_disk_id(&"a".repeat(33)).is_err());
        // 8 个四字节字符 = 恰好 32 字节：磁盘身份允许，内核 ioctl 名不允许。
        assert!(check_disk_id(&"😀".repeat(8)).is_ok());
        assert!(check_id(&"😀".repeat(8)).is_err());
        assert!(is_safe_id(&"a".repeat(32)));
        assert!(!is_safe_id(&"a".repeat(33)));
    }

    #[test]
    fn id_rejects_empty_and_path_like_names() {
        assert!(check_id("").is_err());
        assert!(check_id(".").is_err());
        assert!(check_id("..").is_err());
        assert!(check_id("a/b").is_err());
        assert!(check_id("a\\b").is_err());
        assert!(check_id("a\nb").is_err());
        assert!(check_id("normal-name_1").is_ok());
    }

    #[test]
    fn file_owner_prefers_info_name() {
        assert_eq!(file_owner("foo.kpm", Some("bar")), "bar");
        assert_eq!(file_owner("foo.kpm", Some("  ")), "foo");
        assert_eq!(file_owner("foo.kpm", None), "foo");
        assert_eq!(file_owner("no-extension", None), "no-extension");
    }

    #[test]
    fn uninstall_only_touches_files_of_the_same_id() {
        let files = [
            ("foo.kpm", Some("bar")),
            ("bar.kpm", Some("bar")),
            ("baz.kpm", None),
        ];
        assert_eq!(owned_files("bar", &files), vec!["foo.kpm", "bar.kpm"]);
        assert!(owned_files("foo", &files).is_empty());
        assert_eq!(owned_files("baz", &files), vec!["baz.kpm"]);
    }

    #[test]
    fn install_reuses_existing_file_names() {
        assert_eq!(
            select_install_target("bar", &["foo.kpm".to_string()], &["foo.kpm".to_string()]),
            "foo.kpm"
        );
        assert_eq!(
            select_install_target(
                "bar",
                &["foo.kpm".to_string(), "bar.kpm".to_string()],
                &["foo.kpm".to_string(), "bar.kpm".to_string()],
            ),
            "bar.kpm"
        );
        assert_eq!(select_install_target("baz", &[], &[]), "baz.kpm");
        assert_eq!(
            select_install_target(
                "bar",
                &["bar.1.kpm".to_string()],
                &["bar.kpm".to_string(), "bar.1.kpm".to_string()],
            ),
            "bar.1.kpm"
        );
    }

    #[test]
    fn install_never_overwrites_another_modules_file() {
        assert_eq!(
            select_install_target("bar", &[], &["bar.kpm".to_string()]),
            "bar.1.kpm"
        );
        assert_eq!(
            select_install_target(
                "bar",
                &[],
                &["bar.kpm".to_string(), "bar.1.kpm".to_string()],
            ),
            "bar.2.kpm"
        );
    }

    #[test]
    fn preferred_file_prefers_canonical_name() {
        let files = ["foo.kpm".to_string(), "bar.kpm".to_string()];
        assert_eq!(preferred_file_name("bar", &files), "bar.kpm");
        let others = ["zzz.kpm".to_string(), "aaa.kpm".to_string()];
        assert_eq!(preferred_file_name("bar", &others), "aaa.kpm");
        assert_eq!(preferred_file_name("bar", &[]), "bar.kpm");
    }

    #[test]
    fn corrupt_manifest_backups_have_explicit_suffix() {
        assert_eq!(
            manifest_backup_name("/data/adb/kpm/manifest.json", 1700000000, 0),
            "/data/adb/kpm/manifest.json.corrupt-1700000000"
        );
        assert!(manifest_backup_name("m.json", 7, 2).ends_with(".corrupt-7-2"));
    }

    #[test]
    fn disabled_modules_never_load_on_apply() {
        assert!(!should_load_config(false, true));
        assert!(!should_load_config(true, false));
        assert!(should_load_config(true, true));
    }
}
