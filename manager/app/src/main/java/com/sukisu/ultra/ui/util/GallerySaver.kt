package com.sukisu.ultra.ui.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/** 相册里的二级目录。 */
private const val AlbumDirName = "TsukiSU"

/**
 * 与打赏卡片一致的尺寸口径（dp / sp），按二维码图的实际宽度等比换算成像素。
 * 改界面上的卡片尺寸时这里要一起改，否则存进相册的图和屏幕上看到的不是一张卡。
 */
private const val CardWidthDp = 248f
private const val CardBarHeightDp = 42f
private const val CardCornerDp = 24f
private const val CardLogoDp = 20f
private const val CardLogoGapDp = 6f
private const val CardLabelSp = 15f

/**
 * 把一张赞赏码连同渠道标签（品牌色底条 + logo + 渠道名）合成为卡片图后写入相册。
 *
 * 图片脱离 App 后没有上下文，只有裸二维码谁也分不清是哪家渠道，所以把卡片样式一起烧进 PNG。
 *
 * @return 是否写入成功。
 */
internal fun saveDonateCardToGallery(
    context: Context,
    @DrawableRes qrRes: Int,
    @DrawableRes logoRes: Int,
    label: String,
    @ColorInt brandColor: Int,
    displayName: String,
): Boolean {
    val card = runCatching { composeDonateCard(context, qrRes, logoRes, label, brandColor) }
        .getOrNull() ?: return false
    return saveBitmap(context, card, "$displayName.png")
}

/** 合成「二维码 + 品牌条」卡片图。 */
private fun composeDonateCard(
    context: Context,
    @DrawableRes qrRes: Int,
    @DrawableRes logoRes: Int,
    label: String,
    @ColorInt brandColor: Int,
): Bitmap {
    val resources = context.resources
    val qr = BitmapFactory.decodeResource(resources, qrRes) ?: error("赞赏码 $qrRes 解码失败")
    // logo 是 vector drawable，BitmapFactory 解不出来，必须走 Drawable 再画到 Canvas 上。
    val logo: Drawable? = runCatching { ContextCompat.getDrawable(context, logoRes) }.getOrNull()

    // 卡片在界面里是「正方形二维码 + 底部品牌条」，这里按二维码图宽度换算比例。
    val width = qr.width
    val scale = width / CardWidthDp
    val qrSide = width.toFloat()
    val barHeight = (CardBarHeightDp * scale).roundToInt()
    val height = width + barHeight

    val card = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(card)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val radius = CardCornerDp * scale
    val outline = RectF(0f, 0f, width.toFloat(), height.toFloat())
    canvas.save()
    canvas.clipPath(
        Path().apply { addRoundRect(outline, radius, radius, Path.Direction.CW) },
    )
    // 二维码需要白底留白才扫得出来，这里固定白色，不跟随主题。
    canvas.drawColor(Color.WHITE)
    paint.color = brandColor
    canvas.drawRect(0f, qrSide, width.toFloat(), height.toFloat(), paint)

    // 非正方形素材按 1:1 居中，不拉伸。
    val fit = min(qrSide / qr.width, qrSide / qr.height)
    val qrDrawWidth = qr.width * fit
    val qrDrawHeight = qr.height * fit
    val qrLeft = (qrSide - qrDrawWidth) / 2f
    val qrTop = (qrSide - qrDrawHeight) / 2f
    canvas.drawBitmap(
        qr,
        null,
        RectF(qrLeft, qrTop, qrLeft + qrDrawWidth, qrTop + qrDrawHeight),
        paint,
    )

    // 品牌条里「logo + 渠道名」整体居中，排布与界面一致。
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = CardLabelSp * scale
        typeface = Typeface.DEFAULT_BOLD
    }
    val logoSize = CardLogoDp * scale
    val logoGap = CardLogoGapDp * scale
    val textWidth = textPaint.measureText(label)
    val contentWidth = (if (logo != null) logoSize + logoGap else 0f) + textWidth
    var cursor = (width - contentWidth) / 2f
    val centerY = qrSide + barHeight / 2f
    if (logo != null) {
        logo.setBounds(
            cursor.roundToInt(),
            (centerY - logoSize / 2f).roundToInt(),
            (cursor + logoSize).roundToInt(),
            (centerY + logoSize / 2f).roundToInt(),
        )
        logo.draw(canvas)
        cursor += logoSize + logoGap
    }
    val metrics = textPaint.fontMetrics
    canvas.drawText(label, cursor, centerY - (metrics.ascent + metrics.descent) / 2f, textPaint)

    canvas.restore()
    qr.recycle()
    return card
}

/** 按系统版本选择 MediaStore 或公共 Pictures 目录写入。 */
private fun saveBitmap(context: Context, bitmap: Bitmap, fileName: String): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveWithMediaStore(context, bitmap, fileName)
    } else {
        saveToPicturesDir(bitmap, fileName)
    }
}.getOrDefault(false)

private fun saveWithMediaStore(context: Context, bitmap: Bitmap, fileName: String): Boolean {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + File.separator + AlbumDirName)
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return runCatching {
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ?: error("openOutputStream 返回 null")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.getOrElse {
        // 半成品文件删掉，避免相册里留一张打不开的破图。
        resolver.delete(uri, null, null)
        false
    }
}

private fun saveToPicturesDir(bitmap: Bitmap, fileName: String): Boolean {
    val album = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
        AlbumDirName,
    )
    if (!album.exists() && !album.mkdirs()) return false
    return runCatching {
        FileOutputStream(File(album, fileName)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    }.getOrDefault(false)
}
