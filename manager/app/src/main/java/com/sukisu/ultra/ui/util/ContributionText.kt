package com.sukisu.ultra.ui.util

import android.content.Context
import androidx.annotation.StringRes

/**
 * 投稿相关文案的唯一载体。
 *
 * util 层（[ModuleContribution]、[ContributionBatch]）跑在纯 JVM 单测里，拿不到
 * `Context`；界面拿得到，却又不该认识「服务端回了哪个码」。所以这里只传「资源键 + 参数」，
 * 由界面在组合期 [render]：文案跟着设备语言走，util 层一行中文都不用留。
 *
 * 例外是 [Raw]：服务端原话、异常 message 这类外部字符串本来就只有一个语种，
 * 翻译不了也不该翻译，原样显示。
 */
sealed interface ContributionText {

    /** 按当前 `Context` 的语言渲染成一句话。 */
    fun render(context: Context): String

    /** 有没有话要说：成功时是空的，界面按自己的措辞补一句（见 [empty]）。 */
    fun isBlank(): Boolean

    /**
     * 没话就用 [fallback] 补一句。
     *
     * 成功路径在 util 层只回 [empty]，界面得按自己的场景选措辞
     * （单包「已上传」/ 多包「已上传 N 个模块」），所以这里学 `CharSequence.ifBlank`
     * 的形状，让调用点保持一行。
     */
    fun ifBlank(fallback: () -> ContributionText): ContributionText =
        if (isBlank()) fallback() else this

    /** 资源键 + 格式化参数（参数顺序与 `strings.xml` 里的 `%1$s` / `%1$d` 一致）。 */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : ContributionText {
        override fun render(context: Context): String = runCatching {
            // 参数里可以再嵌套一条 [ContributionText]（例如外层括号套一段带单位的大小）：
            // 先把嵌套的那条按同一份 Context 渲染成字符串，再交给外层资源格式化。
            val resolved = args.map { arg ->
                if (arg is ContributionText) arg.render(context) else arg
            }.toTypedArray()
            if (resolved.isEmpty()) {
                context.getString(id)
            } else {
                context.getString(id, *resolved)
            }
        }.getOrDefault("")

        /** 资源键永远有话（哪怕资源本身是空串）：界面不用再补默认句。 */
        override fun isBlank(): Boolean = false
    }

    /** 外部字符串：服务端 `error` 字段、异常 message 等，不翻译。 */
    data class Raw(val value: String) : ContributionText {
        override fun render(context: Context): String = value

        override fun isBlank(): Boolean = value.isBlank()
    }

    companion object {
        /** 没有说话：成功路径留空，由界面按自己的措辞补一句。 */
        val empty: ContributionText = Raw("")
    }
}

/** 资源键 + 参数，比直接写 `ContributionText.Res(...)` 短一点。 */
internal fun text(@StringRes id: Int, vararg args: Any): ContributionText =
    ContributionText.Res(id, args.toList())

/** 外部字符串原样显示。 */
internal fun rawText(value: String): ContributionText = ContributionText.Raw(value)
