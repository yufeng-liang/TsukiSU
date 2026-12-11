/*
 * Copyright (C) 2025 SukiSU Ultra
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.data.repository.COOLAPK_COMMUNITY_SOURCE_ID
import com.sukisu.ultra.ui.util.formatRepoTime
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * 酷安社区索引条目带的出处信息。
 *
 * 酷安那边只有一份「谁在哪个帖子贴了什么」的索引：没有 GitHub 仓库、没有星标、没有 README。
 * 所以这类模块的详情页只展示出处、上传者、提交时间，其余 GitHub 区块整块不渲染。字段都可能缺
 * （老帖子被删、上传者没填 UID），缺哪条就整行不画，不留空壳。
 */
internal data class CoolapkModuleMeta(
    val postUrl: String? = null,
    val uploaderName: String? = null,
    val coolapkUid: String? = null,
    val submittedAt: String? = null,
    /** 作者名（module.prop 里的那一位），与上传者不是同一个人。 */
    val authorName: String? = null,
    /** 作者主页，由上传者填写；空表示没填。详情页必须同时标注「未验证」。 */
    val authorCoolapkUrl: String? = null,
    val authorGithubUrl: String? = null,
    /** 上传者的酷安主页，由 UID 拼出；空表示没有可稳定跳转的 UID。 */
    val uploaderProfileUrl: String? = null,
)

/** 这条模块是不是来自酷安社区索引。 */
internal fun RepoModuleArg.isCoolapkCommunityModule(): Boolean =
    sourceId == COOLAPK_COMMUNITY_SOURCE_ID

/**
 * 把这条模块的索引字段折成详情页要的出处信息。
 *
 * 出处帖、作者酷安主页、作者 GitHub 主页三者至少有一个，才算「有东西可画」：其它仓库的索引
 * 没有这套字段，酷安索引里的老条目也可能缺——这时返回 null，详情页不画信息页，也不留空壳。
 * 只填了仓库、没贴帖子的模块仍然要画作者块：作者是谁与「出处是个帖子」是两件事，
 * 不能因为没帖子就把作者一起藏掉。昵称、UID、时间都是可选的，缺哪条由界面整行不画。
 */
internal fun RepoModuleArg.coolapkMeta(): CoolapkModuleMeta? {
    val postUrl = source.takeIf { it.isNotBlank() }
    val uploaderName = uploader.takeIf { it.isNotBlank() }
    val uploaderUid = coolapkUid.takeIf { it.isNotBlank() }
    val submittedIso = submittedAt.takeIf { it > 0L }?.let(::epochToIso)
    // MMRL 只保留单作者；优先用作者列表里的名字，老索引只有 authors 串时退回它。
    val authorName = authorsList.firstOrNull()?.name?.takeIf { it.isNotBlank() }
        ?: authors.takeIf { it.isNotBlank() }
    val authorCoolapk = authorCoolapkUrl.takeIf { it.isNotBlank() }
    val authorGithub = authorGithubUrl.takeIf { it.isNotBlank() }
    // 只要还有任何一条能展示的出处字段，就把整组信息交出去：上传者有时是唯一能对上
    // 投稿记录的人，不能因为没帖子、没作者链接就把他一起丢掉。
    if (postUrl == null && uploaderName == null && uploaderUid == null && submittedIso == null &&
        authorName == null && authorCoolapk == null && authorGithub == null
    ) return null
    return CoolapkModuleMeta(
        postUrl = postUrl,
        uploaderName = uploaderName,
        // 昵称在酷安站内不唯一，只有 UID 能稳定跳主页，所以按钮的有无看 UID。
        coolapkUid = uploaderUid,
        submittedAt = submittedIso,
        authorName = authorName,
        authorCoolapkUrl = authorCoolapk,
        authorGithubUrl = authorGithub,
        // 上传者没有单独的主页输入框；索引里只记 UID，主页地址由它拼出来。
        uploaderProfileUrl = uploaderUid?.let { "https://www.coolapk.com/u/$it" },
    )
}

/**
 * 索引里的提交时间给了 epoch 数值，但可能是毫秒也可能是秒（看生成脚本）。
 *
 * 2001 年之后的毫秒时间戳都超过 1e12，而秒级时间戳要到公元 33658 年才到这个量级，按数量级
 * 分开就够用。输出 ISO-8601，交给 [formatRepoTime] 按语言环境排版，解析侧不必再管格式。
 */
private fun epochToIso(value: Long): String {
    val millis = if (value >= 1_000_000_000_000L) value else value * 1000L
    return DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(millis))
}
