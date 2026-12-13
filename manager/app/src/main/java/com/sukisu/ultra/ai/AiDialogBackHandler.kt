package com.sukisu.ultra.ai

import android.os.Build
import android.util.Log
import android.view.View
import com.sukisu.ultra.BuildConfig
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/**
 * Material 的 ModalBottomSheet 跑在独立 Dialog 窗口里，且 Material3 没有把该窗口的
 * 返回能力交给内容：Dialog 的 cancel() 被禁用，内容里注册的 BackHandler 也拿不到
 * 窗口的 dispatcher。这里用 View.findOnBackInvokedDispatcher() 拿到内容所在窗口的
 * 返回分发器直接注册；旧系统退回 Dialog/Activity 的 OnBackPressedDispatcher。
 */
/**
 * 弹层在独立窗口里，但返回事件仍走 navigationevent 的分发器。
 * GlassBottomSheet / ModalBottomSheet 会用默认优先级注册自己的返回处理器；
 * 内容层用 PRIORITY_OVERLAY 抢先，才能让弹层按页逐级返回。
 */
@Composable
internal fun OverlayNavigationBackHandler(
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val owner = LocalNavigationEventDispatcherOwner.current
    val dispatcher = owner?.navigationEventDispatcher
    val latestOnBack = rememberUpdatedState(onBack)
    if (dispatcher != null) {
        DisposableEffect(dispatcher) {
            val handler = object : NavigationEventHandler<NavigationEventInfo.None>(
                NavigationEventInfo.None,
                true,
            ) {
                override fun onBackCompleted() {
                    if (BuildConfig.DEBUG) Log.d("AiNavBack", "overlay nav back fired")
                    latestOnBack.value()
                }
            }
            handler.setInfo(
                NavigationEventInfo.None,
                listOf(NavigationEventInfo.None),
                emptyList(),
            )
            dispatcher.addHandler(handler, NavigationEventDispatcher.PRIORITY_OVERLAY)
            if (BuildConfig.DEBUG) Log.d("AiNavBack", "overlay nav back registered")
            onDispose {
                handler.remove()
                if (BuildConfig.DEBUG) Log.d("AiNavBack", "overlay nav back unregistered")
            }
        }
        content()
    } else {
        DialogBackDispatcher(onBack = onBack, content = content)
    }
}

/**
 * Material 的 ModalBottomSheet 跑在 ComponentDialog 里，真正接收返回的是该 Dialog 的
 * OnBackPressedDispatcher；CompositionLocal 里拿到的通常还是 Activity 的分发器。
 * 这里从内容所在 View 向上取 Dialog 写入的 ViewTree owner，再交给内容里的 BackHandler。
 */
@Composable
internal fun MaterialSheetBackHandler(
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val latestOnBack = rememberUpdatedState(onBack)
    val owner = LocalOnBackPressedDispatcherOwner.current
    val navOwner = LocalNavigationEventDispatcherOwner.current
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        if (BuildConfig.DEBUG) {
            Log.d(
                "AiNavBack",
                "material sheet back owner=${owner?.javaClass?.name} navOwner=${navOwner?.javaClass?.name} activity=${activity?.javaClass?.name}",
            )
        }
        // Material 弹层虽在 ComponentDialog 里，但返回事件实际由 Activity 分发；
        // 内容层的 BackHandler 会注册到 miuix NavDisplay 的分发器上，收不到这里的事件。
        // 直接在 Activity 的 OnBackPressedDispatcher 上注册，后注册者优先，压过页面级处理器。
        val dialogCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (BuildConfig.DEBUG) Log.d("AiNavBack", "material sheet dialog back fired")
                latestOnBack.value()
            }
        }
        val activityCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (BuildConfig.DEBUG) Log.d("AiNavBack", "material sheet activity back fired")
                latestOnBack.value()
            }
        }
        owner?.onBackPressedDispatcher?.addCallback(dialogCallback)
        (activity as? OnBackPressedDispatcherOwner)?.onBackPressedDispatcher?.addCallback(activityCallback)
        onDispose {
            dialogCallback.remove()
            activityCallback.remove()
        }
    }
    content()
}

@Composable
internal fun DialogBackDispatcher(
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val latestOnBack = rememberUpdatedState(onBack)
    val dispatcher = remember(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            view.findOnBackInvokedDispatcher()
        } else {
            null
        }
    }
    if (dispatcher != null) {
        DisposableEffect(dispatcher) {
            val callback = OnBackInvokedCallback {
                if (BuildConfig.DEBUG) Log.d("AiNavBack", "dialog onBackInvoked fired")
                latestOnBack.value()
            }
            var registered = false
            val register = Runnable {
                // 等 GlassBottomSheet / ModalBottomSheet 注册完自己的返回回调后再注册；
                // 同优先级下后注册者优先，才能让内容层按页逐级回退。
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
                registered = true
                if (BuildConfig.DEBUG) {
                    Log.d("AiNavBack", "dialog back registered root=${view.rootView.javaClass.name}")
                }
            }
            view.postDelayed(register, 120L)
            onDispose {
                view.removeCallbacks(register)
                if (registered) {
                    dispatcher.unregisterOnBackInvokedCallback(callback)
                    if (BuildConfig.DEBUG) Log.d("AiNavBack", "dialog back unregistered")
                }
            }
        }
        content()
    } else {
        val owner = (view.rootView as? OnBackPressedDispatcherOwner)
            ?: LocalOnBackPressedDispatcherOwner.current
        if (owner != null) {
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides owner) {
                BackHandler(enabled = true, onBack = onBack)
                content()
            }
        } else {
            BackHandler(enabled = true, onBack = onBack)
            content()
        }
    }
}
