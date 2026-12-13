package com.sukisu.ultra.ai.local

/**
 * 酷安接口与网络层的统一异常，错误分类对齐 Python 版 coolapk-mcp 的 CoolapkError。
 *
 * kind 取值：
 * api 服务端业务错误；captcha 图形验证码风控；risk 频率或风控拦截（登录态通常仍有效）；
 * network 连接失败或超时；transient 5xx 与 429 这类可重试错误；http 其余状态码错误；
 * parse 响应不是合法 JSON；auth_expired 登录态失效；config 本机配置或资源缺失。
 *
 * 提醒：注释里不要出现连续的斜杠加星号，Kotlin 块注释可嵌套，会吞掉后面大段代码。
 */
internal class CoolapkException(
    message: String,
    val kind: String,
    val errorCode: Int = -1,
    val retryAfter: Float? = null,
    /** 易盾挑战：非空表示这次失败能靠一次人机验证恢复，不要把它当成「去重新登录」 */
    val challenge: CoolapkCaptchaChallenge? = null,
    /** 显式指定的下一步动作，覆盖按 kind 推出来的通用建议 */
    val nextAction: String? = null,
) : Exception(message) {

    /** 是否值得原样重试：只有网络抖动与临时性服务端错误为 true */
    val retryable: Boolean
        get() = kind == KIND_NETWORK || kind == KIND_TRANSIENT

    /** 是否需要用户重新导入登录态 */
    val needsRelogin: Boolean
        get() = kind == KIND_AUTH_EXPIRED

    companion object {
        const val KIND_API = "api"
        const val KIND_CAPTCHA = "captcha"
        const val KIND_RISK = "risk"
        const val KIND_NETWORK = "network"
        const val KIND_TRANSIENT = "transient"
        const val KIND_HTTP = "http"
        const val KIND_PARSE = "parse"
        const val KIND_AUTH_EXPIRED = "auth_expired"
        const val KIND_CONFIG = "config"

        const val AUTH_EXPIRED_MESSAGE = "登录态已失效，请重新导入酷安登录信息"
    }
}
