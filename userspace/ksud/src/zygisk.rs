#![allow(clippy::missing_errors_doc, clippy::must_use_candidate)]

//! Zygisk provider detection.
//!
//! Built-in Zygisk (NyaZygisk) is no longer shipped by the manager, so ksud only
//! inspects the standalone provider modules installed by the user (Zygisk Next and
//! friends). The result is reported to the manager with `ksud zygisk info` and as the
//! `zygisk_provider` / `zygisk_running` flags of the module list.

use crate::defs::{DISABLE_FILE_NAME, MODULE_DIR, REMOVE_FILE_NAME};
use log::{info, warn};
use std::fs;
use std::path::{Path, PathBuf};

/// Flag, staging and work dirs written by the built-in Zygisk older ksud builds shipped.
const LEGACY_BUILTIN_FLAG: &str = "/data/adb/ksu/.builtin_zygisk";
const LEGACY_BUILTIN_DIR: &str = "/data/adb/ksu/zygisk";
const LEGACY_OLD_STAGING_DIR: &str = "/data/adb/nyazygisk";
/// Work dir shared with a standalone NyaZygisk module; kept while that module exists.
const LEGACY_BUILTIN_WORK_DIR: &str = "/data/system_de/nyazygisk";
/// Work dir used before BuiltZygisk moved under `/data/system_de`.
const LEGACY_OLD_WORK_DIR: &str = "/data/system/nyazygisk";

fn remove_leftover(path: &str) {
    if Path::new(path).exists()
        && let Err(e) = fs::remove_dir_all(path)
    {
        warn!("failed to remove legacy built-in Zygisk path {path}: {e}");
    }
}

fn socket_reachable(dir: &str) -> bool {
    let socket = Path::new(dir).join("init_monitor");
    std::os::unix::net::UnixDatagram::unbound()
        .and_then(|sock| sock.connect(socket))
        .is_ok()
}

/// Whether an old built-in Zygisk monitor is still executing out of the staging dir.
/// During a soft-reboot upgrade its files must outlive the process, otherwise init stays
/// traced by a binary that no longer exists on disk.
fn has_process_running_from(dir: &str) -> bool {
    let prefix = Path::new(dir);
    let Ok(entries) = fs::read_dir("/proc") else {
        return false;
    };
    entries.flatten().any(|entry| {
        entry
            .file_name()
            .to_str()
            .is_some_and(|name| name.chars().all(|c| c.is_ascii_digit()))
            && fs::read_link(entry.path().join("exe")).is_ok_and(|exe| exe.starts_with(prefix))
    })
}

/// Whether a standalone NyaZygisk module exists on disk.
///
/// Its `config.prop` lives in the shared work dir and must survive the cleanup of the
/// retired built-in; a module marked for removal is on its way out and does not count.
fn nya_module_installed() -> bool {
    let Ok(entries) = fs::read_dir(MODULE_DIR) else {
        return false;
    };
    entries.flatten().any(|entry| {
        let path = entry.path();
        if !path.is_dir() || path.join(REMOVE_FILE_NAME).exists() {
            return false;
        }
        let dir_id = path
            .file_name()
            .and_then(|name| name.to_str())
            .unwrap_or("");
        dir_id == "zygisksu" || module_prop_id(&path) == "zygisksu"
    })
}

/// Remove the leftovers of the retired built-in Zygisk so an upgrading device does not
/// keep a stale enable flag, staged binaries and work dirs around.
pub fn cleanup_legacy_builtin() {
    if has_process_running_from(LEGACY_BUILTIN_DIR) {
        warn!("legacy built-in Zygisk monitor is still running, defer cleanup");
        return;
    }

    if Path::new(LEGACY_BUILTIN_FLAG).exists()
        && let Err(e) = fs::remove_file(LEGACY_BUILTIN_FLAG)
    {
        warn!("failed to remove legacy built-in Zygisk flag: {e}");
    }

    let staged = Path::new(LEGACY_BUILTIN_DIR).exists();
    let standalone = nya_module_installed();
    remove_leftover(LEGACY_BUILTIN_DIR);
    if staged && !standalone && !socket_reachable(LEGACY_BUILTIN_WORK_DIR) {
        remove_leftover(LEGACY_BUILTIN_WORK_DIR);
    }
    if !standalone && !socket_reachable(LEGACY_OLD_WORK_DIR) {
        remove_leftover(LEGACY_OLD_WORK_DIR);
    }
    remove_leftover(LEGACY_OLD_STAGING_DIR);
}

