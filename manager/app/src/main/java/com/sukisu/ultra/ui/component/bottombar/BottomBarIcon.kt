package com.sukisu.ultra.ui.component.bottombar

import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import java.io.File

/**
 * Draws a custom bottom bar icon image when [iconPath] points at a real file, otherwise falls
 * back to the built-in [icon] vector.
 *
 * Custom images keep their original colours (no tint) as chosen in the appearance settings, so
 * authors can ship multi-colour icons. The built-in vectors still take [tint].
 */
@Composable
fun BottomBarIconContent(
    icon: ImageVector,
    iconPath: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = 24.dp,
) {
    val file = iconPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
    if (file != null) {
        val iconPx = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
        val context = LocalContext.current
        val request = remember(context, file.path, iconPx) {
            ImageRequest.Builder(context)
                .data(file)
                .size(iconPx, iconPx)
                .build()
        }
        Image(
            painter = rememberAsyncImagePainter(model = request),
            contentDescription = contentDescription,
            modifier = modifier.size(size),
            contentScale = ContentScale.Fit,
        )
    } else {
        Image(
            painter = rememberVectorPainter(icon),
            contentDescription = contentDescription,
            modifier = modifier.size(size),
            colorFilter = tint.takeIf { it != Color.Unspecified }?.let { color ->
                ColorFilter.tint(color)
            },
        )
    }
}
