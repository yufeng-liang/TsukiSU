@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.account

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.sukisu.ultra.ui.component.material.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AccountSession
import com.sukisu.ultra.ui.component.material.ExpressiveDialog
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.OffsetAnchoredExpressiveMenu
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.material.trackPressPosition
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.util.stableSafeDrawing

@Composable
fun AccountScreen(viewModel: AccountViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    ExpressiveScaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TopBarBackButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        navigator.pop()
                    })
                },
                title = { Text(stringResource(R.string.account_title)) },
                colors = expressiveTopAppBarColors(),
                windowInsets = WindowInsets.stableSafeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            )
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SourceSelectorCard(
                    sources = state.sources,
                    sessions = state.sessions,
                    selectedBaseUrl = state.baseUrl,
                    defaultUploadBaseUrl = state.defaultUploadBaseUrl,
                    onSelect = viewModel::selectSource,
                    onSetDefaultUploadSource = viewModel::setDefaultUploadSource,
                )
            }
            item {
                key(state.baseUrl) {
                    val session = state.session
                    if (session == null) {
                        AuthCard(state = state, viewModel = viewModel)
                    } else {
                        ProfileCard(
                            session = session,
                            state = state,
                            onRefresh = viewModel::refresh,
                            onLogout = viewModel::logout,
                            onOpenWeb = {
                                viewModel.accountUrl()?.let { url ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // Open the approval page once per one-time key; the dialog can reopen it if needed.
    LaunchedEffect(state.deviceLogin?.userCode) {
        val login = state.deviceLogin ?: return@LaunchedEffect
        if (login.verifyUrl.isBlank()) return@LaunchedEffect
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(login.verifyUrl)))
        }
    }

    ForgotPasswordDialog(state = state, viewModel = viewModel)
    DeviceLoginDialog(state = state, viewModel = viewModel)
}

@Composable
private fun SourceSelectorCard(
    sources: List<AccountSource>,
    sessions: Map<String, AccountSession>,
    selectedBaseUrl: String,
    defaultUploadBaseUrl: String,
    onSelect: (String) -> Unit,
    onSetDefaultUploadSource: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorOffset by remember { mutableStateOf(IntOffset.Zero) }
    val haptic = LocalHapticFeedback.current
    val selected = sources.firstOrNull { it.baseUrl == selectedBaseUrl }
    val defaultUploadSource = sources.firstOrNull { it.baseUrl == defaultUploadBaseUrl }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.account_source),
                style = MaterialTheme.typography.titleMedium,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .trackPressPosition { anchorOffset = it.round() },
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        expanded = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Text(sourceLabel(selected), style = MaterialTheme.typography.bodyLarge)
                        selected?.baseUrl?.takeIf { it.isNotBlank() }?.let { baseUrl ->
                            Text(
                                baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                    )
                }
                OffsetAnchoredExpressiveMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    anchorOffset = anchorOffset,
                ) {
                    sources.forEachIndexed { index, source ->
                        val session = sessions[source.baseUrl]
                        SelectableDropdownMenuItem(
                            text = {
                                Column {
                                    Text(sourceLabel(source), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        if (session != null) {
                                            stringResource(
                                                R.string.account_source_signed_in,
                                                session.user.username,
                                            )
                                        } else {
                                            stringResource(R.string.account_source_signed_out)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (session != null) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            },
                            selected = source.baseUrl == selectedBaseUrl,
                            selectedLeadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = sources.size),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                expanded = false
                                onSelect(source.baseUrl)
                            },
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.account_sources_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        stringResource(R.string.account_default_upload_source),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        sourceLabel(defaultUploadSource),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selectedBaseUrl == defaultUploadBaseUrl) {
                    Text(
                        stringResource(R.string.account_default_upload_source_current),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    TextButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onSetDefaultUploadSource(selectedBaseUrl)
                        },
                        enabled = sessions[selectedBaseUrl] != null,
                    ) {
                        Text(stringResource(R.string.account_set_default_upload_source))
                    }
                }
            }
        }
    }
}

@Composable
private fun sourceLabel(source: AccountSource?): String = when {
    source == null -> ""
    source.isDefault && source.name.isBlank() -> stringResource(R.string.theme_store_default_source)
    source.name.isNotBlank() -> source.name
    else -> source.baseUrl.removePrefix("https://").removePrefix("http://").removeSuffix("/")
}

