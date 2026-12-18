package com.sukisu.ultra.ui.screen.appprofile

import com.sukisu.ultra.ui.component.profile.TemporaryRoot
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.forceStopApp
import com.sukisu.ultra.ui.util.getSepolicy
import com.sukisu.ultra.ui.util.launchApp
import com.sukisu.ultra.ui.util.restartApp
import com.sukisu.ultra.ui.util.setSepolicy
import com.sukisu.ultra.ui.viewmodel.SuperUserViewModel
import com.sukisu.ultra.ui.viewmodel.getTemplateInfoById
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

// 配置页轮询间隔：复查 ksud 是否撤销了临时授权；5s 一次，兼顾及时性与主线程开销。
private const val PROFILE_POLL_INTERVAL_MS = 5_000L

@Composable
fun AppProfileScreen(uid: Int) {
    val uiMode = LocalUiMode.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val viewModel: SuperUserViewModel = viewModel()
    val superUserState by viewModel.uiState.collectAsStateWithLifecycle()
    val appGroup = superUserState.groupedApps.find { it.uid == uid }
        ?: SuperUserViewModel.getGroupedApp(uid)
    val primaryAppInfo = appGroup?.primary
    var resolving by remember(uid) { mutableStateOf(appGroup == null) }

    // A deep link can arrive before the superuser list is preloaded. Load the
    // list instead of popping immediately, then fall back to a clear exit only
    // when the uid really cannot be resolved.
    LaunchedEffect(uid) {
        if (appGroup == null) {
            viewModel.initializePreferences()
            viewModel.loadAppList()
            for (attempt in 0 until 40) {
                val loaded = viewModel.uiState.value.groupedApps.any { it.uid == uid } ||
                    SuperUserViewModel.getGroupedApp(uid) != null
                if (loaded) break
                delay(200)
            }
        }
        resolving = false
    }

    if (primaryAppInfo == null) {
        if (resolving) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LaunchedEffect(uid) {
                if (navigator.current() is Route.AppProfile) navigator.pop()
            }
        }
        return
    }

    val packageName = primaryAppInfo.profileKey
    val sharedUserId = remember(uid) {
        primaryAppInfo.packageInfo.sharedUserId
            ?: appGroup.apps.firstOrNull { it.packageInfo.sharedUserId != null }?.packageInfo?.sharedUserId
            ?: ""
    }

    val initialProfile = remember(uid, packageName, primaryAppInfo.special) {
        Natives.getAppProfile(packageName, uid).let {
            if (primaryAppInfo.special) it.copy(allowSu = false) else it
        }
    }
    var profile by rememberSaveable(uid, packageName) {
        mutableStateOf(initialProfile)
    }

    LaunchedEffect(uid, packageName, primaryAppInfo.special) {
        if (profile.allowSu && !primaryAppInfo.special && profile.rules.isEmpty()) {
            val rules = withContext(Dispatchers.IO) { getSepolicy(packageName) }
            if (rules.isNotEmpty()) {
                profile = profile.copy(rules = rules)
            }
        }
    }

    val failToUpdateAppProfile = stringResource(R.string.failed_to_update_app_profile).format(primaryAppInfo.label)
    val failToUpdateSepolicy = stringResource(R.string.failed_to_update_sepolicy).format(primaryAppInfo.label)
    val suNotAllowed = stringResource(R.string.su_not_allowed).format(primaryAppInfo.label)

    fun showMessage(message: String) {
        scope.launch {
            if (uiMode == UiMode.Material) {
                snackbarHost.showSnackbar(message)
            } else {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    var temporaryEnabled by rememberSaveable(uid) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    // 离开页面时 LaunchedEffect 协程自动取消，轮询随之停止，不会泄漏；
    // 轮询间隔从 1s 放宽到 5s，原生读取 getAppProfile 放到 IO 线程，避免阻塞主线程。
    LaunchedEffect(uid, packageName, profile.allowSu) {
        temporaryEnabled = TemporaryRoot.status(uid) in listOf("timed", "boot")
        // 没有 root 权限就没有临时授权可以回收，不必定时唤醒去读配置。
        if (!profile.allowSu) return@LaunchedEffect
        while (true) {
            delay(PROFILE_POLL_INTERVAL_MS)
            if (!saving) {
                val current = withContext(Dispatchers.IO) {
                    Natives.getAppProfile(packageName, uid)
                }
                if (!current.allowSu) {
                    profile = current
                    temporaryEnabled = false
                    viewModel.loadAppList()
                }
            }
        }
    }

    fun saveProfile(updatedProfile: Natives.Profile, seconds: Long? = null, updateLease: Boolean = false, selectTemporary: Boolean = false) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                val profileToSave = if (primaryAppInfo.special) updatedProfile.copy(allowSu = false) else updatedProfile
                // Natives.getAppProfile 是原生/ksud 读取，挪到 IO 线程，避免阻塞主线程。
                val fresh = withContext(Dispatchers.IO) { Natives.getAppProfile(packageName, uid) }
                if (profileToSave.allowSu && profile.allowSu
                    && !fresh.allowSu) {
                    // Never regrant from a stale editor after ksud has revoked a lease.
                    profile = fresh
                    showMessage(failToUpdateAppProfile)
                    return@launch
                }
                if (profileToSave.allowSu) {
                    if (uid < 2000 && uid != 1000) {
                        showMessage(suNotAllowed)
                        return@launch
                    }
                    if (!profileToSave.rootUseDefault && profileToSave.rules.isNotEmpty()
                        && !primaryAppInfo.special
                        && !withContext(Dispatchers.IO) { setSepolicy(profileToSave.name, profileToSave.rules) }) {
                        showMessage(failToUpdateSepolicy)
                        return@launch
                    }
                }
                if (!TemporaryRoot.saveProfile(profileToSave, profile.allowSu, updateLease, seconds)) {
                    // The watcher may have revoked while the editor was open.
                    profile = withContext(Dispatchers.IO) { Natives.getAppProfile(packageName, uid) }
                    temporaryEnabled = TemporaryRoot.status(uid) in listOf("timed", "boot")
                    showMessage(failToUpdateAppProfile)
                } else {
                    profile = profileToSave
                    if (!profileToSave.allowSu) temporaryEnabled = selectTemporary
                    else if (updateLease) temporaryEnabled = seconds != null
                    viewModel.loadAppList()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                showMessage(failToUpdateAppProfile)
            } finally {
                saving = false
            }
        }
    }

    val state = AppProfileUiState(
        uid = uid,
        packageName = packageName,
        profile = profile,
        appGroup = appGroup,
        sharedUserId = sharedUserId,
        temporaryRoot = temporaryEnabled,
    )

    val actions = AppProfileActions(
        onBack = dropUnlessResumed { navigator.pop() },
        onLaunchApp = ::launchApp,
        onForceStopApp = ::forceStopApp,
        onRestartApp = ::restartApp,
        onViewTemplate = { templateId ->
            scope.launch {
                val info = withContext(Dispatchers.IO) { getTemplateInfoById(templateId) }
                if (info != null) {
                    navigator.push(Route.TemplateEditor(info, true))
                }
            }
        },
        onManageTemplate = {
            navigator.push(Route.AppProfileTemplate)
        },
        onTemporaryRootChange = { enabled ->
            if (enabled) {
                // Selecting temporary mode must not leave a permanent grant active.
                if (profile.allowSu) saveProfile(profile.copy(allowSu = false), selectTemporary = true)
                else temporaryEnabled = true
            } else if (profile.allowSu && temporaryEnabled) {
                saveProfile(profile.copy(allowSu = false), updateLease = true)
            } else {
                temporaryEnabled = false
            }
        },
        onTemporaryRootGrant = { seconds ->
            if (seconds != null) saveProfile(profile.copy(allowSu = true), seconds, updateLease = true)
        },
        onPermanentRootChange = { enabled ->
            saveProfile(profile.copy(allowSu = enabled), updateLease = true)
        },
        onProfileChange = { updatedProfile -> saveProfile(updatedProfile) },
    )

    when (uiMode) {
        UiMode.Miuix -> AppProfileScreenMiuix(
            state = state,
            actions = actions,
        )

        UiMode.Material -> AppProfileScreenMaterial(
            state = state,
            actions = actions,
            snackBarHost = snackbarHost,
        )
    }
}
