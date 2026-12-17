package com.sukisu.ultra.ui.screen.susfs.util

import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.Toast
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.getSuSFSVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SuSFSBackupManager {
    private suspend fun getAllConfigurations(): Map<String, Any> = withContext(Dispatchers.IO) {
        mapOf(
            SuSFSConfig.KEY_UNAME_VALUE to getUnameValueInternal(),
            SuSFSConfig.KEY_BUILD_TIME_VALUE to getBuildTimeValueInternal(),
            SuSFSConfig.KEY_AUTO_START_ENABLED to isAutoStartEnabledInternal(),
            SuSFSConfig.KEY_SUS_PATHS to getSusPathsInternal(),
            SuSFSConfig.KEY_SUS_LOOP_PATHS to getSusLoopPathsInternal(),
            SuSFSConfig.KEY_SUS_MAPS to getSusMapsInternal(),
            SuSFSConfig.KEY_PRIORITY_UID_FILTER to SuSFSConfig.get(SuSFSConfig.KEY_PRIORITY_UID_FILTER),
            SuSFSConfig.KEY_SUS_PATH_UID_FILTER to SuSFSConfig.get(SuSFSConfig.KEY_SUS_PATH_UID_FILTER),
            SuSFSConfig.KEY_ENABLE_LOG to getEnableLogStateInternal(),
            SuSFSConfig.KEY_EXECUTE_IN_POST_FS_DATA to getExecuteInPostFsDataInternal(),
            SuSFSConfig.KEY_KSTAT_CONFIGS to getKstatConfigsInternal(),
            SuSFSConfig.KEY_ADD_KSTAT_PATHS to getAddKstatPathsInternal(),
            SuSFSConfig.KEY_HIDE_SUS_MOUNTS_FOR_ALL_PROCS to getHideSusMountsForAllProcsInternal(),
            SuSFSConfig.KEY_ENABLE_HIDE_BL to getEnableHideBlInternal(),
            SuSFSConfig.KEY_ENABLE_CLEANUP_RESIDUE to getEnableCleanupResidueInternal(),
            SuSFSConfig.KEY_ENABLE_AVC_LOG_SPOOFING to getEnableAvcLogSpoofingInternal(),
            SuSFSConfig.KEY_CMDLINE_OR_BOOTCONFIG_PATH to getCmdlineOrBootconfigPathInternal()
        )
    }

    private suspend fun getUnameValueInternal(): String {
        val v = SuSFSConfig.get(SuSFSConfig.KEY_UNAME_VALUE)
        return v.ifBlank { SuSFSConfig.DEFAULT_UNAME }
    }

    private suspend fun getBuildTimeValueInternal(): String {
        val v = SuSFSConfig.get(SuSFSConfig.KEY_BUILD_TIME_VALUE)
        return v.ifBlank { SuSFSConfig.DEFAULT_BUILD_TIME }
    }

    private suspend fun isAutoStartEnabledInternal(): Boolean =
        SuSFSConfig.get(SuSFSConfig.KEY_AUTO_START_ENABLED) == "true"

    private suspend fun getSusPathsInternal(): Set<String> =
        SuSFSConfig.getMulti(SuSFSConfig.KEY_SUS_PATHS)

    private suspend fun getSusLoopPathsInternal(): Set<String> =
        SuSFSConfig.getMulti(SuSFSConfig.KEY_SUS_LOOP_PATHS)

    private suspend fun getSusMapsInternal(): Set<String> =
        SuSFSConfig.getMulti(SuSFSConfig.KEY_SUS_MAPS)

    private suspend fun getEnableLogStateInternal(): Boolean =
        SuSFSConfig.get(SuSFSConfig.KEY_ENABLE_LOG) == "true"

    private suspend fun getExecuteInPostFsDataInternal(): Boolean =
        SuSFSConfig.get(SuSFSConfig.KEY_EXECUTE_IN_POST_FS_DATA) == "true"

    private suspend fun getKstatConfigsInternal(): Set<String> =
        SuSFSConfig.getMulti(SuSFSConfig.KEY_KSTAT_CONFIGS, ";;")

    private suspend fun getAddKstatPathsInternal(): Set<String> =
        SuSFSConfig.getMulti(SuSFSConfig.KEY_ADD_KSTAT_PATHS)

    private suspend fun getHideSusMountsForAllProcsInternal(): Boolean {
        val v = SuSFSConfig.get(SuSFSConfig.KEY_HIDE_SUS_MOUNTS_FOR_ALL_PROCS)
        return v.isBlank() || v == "true"
    }

    private suspend fun getEnableHideBlInternal(): Boolean {
        val v = SuSFSConfig.get(SuSFSConfig.KEY_ENABLE_HIDE_BL)
        return v.isBlank() || v == "true"
    }

    private suspend fun getEnableCleanupResidueInternal(): Boolean =
        SuSFSConfig.get(SuSFSConfig.KEY_ENABLE_CLEANUP_RESIDUE) == "true"

    private suspend fun getEnableAvcLogSpoofingInternal(): Boolean =
        SuSFSConfig.get(SuSFSConfig.KEY_ENABLE_AVC_LOG_SPOOFING) == "true"

    private suspend fun getCmdlineOrBootconfigPathInternal(): String =
        SuSFSConfig.get(SuSFSConfig.KEY_CMDLINE_OR_BOOTCONFIG_PATH)

    private fun generateBackupFileName(): String {
        val df = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        return "SuSFS_Config_${df.format(Date())}${SuSFSConfig.BACKUP_FILE_EXTENSION}"
    }

    private fun getDeviceInfo(): String =
        try { "${Build.MANUFACTURER} ${Build.MODEL} (${Build.VERSION.RELEASE})" } catch (_: Exception) { "Unknown Device" }

    private suspend fun showToast(context: Context, message: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun createBackup(
        context: Context,
        backupFilePath: String,
        silent: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val backupData = BackupData(
                version = getSuSFSVersion(),
                timestamp = System.currentTimeMillis(),
                deviceInfo = getDeviceInfo(),
                configurations = getAllConfigurations()
            )
            val f = File(backupFilePath)
            f.parentFile?.mkdirs()
            f.writeText(backupData.toJson())
            if (!silent) {
                showToast(context, context.getString(R.string.susfs_backup_success, f.name))
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showToast(context, context.getString(R.string.susfs_backup_failed, e.message ?: "Unknown error"))
            false
        }
    }

    suspend fun restoreFromBackup(
        context: Context,
        backupFilePath: String,
        confirmDeviceMismatch: (suspend (backupDeviceInfo: String) -> Boolean)? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val f = File(backupFilePath)
            if (!f.exists()) {
                showToast(context, context.getString(R.string.susfs_backup_file_not_found))
                return@withContext false
            }
            // 1. 解析校验：JSON 解析失败或缺关键字段直接拒绝还原，当前配置一行都不会被改动。
            val obj = org.json.JSONObject(f.readText())
            val backupDeviceInfo = obj.getString("deviceInfo")
            val backupTimestamp = obj.getLong("timestamp")
            val confObj = obj.getJSONObject("configurations")
            val configurations = mutableMapOf<String, Any>()
            confObj.keys().forEach { key ->
                val value = confObj.get(key)
                configurations[key] = when (value) {
                    is org.json.JSONArray -> {
                        val set = mutableSetOf<String>()
                        for (i in 0 until value.length()) set.add(value.getString(i))
                        set
                    }
                    else -> value
                }
            }

            // 2. 留底：覆盖前先把当前配置导出成带时间戳的快照；快照失败则中止还原，
            //    此时当前配置尚未被改动。
            val snapshotDir = File(context.filesDir, "susfs_backups")
            val snapshotFile = File(snapshotDir, getDefaultBackupFileName())
            val snapshotSaved = createBackup(context, snapshotFile.absolutePath, silent = true)
            if (!snapshotSaved) {
                return@withContext false
            }
            showToast(context, context.getString(R.string.susfs_restore_snapshot_saved, snapshotFile.absolutePath))

            // 3. 设备校验：备份机型与本机不一致时，覆盖之前弹危险确认；用户取消则中止，当前配置未动。
            if (backupDeviceInfo != getDeviceInfo() && confirmDeviceMismatch != null) {
                val confirmed = confirmDeviceMismatch(backupDeviceInfo)
                if (!confirmed) {
                    return@withContext false
                }
            }

            // 4. 覆盖
            val skippedKeys = restoreConfigurations(configurations)
            if (skippedKeys > 0) {
                showToast(context, context.getString(R.string.susfs_restore_skipped_unknown_keys))
            }
            if (SuSFSRepository.isAutoStartEnabled()) SuSFSCommands.updateMagiskModule()

            val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            showToast(context, context.getString(
                R.string.susfs_restore_success,
                df.format(Date(backupTimestamp)),
                backupDeviceInfo
            ))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showToast(context, context.getString(R.string.susfs_restore_failed, e.message ?: "Unknown error"))
            false
        }
    }

    /**
     * 还原前把外部备份里的键名限定在 [SuSFSConfig.CONFIG_KEYS] 白名单内；
     * 未知键直接跳过并记录，避免恶意备份的键名经 root 命令注入。
     * @return 被跳过的未知键数量。
     */
    internal fun filterRestorableConfigurations(configurations: Map<String, Any>): Map<String, Any> {
        val accepted = mutableMapOf<String, Any>()
        configurations.forEach { (key, value) ->
            if (SuSFSConfig.isValidKey(key)) {
                accepted[key] = value
            } else {
                Log.e("SuSFSBackupManager", "Skipping unknown SUSFS config key from backup: $key")
            }
        }
        return accepted
    }

    private suspend fun restoreConfigurations(configurations: Map<String, Any>): Int {
        val accepted = filterRestorableConfigurations(configurations)
        val skipped = configurations.size - accepted.size
        accepted.forEach { (key, value) ->
            when (value) {
                is String -> SuSFSConfig.set(key, value)
                is Boolean -> SuSFSConfig.set(key, if (value) "true" else "false")
                is Set<*> -> {
                    val set = value.filterIsInstance<String>().toSet()
                    val sep = if (key == SuSFSConfig.KEY_KSTAT_CONFIGS) ";;" else ";"
                    SuSFSConfig.setMulti(key, set, sep)
                }
            }
        }
        return skipped
    }

    suspend fun validateBackupFile(backupFilePath: String): BackupData? = withContext(Dispatchers.IO) {
        try {
            val f = File(backupFilePath)
            if (!f.exists()) return@withContext null
            val obj = org.json.JSONObject(f.readText())
            val confObj = obj.getJSONObject("configurations")
            val configurations = mutableMapOf<String, Any>()
            confObj.keys().forEach { key ->
                val value = confObj.get(key)
                configurations[key] = when (value) {
                    is org.json.JSONArray -> {
                        val set = mutableSetOf<String>()
                        for (i in 0 until value.length()) set.add(value.getString(i))
                        set
                    }
                    else -> value
                }
            }
            BackupData(
                version = obj.getString("version"),
                timestamp = obj.getLong("timestamp"),
                deviceInfo = obj.getString("deviceInfo"),
                configurations = configurations
            )
        } catch (_: Exception) { null }
    }

    fun getDefaultBackupFileName(): String = generateBackupFileName()
}