/** 邮箱形状：允许 local 段的 `+`、多级子域等常见合法写法；只拦空白、缺 @、缺域名点分的明显坏值。 */
private val ACCOUNT_EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

/** 注册密码长度下限，与账号服务端约定 / 既有标签 `account_password_min` 保持一致。 */
private const val ACCOUNT_PASSWORD_MIN_LENGTH = 8

@Composable
private fun AuthCard(state: AccountUiState, viewModel: AccountViewModel) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var registerPassword by remember { mutableStateOf("") }
    var registerPasswordConfirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showRegisterPassword by remember { mutableStateOf(false) }
    val baseUrl = state.baseUrl
    val haptic = LocalHapticFeedback.current

    // 校验文案先无条件取好，再按状态挑：避免在条件分支里调 stringResource。
    val emailInvalidError = stringResource(R.string.account_email_invalid)
    val passwordShortError = stringResource(R.string.account_password_too_short)
    val passwordMismatchError = stringResource(R.string.account_password_mismatch)
    val trimmedEmail = email.trim()
    val emailError = if (trimmedEmail.isNotEmpty() && !ACCOUNT_EMAIL_REGEX.matches(trimmedEmail)) {
        emailInvalidError
    } else null
    val passwordTooShort = registerPassword.isNotEmpty() &&
        registerPassword.length < ACCOUNT_PASSWORD_MIN_LENGTH
    val passwordShortMsg = if (passwordTooShort) passwordShortError else null
    val passwordMismatchMsg = if (registerPasswordConfirm.isNotEmpty() &&
        registerPasswordConfirm != registerPassword
    ) passwordMismatchError else null
    val registerValid = username.isNotBlank() &&
        trimmedEmail.isNotBlank() &&
        emailError == null &&
        registerPassword.length >= ACCOUNT_PASSWORD_MIN_LENGTH &&
        registerPasswordConfirm == registerPassword

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(
                    if (register) R.string.account_register_title
                    else R.string.account_login_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(R.string.account_auth_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.message != null) {
                Text(state.message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
            if (state.error != null) {
                Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (!register) {
                AppFloatingTextField(
                    value = login,
                    onValueChange = { login = it },
                    label = stringResource(R.string.account_login_field),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = stringResource(R.string.account_password),
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            showPassword = !showPassword
                        }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.account_show_password),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        viewModel.login(state.baseUrl, login.trim(), password)
                    },
                    enabled = !state.submitting && login.isNotBlank() && password.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.submitting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.account_login))
                    }
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        viewModel.openForgotPassword()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.account_forgot_password))
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        register = true
                        viewModel.clearNotice()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.account_register_link))
                }
                HorizontalDivider()
                Text(
                    stringResource(R.string.account_device_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        viewModel.startDeviceLogin()
                    },
                    enabled = !state.submitting && state.deviceLogin == null,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.account_device_login))
                }
            } else {
                AppFloatingTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = stringResource(R.string.account_username),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = stringResource(R.string.account_author_display),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = stringResource(R.string.account_email),
                    singleLine = true,
                    isError = emailError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                emailError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                AppFloatingTextField(
                    value = registerPassword,
                    onValueChange = { registerPassword = it },
                    label = stringResource(R.string.account_password_min),
                    singleLine = true,
                    isError = passwordShortMsg != null,
                    visualTransformation = if (showRegisterPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            showRegisterPassword = !showRegisterPassword
                        }) {
                            Icon(
                                if (showRegisterPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.account_show_password),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                passwordShortMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                AppFloatingTextField(
                    value = registerPasswordConfirm,
                    onValueChange = { registerPasswordConfirm = it },
                    label = stringResource(R.string.account_confirm_password),
                    singleLine = true,
                    isError = passwordMismatchMsg != null,
                    visualTransformation = if (showRegisterPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            showRegisterPassword = !showRegisterPassword
                        }) {
                            Icon(
                                if (showRegisterPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.account_show_password),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                passwordMismatchMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        viewModel.register(
                            baseUrl = baseUrl,
                            username = username.trim(),
                            displayName = displayName.trim(),
                            email = trimmedEmail,
                            password = registerPassword,
                        )
                    },
                    enabled = !state.submitting && registerValid,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.submitting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.account_register))
                    }
                }
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        register = false
                        viewModel.clearNotice()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.account_login_link))
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    session: AccountSession,
    state: AccountUiState,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onOpenWeb: () -> Unit,
) {
    val user = session.user
    val haptic = LocalHapticFeedback.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(user.displayName.ifBlank { user.username }, style = MaterialTheme.typography.headlineSmall)
                    Text("@${user.username}${user.email?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    when (user.status) {
                        "active" -> stringResource(R.string.account_status_active)
                        "pending" -> stringResource(R.string.account_status_pending)
                        "email_pending" -> stringResource(R.string.account_status_email_pending)
                        "rejected" -> stringResource(R.string.account_status_rejected)
                        "disabled" -> stringResource(R.string.account_status_disabled)
                        // 服务端返回了客户端未识别的 status：不把原始状态串上屏，用通用兜底文案。
                        else -> stringResource(R.string.account_status_unknown)
                    },
                    color = if (user.status == "active") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (session.isExpired()) {
                // 本地判定已过期：不再用这个令牌发请求，提示重新登录（见 AccountSession.isExpired）。
                Text(
                    stringResource(R.string.account_session_expired),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                stringResource(
                    R.string.account_follow_stats,
                    session.followers,
                    session.following,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (user.status == "pending" || user.status == "email_pending") {
                Text(
                    stringResource(R.string.account_pending_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!user.emailVerified) {
                Text(
                    stringResource(R.string.account_email_unverified),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            HorizontalDivider()
            Text(
                stringResource(R.string.account_author_section),
                style = MaterialTheme.typography.titleMedium,
            )
            val author = session.activeAuthor
            if (author == null) {
                Text(
                    stringResource(R.string.account_author_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    author.displayName ?: stringResource(R.string.account_author_unnamed),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    author.fingerprint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        if (author.autoPublish) R.string.account_author_auto_publish
                        else R.string.account_author_review,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.error != null) {
                Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onRefresh()
                }, enabled = !state.loading) {
                    if (state.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.account_refresh))
                }
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onOpenWeb()
                }) {
                    Text(stringResource(R.string.account_open_web))
                }
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onLogout()
                }) {
                    Text(stringResource(R.string.account_logout))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.account_web_manage_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ForgotPasswordDialog(
    state: AccountUiState,
    viewModel: AccountViewModel,
) {
    if (!state.forgotPasswordOpen) return
    var input by remember { mutableStateOf("") }
    val haptic = LocalHapticFeedback.current
    ExpressiveDialog(
        onDismissRequest = viewModel::dismissForgotPassword,
        title = { Text(stringResource(R.string.account_forgot_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.account_forgot_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppFloatingTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = stringResource(R.string.account_forgot_field),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.mailConfigured == false) {
                    Text(
                        stringResource(R.string.account_forgot_mail_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                state.forgotPasswordMessage?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                state.forgotPasswordError?.let { error ->
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    viewModel.sendPasswordReset(input)
                },
                enabled = input.isNotBlank() &&
                    !state.forgotPasswordSending &&
                    state.mailConfigured != false,
                shapes = ButtonDefaults.shapes(),
            ) {
                if (state.forgotPasswordSending) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.account_forgot_send))
                }
            }
        },
        dismissButton = {
            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    viewModel.dismissForgotPassword()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Suppress("DEPRECATION")
@Composable
private fun DeviceLoginDialog(
    state: AccountUiState,
    viewModel: AccountViewModel,
) {
    val login = state.deviceLogin ?: return
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    ExpressiveDialog(
        onDismissRequest = viewModel::cancelDeviceLogin,
        title = { Text(stringResource(R.string.account_device_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.account_device_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = login.userCode,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                clipboard.setText(AnnotatedString(login.userCode))
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.account_device_copy),
                            )
                        }
                    }
                }
                when (login.status) {
                    "expired", "consumed" -> Text(
                        stringResource(R.string.account_device_expired),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.account_device_waiting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    if (login.verifyUrl.isNotBlank()) {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(login.verifyUrl)),
                            )
                        }
                    }
                },
                enabled = login.verifyUrl.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.account_device_open))
            }
        },
        dismissButton = {
            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    viewModel.cancelDeviceLogin()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
