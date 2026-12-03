package com.sukisu.ultra.ui.screen.donate

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.LocalNavigator

/**
 * 一档赞赏码：渠道名、图片资源、存进相册时的文件名，以及图片底部品牌条的底色。
 *
 * 品牌色是收款方身份的固定标识（微信绿 / 支付宝蓝），不随主题变化，所以直接写死，
 * 不走 colorScheme。
 */
@Immutable
internal data class DonateChannel(
    @StringRes val labelRes: Int,
    @DrawableRes val imageRes: Int,
    @DrawableRes val logoRes: Int,
    val fileName: String,
    val brandColor: Color,
)

private val WechatGreen = Color(0xFF07C160)
private val AlipayBlue = Color(0xFF1677FF)

/** 仓库地址：认准收款人卡片里的可点击链接。 */
internal const val donateRepoUrl = "https://github.com/yufeng-liang/TsukiSU"

/** 打赏页的两档收款码，顺序即默认显示顺序。 */
internal val donateChannels = listOf(
    DonateChannel(
        labelRes = R.string.donate_channel_wechat,
        imageRes = R.drawable.donate_wechat,
        logoRes = R.drawable.ic_wechat_logo,
        fileName = "sukisu-donate-wechat",
        brandColor = WechatGreen,
    ),
    DonateChannel(
        labelRes = R.string.donate_channel_alipay,
        imageRes = R.drawable.donate_alipay,
        logoRes = R.drawable.ic_alipay_logo,
        fileName = "sukisu-donate-alipay",
        brandColor = AlipayBlue,
    ),
)

/**
 * 支持开发者（打赏）页。
 *
 * 两套 UI 主题各写一份，分派方式与关于页（AboutScreen）一致。
 */
@Composable
fun DonateScreen() {
    val navigator = LocalNavigator.current
    val onBack: () -> Unit = { navigator.pop() }
    when (LocalUiMode.current) {
        UiMode.Miuix -> DonateMiuix(onBack = onBack)
        UiMode.Material -> DonateMaterial(onBack = onBack)
    }
}