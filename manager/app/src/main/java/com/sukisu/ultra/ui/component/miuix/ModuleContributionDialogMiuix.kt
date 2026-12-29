package com.sukisu.ultra.ui.component.miuix

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.util.text
import com.sukisu.ultra.ui.component.ContributionForm
import com.sukisu.ultra.ui.component.ContributionSubmitState
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.component.ModuleContributionRules
import com.sukisu.ultra.ui.util.ModulePropInfo
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text



import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * Miuix 风格的投稿对话框。
 *
 * 三段，与 Material 那套一一对应：**模块信息（只读）→ 出处与身份 → 确认勾选 → 提交**。
 * 只换控件、不换规则：能提交的条件（[ContributionForm.canSubmit]）只有一份，
 * 在 [com.sukisu.ultra.ui.component.ContributionForm] 里。
 *
 * 身份那一栏是「酷安 UID」而不是自由署名：用户填完 UID 后自动去服务端反查昵称，
 * 只有 [CoolapkUidState.Verified] 才放行提交（见 [UidStatusRow] 的四种回显）。
 *
 * [OverlayDialog] 的 `onDismissRequest` 在提交中被忽略（[busyDismiss]）：
 * zip 还在传的时候关掉对话框会让人以为"没传上去"，而实际上服务端可能已经收下。
 */
