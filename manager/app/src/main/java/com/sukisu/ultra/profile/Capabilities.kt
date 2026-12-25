package com.sukisu.ultra.profile

import androidx.annotation.StringRes
import com.sukisu.ultra.R

/**
 * @author weishu
 * @date 2023/6/3.
 */
enum class Capabilities(val cap: Int, val display: String, @StringRes val descRes: Int) {
    CAP_CHOWN(0, "CHOWN", R.string.profile_cap_desc_cap_chown),
    CAP_DAC_OVERRIDE(1, "DAC_OVERRIDE", R.string.profile_cap_desc_cap_dac_override),
    CAP_DAC_READ_SEARCH(2, "DAC_READ_SEARCH", R.string.profile_cap_desc_cap_dac_read_search),
    CAP_FOWNER(3, "FOWNER", R.string.profile_cap_desc_cap_fowner),
    CAP_FSETID(4, "FSETID", R.string.profile_cap_desc_cap_fsetid),
    CAP_KILL(5, "KILL", R.string.profile_cap_desc_cap_kill),
    CAP_SETGID(6, "SETGID", R.string.profile_cap_desc_cap_setgid),
    CAP_SETUID(7, "SETUID", R.string.profile_cap_desc_cap_setuid),
    CAP_SETPCAP(8, "SETPCAP", R.string.profile_cap_desc_cap_setpcap),
    CAP_LINUX_IMMUTABLE(9, "LINUX_IMMUTABLE", R.string.profile_cap_desc_cap_linux_immutable),
    CAP_NET_BIND_SERVICE(10, "NET_BIND_SERVICE", R.string.profile_cap_desc_cap_net_bind_service),
    CAP_NET_BROADCAST(11, "NET_BROADCAST", R.string.profile_cap_desc_cap_net_broadcast),
    CAP_NET_ADMIN(12, "NET_ADMIN", R.string.profile_cap_desc_cap_net_admin),
    CAP_NET_RAW(13, "NET_RAW", R.string.profile_cap_desc_cap_net_raw),
    CAP_IPC_LOCK(14, "IPC_LOCK", R.string.profile_cap_desc_cap_ipc_lock),
    CAP_IPC_OWNER(15, "IPC_OWNER", R.string.profile_cap_desc_cap_ipc_owner),
    CAP_SYS_MODULE(16, "SYS_MODULE", R.string.profile_cap_desc_cap_sys_module),
    CAP_SYS_RAWIO(17, "SYS_RAWIO", R.string.profile_cap_desc_cap_sys_rawio),
    CAP_SYS_CHROOT(18, "SYS_CHROOT", R.string.profile_cap_desc_cap_sys_chroot),
    CAP_SYS_PTRACE(19, "SYS_PTRACE", R.string.profile_cap_desc_cap_sys_ptrace),
    CAP_SYS_PACCT(20, "SYS_PACCT", R.string.profile_cap_desc_cap_sys_pacct),
    CAP_SYS_ADMIN(21, "SYS_ADMIN", R.string.profile_cap_desc_cap_sys_admin),
    CAP_SYS_BOOT(22, "SYS_BOOT", R.string.profile_cap_desc_cap_sys_boot),
    CAP_SYS_NICE(23, "SYS_NICE", R.string.profile_cap_desc_cap_sys_nice),
    CAP_SYS_RESOURCE(24, "SYS_RESOURCE", R.string.profile_cap_desc_cap_sys_resource),
    CAP_SYS_TIME(25, "SYS_TIME", R.string.profile_cap_desc_cap_sys_time),
    CAP_SYS_TTY_CONFIG(26, "SYS_TTY_CONFIG", R.string.profile_cap_desc_cap_sys_tty_config),
    CAP_MKNOD(27, "MKNOD", R.string.profile_cap_desc_cap_mknod),
    CAP_LEASE(28, "LEASE", R.string.profile_cap_desc_cap_lease),
    CAP_AUDIT_WRITE(29, "AUDIT_WRITE", R.string.profile_cap_desc_cap_audit_write),
    CAP_AUDIT_CONTROL(30, "AUDIT_CONTROL", R.string.profile_cap_desc_cap_audit_control),
    CAP_SETFCAP(31, "SETFCAP", R.string.profile_cap_desc_cap_setfcap),
    CAP_MAC_OVERRIDE(32, "MAC_OVERRIDE", R.string.profile_cap_desc_cap_mac_override),
    CAP_MAC_ADMIN(33, "MAC_ADMIN", R.string.profile_cap_desc_cap_mac_admin),
    CAP_SYSLOG(34, "SYSLOG", R.string.profile_cap_desc_cap_syslog),
    CAP_WAKE_ALARM(35, "WAKE_ALARM", R.string.profile_cap_desc_cap_wake_alarm),
    CAP_BLOCK_SUSPEND(36, "BLOCK_SUSPEND", R.string.profile_cap_desc_cap_block_suspend),
    CAP_AUDIT_READ(37, "AUDIT_READ", R.string.profile_cap_desc_cap_audit_read),
    CAP_PERFMON(38, "PERFMON", R.string.profile_cap_desc_cap_perfmon),
    CAP_BPF(39, "BPF", R.string.profile_cap_desc_cap_bpf),
    CAP_CHECKPOINT_RESTORE(40, "CHECKPOINT_RESTORE", R.string.profile_cap_desc_cap_checkpoint_restore),
}