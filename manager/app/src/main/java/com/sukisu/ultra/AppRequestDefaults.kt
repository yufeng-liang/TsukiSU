package com.sukisu.ultra

import okhttp3.Request

/**
 * 给没有显式声明请求头的调用补默认值。
 *
 * 只用 `header(...) == null` 兜底，不覆盖调用方自己设置的值：例如酷安图床必须使用移动端 UA，
 * 头像/GitHub 接口也会各自指定 UA；OkHttp 的 header 名匹配不区分大小写。
 */
internal fun Request.withDefaultHeaders(defaultUserAgent: String, acceptLanguage: String): Request {
    val builder = newBuilder()
    if (header("Accept-Language") == null) {
        builder.header("Accept-Language", acceptLanguage)
    }
    if (header("User-Agent") == null) {
        builder.header("User-Agent", defaultUserAgent)
    }
    return builder.build()
}