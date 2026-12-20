package com.ultron.ai.brain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream

object Media {
    private const val MAX_BYTES = 12 * 1024 * 1024

    fun bitmapToAttachment(b: Bitmap): Attachment {
        val max = 1600
        val scale = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
        val bm = if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true) else b
        val out = ByteArrayOutputStream()
        bm.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Attachment("image/jpeg", out.toByteArray())
    }

    /** Returns null if too large / unreadable. */
    fun fromUri(ctx: Context, uri: Uri, mimeHint: String?): Attachment? {
        val mime = mimeHint ?: ctx.contentResolver.getType(uri) ?: return null
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > MAX_BYTES) return null
        if (!mime.startsWith("image/")) return Attachment(mime, bytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return bitmapToAttachment(bmp)
    }
}
