package com.sukisu.ultra.ai

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.api.AiNavigationTarget

// 置顶时用户消息最多露出这么高（从消息底部往上算），再长的话上面的部分滚到标题栏上面去
private val AnchorPeekHeight = 120.dp

// requestScrollToItem 越界下标会被夹到列表末尾，加一点余量比先算 total-1 更稳
private const val TailOvershoot = 10

/**
 * 「发送后滚动」两种模式共用的一套滚动状态机，Material 与 miuix 两套聊天页都只用这一份，不再各写一遍。
 *
 * - [followReply] 为 true（跟随回复）：发送后滚到底部，之后只要列表停在底部就跟着新内容走；
 * - [followReply] 为 false（置顶我的消息）：发送后把这一轮的用户消息滚到列表顶部，回复在它下面往下长，
 *   列表不跟着滚；用户消息比 [AnchorPeekHeight] 高时只露出底部一截，屏幕留给回复。
 *
 * 置顶时用户消息下面的内容不够一屏，会在最后一条消息下方补上空白，用户消息才能停在顶部；
 * 回复变长时空白同步变短，总高度不变，列表也就不会动。
 *
 * 切换模式靠重建实例完成（`remember(mode) { AiChatScrollAnchorState(...) }`），
 * 这样「置顶」留下的状态不会漏到「跟随回复」里。
 */
@Stable
internal class AiChatScrollAnchorState(val followReply: Boolean) {
    /** 置顶的列表项 key（用户消息在时间线里的 key），null 表示跟随末尾 */
    var nodeKey: String? by mutableStateOf(null)
        private set

    /** 每次要求滚动时加一，列表据此滚过去 */
    internal var scrollRequest by mutableIntStateOf(0)

    /** 置顶后一直把锚点按在顶部，直到用户自己滚动 */
    internal var pinned = false

    /** 正在由代码自己滚动，用来区分「用户拖动」和「我们按回去」 */
    internal var selfScrolling = false

    /** 从要求置顶/回到末尾到程序化滚动真正落位之间 */
    internal var scrollPending = false

    /** 置顶消息本身的高度（px），还没量到时是 0 */
    internal var anchorMessageHeight by mutableIntStateOf(0)

    /** 最后一条时间线消息被置顶补齐撑出的空白高度（px），由 [aiChatAnchorMinHeight] 在测量时回写 */
    internal var lastNodeFillerHeight by mutableIntStateOf(0)

    /** 当前视口下方是否还有真实消息/建议内容（不把置顶补齐的空白算进去） */
    internal var hasContentBelow by mutableStateOf(false)

    /**
     * 用户是否还想停在末尾。
     * 内容变长不算离开末尾（下一帧就会被贴回去），只有用户自己往上滑才会变成 false。
     */
    var atBottom by mutableStateOf(true)
        private set

    /** 下一次滚到底部是否用动画（点「回到底部」按钮时为 true，发送时直接到位） */
    internal var animateToTail = false

    /**
     * 键盘高度变化 [delta] 时列表能不能跟着滚，对齐 RikkaHub 的 `allowsImeScroll`。
     *
     * - 发送/回到底部正在程序化滚动（[scrollPending]）时不跟随：发送时键盘正在收起，
     *   跟着往回滚会打断滚到锚点的动画，甚至让消息停在半路；
     * - 已置顶时收起键盘（delta < 0）也不回滚，避免把锚点挤下去；弹出键盘照常上滚，
     *   让末尾露在键盘上面；
     * - 跟随模式下用户已经往上滑看历史（[atBottom] 为 false）时不跟着键盘滚动，
     *   否则每次弹出/收起键盘阅读位置都会跳一个键盘高度。
     */
    internal fun allowsImeScroll(delta: Int): Boolean = when {
        scrollPending -> false
        pinned -> delta > 0
        else -> atBottom
    }

    /** 回到末尾并恢复跟随：点「回到底部」按钮、弹出需要确认的卡片时调用 */
    fun resetToTail(animate: Boolean = false) {
        nodeKey = null
        pinned = false
        // 标记程序化滚动进行中：atBottom 提前置 true 用来立刻隐藏按钮，
        // 但不能让下面的「跟随末尾」分支抢在动画前直接把列表瞬移到底部。
        scrollPending = true
        atBottom = true
        animateToTail = animate
        scrollRequest++
    }

