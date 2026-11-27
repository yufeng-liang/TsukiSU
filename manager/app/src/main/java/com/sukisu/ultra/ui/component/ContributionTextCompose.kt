package com.sukisu.ultra.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.sukisu.ultra.ui.util.ContributionText

/**
 * 组合期把 [ContributionText] 渲染成当前语言的一句话。
 *
 * 为什么不用 `stringResource`：它只能收编译期常量，而这里连 id 都是运行期才知道的
 * （取决于走到提交的哪一步、服务端回了什么）。所以直接走 `Context.getString`；
 * [remember] 以文案对象为键，重组时不会重复格式化。
 */
@Composable
fun ContributionText.rendered(): String {
    val context = LocalContext.current
    return remember(this) { render(context) }
}