@Composable
fun ModuleContributionDialogMiuix(
    show: Boolean,
    form: ContributionForm,
    onSourceChange: (String) -> Unit,
    onUidChange: (String) -> Unit,
    onRepoUrlChange: (String) -> Unit,
    onAuthorCoolapkUrlChange: (String) -> Unit,
    onAuthorGithubUrlChange: (String) -> Unit,
    onRetryLookup: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.module_contribution_dialog_title),
        onDismissRequest = { if (!form.isSubmitting) onDismissRequest() },
        // 纵向留 24dp（内容区只补左右）：否则表单和底部按钮会贴住对话框上下边框。
        insideMargin = DpSize(0.dp, 24.dp),
        dismissEnabled = !form.isSubmitting,
        content = { onDismissRequest, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                form.meta?.let { meta ->
                    SectionLabel(stringResource(R.string.module_contribution_section_info))
                    // 只读信息放在一层浅底容器里：它是"这次要传上去的是什么"，
                    // 与下面两栏要用户填的东西视觉上分开，别混成一堆灰字。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(12.dp)
                            .background(colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        MetaSection(meta = meta)
                    }
                }

                SectionLabel(stringResource(R.string.module_contribution_section_identity))

                AppFloatingTextField(
                    glass = true,
                    value = form.source,
                    onValueChange = onSourceChange,
                    enabled = !form.isSubmitting,
                    label = stringResource(R.string.module_contribution_source),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    glass = true,
                    value = form.uid,
                    // 只留数字：UID 就是一串数字，让字母压根进不来，比事后报错友好。
                    onValueChange = { raw -> onUidChange(raw.filter { it.isDigit() }.take(UID_MAX_LEN)) },
                    enabled = !form.isSubmitting,
                    label = stringResource(R.string.module_contribution_uid),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppFloatingTextField(
                        glass = true,
                        value = form.repoUrl,
                        onValueChange = onRepoUrlChange,
                        enabled = !form.isSubmitting,
                        label = stringResource(R.string.module_contribution_repo_url),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (form.repoAutoFilled) {
                        Text(
                            text = stringResource(R.string.module_repo_from_update_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                AppFloatingTextField(
                    glass = true,
                    value = form.authorCoolapkUrl,
                    onValueChange = onAuthorCoolapkUrlChange,
                    enabled = !form.isSubmitting,
                    label = stringResource(R.string.module_contribution_author_coolapk),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppFloatingTextField(
                    glass = true,
                    value = form.authorGithubUrl,
                    onValueChange = onAuthorGithubUrlChange,
                    enabled = !form.isSubmitting,
                    label = stringResource(R.string.module_contribution_author_github),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                UidStatusRow(form = form, onRetry = onRetryLookup)

                // 所有权口令：绑「模块 id + 整包 sha256」——换 id 或换包都换一串。
                // 整包哈希还在后台算的时候这一行不出现（判据在 ModuleContributionRules.showProofRow）。
                form.meta?.let { meta -> ProofRow(form = form, id = meta.id, zipSha = form.zipSha256) }

                // 确认说明：不勾就提交不了，且它永远在提交按钮上方。
                // 两条是「这次上传」的事实告知（身份页那三条是账号级承诺，不在这里重复）；
                // 勾选行只认这两条，所以它带后果而不是一句「我已阅读」。
                Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    ConsentLineMiuix(stringResource(R.string.module_contribution_consent_1))
                    ConsentLineMiuix(stringResource(R.string.module_contribution_consent_2))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = form.consentChecked,
                            onCheckedChange = { if (!form.isSubmitting) onConsentChange(it) },
                            enabled = !form.isSubmitting,
                            colors = miuixReadableCheckboxColors(),
                        )
                        Text(
                            modifier = Modifier.padding(start = 8.dp),
                            text = stringResource(R.string.module_contribution_consent),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurface,
                        )
                    }
                    if (form.consentMissing) {
                        Text(
                            text = stringResource(R.string.module_contribution_consent_required),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                        )
                    }
                }

                when (val state = form.submitState) {
                    is ContributionSubmitState.Submitting -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // progress 为 null = 不确定进度：zip 上传没有可靠的字节进度可报，
                            // 报一个假的百分比反而比转圈更像卡住。
                            CircularProgressIndicator(
                                progress = null,
                                size = 20.dp,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                modifier = Modifier.padding(start = 10.dp),
                                text = stringResource(R.string.module_contribution_submitting),
                                style = MiuixTheme.textStyles.body2,
                            )
                        }
                    }

                    is ContributionSubmitState.Failed -> {
                        // 服务端/网络层给的原因优先——那是唯一能告诉用户"哪里不合格"的信息。
                        Text(
                            text = state.message.ifBlank {
                                text(R.string.module_contribution_failed)
                            }.rendered(),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.error,
                        )
                    }

                    is ContributionSubmitState.Success -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = state.message.ifBlank {
                                    text(R.string.module_contribution_success)
                                }.rendered(),
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.primary,
                            )
                            state.prUrl?.let {
                                Text(
                                    text = it,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.primary,
                                )
                            }
                        }
                    }

                    ContributionSubmitState.Idle -> Unit
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButtonOrFallback(
                        text = stringResource(android.R.string.cancel),
                        onClick = onDismissRequest,
                        enabled = !form.isSubmitting,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    )
                    GlassDialogButtonOrFallback(
                        text = stringResource(
                            if (form.isFailed) {
                                R.string.network_retry
                            } else {
                                R.string.module_contribution_submit
                            }
                        ),
                        onClick = onSubmit,
                        enabled = form.canSubmit,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    )
                }
            }
        }
    )
}

