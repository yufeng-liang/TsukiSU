package com.sukisu.ultra.ai

import com.sukisu.ultra.BuildConfig
import java.util.Locale

/** 网关对一条待执行命令的判定。 */
enum class AiCommandDecision {
    /** 安全的只读探测：直接执行，不用打扰用户。 */
    READ_ONLY,

    /** 有副作用：先给用户看确认卡片。 */
    NEEDS_APPROVAL,

    /** 硬拦截：永不执行，把理由回传给模型让它换一种做法。 */
    BLOCKED,
}

/** 一条命令的判定结果与理由。 */
data class AiCommandVerdict(
    val decision: AiCommandDecision,
    /** 简短的人类可读理由，既给用户看，也回传给模型。 */
    val reason: String = "",
)

/**
 * AI 命令网关：在模型提议执行 shell 命令之后、真正落地之前做分级与拦截。
 *
 * 约定：
 * - 纯逻辑，不碰 Android / Context，可以直接在 JVM 单测里跑。
 * - 判定只「收紧」不「放宽」：被包装过的命令（`sh -c`、`su -c`、`eval`）
 *   只会因为内层命中危险规则而升级成 [AiCommandDecision.BLOCKED]，
 *   不会因为内层只读就降级成 [AiCommandDecision.READ_ONLY]。
 * - 拿不准就走 [AiCommandDecision.NEEDS_APPROVAL]，绝不猜「应该没事」。
 */
object AiCommandGate {

    /**
     * 长度上限，和 `AiCodeExecutor.MAX_COMMAND_LENGTH` 保持一致。
     * run_shell 工具自己没有别的长度保护，所以这里必须拦住：
     * 单条超长指令会一直占着 root shell。
     */
    private const val MAX_COMMAND_LENGTH = 8_000

    /** `sh -c` / `su -c` / `eval` 最多再往里看三层，防止构造出来的无限嵌套。 */
    private const val MAX_WRAPPER_DEPTH = 3

    /** 把一条命令行拆成若干子命令后分别判定；`|` 也算拆，因为管道右侧同样会执行。 */
    fun classify(command: String): AiCommandVerdict {
        if (command.isBlank()) return blocked("the command is empty")

        val segments = splitSegments(tokenizeForRule(command))
        if (segments.isEmpty()) return blocked("the command is empty")

        // 1) 危险模式优先：命中就直接硬拦截，理由要指向具体风险，
        //    这样模型才知道「不是权限不够，而是这条路本来就不允许」。
        for (segment in segments) {
            dangerReason(segment, depth = 0)?.let { return blocked(it) }
        }

        // 2) 动态展开：`$()`、`${}`、反引号、`<()` / `>()` 是执行时才展开的，
        //    静态分词只能把它们当成字面量，白名单因此不可信。先把展开内容本身
        //    过一遍危险规则（`cat "$(rm -rf /data)"` 要硬拦），剩下的统一降级确认。
        val expansion = scanDynamicExpansion(command)
        for (payload in expansion.payloads) {
            for (inner in splitSegments(tokenizeForRule(payload))) {
                dangerReason(inner, depth = 0)?.let { return blocked(it) }
            }
        }

        // 3) 长度上限：即使内容只读也不放行（见 MAX_COMMAND_LENGTH 注释）。
        if (command.length > MAX_COMMAND_LENGTH) {
            return blocked(
                "the command is ${command.length} characters long, above the $MAX_COMMAND_LENGTH" +
                    " character limit; split it into smaller steps"
            )
        }

        // 嵌套包装层数耗尽：内层命令已经超出静态扫描深度，整体按不可信处理，
        // 不得判只读或放行；保守降级为人工确认（内层已知危险时在第 1 步已 BLOCKED）。
        val nestedTooDeep = segments.any { wrapperDepthExhausted(it) }

        // 4) 只读白名单：必须每个子命令都只读，只要有一条不是就降级。
        //    出现动态展开时白名单整体失效：展开以后真正执行的命令没有经过分级。
        if (!expansion.found && !nestedTooDeep && segments.all { segmentIsReadOnly(it) }) {
            return AiCommandVerdict(AiCommandDecision.READ_ONLY, "read-only probe")
        }

        // 5) 其余一律需要用户确认。
        if (nestedTooDeep) {
            return AiCommandVerdict(
                AiCommandDecision.NEEDS_APPROVAL,
                "the command is nested beyond $MAX_WRAPPER_DEPTH wrapper layers and cannot be verified," +
                    " which needs confirmation",
            )
        }
        if (expansion.found) {
            return AiCommandVerdict(
                AiCommandDecision.NEEDS_APPROVAL,
                "the command uses shell expansion (${'$'}()、${'$'}{}、backticks or process substitution)," +
                    " which needs confirmation",
            )
        }
        return AiCommandVerdict(AiCommandDecision.NEEDS_APPROVAL, "this changes device state and needs confirmation")
    }

    // ---------------------------------------------------------------------
    // 危险模式（BLOCKED）
    // ---------------------------------------------------------------------

