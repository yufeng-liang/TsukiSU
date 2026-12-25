package com.sukisu.ultra.data.model

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder

/**
 * 源码仓库地址的归一化：只认 GitHub 的 `<owner>/<repo>` 两段路径。
 *
 * 归一化的结果是服务端与网页端共用的那一种写法（`https://github.com/<owner>/<repo>`），
 * 这样 App 本地能过的输入，服务端一定也能过；反过来 App 不认的形状，提交前就在本地
 * 拦住，不用白传一整包再收一个 400。
 *
 * 刻意不接受的：query、fragment、端口、userinfo、多段路径（`/tree/main` 那种让人
 * 一眼以为是仓库、实际指向某个子目录的地址）、以及非 github.com 的域名。后者的判定
 * 用精确相等而不是 `endsWith`——`evil-github.com` 这类冒名域名必须拒掉。
 */
object GitHubRepoAddress {

    private const val HOST = "github.com"

    /** GitHub 的用户名（同时用于组织名）：字母数字与连字符，不以连字符开头或结尾。 */
    private val OWNER_RE = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$")

    /** 仓库名：字母数字、点、下划线、连字符，最长 100。 */
    private val REPO_RE = Regex("^[A-Za-z0-9._-]{1,100}$")

    /**
     * 把用户输入（或索引里的 `repoUrl`）归一化成 `https://github.com/<owner>/<repo>`。
     *
     * 接受：完整 https/http 地址、省略协议的 `github.com/o/r`、结尾多一个 `/`、仓库名
     * 带 `.git` 后缀；owner/repo 的大小写保留原样——GitHub 的路径虽然大小写不敏感，
     * 但换大小写会让人对不上仓库页地址。
     *
     * 返回 null 表示这不是一个可用的 GitHub 仓库地址。
     */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val candidate = when {
            text.startsWith("https://") || text.startsWith("http://") -> text
            // 省略协议时补 https 再判，和出处那一栏同一条规则。
            !text.contains("://") -> "https://$text"
            else -> return null
        }
        val url = candidate.toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        // 端口只允许协议默认值：仓库地址没有端口的语义。
        val defaultPort = if (url.scheme == "https") 443 else 80
        if (url.port != defaultPort) return null
        val host = url.host.lowercase()
        if (host != HOST) return null

