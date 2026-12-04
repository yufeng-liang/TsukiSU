# 聊天加号弹层与附件改造：智能体团队审查报告

日期：2026-12-02  
范围：manager/ai 聊天页加号弹层、图片/文件附件、图片缩略图、会话级 MCP、构建依赖与测试。  
方式：四路只读审查（数据/发送链路、双主题 UI、构建依赖与测试、产品行为）。本次审查未修改业务代码。

## 总结

没有 blocker。主流程已落地，:ai:test 234 个单测与 :app:compileDebugKotlin 已通过。  
审查发现的高优先级问题集中在：附件大小口径不一致、MCP 子页导航与计数口径、双主题组件串味、GlassBottomSheet backdrop 门控、依赖版本混用、重发/恢复链路的附件丢失。

## 高优先级

1. 文件大小口径不一致  
   位置：AiChatViewModel.kt:883/893、AiApi.kt:156/1368。UI 用原始文件 2MiB，API 用 base64 字符 2MiB；base64 会膨胀约 4/3，1.5MiB 以上文件会被 UI 接受但 API 静默丢弃。  
   修法：统一上限；API 侧改为 4*((MAX_FILE_BYTES+2)/3) 或共享常量，并补“恰好 2MiB 文件进入 payload”测试。

2. MCP 子页返回语义  
   位置：AiPlusSheet.kt:65-70/203-205、AiChatMaterial.kt:709-740、AiChatMiuix.kt:721-748。系统返回和遮罩在 MCP 页直接关 sheet；Material MCP 页没有可见返回。  
   修法：page-aware onDismissRequest；MCP 页 BackHandler 先回 MAIN；Material 补返回控件。

3. MCP 已选计数口径不一致  
   位置：AiChatMaterial.kt:175-177、AiChatMiuix.kt:175-177、AiPlusSheet.kt:117/251、AiChatViewModel.kt:365-376/917-935。UI 使用原始 sessionMcpServerIds，执行层使用 chosen ∩ globalEnabled。  
   修法：UI 也使用有效集合；保存会话选择时先与当前全局 enabled 取交集。

4. 无 MCP 服务时第二行结构消失  
   位置：AiPlusSheet.kt:87-96/223-232。servers.isEmpty 时主页直接显示空提示，跳过 MCP 入口。  
   修法：主页始终渲染第二行入口；空态放进 MCP 子页或置灰入口。

5. Miuix 页面混入 Material3 组件  
   位置：AiUiCommon.kt:19-26/169-215/221-265、AiChatMiuix.kt:2158-2159。PendingImagesRow/PendingFilesRow 使用 material3 Surface/IconButton/Text/MaterialTheme，Miuix 页复用。  
   修法：拆 Material/Miuix 两套附件行，或注入主题组件。

6. GlassBottomSheet backdrop 未按 blurSupported 门控  
   位置：AiChatMiuix.kt:302-304/327/543/726。页面根层和 composer 都按 blurSupported 分支，只有 GlassBottomSheet 直接传 blurBackdrop。低版本可能出现采样异常。  
   修法：backdrop = if (blurSupported) blurBackdrop else null。

7. miuix-glass 版本混用  
   位置：libs.versions.toml:20/93、ai/build.gradle.kts 依赖段。主 miuix 仍 0.9.4，glass 固定 0.9.5-rc03，并用 exclude 隔离传递依赖。编译通过不代表运行时无 ABI/API 问题。  
   修法：统一版本，或确认 0.9.4 有兼容 glass 版本；至少 assembleDebug + 真机打开 Miuix 弹层验证。

8. 重发链路丢失附件并可能重复用户轮次  
   位置：AiChatViewModel.kt:1023-1048/1080-1082/1494-1533。regenerate/editAndResend 传空 images/files，且 buildInitialMessages 仍追加当前 userText。  
   修法：AiChatMessage 加 files；重发传原 images/files；buildInitialMessages 增加 appendCurrentUser 开关。

## 中优先级

- Anthropic document block 对所有 MIME 一视同仁，图片应走 image block，文本/PDF 才走 document，其他类型需降级或提示；document 应带文件名语义。
- OpenAI/Ollama 把完整 data URI base64 拼进文本，可能吃掉大量 token；文本类应按字符预算解码截断。
- 切换会话/删除会话后未清空 pendingImages/pendingFiles/input，附件可能串会话。
- 纯图片/纯文件消息历史恢复后缩略图和消息内容可能消失；至少持久化占位文本或附件元数据。
- 加号 IconButton 缺 contentDescription；删除按钮 24dp 触控目标偏小；缩略图解码完整原图，建议 inSampleSize/Coil size(64)。
- 单个 MCP 行使用“已选 0/1 个”文案生硬，应改 On/Off 或 已启用/未启用；Material 弹层缺标题；Miuix 返回用可点击 Text，触控目标偏弱。
- 新增文件边界、MCP 会话过滤、plus sheet 页面状态缺少 JUnit 覆盖。
- LocalMcpServer.ensureStarted() 在权限校验/会话过滤之前调用，会产生不必要副作用。

## 建议修复顺序

1. 文件大小口径、MCP 子页返回、MCP 计数口径、Miuix 组件串味、backdrop 门控。
2. 依赖版本运行时验证、重发附件与历史恢复、会话切换清草稿。
3. MIME 分流、token 预算、a11y、缩略图内存、测试补齐。

## 通过项

- Material ModalBottomSheet / Miuix GlassBottomSheet 入口与页面结构符合需求。
- 图片、文件第一行两个方块入口与 MCP 第二行入口已落地。
- 图片输入上方 64dp 缩略图、发送后用户气泡缩略图已落地。
- MCP 会话级选择写入 AiSession，mcp_list/mcp_call 执行层按会话过滤。
- 中英字符串与 drawable 名称无缺失/冲突。
- :ai:test 与 :app:compileDebugKotlin 通过。