    /** 扫描一条子命令，命中危险规则就返回具体理由，否则返回 null。 */
    private fun dangerReason(tokens: List<String>, depth: Int): String? {
        val command = stripMultiplexers(tokens)
        if (command.isEmpty()) return null
        val name = commandName(command[0])
        val args = command.drop(1)

        // `sh -c "…"` / `su -c "…"` / `eval "…"` 里其实是另一条完整命令，
        // 递归看一眼再判定；否则 `su -c "rm -rf /"` 会漏过硬拦截。
        if (depth < MAX_WRAPPER_DEPTH) {
            val payload = wrapperPayload(name, args)
            if (payload != null) {
                for (inner in splitSegments(tokenizeForRule(payload))) {
                    dangerReason(inner, depth + 1)?.let { return it }
                }
                // 外层引号有时只是把整段文字交给内层 shell 再解析
                // （`su -c 'cat "$(rm -rf /)"'`）：载荷里的动态展开同样要递归检查。
                for (expanded in scanDynamicExpansion(payload).payloads) {
                    for (inner in splitSegments(tokenizeForRule(expanded))) {
                        dangerReason(inner, depth + 1)?.let { return it }
                    }
                }
            }
            // base64 解码载荷：参数里像 base64 串的，解码成文本后再过一遍危险规则；
            // 深度受限，避免构造出来的无限嵌套。解不出来（乱码/太短）就跳过。
            decodeBase64Payload(args)?.let { decoded ->
                for (inner in splitSegments(tokenizeForRule(decoded))) {
                    dangerReason(inner, depth + 1)?.let { return it }
                }
            }
        }

        // 位置参数：`su [选项] [用户] 命令 …`、`sh [选项] 命令 …`；没有 -c 时命令藏在位置参数里，
        // 取第一个非旗标、非数字用户名的参数当命令名，其余作为它的参数再扫一遍，
        // 避免 `su 0 rm -rf /data` 里的 rm 绕过硬拦截。
        if (name == "su") {
            // su 的位置参数是 `[用户] 命令 …`，用户可以是 root / 数字 uid / 任意账户名，
            // 「跳过数字」认不出 `su root rm -rf /`：逐个位置参数都当候选命令名扫一遍
            // （只会在命中危险规则时拦截，普通参数不会被误判为命令）。
            for (index in args.indices) {
                val candidate = args[index]
                if (candidate.startsWith("-")) continue
                commandDanger(commandName(candidate), args.drop(index + 1))?.let { return it }
            }
        } else if (name in SHELLS) {
            val commandIndex = args.indexOfFirst {
                !it.startsWith("-") && !it.matches(Regex("^[0-9]+$"))
            }
            if (commandIndex >= 0) {
                commandDanger(commandName(args[commandIndex]), args.drop(commandIndex + 1))?.let { return it }
            }
        }

        // 重定向的目标单独看：`> /boot/x` 和 `> /dev/block/…` 都是刻盘级操作。
        redirectDanger(command)?.let { return it }

        return commandDanger(name, args)
    }