    /**
     * 发送开始时调用：置顶模式把 [lastUserKey] 这条用户消息按到顶部，跟随模式滚到底部。
     * 队列里排队的消息续发、重新生成都走这里，所以都能正确落位。
     */
    internal fun onSendStarted(lastUserKey: String?) {
        animateToTail = false
        // 无论跟随还是置顶，发送后都要由代码自己落到新位置，先恢复跟随态，避免旧的上滑状态让按钮残留。
        atBottom = true
        if (followReply) {
            // 和置顶模式一样在落位前标记 scrollPending：发送会收起键盘，
            // 期间不能让键盘高度变化带着列表滚动，否则会抢在「回到底部」之前把列表拉走。
            pinned = false
            scrollPending = true
            scrollRequest++
            return
        }
        if (lastUserKey == null) return
        // 同一条消息再次置顶时尺寸回调不会再来，保留之前量到的高度
        if (lastUserKey != nodeKey) anchorMessageHeight = 0
        nodeKey = lastUserKey
        pinned = false
        scrollPending = true
        scrollRequest++
    }

    internal fun updateAtBottom(value: Boolean) {
        atBottom = value
    }
}

/** 加在置顶的那条用户消息本身上，量出它有多高 */
internal fun Modifier.aiChatAnchorMessage(state: AiChatScrollAnchorState): Modifier =
    onSizeChanged { state.anchorMessageHeight = it.height }

/**
 * 流式输出期间「立刻贴底」的入口。
 *
 * 正文逐字显示时，每吐出一段文字都可能让当前这一轮多折出一行。只靠 layoutInfo 的 snapshotFlow
 * 跟随贴底，要等这一帧布局和绘制结束、下一帧才补滚动：期间新文字已经先多伸出一行，底部静止的
 * 图片因此被顶下去再弹回来，连续换行时就表现为图片一直抖动闪烁。
 *
 * 聊天页把这个能力通过 CompositionLocal 交给流式正文：正文写下一个可见长度的同一帧（仍在测量前）
 * 调用 requestScrollToItem，让 LazyColumn 同步重新测量并把滚动位置落到末尾，文字和滚动同帧生效，
 * 就不会再有中间那一帧的错位。不在跟随末尾（用户上滑或置顶模式）时调用为空操作。
 */
internal val LocalAiChatTailPinner = staticCompositionLocalOf<(() -> Unit)?> { null }

/** 立刻把列表钉回末尾；只在「跟随回复且仍停在底部」时生效。 */
internal fun AiChatScrollAnchorState.pinTailNow(listState: LazyListState) {
    // 用户正在拖动/惯性滑动，或「回到底部」动画还没结束时不抢滚动，等手势落定后再由跟随逻辑接手。
    if (!atBottom || nodeKey != null || listState.isScrollInProgress) return
    val total = listState.layoutInfo.totalItemsCount
    if (total > 0) listState.requestScrollToItem(total - 1 + TailOvershoot)
}

/**
 * 单条消息影响列表项数量/高度的结构性字段。
 *
 * 用结构化 data class 逐字段比较，而不是把各字段折成一个乘性哈希 Int：
 * 31 倍增哈希在不同字段排列下会撞出同一个 Int，键相等却代表结构不同，
 * 这里直接比较每个字段，不存在哈希碰撞，字段不同就一定不相等。
 *
 * 字段只覆盖「会改变列表项数量/高度」的结构信息；高频变化的 content 与 reasoning 故意不含——
 * 正文由 Markdown 文档换新时贴底，展开的思考区由思考区自己贴底，加进去会每 50ms 触发整表重测。
 */
internal data class MessageLayoutKey(
    val id: String,
    val role: AiMessageRole,
    val streaming: Boolean,
    val stopped: Boolean,
    val images: List<AiImage>,
    val files: List<AiFileAttachment>,
    val imagePath: String?,
    val imagePaths: List<String>,
    val toolName: String?,
    val toolArguments: String,
    val navigation: AiNavigationTarget?,
    val navigationTitle: String?,
    val cardPlacement: AiCardPlacement,
    val capability: AiCapability?,
    val flashId: String?,
    val hasFlashSnapshot: Boolean,
    val usage: AiUsage?,
    val roundUsage: AiUsage?,
    val reasoningMs: Long,
    val generationMs: Long,
    val turnStreamMs: Long,
)