/// Ids of the installed Zygisk provider modules.
///
/// Both the directory name and the declared `id` are reported: modules do not always
/// name the directory after their id.
pub fn provider_ids() -> Vec<String> {
    let mut ids: Vec<String> = Vec::new();
    for dir in active_providers() {
        if let Some(name) = dir.file_name().and_then(|name| name.to_str()) {
            let name = name.to_owned();
            if !ids.contains(&name) {
                ids.push(name);
            }
        }
        let prop_id = module_prop_id(&dir);
        if !prop_id.is_empty() && !ids.contains(&prop_id) {
            ids.push(prop_id);
        }
    }
    ids
}

/// `module.prop` versions usually carry build details in parentheses, e.g.
/// `v1.2.0 (1234-abc1234-release)`. Only the leading version is display material.
pub fn short_version(version: &str) -> String {
    let end = version.find('(').unwrap_or(version.len());
    version[..end].trim_end().to_owned()
}

/// The Zygisk implementation this system is running, or the one it would run after a
/// reboot.
///
/// The app derives its implementation card from a single `ksud zygisk info` instead of
/// parsing `module list`, which serves the module screen and carries flags for both.
pub struct ImplementationInfo {
    /// `running`, `reboot`, `disabled` or `none` for the app to localize.
    pub state: &'static str,
    /// The provider module's id.
    pub id: String,
    pub name: String,
    pub version: String,
}

pub fn implementation_info() -> ImplementationInfo {
    provider_info()
}

/// Which installed provider module would own Zygisk: a running daemon first, then an
/// enabled module that is waiting for the next boot, then a disabled one.
fn provider_info() -> ImplementationInfo {
    let mut running = None;
    let mut pending = None;
    let mut disabled = None;

    let mut dirs: Vec<PathBuf> = Vec::new();
    if let Ok(entries) = fs::read_dir(MODULE_DIR) {
        for entry in entries.flatten() {
            dirs.push(entry.path());
        }
    }
    // Stable order: the answer must not depend on readdir.
    dirs.sort();

    for path in dirs {
        if !path.is_dir() {
            continue;
        }
        let Ok(prop) = crate::module::read_module_prop(&path) else {
            continue;
        };
        let dir_id = path
            .file_name()
            .and_then(|name| name.to_str())
            .unwrap_or("");
        let id = prop.get("id").map_or(dir_id, String::as_str);
        if !is_provider_module(dir_id, id) {
            continue;
        }

        let info = |state| ImplementationInfo {
            state,
            id: id.to_owned(),
            name: prop.get("name").cloned().unwrap_or_else(|| id.to_owned()),
            version: prop
                .get("version")
                .map_or_else(String::new, |v| short_version(v)),
        };

        // The daemon names are shared between providers, so ask per id.
        if provider_running(dir_id, id) {
            running.get_or_insert_with(|| info("running"));
        } else if path.join(DISABLE_FILE_NAME).exists() || path.join(REMOVE_FILE_NAME).exists() {
            disabled.get_or_insert_with(|| info("disabled"));
        } else {
            pending.get_or_insert_with(|| info("reboot"));
        }
    }

    running
        .or(pending)
        .or(disabled)
        .unwrap_or(ImplementationInfo {
            state: "none",
            id: String::new(),
            name: String::new(),
            version: String::new(),
        })
}

/// Whether the id names a Zygisk provider module.
pub fn is_provider_id(module_id: &str) -> bool {
    let id = module_id.to_ascii_lowercase();
    matches!(
        id.as_str(),
        "zygisksu" | "rezygisk" | "nyazygisk" | "neozygisk" | "yukizygisk" | "yukisu"
    )
}

/// Whether a module is a Zygisk provider, by directory name or `module.prop` id: the two
/// may differ, so both are checked.
pub fn is_provider_module(dir_id: &str, prop_id: &str) -> bool {
    is_provider_id(dir_id) || (!prop_id.is_empty() && is_provider_id(prop_id))
}

fn module_prop_id(path: &Path) -> String {
    crate::module::read_module_prop(path)
        .ok()
        .and_then(|prop| prop.get("id").cloned())
        .unwrap_or_default()
}

/// Provider module directories that are enabled right now.
fn active_providers() -> Vec<PathBuf> {
    let Ok(entries) = fs::read_dir(MODULE_DIR) else {
        return Vec::new();
    };
    let mut dirs: Vec<PathBuf> = entries
        .flatten()
        .map(|entry| entry.path())
        .filter(|path| path.is_dir())
        .collect();
    // Stable order: the scan must not depend on readdir.
    dirs.sort();
    dirs.retain(|path| {
        if path.join(DISABLE_FILE_NAME).exists() {
            return false;
        }
        let dir_id = path
            .file_name()
            .and_then(|name| name.to_str())
            .unwrap_or("");
        is_provider_module(dir_id, &module_prop_id(path))
    });
    dirs
}

/// Whether a provider's daemon runs, under either id it goes by.
fn provider_running(dir_id: &str, prop_id: &str) -> bool {
    is_provider_running(dir_id)
        || (!prop_id.is_empty() && prop_id != dir_id && is_provider_running(prop_id))
}