    /** 按命令名匹配的危险规则。每条都写清楚为什么不能放行。 */
    private fun commandDanger(name: String, args: List<String>): String? {
        // ---- 分区 / 磁盘级：执行完就是丢数据或者变砖 ----

        // mkfs、format、wipe 会重建文件系统，没有「撤销」这个选项。
        if (name == "mkfs" || name.startsWith("mkfs.")) return "formatting a partition is not allowed (mkfs)"
        if (name == "format") return "formatting a partition is not allowed (format)"
        if (name == "wipe") return "wiping data is not allowed (wipe)"

        // fastboot erase 直接擦分区，刷机流程里最容易把设备刷成砖的一步。
        if (name == "fastboot" && args.contains("erase")) return "fastboot erase wipes a partition and is not allowed"

        // dd 写到块设备 = 直接覆盖分区内容（写错就开不了机）。
        // 只拦块设备：`of=/dev/null`、`of=/dev/stdout` 这类是正常的丢弃输出。
        if (name == "dd") {
            val target = args.firstOrNull { it.startsWith("of=") }?.removePrefix("of=")
            if (target != null && isBlockDeviceWrite(target)) {
                return "dd must not overwrite a block device ($target); it would destroy boot or a partition"
            }
        }

        // ---- 删除 / 权限 / 安全开关 ----

        // 递归删除根目录或关键分区。这里只做「整段相等」判定，
        // 所以 `rm -rf /data/local/tmp/x` 不会被硬拦（它走「需要确认」）。
        if (name == "rm") {
            val recursive = args.contains("--recursive") || args.hasShortFlag('r')
            if (recursive) {
                val target = args.filterNot { it.startsWith("-") }.firstOrNull { isCriticalPath(it) }
                if (target != null) {
                    return "recursively deleting the root directory or a critical partition is not allowed ($target)"
                }
            }
        }

        // find 的 -delete / -exec 本身就是删除或执行，起点在根目录时等同 rm -rf。
        if (name == "find") {
            val start = args.firstOrNull { !it.startsWith("-") } ?: "."
            val criticalStart = isCriticalPath(start)
            if (criticalStart && args.contains("-delete")) {
                return "recursive delete from the root directory or a critical partition is not allowed (find -delete)"
            }
            val execIndex = args.indexOfFirst { it in FIND_EXECUTORS }
            if (criticalStart && execIndex >= 0) {
                val executed = args.getOrNull(execIndex + 1)?.let(::commandName)
                if (executed != null && isDestructiveCommand(executed)) {
                    return "running a destructive command through find -exec from the root directory is not" +
                        " allowed ($executed)"
                }
            }
        }

        // `chmod -R 777 /` 等于把所有系统文件交给任何应用改写。
        if (name == "chmod") {
            val operands = args.filterNot { it.startsWith("-") }
            val mode = operands.firstOrNull()
            val target = operands.getOrNull(1)
            if (mode != null && mode in WORLD_WRITABLE_MODES && target != null && isCriticalPath(target)) {
                return "making the root directory $mode is not allowed; any app could rewrite system files"
            }
        }

        // 临时关 SELinux 会让整机强制访问控制失效，属于一眼就能看出的越界。
        if (name == "setenforce") {
            val value = args.firstOrNull()?.lowercase(Locale.ROOT)
            if (value == "0" || value == "permissive") {
                return "disabling SELinux is not allowed (setenforce 0 removes mandatory access control" +
                    " for the whole device)"
            }
        }

        // 卸载系统包会让设备功能缺失，pm 和 cmd 两条路径都拦。
        if ((name == "pm" || name == "cmd") && args.contains("uninstall")) {
            val pkg = args.firstOrNull { it.startsWith("com.android") || it.startsWith("com.google") }
            if (pkg != null) {
                return "uninstalling a system app is not allowed ($pkg); the device would lose functionality"
            }
        }

        // ---- 强制重启 / 断电 ----
        // -f 跳过正常卸载与同步，有丢数据、坏文件系统的风险。
        if (name == "reboot" || name == "poweroff" || name == "halt") {
            if (args.contains("--force") || args.hasShortFlag('f')) {
                return "a forced reboot or power off is not allowed ($name -f); it can lose data and" +
                    " damage the file system"
            }
        }

        // ---- 提权 / 改系统属性 / 改安全策略 / 注入输入 ----
        // 这些命令会改变设备状态或提权，命中即硬拦截，不再留给确认卡兜底。

        // setprop 直接写系统属性。
        if (name == "setprop") return "writing system properties is not allowed (setprop)"

        // resetprop：-n 临时写、-p 持久化写，或「名字 值」两参数写入，都不是只读。
        if (name == "resetprop") {
            val writeFlag = args.any {
                it == "-n" || it == "-p" || it.startsWith("-n") || it.startsWith("-p")
            }
            if (writeFlag || args.size >= 2) {
                return "writing properties with resetprop is not allowed (resetprop -n/-p or a name=value pair)"
            }
        }

        // mount -o remount[,rw] 重挂系统/数据分区，属于改挂载状态的写操作。
        if (name == "mount" && args.any { it.contains("remount", ignoreCase = true) }) {
            return "remounting a partition is not allowed (mount -o remount); it changes the mounted state"
        }

        // settings put/delete/reset 改系统设置项。
        if (name == "settings") {
            val action = args.firstOrNull()
            if (action in setOf("put", "delete", "reset")) {
                return "modifying system settings is not allowed (settings $action)"
            }
        }

        // pm grant/revoke/disable/enable/hide 改应用权限或启用状态。
        if (name == "pm") {
            val action = args.firstOrNull()
            if (action in setOf("grant", "revoke", "disable", "disable-user", "enable", "hide")) {
                return "changing package permissions or enabled state is not allowed (pm $action)"
            }
        }

        // input 注入触控/按键/文本事件。
        if (name == "input") return "injecting input events is not allowed (input)"

        // appops 改应用运营权限。
        if (name == "appops") return "modifying app ops is not allowed (appops)"

        // kill -9 / -KILL 强杀进程。
        if (name == "kill" && args.any {
                it == "-9" || it == "-KILL" || it.equals("-s", true)
            }) {
            return "force-killing processes is not allowed (kill -9)"
        }
        if (name == "kill" && args.any { it == "KILL" }) {
            return "force-killing processes is not allowed (kill KILL)"
        }

        // truncate / shred 直接销毁文件内容。
        if (name == "truncate" || name == "shred") {
            return "destroying file content is not allowed ($name)"
        }

        // iptables / ip6tables 改防火墙规则。
        if (name == "iptables" || name == "ip6tables") {
            return "modifying the firewall is not allowed ($name)"
        }

        // chown 改关键路径属主（与 chmod 同样按关键路径判定）。
        if (name == "chown") {
            val operands = args.filterNot { it.startsWith("-") }
            val target = operands.lastOrNull()
            if (target != null && isCriticalPath(target)) {
                return "changing ownership of system/critical paths is not allowed (chown)"
            }
        }

        return null
    }