        val segments = url.pathSegments.filter { it.isNotEmpty() }
        if (segments.size != 2) return null
        val owner = segments[0]
        val repo = segments[1].removeSuffix(".git")
        if (repo.isEmpty() || repo == "." || repo == "..") return null
        if (!OWNER_RE.matches(owner) || !REPO_RE.matches(repo)) return null
        return "https://$HOST/$owner/$repo"
    }

    /** 归一化后的 `owner/repo`，用在「比较两次输入是不是同一个仓库」这种地方。 */
    fun ownerRepo(raw: String): String? = normalize(raw)?.removePrefix("https://$HOST/")

    // ---- 从模块的「更新地址」（module.prop 的 updateJson）推断源码仓库 ----
    //
    // 与网页端 `public/scripts/api.js` 的 `repoUrlFromUpdateJson` 保持同一套规则：
    // 纯字符串解析、不发请求，只认能明确看出 GitHub owner/repo 的地址（直链、仓库子路径、
    // GitHub API、jsDelivr/statically/githack 等镜像，以及把原地址整段嵌进路径/参数的加速站）。

    private val RAW_UPDATE_HOSTS = setOf(
        "raw.githubusercontent.com",
        "raw.github.com",
        "raw.gitmirror.com",
        "raw.githack.com",
        "rawcdn.githack.com",
        "raw.kkgithub.com",
    )

    private val GITHUB_UPDATE_HOSTS = setOf(
        "github.com", "www.github.com", "github.kkgithub.com",
        // 直接镜像：把 github.com 整体换了域名，路径形状与主站一致
        "kkgithub.com", "hub.fastgit.xyz", "github.com.cnpmjs.org", "bgithub.xyz",
    )

    /** `github.com/<owner>/<repo>/<sub>/...` 里能对应仓库文件的子路径。 */
    private val GH_UPDATE_SUBPATHS = setOf(
        "raw", "releases", "blob", "tree", "archive", "tags", "commits", "actions", "refs",
    )

    private val CDN_UPDATE_HOSTS = setOf(
        "jsdelivr.net",
        "jsd.onmicrosoft.cn",
        "cdn.statically.io",
        "statically.io",
        "gitcdn.link",
    )

    /** GitHub 保留路径，不能当作 owner（沿用网页端同一份名单）。 */
    private val RESERVED_OWNERS = setOf(
        "settings", "notifications", "features", "marketplace", "sponsors", "explore", "topics",
        "search", "apps", "collections", "events", "pricing", "enterprise", "security", "codespaces",
        "organizations", "orgs", "users", "account", "login", "join", "signup", "new", "issues",
        "pulls", "dashboard", "home", "about", "contact", "readme", "site", "mobile", "team",
    )

    private val EMBEDDED_URL_RE = Regex("https?://", RegexOption.IGNORE_CASE)

    /**
     * 从模块的更新地址推断源码仓库，返回归一化后的 `https://github.com/<owner>/<repo>`；
     * 看不出来源仓库时返回 null（非 GitHub 域名、非 https、路径里没有仓库等，绝不猜）。
     */
    fun fromUpdateJson(raw: String): String? = repoFromUpdateUrl(raw, 0)

    private fun isKnownUpdateHost(host: String): Boolean {
        val h = host.lowercase()
        return h in RAW_UPDATE_HOSTS ||
            h in GITHUB_UPDATE_HOSTS ||
            h in CDN_UPDATE_HOSTS ||
            h == "api.github.com" ||
            h.endsWith(".jsdelivr.net")
    }

    private fun repoFromUpdateUrl(raw: String, depth: Int): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val url = text.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https") return null
        // 与 normalize 同一口径：userinfo 与非标端口不属于仓库地址，拒绝推断
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.port != 443) return null
        val host = url.host.lowercase()
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        val owner: String
        val repo: String
        when {
            host in RAW_UPDATE_HOSTS -> {
                // /<owner>/<repo>/<ref>/<file...>；至少要有 owner、repo、ref 三段
                if (segments.size < 3) return null
                owner = segments[0]
                repo = segments[1]
            }

            host in GITHUB_UPDATE_HOSTS -> {
                if (segments.size < 2) return null
                if (segments[0].lowercase() in RESERVED_OWNERS) return null
                val sub = if (segments.size == 2) "" else segments[2].lowercase()
                if (sub.isNotEmpty() && sub !in GH_UPDATE_SUBPATHS) return null
                owner = segments[0]
                repo = segments[1]
            }

            host == "api.github.com" -> {
                // /repos/<owner>/<repo>/...
                if (segments.size < 3 || segments[0].lowercase() != "repos") return null
                owner = segments[1]
                repo = segments[2]
            }

            host == "jsdelivr.net" || host.endsWith(".jsdelivr.net") || host == "jsd.onmicrosoft.cn" -> {
                // /gh/<owner>/<repo>@<ref>/...
                if (segments.size < 3 || segments[0].lowercase() != "gh") return null
                owner = segments[1]
                repo = segments[2].substringBefore("@")
            }

            host == "cdn.statically.io" || host == "statically.io" -> {
                // /gh/<owner>/<repo>/<ref>/...
                if (segments.size < 3 || segments[0].lowercase() != "gh") return null
                owner = segments[1]
                repo = segments[2].substringBefore("@")
            }

            host == "gitcdn.link" -> {
                // /repo/<owner>/<repo>/<branch>/...
                if (segments.size < 3 || segments[0].lowercase() != "repo") return null
                owner = segments[1]
                repo = segments[2]
            }

            else -> {
                if (depth < 2) {
                    // ① 加速镜像把原地址整段塞进路径或查询参数
                    //    （https://ghproxy.net/https://raw.githubusercontent.com/...）
                    val embedded = embeddedUpdateUrl(url)
                    if (embedded != null) {
                        repoFromUpdateUrl(embedded, depth + 1)?.let { return it }
                    }
                    // ② 镜像省略协议，直接把 GitHub 主机名放在路径第一段
                    //    （https://gh-proxy.com/raw.githubusercontent.com/...）
                    val decodedPath = decodeUrlSafe(url.encodedPath).trimStart('/')
                    val segs = decodedPath.split('/').filter { it.isNotEmpty() }
                    if (segs.size >= 3 && isKnownUpdateHost(segs[0])) {
                        repoFromUpdateUrl("https://${segs.joinToString("/")}", depth + 1)?.let { return it }
                    }
                }
                return null
            }
        }
        return normalize("https://github.com/$owner/$repo")
    }

    private fun decodeUrlSafe(s: String): String =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    /** 取外层协议之后第一个 `http(s)://` 起头的内嵌地址。 */
    // 这类「前缀代理」（如 gh.llkk.cc、ghproxy.net）自身路径不带 owner/repo，外层主机名
    // 不在上面任何一张直连主机集合里，统一靠内嵌地址兜底认出后面的 GitHub 原地址。
    private fun embeddedUpdateUrl(url: HttpUrl): String? {
        val href = decodeUrlSafe(url.toString())
        val start = href.indexOf("://") + 3
        if (start < 3) return null
        val match = EMBEDDED_URL_RE.find(href, start) ?: return null
        return href.substring(match.range.first)
    }
}
