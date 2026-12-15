package com.musicgnom.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

private val mixThumbCache = LruCache<Int, ImageBitmap>(24)

private fun thumbnail(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 384) opts.inSampleSize *= 2
    return decode(opts)
}

internal fun encodeArt(resolver: ContentResolver, uri: Uri): String {
    val bitmap = thumbnail { opts ->
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } ?: error("Не удалось открыть изображение")
    val output = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
    return "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
}

internal fun cachedMixThumbnail(art: String): ImageBitmap? {
    if (!art.startsWith("data:image/")) return null
    return mixThumbCache.get(art.hashCode())
}

internal fun mixThumbnail(art: String): ImageBitmap? {
    if (!art.startsWith("data:image/") || art.length > 4_000_000) return null
    val key = art.hashCode()
    mixThumbCache.get(key)?.let { return it }
    return runCatching {
        val bytes = Base64.decode(art.substringAfter(','), Base64.DEFAULT)
        thumbnail { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
            ?.also { it.prepareToDraw() }
            ?.asImageBitmap()
            ?.also { mixThumbCache.put(key, it) }
    }.getOrNull()
}