/// Whether a process whose `comm` satisfies the predicate is running.
fn is_process_running_matching(predicate: impl Fn(&str) -> bool) -> bool {
    let Ok(entries) = fs::read_dir("/proc") else {
        return false;
    };
    for entry in entries.flatten() {
        let file_name = entry.file_name();
        let file_str = file_name.to_string_lossy();
        if file_str.chars().all(|c| c.is_ascii_digit())
            && let Ok(comm) = fs::read_to_string(entry.path().join("comm"))
            && predicate(comm.trim())
        {
            return true;
        }
    }
    false
}

/// Like [`is_process_running_matching`], but also tests the basenames of the `cmdline`
/// arguments and of the `exe` link.
///
/// Daemons such as YukiZygisk's `zygiskd64`/`zygiskd32` are started through
/// `execveat(..., AT_EMPTY_PATH)`; on kernels without `comm_from_dentry` the kernel
/// derives `comm` from the synthetic "/dev/fd/N" path, so the real name only shows up in
/// `cmdline`/`exe`.
fn is_process_running_matching_paths(predicate: impl Fn(&str) -> bool) -> bool {
    let Ok(entries) = fs::read_dir("/proc") else {
        return false;
    };
    for entry in entries.flatten() {
        let is_pid = entry
            .file_name()
            .to_str()
            .is_some_and(|name| name.chars().all(|c| c.is_ascii_digit()));
        if !is_pid {
            continue;
        }
        let proc_path = entry.path();

        if let Ok(comm) = fs::read_to_string(proc_path.join("comm"))
            && predicate(comm.trim())
        {
            return true;
        }

        if let Ok(cmdline) = fs::read(proc_path.join("cmdline")) {
            for arg in cmdline.split(|byte| *byte == 0) {
                if arg.is_empty() {
                    continue;
                }
                let arg = String::from_utf8_lossy(arg);
                let basename = arg.rsplit('/').next().unwrap_or_default();
                if predicate(basename) {
                    return true;
                }
            }
        }

        if let Ok(exe) = fs::read_link(proc_path.join("exe"))
            && let Some(basename) = exe.file_name().and_then(|name| name.to_str())
            && predicate(basename)
        {
            return true;
        }
    }
    false
}

/// Whether the Zygisk provider module with this id has a running daemon.
///
/// Providers rename their daemons freely (`zn-daemon`, `rezygiskd`, ...) and some start
/// them through `execveat(AT_EMPTY_PATH)`, which leaves an fd number in `comm`, so the
/// names known per implementation are matched against more than `comm`.
pub fn is_provider_running(module_id: &str) -> bool {
    let id_lower = module_id.to_ascii_lowercase();
    let result = match id_lower.as_str() {
        "rezygisk" => is_process_running_matching(|name| {
            name.starts_with("rezygisk") || name.contains("rezygisk")
        }),
        "zygisksu" => is_process_running_matching(|name| {
            name.starts_with("zygiskd")
                || name.starts_with("zygisk-ptrace")
                || name.starts_with("zygisk-comp")
                || name.starts_with("zygisk_comp")
                // Zygisk Next >= 1.5.0 renames its daemon to "zn-daemon"/
                // "zn-daemon64"/"zn-daemon32" for stealth, so the legacy
                // "zygisk*" patterns no longer match it.
                || name.starts_with("zn-daemon")
                || name.contains("zygiskd")
                || name.contains("zygisk")
        }),
        "nyazygisk" => is_process_running_matching(|name| {
            name.starts_with("nyazygisk")
                || name.starts_with("zygiskd")
                || name.starts_with("zygisk-ptrace")
                || name.contains("nyazygisk")
                || name.contains("zygisk")
        }),
        "neozygisk" => is_process_running_matching(|name| {
            name.starts_with("neozygisk")
                || name.starts_with("zygiskd")
                || name.starts_with("zygisk-ptrace")
                || name.contains("neozygisk")
                || name.contains("zygisk")
        }),
        // YukiZygisk launches its daemons from $MODDIR/bin/zygiskd64 / $MODDIR/bin/zygiskd32
        // via execveat(AT_EMPTY_PATH); on Android GKI kernels the process `comm` there is
        // just the fd number, so fall back to the cmdline/exe basenames as well.
        "yukizygisk" => is_process_running_matching_paths(|name| {
            name.starts_with("zygiskd") || name.contains("yukizygisk")
        }),
        _ => is_process_running_matching(|name| {
            name.starts_with("zygiskd")
                || name.starts_with("zygisk-ptrace")
                || name.starts_with("rezygisk")
                || name.contains("zygisk")
        }),
    };
    info!("Zygisk daemon check for '{module_id}': {result}");
    result
}