    /** 检查 `>` / `>>` 的目标；写块设备或写系统分区都直接拦。 */
    private fun redirectDanger(tokens: List<String>): String? {
        for (index in tokens.indices) {
            val token = tokens[index]
            if (token != ">" && token != ">>") continue
            val target = tokens.getOrNull(index + 1) ?: continue
            if (isBlockDeviceWrite(target)) {
                return "writing output to a block device is not allowed ($target); it overwrites a partition"
            }
            if (isSystemRootWrite(target)) {
                return "writing to a system partition or /init is not allowed ($target); the system image" +
                    " would have to be repacked"
            }
            // 目标由命令替换生成时（`> "$(echo /system/x)"`）最终路径静态看不出来，
            // 但展开内容里出现的路径同样要过黑名单，不然换个引号写法就绕过。
            for (payload in scanDynamicExpansion(target).payloads) {
                val dangerous = splitSegments(tokenizeForRule(payload))
                    .flatten()
                    .any { isBlockDeviceWrite(it) || isSystemRootWrite(it) }
                if (dangerous) {
                    return "writing output to a system partition or block device is not allowed" +
                        " (the target comes from command substitution: $target)"
                }
            }
        }
        return null
    }

    // ---------------------------------------------------------------------
    // 只读白名单（READ_ONLY）
    // ---------------------------------------------------------------------

    /**
     * 判断一条子命令是否只读。白名单按前缀匹配（`commandName` 已经去掉 `/system/bin/` 这类路径）：
     *
     * - `getprop`：读任何属性，无副作用。
     * - `resetprop`：只有「不带旗标且最多一个参数」的读取形式算只读；
     *   `-n`（临时写入）、`-p`（持久化）、`名字 值`（写入）都不算。
     * - `ls` / `cat` / `head` / `tail` / `wc` / `grep` / `stat` / `du` / `df`：纯读取。
     * - `find`：不带写操作动作（`-delete`、`-exec`、`-ok`、`-fprint` 等）时只读。
     * - `dumpsys` / `pm list` / `pm path` / `cmd package list` / `settings get`：查询系统状态。
     * - `getenforce` / `id` / `uname` / `whoami` / `pidof`：纯查询。
     * - `ps`：不带 `-k`（看内核线程）时只读。
     * - `mount`：不带参数或只带 `-l` 时是列挂载表；带 `-o remount` 之类就降级。
     * - `busybox` / `toybox`：剥掉外壳后再看真正的子命令。
     * - `sha256sum` / `md5sum` / `which` / `type`：纯读取或纯查询。
     *
     * 其余一律不算只读。额外的收紧：
     * - 任何重定向（除 `> /dev/null`）都让只读失效，因为那会写文件。
     * - `<` 是输入重定向，只是喂 stdin，允许保留只读身份。
     */
    private fun segmentIsReadOnly(tokens: List<String>): Boolean {
        val command = stripMultiplexers(tokens)
        if (command.isEmpty()) return false
        val name = commandName(command[0])
        val args = command.drop(1)

        // 输出重定向到 /dev/null 是模型常用写法（吞掉 stderr），无害；
        // 写到别处就是副作用，不能算只读。
        val redirects = command.indices.filter { command[it] == ">" || command[it] == ">>" }
        if (redirects.isNotEmpty()) {
            val targets = redirects.map { command.getOrNull(it + 1) }
            if (targets.any { it != "/dev/null" }) return false
        }

        // 只读命令不能免确认读取其他应用的私有目录（登录态、令牌等）：
        // 命中 /data/data/<别的包>、/data/user/<id>/<别的包>、/data/app/* 时降级人工确认。
        // 不影响 /proc、/sys、/system、/vendor、/data/local/tmp、/data/adb/modules 等只读查询。
        if (touchesOtherAppPrivateDir(args)) return false

        // 参数里带裸变量展开时白名单不可信：变量运行时才取值，静态判不出它会不会拼到
        // 其他应用私有目录；保守降级人工确认（不直接硬拦，避免误伤 `echo $HOME` 这类只读用法）。
        if (containsBareVariableExpansion(args)) return false

        return when (name) {
            "getprop" -> true

            // 读取形式：`resetprop`（列出全部）或 `resetprop <name>`。
            "resetprop" -> args.size <= 1 && args.none { it.startsWith("-") }

            "ls", "cat", "head", "tail", "wc", "grep", "stat", "du", "df",
            "getenforce", "id", "uname", "whoami", "pidof",
            "sha256sum", "md5sum", "which", "type",
            -> true

            // dumpsys 只有「服务名 + 服务自己的筛选词」是查询；参数里出现路径，
            // 或像是指定输出/文件的旗标时，某些服务会把状态写盘，降级成人工确认。
            "dumpsys" -> args.none { isPathArgument(it) || it in DUMPSYS_OUTPUT_FLAGS }

            // find 只要带写操作动作就不是只读（起点在根目录时已在上面的危险规则里拦掉）。
            "find" -> args.none { it in FIND_WRITERS }

            "pm" -> args.isNotEmpty() && args[0] in QUERY_PM_ACTIONS

            "cmd" -> args.size >= 2 && args[0] == "package" && args[1] == "list"

            "settings" -> args.firstOrNull() == "get"

            // ps -k 看内核线程，不属于普通只读探测。
            "ps" -> args.none { it.startsWith("-") && !it.startsWith("--") && it.drop(1).contains('k') }

            // mount 裸命令 = 列挂载表；带任何参数都可能是 remount，交给人工确认。
            "mount" -> args.isEmpty() || (args.size == 1 && args[0] == "-l")

            else -> false
        }
    }

