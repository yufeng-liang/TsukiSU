package com.sukisu.ultra.ui.component.material

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FabPosition
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.sukisu.ultra.ui.component.TopBarVeil
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalTopBarBandProgress
import com.sukisu.ultra.ui.theme.TopBarBandProgressState
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

@Composable
fun ExpressiveScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    contentWindowInsets: WindowInsets = WindowInsets.stableSystemBarsForVisualComponents,
    content: @Composable (PaddingValues) -> Unit,
) {
    val resolvedContainerColor = when {
        containerColor != Color.Unspecified -> containerColor
        LocalBackgroundImagePath.current.isNotEmpty() -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val containerContentColor = contentColorFor(resolvedContainerColor)
    val resolvedContentColor = when {
        contentColor != Color.Unspecified -> contentColor
        containerContentColor != Color.Unspecified -> containerContentColor
        else -> LocalContentColor.current
    }
    // Material 3 顶栏不使用渐变模糊；模糊相关设置只保留给底栏。
    // The large bars publish their collapse progress here; the veil fades its band out at rest
    // and back in while content scrolls underneath.
    val topBarBandProgress = remember { TopBarBandProgressState() }
    CompositionLocalProvider(LocalTopBarBandProgress provides topBarBandProgress) {
        Scaffold(
            modifier = modifier,
            topBar = {
                TopBarVeil(
                    // MD3E app bars sit on surfaceContainer.
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    topBar()
                }
            },
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            floatingActionButton = floatingActionButton,
            floatingActionButtonPosition = floatingActionButtonPosition,
            containerColor = resolvedContainerColor,
            contentColor = resolvedContentColor,
            contentWindowInsets = contentWindowInsets,
        ) { paddingValues ->
            // Keep the wrapper in place in both modes: swapping the composition structure when the
            // setting is flipped would recreate the page content and drop its remembered state.
            Box(modifier = Modifier.fillMaxSize()) {
                content(paddingValues)
            }
        }
    }
}

@Composable
fun expressiveTopAppBarColors(
    containerColor: Color = Color.Unspecified,
    scrolledContainerColor: Color = Color.Unspecified,
): TopAppBarColors {
    val resolvedContainerColor = when {
        containerColor != Color.Unspecified -> containerColor
        LocalBackgroundImagePath.current.isNotEmpty() -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val resolvedScrolledContainerColor = if (scrolledContainerColor != Color.Unspecified) {
        scrolledContainerColor
    } else {
        resolvedContainerColor
    }
    return TopAppBarDefaults.topAppBarColors(
        containerColor = resolvedContainerColor,
        scrolledContainerColor = resolvedScrolledContainerColor,
    )
}