/**
 * 页面层「同帧贴底」的触发指纹：一条消息对应一个 [MessageLayoutKey]，整条列表是顺序的
 * [MessageLayoutKey] 列表。data class 自带按字段的结构性相等比较，与顺序无关地逐字段对齐，
 * 不同字段不会被乘性哈希压成同一个 Int（无碰撞）。
 *
 * 只包含会改变列表项数量/高度、但不由逐字正文或展开的思考区自己负责的结构字段
 * （消息增删、工具状态、工具图片/卡片出现等）。助手 content 与 reasoning 每几十毫秒增长，
 * 分别由 Markdown 文档渲染更新时和展开的思考区调用 [LocalAiChatTailPinner] 负责同帧贴底；
 * 这里故意不包含这些高频文本字段，避免页面层跟着 50ms 状态刷新重复触发整表重测。
 */
internal data class AiStreamingLayoutKey(val messages: List<MessageLayoutKey>) {
    // 列表绝大多数元素还是同一个对象（流式只换最后一条消息），先用引用相等短路，
    // 避免每次 50ms 的结构比较都逐字段走一遍整段历史。
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AiStreamingLayoutKey) return false
        val left = messages
        val right = other.messages
        if (left.size != right.size) return false
        for (i in left.indices) {
            val a = left[i]
            val b = right[i]
            if (a !== b && a != b) return false
        }
        return true
    }

    override fun hashCode(): Int = messages.hashCode()
}

private fun AiChatMessage.toLayoutKey(): MessageLayoutKey = MessageLayoutKey(
    id = id,
    role = role,
    streaming = streaming,
    stopped = stopped,
    images = images,
    files = files,
    imagePath = imagePath,
    imagePaths = imagePaths,
    toolName = toolName,
    toolArguments = toolArguments,
    navigation = navigation,
    navigationTitle = navigationTitle,
    cardPlacement = cardPlacement,
    capability = capability,
    flashId = flashId,
    hasFlashSnapshot = flashSnapshot != null,
    usage = usage,
    roundUsage = roundUsage,
    reasoningMs = reasoningMs,
    generationMs = generationMs,
    turnStreamMs = turnStreamMs,
)

/**
 * 每条消息实例的结构化布局键只算一次。
 *
 * 流式期间页面每 50ms 调一次 [aiStreamingLayoutKey]，而历史消息对象全程没变；
 * 按实例（identity）记住上次算出的键，每次刷新只给新消息建键，不再给整段历史重新分配对象。
 * 消息不可变（变化时换新实例），所以按实例缓存不会拿到过期字段。
 */
private object AiMessageLayoutKeyMemo {
    private const val MAX_ENTRIES = 512
    private val entries = java.util.IdentityHashMap<AiChatMessage, MessageLayoutKey>()

    @Synchronized
    fun getOrCreate(message: AiChatMessage): MessageLayoutKey {
        entries[message]?.let { return it }
        if (entries.size >= MAX_ENTRIES) entries.clear()
        return message.toLayoutKey().also { entries[message] = it }
    }
}

/** 把整段消息列表折成结构化布局键；返回类型可直接作为 `remember` / `LaunchedEffect` 的 key 比较。 */
internal fun List<AiChatMessage>.aiStreamingLayoutKey(): AiStreamingLayoutKey =
    AiStreamingLayoutKey(messages = map { AiMessageLayoutKeyMemo.getOrCreate(it) })

/**
 * 处理置顶滚动与底部跟随，返回最后一条消息应有的最小高度（px），用 [Modifier.aiChatAnchorMinHeight] 加到最后一条消息上。
 *
 * @param listState 聊天列表的滚动状态
 * @param entryKeys 时间线每一项的 key，顺序与列表里的消息项一致
 * @param listOffset 时间线第一项在列表里的下标（前面可能还有一张设置卡片）
 * @param bottomKey 列表最后那个占位项（底部留白）的 key
 * @param lastUserKey 当前最后一条用户消息的 key，发送开始时置顶它
 * @param isSending 是否正在发送，用来抓发送开始的那一刻
 */