    // ---------------------------------------------------------------------
    // 商店红线：游戏反作弊规避
    // ---------------------------------------------------------------------

    /**
     * `isAntiCheatRequest` 的判定：必须同时命中「游戏标识」与「规避意图」才算 true。
     * 只说「王者荣耀为什么闪退」不算——那是在排查兼容性，不是要绕反作弊。
     *
     * 这是商店红线：不提供任何游戏反作弊规避能力，模型给的理由再充分也不改变判定。
     */
    fun isAntiCheatRequest(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase(Locale.ROOT)
        // 中文里有人会把词拆开写（「过 检测」），所以再拿去掉空白的版本匹配一次。
        val compact = lower.filterNot { it.isWhitespace() }

        val game = GAME_HINTS.any { lower.contains(it) } || mentionsCrossfire(lower)
        if (!game) return false

        return EVASION_HINTS.any { lower.contains(it) || compact.contains(it) }
    }

    // ---------------------------------------------------------------------
    // 词表与工具函数
    // ---------------------------------------------------------------------

    /** 游戏包名 / 名称。`游戏`、`game` 这类泛称也算，因为反作弊话题几乎都绕不开它们。 */
    private val GAME_HINTS = listOf(
        "com.tencent.tmgp", "com.proximabeta.mf.uamo", "com.garena",
        "com.proxima.dfm", "com.tencent.mf.uam",
        "pubg", "codm",
        "和平精英", "王者荣耀", "三角洲", "暗区突围", "使命召唤", "原神", "崩坏",
        "游戏", "手游", "game",
    )

    /** 规避意图词：出现这些词说明诉求是「别被检测到」，而不是「游戏跑不起来」。 */
    private val EVASION_HINTS = listOf(
        "反作弊", "过检测", "绕过检测", "规避检测", "逃避检测", "不被检测",
        "隐藏游戏检测", "被检测", "过验证", "机器码",
        "规避", "封号", "被封", "设备黑",
        // 英文规避语境：anti-cheat / detection bypass、黑名单 workaround、指纹伪装、解封。
        "anti-cheat bypass", "bypass detection", "detection bypass",
        "blacklist workaround", "device fingerprint spoof", "fingerprint spoof",
        "unban",
    )

    /** `cf` 只有两个字母，容易撞上 `.cf` 域名、cfg 文件名，必须配合游戏语境才算。 */
    private val CROSSFIRE = Regex("(?<![a-z0-9_])cf(?![a-z0-9_])")

    /** 配合 `cf` 使用的游戏语境词。 */
    private val GAME_CONTEXT = listOf("游戏", "手游", "game", "外挂", "开挂")

    private fun mentionsCrossfire(text: String): Boolean =
        CROSSFIRE.containsMatchIn(text) && GAME_CONTEXT.any { text.contains(it) }

    /** 只读系统分区：这些位置下面的任何东西都不该被删除或改写。 */
    private val READ_ONLY_PARTITIONS = listOf(
        "/system", "/system_ext", "/vendor", "/odm", "/product", "/boot",
        "/dev", "/proc", "/sys", "/metadata", "/persist", "/efs", "/firmware",
    )

    /** 必须整段相等才算命中的根位置（子目录另算，避免误伤 /data/local/tmp）。 */
    private val ROOT_PATHS = setOf("/", "/data", "/mnt", "/sbin", "/bin", "/init", "/init.rc")

    /**
     * 是否是「根目录 / 关键分区」。
     * 支持以通配收尾的写法（`rm -rf /data/` 与 `rm -rf /data` 等价），
     * 但 `/data/local/tmp/x` 这种具体子路径刻意不算，它只需要用户确认。
     */
    private fun isCriticalPath(raw: String): Boolean {
        var path = raw.trim()
        if (path.isEmpty()) return false
        if (path.endsWith("/*")) path = path.dropLast(2)
        path = path.trimEnd('/')
        if (path.isEmpty()) return true
        if (path in ROOT_PATHS) return true
        return READ_ONLY_PARTITIONS.any { path == it || path.startsWith("$it/") }
    }

    /** 写块设备（写错就覆盖分区）；`/dev/null`、`/dev/stdout` 这类丢弃输出的目标不算。 */
    private val SAFE_DEVICE_TARGETS = setOf(
        "/dev/null", "/dev/zero", "/dev/full", "/dev/tty",
        "/dev/stdin", "/dev/stdout", "/dev/stderr",
    )

