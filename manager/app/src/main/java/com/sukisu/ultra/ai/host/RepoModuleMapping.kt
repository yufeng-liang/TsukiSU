package com.sukisu.ultra.ai.host

import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.ui.screen.modulerepo.AuthorArg
import com.sukisu.ultra.ui.screen.modulerepo.RepoModuleArg
import com.sukisu.ultra.ui.screen.modulerepo.autoCheckArg
import com.sukisu.ultra.ui.screen.modulerepo.repoModuleReleases

/**
 * 模块索引条目 → 模块详情页参数。
 *
 * 模块仓库页与 AI 刷入工具共用这一份映射：仓库页靠它打开详情页，AI 靠它把索引条目变回
 * 能解析 zip 地址的请求。两处字段必须一致，否则作者、来源与下载地址会对不上。
 */
internal fun RepoModule.toRepoModuleArg(): RepoModuleArg = RepoModuleArg(
    moduleId = moduleId,
    moduleName = moduleName,
    summary = summary,
    authors = authors,
    authorsList = authorList.map { AuthorArg(it.name, it.link) },
    latestRelease = latestRelease,
    latestReleaseTime = latestReleaseTime,
    latestVersionCode = latestVersionCode,
    latestPrerelease = latestPrerelease,
    releases = repoModuleReleases(this),
    sourceId = sourceId,
    sourceName = sourceName,
    source = source,
    uploader = uploader,
    coolapkUid = coolapkUid,
    submittedAt = submittedAt,
    // 作者主页跟着模块走，AI 打开的详情页也要能看到，别只在这里丢掉。
    authorCoolapkUrl = authorCoolapkUrl,
    authorGithubUrl = authorGithubUrl,
    alternateSourceNames = alternateSourceNames,
    autoCheck = autoCheckArg(),
    readmeUrl = mmrl?.readmeUrl,
    webUrl = mmrl?.supportUrl,
    registryBaseUrl = registry?.baseUrl,
    registryDetailUrl = registry?.detailUrl,
)