/** UID 输入框下面那一行回显：把"核实到哪一步了"如实写出来。 */
@Composable
private fun UidStatusRow(form: ContributionForm, onRetry: () -> Unit) {
    when (val state = form.uidState) {
        is CoolapkUidState.Verified -> StatusLine(
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
            text = stringResource(R.string.module_contribution_uid_verified, state.nickname),
            color = miuixSuccessColor(),
        )

        CoolapkUidState.Checking -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(progress = null, size = 16.dp, strokeWidth = 2.dp)
            Text(
                text = stringResource(R.string.module_contribution_uid_checking),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }

        // 「查无此人」是校验没通过，用叉号；miuix 的 Clear 是橡皮擦形状，那是"擦掉输入"，
        // 和这里"这条校验失败了"不是一回事（旁边 Ok 是同一个位置的成功态）。
        CoolapkUidState.NotFound -> StatusLine(
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
            text = stringResource(R.string.module_contribution_uid_not_found),
            color = colorScheme.error,
        )

        // 「这次没查成」与「查无此人」必须分开说：前者重试就可能好，后者要用户去核对 UID。
        CoolapkUidState.Unavailable -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.module_contribution_uid_unavailable),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.error,
            )
            GlassDialogButtonOrFallback(
                text = stringResource(R.string.network_retry),
                onClick = onRetry,
                enabled = !form.isSubmitting,
                role = GlassDialogButtonRole.Primary,
            )
        }

        CoolapkUidState.SelfReported -> Text(
            text = stringResource(R.string.module_contribution_uid_self_reported),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )

        CoolapkUidState.Empty -> Text(
            text = if (form.uid.isNotBlank() && !form.uidLooksValid) {
                stringResource(R.string.module_contribution_uid_invalid)
            } else {
                stringResource(R.string.module_contribution_uid_hint)
            },
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

/**
 * 所有权口令行：展示 `<sha256("<id>:<整包 sha256>") 前 8 位>-<nonce>`，一键复制去填酷安签名。
 *
 * 与 Material 那套同一条内容、同一套判据（[ModuleContributionRules.showProofRow]：模块 id 与
 * 整包 sha256 都齐了才显示）：口令现算自 [ContributionForm.proofText]、绑死 [id] 与 [zipSha]，
 * 换 id 或换包都跟着变。[zipSha] 必须就是提交时发出去的那个整包哈希，显示另一个等于喂给用户
 * 一串服务端认不出的口令。两套渲染器都要有它，只改一套等于另一套主题上这条所有权链断了。
 */
@Composable
private fun ProofRow(form: ContributionForm, id: String, zipSha: String) {
    if (!ModuleContributionRules.showProofRow(id, zipSha)) return
    val clipboard = LocalClipboardManager.current
    val proof = form.proofText(id, zipSha)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.module_contribution_proof_title),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariantSummary,
            )
            GlassDialogButtonOrFallback(
                text = stringResource(R.string.module_contribution_proof_copy),
                onClick = { clipboard.setText(AnnotatedString(proof)) },
                role = GlassDialogButtonRole.Normal,
            )
        }
        Text(text = proof, style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.Medium)
        Text(
            text = stringResource(R.string.module_contribution_proof_hint),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun StatusLine(icon: androidx.compose.ui.graphics.painter.Painter, text: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            painter = icon,
            tint = color,
            contentDescription = null,
        )
        Text(text = text, style = MiuixTheme.textStyles.footnote1, fontWeight = FontWeight.Medium, color = color)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        modifier = Modifier.padding(top = 2.dp, start = 2.dp),
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        fontWeight = FontWeight.Medium,
        color = colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun MetaSection(meta: ModulePropInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        MetaLine(
            label = stringResource(R.string.module_contribution_name),
            value = meta.name,
            emphasized = true,
        )
        MetaLine(label = stringResource(R.string.module_contribution_id), value = meta.id)
        MetaLine(
            label = stringResource(R.string.module_contribution_version),
            value = "${meta.version} (${meta.versionCode})",
        )
        if (meta.author.isNotBlank()) {
            MetaLine(label = stringResource(R.string.module_contribution_author), value = meta.author)
        }
        if (meta.description.isNotBlank()) {
            MetaLine(
                label = stringResource(R.string.module_contribution_description),
                value = meta.description,
            )
        }
    }
}

@Composable
private fun MetaLine(label: String, value: String, emphasized: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "$label: ",
            fontSize = if (emphasized) 15.sp else 13.sp,
            fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontSize = if (emphasized) 15.sp else 13.sp,
            fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal,
            color = if (emphasized) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary,
        )
    }
}

/**
 * 提交前的告知条目：圆点 + 一行正文，不参与勾选。
 *
 * 勾选只有一个（[R.string.module_contribution_consent]），条目可以是多条 ——
 * 每多一个勾选框，用户就多一次「几十毫秒扫过去」的机械点击，而承诺的分量不会因此变重。
 */
@Composable
private fun ConsentLineMiuix(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "·",
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.primary,
        )
        Text(
            modifier = Modifier.padding(start = 8.dp),
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 与 [com.sukisu.ultra.ui.util.ModuleContribution] 的 `\d{4,12}` 同一条约定。 */
private const val UID_MAX_LEN = 12
