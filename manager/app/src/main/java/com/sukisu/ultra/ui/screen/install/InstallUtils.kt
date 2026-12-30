package com.sukisu.ultra.ui.screen.install

import android.content.Context
import android.net.Uri
import android.os.Parcelable
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import com.sukisu.ultra.R

@Parcelize
sealed class InstallMethod : Parcelable {
    data class SelectFile(
        val uri: Uri? = null,
        @get:StringRes override val label: Int = R.string.select_file,
        override val summary: String?
    ) : InstallMethod()

    data class DownloadFile(
        val url: String? = null,
        val partition: String? = null,
        @get:StringRes override val label: Int = R.string.download_file,
        override val summary: String?
    ) : InstallMethod()

    data class DirectInstall(override val summary: String? = null) : InstallMethod() {
        override val label: Int
            get() = R.string.direct_install
    }

    data class DirectInstallToInactiveSlot(override val summary: String? = null) : InstallMethod() {
        override val label: Int
            get() = R.string.install_inactive_slot
    }

    data class HorizonKernel(
        val uri: Uri? = null,
        val slot: String? = null,
        @get:StringRes override val label: Int = R.string.horizon_kernel,
        override val summary: String? = null
    ) : InstallMethod()

    abstract val label: Int

    @IgnoredOnParcel
    open val summary: String? = null
}

/**
 * The file name a picked document should be shown as.
 *
 * DocumentsUI hands back `content://` URIs whose last path segment is usually
 * the provider's document id (a bare number like `378`), not the file name, so
 * ask the provider first and only fall back to the URI itself.
 */
fun displayNameOf(context: Context, uri: Uri): String? {
    val fromProvider = try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (_: Throwable) {
        null
    }

    return fromProvider?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment
}

/**
 * 校验 `.ko` 内核模块：扩展名之外再读文件头，必须是 ELF 魔数（`0x7f ELF`），
 * 避免仅靠扩展名把改名文件放过。
 */
fun isKoFile(context: Context, uri: Uri): Boolean {
    val name = displayNameOf(context, uri) ?: return false
    if (!name.endsWith(".ko", ignoreCase = true)) return false
    return hasElfMagic(context, uri)
}

private fun hasElfMagic(context: Context, uri: Uri): Boolean = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val header = ByteArray(4)
        if (input.read(header) != 4) return false
        header[0] == 0x7f.toByte() &&
            header[1] == 'E'.code.toByte() &&
            header[2] == 'L'.code.toByte() &&
            header[3] == 'F'.code.toByte()
    } ?: false
} catch (_: Throwable) {
    false
}

/** boot 镜像允许的扩展名（无扩展名的 content:// 也允许由魔数判断）。 */
private val BOOT_IMAGE_EXTENSIONS = setOf("img", "bin", "boot", "elf")

/** 单文件大小上限：boot 镜像通常几十 MB，256MB 足以覆盖正常样本，超过即视为异常。 */
private const val MAX_BOOT_IMAGE_BYTES = 256L * 1024 * 1024

/**
 * KPM boot 镜像的最小选择校验：
 * - 文件必须可读取、非空、不超过 [MAX_BOOT_IMAGE_BYTES]；
 * - 文件头是 `ANDROID!`（标准 Android boot/vendor_boot 镜像魔数）直接放行；
 * - 魔数无法识别时，要求扩展名属于常见 boot 镜像后缀，其余交下游 `patchKpmBoot` 再校验。
 */
fun isBootImageCandidate(context: Context, uri: Uri): Boolean {
    val name = displayNameOf(context, uri)
    val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    if (extension.isNotEmpty() && extension !in BOOT_IMAGE_EXTENSIONS) return false
    queryDocumentSize(context, uri)?.let { if (it > MAX_BOOT_IMAGE_BYTES) return false }
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val header = ByteArray(8)
            val read = input.read(header)
            if (read < 8) return false
            val isAndroidBoot = header[0] == 'A'.code.toByte() &&
                header[1] == 'N'.code.toByte() &&
                header[2] == 'D'.code.toByte() &&
                header[3] == 'R'.code.toByte() &&
                header[4] == 'O'.code.toByte() &&
                header[5] == 'I'.code.toByte() &&
                header[6] == 'D'.code.toByte() &&
                header[7] == '!'.code.toByte()
            if (isAndroidBoot) return true
            // 魔数不明确时保守放行：扩展名已在白名单内，下游仍会做结构校验。
            extension.isNotEmpty()
        } ?: false
    } catch (_: Throwable) {
        false
    }
}

/** 查询文档大小；取不到时返回 null（按不拦截处理，交给下游校验）。 */
private fun queryDocumentSize(context: Context, uri: Uri): Long? = try {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.SIZE),
        null,
        null,
        null
    )?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (idx != -1 && cursor.moveToFirst()) cursor.getLong(idx) else null
    }
} catch (_: Throwable) {
    null
}
