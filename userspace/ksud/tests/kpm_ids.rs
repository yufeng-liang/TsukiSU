//! KPM id/path 纯逻辑的宿主机测试。
//!
//! `src/kpm.rs` 只在 Android 目标上编译，所以把不依赖平台的部分放在
//! `src/kpm_ids.rs`，这里用 `#[path]` 引入后用 `rustc --test` 在宿主机运行。

#[path = "../src/kpm_ids.rs"]
mod kpm_ids;
