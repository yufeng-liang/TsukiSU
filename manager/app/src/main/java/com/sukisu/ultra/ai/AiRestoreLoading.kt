package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 备份恢复后重新载入会话时的占位页。
 *
 * 恢复的会话可能有 500 轮和大量附件，读取与解码放到 IO 线程后，这里负责在这段时间里
 * 盖住恢复前的旧消息（否则用户会看到一份马上要被换掉的对话），给出明确的进度反馈。
 * 指示器复用聊天里同款的变形加载动画，Material / Miuix 两套主题各取自己的surface与文字色。
 */
@Composable
internal fun AiChatRestoreLoading(miuix: Boolean, modifier: Modifier = Modifier) {
    if (miuix) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AiLoadingIndicatorMiuix(modifier = Modifier.size(44.dp))
                MiuixText(
                    text = stringResource(R.string.ai_session_restoring),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AiLoadingIndicatorMaterial(modifier = Modifier.size(44.dp))
                MaterialText(
                    text = stringResource(R.string.ai_session_restoring),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}