@Composable
internal fun AiChatScrollAnchorState.rememberAnchorMinHeight(
    listState: LazyListState,
    entryKeys: List<String>,
    listOffset: Int,
    bottomKey: Any,
    lastUserKey: String?,
    isSending: Boolean,
): IntState {
    val minHeight = remember { mutableIntStateOf(0) }
    // 键盘高度变化时按差值滚动列表（与 RikkaHub 的 ImeLazyListAutoScroller 对齐），
    // 列表自身同时挂 imePadding 让出键盘区域，这样末尾才能停在输入区上方而不是被键盘盖住。
    ImeLazyListAutoScroller(lazyListState = listState, canScroll = { delta -> allowsImeScroll(delta) })
    val currentKeys by rememberUpdatedState(entryKeys)
    val currentOffset by rememberUpdatedState(listOffset)
    val anchorIndex by remember {
        derivedStateOf {
            val key = nodeKey ?: return@derivedStateOf -1
            val index = currentKeys.indexOfFirst { it == key }
            if (index < 0) -1 else index + currentOffset
        }
    }
    val lastNodeIndex by remember { derivedStateOf { currentKeys.lastIndex + currentOffset } }
    val peekPx = with(LocalDensity.current) { AnchorPeekHeight.roundToPx() }
    val currentPeekPx by rememberUpdatedState(peekPx)
    // 锚点 item 停在顶部时的滚动偏移：消息超过露出高度的部分滚到上面去
    fun anchorOffset(): Int = (anchorMessageHeight - currentPeekPx).coerceAtLeast(0)

    // 进会话先贴到底部；空会话（欢迎页）没有历史可贴，自动滚到底会把顶部「配置提供商」卡片
    // 顶进悬浮标题栏下面（小窗 / 矮窗口内容刚好超过一屏时尤为明显）。
    LaunchedEffect(Unit) {
        if (entryKeys.isNotEmpty()) scrollRequest++
    }

    // 发送一开始就按「这一轮最后一条用户消息」落位：队列续发、重新生成都走这条通道
    LaunchedEffect(isSending, lastUserKey) {
        if (isSending) onSendStarted(lastUserKey)
    }

    // 只在用户自己往上滑时松开末尾/锚点；内容变长不算离开末尾
    LaunchedEffect(listState) {
        snapshotFlow {
            ScrollSignal(
                scrolling = listState.isScrollInProgress,
                canScrollForward = listState.canScrollForward,
                itemCount = listState.layoutInfo.totalItemsCount,
            )
        }.collect { signal ->
            when {
                signal.itemCount == 0 -> updateAtBottom(true)
                !signal.canScrollForward -> updateAtBottom(true)
                signal.scrolling && !selfScrolling -> {
                    updateAtBottom(false)
                    pinned = false
                }
            }
        }
    }

    LaunchedEffect(scrollRequest) {
        if (scrollRequest == 0) return@LaunchedEffect
        val request = scrollRequest
        try {
            // 等新消息排进列表、空白按新锚点算好，不然内容不够长滚不到顶
            withFrameNanos { }
            withFrameNanos { }
            val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            if (followReply || nodeKey == null) {
                // 回到底部的动画期间同样要拦住 snapshotFlow，不然刚隐藏的按钮会被动画中途的滚动信号重新点亮。
                selfScrolling = true
                try {
                    if (animateToTail) listState.animateScrollToItem(lastIndex) else listState.requestScrollToItem(lastIndex + TailOvershoot)
                } finally {
                    selfScrolling = false
                    // 动画被用户拖动打断时，滚动信号可能早就处于 scrolling=true 不会再发一次，这里主动恢复「已离开底部」。
                    if (animateToTail && listState.isScrollInProgress) {
                        updateAtBottom(false)
                        pinned = false
                    }
                }
                return@LaunchedEffect
            }
            val index = anchorIndex
            if (index < 0) return@LaunchedEffect
            selfScrolling = true
            try {
                listState.animateScrollToItem(index, anchorOffset())
                // 锚点原本不在屏幕上时还没量到高度，滚到以后再按量出来的高度补一段
                withFrameNanos { }
                val offset = anchorOffset()
                if (listState.firstVisibleItemIndex != index || listState.firstVisibleItemScrollOffset != offset) {
                    listState.animateScrollToItem(index, offset)
                }
            } finally {
                selfScrolling = false
                if (listState.isScrollInProgress) {
                    updateAtBottom(false)
                    pinned = false
                }
            }
            // 滚动途中空白还在变，落点差一点的话下面会校正
            pinned = true
        } finally {
            // 连续触发滚动（例如刚点回到底部又立刻发送）时，旧协程被取消后的 finally
            // 不能把新一次请求的 pending / 动画标记清掉。
            if (scrollRequest == request) {
                scrollPending = false
                animateToTail = false
            }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { AnchorLayout(listState.layoutInfo, anchorIndex, lastNodeIndex, anchorOffset()) }
            .collect { layout ->
                val (info, index, lastIndex, offset) = layout
                if (index < 0 || lastIndex < index) {
                    minHeight.intValue = 0
                } else {
                    info.lastNodeMinHeight(index, lastIndex, bottomKey, offset)?.let { minHeight.intValue = it }
                }
                // 「回到底部」只在下方确实藏着消息/建议内容时才出现；置顶模式在短回复下方补的空白不算内容。
                val contentBelow = currentKeys.isNotEmpty() && info.hasContentBelowViewport(lastIndex, lastNodeFillerHeight)
                if (hasContentBelow != contentBelow) hasContentBelow = contentBelow
                if (currentKeys.isEmpty() && lastNodeFillerHeight != 0) lastNodeFillerHeight = 0
                // 跟随末尾：列表原本就停在底部，内容一变长就继续贴底（流式输出靠这一句）。
                // 判据必须用「下面还有没滚到的内容」（canScrollForward），不能用「最后一项是否露头」：
                // 列表末尾有一个 4dp 占位项，它一露头下标就等于最后一项，判据立刻失效；
                // 而复制/分享操作行是流式结束后才出现的，这一项长高时下标不变，于是永远补不上最后那一段，
                // 表现就是「跟随了一会儿，回复结束时停在离底差一个按钮行的地方」。
                if (currentKeys.isNotEmpty() && atBottom && nodeKey == null && !scrollPending && listState.canScrollForward) {
                    val total = info.totalItemsCount
                    if (total > 0) listState.requestScrollToItem(total - 1 + TailOvershoot)
                }
                // 回复以外的内容变短（生成结束去掉加载行等）时列表会往回滚让末尾贴底，锚点被挤下去，这里按回原位。
                // 用户消息长出操作按钮、键盘弹起把视口压矮时也在这里按回去，让消息底部不动。
                if (pinned && index >= 0 && !listState.isScrollInProgress) {
                    val anchorItem = info.visibleItemsInfo.firstOrNull { it.index == index }
                    val bottomVisible = info.visibleItemsInfo.any { it.key == bottomKey }
                    if (anchorItem != null && bottomVisible && anchorItem.offset != -offset) {
                        listState.requestScrollToItem(index, offset)
                    }
                }
            }
    }

    return minHeight
}

/**
 * 键盘高度变化时按差值滚动列表，对齐 RikkaHub `ImeAutoScroller.ImeLazyListAutoScroller`。
 *
 * 列表挂了 `imePadding()` 让出键盘后，视口底部被键盘顶上去，若当前停在末尾，
 * 需要把滚动位置补上这块差值，末尾内容才会露在输入框上方而不是被键盘盖住。
 * 和 RikkaHub 相比这里每次高度变化都更新基准值（包括归零），避免收起键盘后
 * 基准停在旧高度、下次弹出同样高度的键盘时差值算成 0 而不滚动。
 */
@Composable
internal fun ImeLazyListAutoScroller(
    lazyListState: LazyListState,
    canScroll: (delta: Int) -> Boolean = { true },
) {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    var imeHeight by remember { mutableIntStateOf(0) }
    val currentCanScroll by rememberUpdatedState(canScroll)
    LaunchedEffect(lazyListState, density) {
        snapshotFlow { ime.getBottom(density) }.collect { keyboardHeight ->
            val delta = keyboardHeight - imeHeight
            imeHeight = keyboardHeight
            if (delta != 0 && currentCanScroll(delta)) {
                lazyListState.scrollBy(delta.toFloat())
            }
        }
    }
}

private data class ScrollSignal(
    val scrolling: Boolean,
    val canScrollForward: Boolean,
    val itemCount: Int,
)

private data class AnchorLayout(
    val info: LazyListLayoutInfo,
    val anchorIndex: Int,
    val lastNodeIndex: Int,
    val anchorOffset: Int,
)

/** 最后一条消息至少有 [minHeight] 高，多出来的空白在消息下方 */
internal fun Modifier.aiChatAnchorMinHeight(
    minHeight: IntState,
    state: AiChatScrollAnchorState? = null,
): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val height = maxOf(placeable.height, minHeight.intValue).coerceIn(constraints.minHeight, constraints.maxHeight)
    if (state != null) {
        val filler = (height - placeable.height).coerceAtLeast(0)
        if (state.lastNodeFillerHeight != filler) state.lastNodeFillerHeight = filler
    }
    layout(placeable.width, height) { placeable.place(0, 0) }
}

