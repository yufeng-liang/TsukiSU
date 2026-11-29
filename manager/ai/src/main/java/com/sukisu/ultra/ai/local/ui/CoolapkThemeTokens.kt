package com.sukisu.ultra.ai.local.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/*
 * 酷安登录态卡片两套皮肤共用的视觉常量。
 *
 * 原来 Material 版与 Miuix 版各写一份一模一样的常量，改颜色要改两处、漏一处就两边不一致；
 * 这里只放「两套皮肤必须一致」的取色与字号，控件相关的样式仍留在各自文件里。
 */

/** 状态点配色：就绪绿、未就绪黄；失败直接用主题 error 色，深浅色主题都读得出来。 */
internal val CoolapkDotReady = Color(0xFF3BA55D)
internal val CoolapkDotWaiting = Color(0xFFE0A030)

/** 手动设置里说明文字的字号：统一 12sp，与正文拉开层级。 */
internal val CoolapkHintSp = 12.sp