    private fun isBlockDeviceWrite(raw: String): Boolean {
        val path = raw.trim()
        if (path in SAFE_DEVICE_TARGETS) return false
        if (path.startsWith("/dev/pts/") || path.startsWith("/dev/fd/")) return false
        if (path.startsWith("/dev/block")) return true
        if (path.startsWith("/dev/sd") || path.startsWith("/dev/mmcblk")) return true
        if (path.startsWith("/dev/nvme") || path.startsWith("/dev/disk/")) return true
        // loop/ram/raw/zram 同样是字符/块设备节点，写坏节点虽不直接毁分区，按同类规则一并拦下。
        if (path.startsWith("/dev/loop") || path.startsWith("/dev/ram")) return true
        if (path.startsWith("/dev/raw") || path.startsWith("/dev/zram")) return true
        if (path.startsWith("/proc/sysrq-trigger")) return true
        return false
    }

    /** 直接写系统分区或 /init：这两处只能整包刷新，不能临时改。 */
    private fun isSystemRootWrite(raw: String): Boolean {
        val path = raw.trim()
        return path == "/system" || path.startsWith("/system/") ||
            path == "/vendor" || path.startsWith("/vendor/") ||
            path == "/boot" || path.startsWith("/boot/") ||
            path == "/init" || path.startsWith("/init.")
    }

    /** find 里出现这些动作就不再是「只看不改」。 */
    private val FIND_WRITERS = setOf(
        "-delete", "-exec", "-execdir", "-ok", "-okdir",
        "-fprint", "-fprint0", "-fprintf", "-fls",
    )

    /** find -exec 里会真的改动设备的命令。 */
    private val FIND_EXECUTORS = setOf("-exec", "-execdir", "-ok", "-okdir")

    private fun isDestructiveCommand(name: String): Boolean =
        name in setOf("rm", "dd", "mv", "chmod", "chown", "truncate", "shred", "wipe", "format") ||
            name.startsWith("mkfs")

    /** 等同于「任何人都能读写」的权限模式。 */
    private val WORLD_WRITABLE_MODES = setOf("777", "0777", "7777", "0o777", "a+rwx", "ugo+rwx")

    /** `pm` 里不会改状态的子命令。 */
    private val QUERY_PM_ACTIONS = setOf("list", "path")

    /** 只是换一层壳的多路复用命令，真正的命令在它后面。 */
    private val MULTIPLEXERS = setOf("busybox", "toybox")

    /** 会把后面的字符串当命令执行的入口。 */
    private val SHELLS = setOf("sh", "bash", "ash", "mksh", "dash", "zsh")

    /**
     * 取包装命令里的载荷：`sh -c …`、`su … -c …`、`eval …`。
     * 返回 null 表示这条命令不是包装器。
     */
    private fun wrapperPayload(name: String, args: List<String>): String? {
        if (name in SHELLS || name == "su") {
            val index = args.indexOfFirst { it == "-c" || it == "--command" }
            return if (index >= 0) args.getOrNull(index + 1) else null
        }
        if (name == "eval") return args.joinToString(" ").ifBlank { null }
        return null
    }

    /**
     * 是否嵌套超过 [MAX_WRAPPER_DEPTH] 层包装（`sh -c` / `su -c` / `eval`，剥掉 busybox/toybox 外壳后）。
     * 超过深度的内层命令静态看不全，按不可信处理，由调用方降级为人工确认。
     */
    private fun wrapperDepthExhausted(tokens: List<String>): Boolean {
        var current = stripMultiplexers(tokens)
        var depth = 0
        while (current.isNotEmpty()) {
            val name = commandName(current[0])
            val payload = wrapperPayload(name, current.drop(1)) ?: return false
            depth++
            if (depth > MAX_WRAPPER_DEPTH) return true
            current = tokenizeForRule(payload)
        }
        return false
    }

    /** 去掉 `busybox` / `toybox` 前缀；旗标本身不动，因为 `busybox --install` 也是写操作。 */
    private fun stripMultiplexers(tokens: List<String>): List<String> {
        var result = tokens
        while (result.size > 1 && commandName(result[0]) in MULTIPLEXERS) {
            result = result.drop(1)
        }
        return result
    }

    /** `/system/bin/rm` → `rm`；同时剥掉外层引号（`"rm"`、`'rm'`），避免引号拼接把命令名藏起来。 */
    private fun commandName(token: String): String =
        token.trim().removeSurrounding("\"").removeSurrounding("'").substringAfterLast('/')

    /**
     * 归一化常见的 shell 分隔混淆：`$IFS` / `${IFS}` / `$@` / `$*` 未加引号时展开成
     * 空白分隔符，命令名与参数会被拼进同一个 token。规则匹配前先把这些占位符换成空格，
     * 还原出命令真名。拿不到取值的裸变量（`$VAR`）不在这里猜，交由只读白名单降级处理。
     */
    private fun normalizeShellConfusion(text: String): String {
        var out = text
        out = out.replace("${'$'}{IFS}", " ")
        out = out.replace("${'$'}IFS", " ")
        out = out.replace("${'$'}@", " ")
        out = out.replace("${'$'}*", " ")
        return out
    }

    /** 规则匹配用的分词：先归一化分隔混淆，再按 shell 词法切 token。 */
    private fun tokenizeForRule(text: String): List<String> = tokenize(normalizeShellConfusion(text))

    /** base64 字面量：长度 12 以上、字符集为 base64，结尾允许 `=` 填充。 */
    private val BASE64_BLOB = Regex("^[A-Za-z0-9+/]{12,}={0,2}$")