/**
 * 视口下方是否还有真实内容（最后一条消息正文或追问建议），不把置顶补齐的空白算进去。
 *
 * 列表最后一项固定是 4dp 的 bottom 占位项，所以倒数第二项就是最后一项真实内容：
 * - 这一项已经滚到视口底部之上：下方是真实内容，算有；
 * - 这一项还没露头：只要当前可见项都排在它前面，就说明还在视口下方，算有；
 * - 这一项可见：用它的真实内容底部比较视口内容区底部；若它是最后一条时间线消息，
 *   还要减掉置顶补齐的空白高度，只看消息正文，避免滑到空白区也弹出「回到底部」。
 */
private fun LazyListLayoutInfo.hasContentBelowViewport(
    lastNodeIndex: Int,
    lastNodeFillerHeight: Int,
): Boolean {
    val lastContentIndex = totalItemsCount - 2
    if (lastContentIndex < 0) return false
    val lastContent = visibleItemsInfo.firstOrNull { it.index == lastContentIndex }
    if (lastContent == null) {
        val maxVisibleIndex = visibleItemsInfo.maxOfOrNull { it.index } ?: return false
        return maxVisibleIndex < lastContentIndex
    }
    val contentHeight = if (lastContentIndex == lastNodeIndex) {
        (lastContent.size - lastNodeFillerHeight).coerceAtLeast(0)
    } else {
        lastContent.size
    }
    val viewportContentBottom = viewportSize.height - afterContentPadding
    return lastContent.offset + contentHeight > viewportContentBottom
}

