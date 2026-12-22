package app.lubemate.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

object PhotoUtil {
    /** Reduz para no máximo 2048 px e JPEG 85 %, respeitando a orientação da foto. */
    fun compress(context: Context, uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val bmp = decodeScaled(bytes, 2048) ?: return bytes
        val rotation = runCatching {
            androidx.exifinterface.media.ExifInterface(bytes.inputStream()).rotationDegrees
        }.getOrDefault(0)
        val oriented = if (rotation == 0) bmp else Bitmap.createBitmap(
            bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }, true)
        return ByteArrayOutputStream().use { out -> oriented.compress(Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray() }
    }

    /** Apaga uma fotografia guardada pela própria app (câmara ou cópia da galeria). */
    fun deleteLocal(context: Context, uri: Uri) {
        if (uri.authority == "${context.packageName}.files") {
            uri.lastPathSegment?.let { File(File(context.filesDir, "photos"), it).delete() }
        }
    }
}