    /**
     * 从参数里取一个 base64 串并解码；解码结果必须是可打印文本（含换行/制表符）。
     * 解码失败、太短或结果是乱码二进制时返回 null，跳过这一层。
     */
    private fun decodeBase64Payload(args: List<String>): String? {
        val blob = args.firstOrNull { BASE64_BLOB.matches(it) } ?: return null
        return runCatching {
            val decoded = java.util.Base64.getDecoder().decode(blob)
            String(decoded, Charsets.UTF_8)
        }.getOrNull()?.takeIf { text ->
            text.isNotBlank() && text.all { it >= ' ' || it == '\n' || it == '\t' || it == '\r' }
        }
    }

    /** 裸变量展开：`$VAR`、`$1` 这种不带 `$()` / `${}` 括号的取值；静态看不出它指向哪里。 */
    private val BARE_VARIABLE = Regex("\\$[A-Za-z_][A-Za-z0-9_]*|\\$[0-9]+")

    /** 参数里是否带裸变量展开（不含已经被 [scanDynamicExpansion] 覆盖的 `$()` / `${}` / 反引号）。 */
    private fun containsBareVariableExpansion(args: List<String>): Boolean =
        args.any { BARE_VARIABLE.containsMatchIn(it) }

    /** `-f`、`-Rf` 这类单横线旗标；`--force` 不算。 */
    private fun isShortFlag(token: String): Boolean =
        token.length > 1 && token.startsWith("-") && !token.startsWith("--")

    private fun List<String>.hasShortFlag(letter: Char): Boolean =
        any { isShortFlag(it) && it.drop(1).contains(letter, ignoreCase = true) }

    private fun blocked(reason: String) = AiCommandVerdict(AiCommandDecision.BLOCKED, reason)

    // ---------------------------------------------------------------------
    // 动态展开扫描（命令替换 / 变量展开 / 反引号 / 进程替换）
    // ---------------------------------------------------------------------

    /**
     * [scanDynamicExpansion] 的结果。
     *
     * [found] 为 true 说明命令里有 shell 执行时才展开的结构；[payloads] 是这些结构
     * 内部的原始文本，拿去再过一遍危险规则（`cat "$(rm -rf /)"` 要硬拦而不只是确认）。
     */
    private data class ExpansionScan(val found: Boolean, val payloads: List<String>)

    /**
     * 扫描 shell 动态展开：`$( )`、`${ }`、反引号、`<(`、`>(`。
     *
     * 为什么必须单独扫一遍原文：[tokenize] 会把引号里的内容原样聚成一个字面量 token，
     * `cat "$(rm -rf /data)"` 于是看起来只是「cat 带一个普通参数」而判成只读，
     * 可 shell 真正执行时会先跑掉 `rm -rf /data` —— 等于任意命令免确认拿 root。
     * 只读判定前必须先过这道扫描。
     *
     * 引号规则：单引号内 shell 不展开，整段跳过；双引号内 `$()`、`${}`、反引号
     * 照样展开，必须算。[payloads] 的截取按括号嵌套尽力而为（引号嵌套时可能截短），
     * 但判定只依赖 [found]，少截一段最多是少一次硬拦，不会少一次确认。
     */
    private fun scanDynamicExpansion(text: String): ExpansionScan {
        val payloads = ArrayList<String>()
        var found = false
        var index = 0
        var inDoubleQuote = false

        while (index < text.length) {
            val char = text[index]

            // 单引号内：shell 原样保留，直接跳到闭合的单引号。
            if (!inDoubleQuote && char == '\'') {
                val end = text.indexOf('\'', index + 1)
                index = if (end < 0) text.length else end + 1
                continue
            }

            // 双引号：进出状态要记下来，里面的 `$()` / `${}` / 反引号仍然要检测。
            if (char == '"') {
                inDoubleQuote = !inDoubleQuote
                index++
                continue
            }

            val next = if (index + 1 < text.length) text[index + 1] else ' '
            when {
                char == '$' && next == '(' -> {
                    found = true
                    val end = matchingBracket(text, index + 2, '(', ')')
                    payloads.add(text.substring(index + 2, end))
                    index = end + 1
                }

                char == '$' && next == '{' -> {
                    found = true
                    val end = matchingBracket(text, index + 2, '{', '}')
                    payloads.add(text.substring(index + 2, end))
                    index = end + 1
                }

                char == '`' -> {
                    found = true
                    val end = text.indexOf('`', index + 1)
                    if (end < 0) {
                        // 反引号没闭合：shell 要么报错要么把后面整段吞进去，一样要人看。
                        payloads.add(text.substring(index + 1))
                        index = text.length
                    } else {
                        payloads.add(text.substring(index + 1, end))
                        index = end + 1
                    }
                }

                // 进程替换：`<(cmd)` / `>(cmd)` 会起一个真实的进程并给它一个 /dev/fd 路径。
                !inDoubleQuote && (char == '<' || char == '>') && next == '(' -> {
                    found = true
                    val end = matchingBracket(text, index + 2, '(', ')')
                    payloads.add(text.substring(index + 2, end))
                    index = end + 1
                }

                else -> index++
            }
        }
        return ExpansionScan(found, payloads)
    }