/**
 * 「回到底部」按钮的显示闸门：把 canScrollForward / atBottom / 下方是否还有内容的状态读取
 * 放在自己的组合作用域里，用户滑动时只重组按钮自己，不带着整页（含 LazyColumn）一起重组。
 *
 * 按钮放进一个 `fillMaxSize().imePadding()` 的透明容器里：容器底边会跟着键盘抬到输入区上方，
 * 按钮再相对容器底边留出输入区高度，于是键盘弹起时按钮仍停在输入区上方，不会掉进键盘区或压住发送键。
 */
@Composable
internal fun BoxScope.AiJumpDownGate(
    enabled: Boolean,
    canScrollForward: State<Boolean>,
    scrollAnchor: AiChatScrollAnchorState,
    content: @Composable BoxScope.() -> Unit,
) {
    val visible by remember(enabled, canScrollForward, scrollAnchor) {
        derivedStateOf {
            enabled && canScrollForward.value && !scrollAnchor.atBottom && scrollAnchor.hasContentBelow
        }
    }
    if (visible) {
        Box(modifier = Modifier.fillMaxSize().imePadding()) {
            content()
        }
    }
}

/**
 * 锚点停在顶部时，最后一条消息要多高才能把锚点到末尾的内容补够一屏（标题栏和输入框之间的区域）。
 * 锚点上面滚出去 [anchorOffset]，这部分也要算在里面。
 * 算不准时宁可多留一些，内容多出来没关系，少了列表就会被往回推。
 * 返回 null 表示这一帧没法判断，保持原样。
 */
private fun LazyListLayoutInfo.lastNodeMinHeight(
    anchorIndex: Int,
    lastNodeIndex: Int,
    bottomKey: Any,
    anchorOffset: Int,
): Int? {
    val items = visibleItemsInfo
    if (items.isEmpty()) return null
    val neededHeight = viewportSize.height - beforeContentPadding - afterContentPadding + anchorOffset
    // 锚点还在视口下面，先留足一屏
    if (anchorIndex > items.last().index) return neededHeight
    // 锚点滚到视口上面，或者最后一条消息在视口下面，量不到；这时下面的内容本来就超过一屏
    val anchorItem = items.firstOrNull { it.index == anchorIndex } ?: return null
    val lastItem = items.firstOrNull { it.index == lastNodeIndex } ?: return null
    val bottomItem = items.lastOrNull { it.key == bottomKey }
    // 除最后一条消息以外，锚点到末尾的内容高度；不含最后一条消息自己，所以和它补了多少空白无关
    val otherHeight = if (bottomItem != null) {
        bottomItem.offset + bottomItem.size - anchorItem.offset - lastItem.size
    } else {
        // 末尾不在视口里，只算到最后一条消息为止，少算的部分让空白偏大
        lastItem.offset - anchorItem.offset
    }
    return (neededHeight - otherHeight).coerceAtLeast(0)
}
