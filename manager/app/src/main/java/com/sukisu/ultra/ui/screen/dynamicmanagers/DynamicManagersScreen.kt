package com.sukisu.ultra.ui.screen.dynamicmanagers

import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AppInfo
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.data.repository.SuperUserRepositoryImpl
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.util.DynamicManagerState
import com.sukisu.ultra.ui.util.addDynamicManager
import com.sukisu.ultra.ui.util.getDynamicManagerSignature
import com.sukisu.ultra.ui.util.getDynamicManagers
import com.sukisu.ultra.ui.util.removeDynamicManager
import com.sukisu.ultra.ui.util.setDynamicManagersEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal typealias InstalledApp = AppInfo
internal data class DynamicManagersActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onSetEnabled: (Boolean) -> Unit,
    val onLoadApps: () -> Unit,
    val onRemove: (String) -> Unit,
    val onAdd: (InstalledApp) -> Unit,
)

@Composable
fun DynamicManagersScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val confirmDialog = rememberConfirmDialog()
    var state by remember { mutableStateOf<DynamicManagerState?>(null) }
    var installedApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun refresh() {
        busy = true
        error = null
        try {
            state = getDynamicManagers()
        } catch (t: Throwable) {
            error = t.message
        } finally {
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        launch {
            installedApps = withContext(Dispatchers.IO) {
                SuperUserRepositoryImpl().getAppList().getOrNull()?.first.orEmpty()
            }
        }
        refresh()
    }

    suspend fun loadApps() {
        busy = true
        error = null
        try {
            apps = withContext(Dispatchers.IO) {
                SuperUserRepositoryImpl().getAppList().getOrThrow().first
                    .filter { app ->
                        app.packageName != ksuApp.packageName &&
                                app.packageInfo.applicationInfo?.let { info ->
                                    info.flags and ApplicationInfo.FLAG_SYSTEM == 0
                                } == true
                    }
                    // Dual apps / work profile / extra users report the same package once per
                    // user with different UIDs; authorization is per-package, and duplicate
                    // package names crash the LazyColumn with "Key ... was already used".
                    .distinctBy { it.packageName }
                    .sortedByDescending { it.packageInfo.firstInstallTime }
            }
        } catch (t: Throwable) {
            error = t.message
        } finally {
            busy = false
        }
    }

    fun addApp(app: InstalledApp) {
        scope.launch {
            busy = true
            error = null
            try {
                val signature = getDynamicManagerSignature(app.packageInfo.applicationInfo?.sourceDir ?: error("APK path unavailable"))
                addDynamicManager(app.packageName, signature)
                refresh()
            } catch (t: Throwable) {
                error = t.message
            } finally {
                busy = false
            }
        }
    }

    val addConfirmTitle = stringResource(R.string.dynamic_manager_add_confirm_title)
    val removeConfirmTitle = stringResource(R.string.dynamic_manager_remove_confirm_title)

    // PM 查询放 IO 协程，不能在组合期同步阻塞主线程。
    var currentManager by remember { mutableStateOf<InstalledApp?>(null) }
    LaunchedEffect(Unit) {
        currentManager = withContext(Dispatchers.IO) {
            runCatching {
                val packageInfo = ksuApp.packageManager.getPackageInfo(ksuApp.packageName, 0)
                InstalledApp(ksuApp.applicationInfo.loadLabel(ksuApp.packageManager).toString(), packageInfo, null)
            }.getOrNull()
        }
    }

    val actions = DynamicManagersActions(
        onBack = navigator::pop,
        onRefresh = { scope.launch { refresh() } },
        onSetEnabled = { enabled -> scope.launch { runCatching { setDynamicManagersEnabled(enabled); refresh() }.onFailure { error = it.message } } },
        onLoadApps = { scope.launch { loadApps() } },
        onRemove = { packageName ->
            scope.launch {
                val confirmed = confirmDialog.awaitConfirm(
                    title = removeConfirmTitle,
                    content = context.getString(R.string.dynamic_manager_remove_confirm_message, packageName),
                    destructive = true,
                ) == ConfirmResult.Confirmed
                if (confirmed) {
                    runCatching { removeDynamicManager(packageName); refresh() }.onFailure { error = it.message }
                }
            }
        },
        onAdd = { app ->
            scope.launch {
                // 签名摘要取不到就显示 unknown，不让确认框卡死在解析失败上。
                val signature = runCatching {
                    getDynamicManagerSignature(app.packageInfo.applicationInfo?.sourceDir ?: error("APK path unavailable"))
                }.getOrNull()
                val signatureLabel = signature?.let {
                    context.getString(R.string.dynamic_manager_signature_bytes, it.certSize, it.hash)
                } ?: context.getString(R.string.dynamic_manager_signature_unknown)
                val confirmed = confirmDialog.awaitConfirm(
                    title = addConfirmTitle,
                    content = context.getString(
                        R.string.dynamic_manager_add_confirm_message,
                        app.packageName,
                        signatureLabel,
                    ),
                    destructive = true,
                ) == ConfirmResult.Confirmed
                if (confirmed) addApp(app)
            }
        },
    )

    when (LocalUiMode.current) {
        UiMode.Material -> DynamicManagersMaterial(state, currentManager, installedApps, apps, busy, error, actions)
        UiMode.Miuix -> DynamicManagersMiuix(state, currentManager, installedApps, apps, busy, error, actions)
    }
}