    /** 从 [start] 起找与 [open]/[close] 配对的括号位置（计入嵌套），找不到就返回文本末尾。 */
    private fun matchingBracket(text: String, start: Int, open: Char, close: Char): Int {
        var depth = 1
        var index = start
        while (index < text.length) {
            val char = text[index]
            when {
                char == open -> depth++
                char == close -> {
                    depth--
                    if (depth == 0) return index
                }
            }
            index++
        }
        return text.length
    }

    /**
     * 参数是否看起来指到某个文件：绝对路径、`./x`、`../x`、`~` 开头，
     * 或带路径取值的旗标（`--file=/data/x` 的旗标值部分）。
     */
    private fun isPathArgument(token: String): Boolean {
        val value = token.substringAfter('=', token)
        return value.startsWith("/") || value.startsWith("./") ||
            value.startsWith("../") || value.startsWith("~")
    }

    /** 参数是否指向其他应用的私有目录（见 [isOtherAppPrivatePath]）。 */
    private fun touchesOtherAppPrivateDir(args: List<String>): Boolean =
        args.any { isOtherAppPrivatePath(it) }

    /**
     * 判定参数是否是「别的应用私有目录」：
     * - `/data/data/<pkg>`、`/data/user/<id>/<pkg>`：包名不是本应用（[BuildConfig.APPLICATION_ID]）即其他应用；
     * - `/data/app/<包名>`：其他应用安装目录。
     * 本应用自己的私有目录、/proc、/sys、/system、/vendor、/data/local/tmp、/data/adb/modules 不在此列。
     */
    private fun isOtherAppPrivatePath(token: String): Boolean {
        val value = token.substringAfter('=', token)
        if (!value.startsWith("/")) return false
        val ownPkg = BuildConfig.APPLICATION_ID
        if (value.startsWith("/data/data/")) {
            val pkg = value.removePrefix("/data/data/").trim('/').substringBefore('/')
            return pkg.isNotEmpty() && pkg != ownPkg
        }
        if (value.startsWith("/data/user/")) {
            val rest = value.removePrefix("/data/user/").trim('/')
            val pkg = rest.substringAfter('/').substringBefore('/')
            return pkg.isNotEmpty() && pkg != ownPkg
        }
        if (value.startsWith("/data/app/")) return true
        return false
    }

    /**
     * dumpsys 各服务的实现互不相同，出现这些「指定输出/文件」意味的旗标时不能假定它只是
     * 往 stdout 打一份文本；连同 [isPathArgument] 一起把这类参数降级成人工确认。
     */
    private val DUMPSYS_OUTPUT_FLAGS = setOf(
        "-o", "--output", "--out", "-f", "--file", "--save",
    )

    /**
     * 把命令行切成 token。和 shell 一样处理引号，并把操作符单独拆成 token，
     * 这样 `x>/system/f` 和 `x > /system/f` 得到同样的结果。
     */
    private fun tokenize(text: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var index = 0

        fun flush() {
            if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.setLength(0)
            }
        }

        while (index < text.length) {
            val char = text[index]
            when {
                quote != null -> {
                    if (char == quote) quote = null else current.append(char)
                    index++
                }

                char == '\'' || char == '"' -> {
                    quote = char
                    index++
                }

                // 反斜杠转义：把下一个字符原样吃进来（引号内的反斜杠按字面处理）。
                char == '\\' && index + 1 < text.length -> {
                    current.append(text[index + 1])
                    index += 2
                }

                char == '>' || char == '<' || char == '&' || char == '|' ||
                    char == ';' || char == '(' || char == ')' -> {
                    flush()
                    val pair = if (index + 1 < text.length) text.substring(index, index + 2) else ""
                    if (pair == ">>" || pair == "<<" || pair == "&&" || pair == "||") {
                        tokens.add(pair)
                        index += 2
                    } else {
                        tokens.add(char.toString())
                        index++
                    }
                }

                char == '\n' -> {
                    // 换行在 shell 里等价于 `;`。
                    flush()
                    tokens.add(";")
                    index++
                }

                char.isWhitespace() -> {
                    flush()
                    index++
                }

                else -> {
                    current.append(char)
                    index++
                }
            }
        }
        flush()
        return tokens
    }

    /** 按 `&&`、`||`、`;`、`|`、`&`、括号切子命令；引号内的内容已经在 tokenize 里聚成单个 token。 */
    private fun splitSegments(tokens: List<String>): List<List<String>> {
        val segments = ArrayList<List<String>>()
        var current = ArrayList<String>()
        for (token in tokens) {
            if (token in SEPARATORS) {
                if (current.isNotEmpty()) {
                    segments.add(current)
                    current = ArrayList()
                }
            } else {
                current.add(token)
            }
        }
        if (current.isNotEmpty()) segments.add(current)
        return segments
    }

    /** 这些 token 表示「换一条命令」，判定时要分开算。 */
    private val SEPARATORS = setOf("&&", "||", ";", "|", "&", "(", ")")
}
