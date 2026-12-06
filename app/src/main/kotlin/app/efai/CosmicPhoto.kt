package app.efai

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * "Kozmik fotoğraf": shares a frame of the scene only — chat content is never in the capture
 * (the renderer reads its own framebuffer, not the screen). Optional caption is drawn locally.
 */
object CosmicPhoto {
    fun share(context: Context, bitmap: Bitmap, caption: String?) {
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true).also { b ->
            val c = Canvas(b)
            // Brand signature in the corner: mark + wordmark (never any chat content).
            runCatching {
                val mark = android.graphics.BitmapFactory.decodeResource(context.resources, app.efai.core.designsystem.R.drawable.efai_mark)
                val s = (b.width * 0.075f).toInt()
                val left = b.width * 0.04f; val top = b.height - b.width * 0.04f - s
                c.drawBitmap(mark, null, android.graphics.RectF(left, top, left + s, top + s), Paint(Paint.FILTER_BITMAP_FLAG))
                mark.recycle()
                val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; alpha = 220; textSize = s * 0.42f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); setShadowLayer(6f, 0f, 1f, Color.BLACK)
                }
                c.drawText("EfAi", left + s * 1.12f, top + s * 0.66f, wp)
            }
            if (caption.isNullOrBlank()) return@also
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = b.width * 0.05f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                setShadowLayer(8f, 0f, 2f, Color.BLACK)
                textAlign = Paint.Align.CENTER
            }
            c.drawText(caption.take(60), b.width / 2f, b.height * 0.92f, p)
        }
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "efai-cosmic-${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    fun shareText(context: Context, text: String, fileName: String) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/markdown").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    fun shareFile(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }
}
