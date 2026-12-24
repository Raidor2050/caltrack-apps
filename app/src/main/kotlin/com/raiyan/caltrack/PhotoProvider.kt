package com.raiyan.caltrack

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Minimal file provider so the camera app can write a full-size photo into our private folder. */
class PhotoProvider : ContentProvider() {
    override fun onCreate() = true
    private fun fileFor(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (name.contains('/') || name.contains("..")) return null
        return File(dir(context!!), name)
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = fileFor(uri) ?: return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }
    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val f = fileFor(uri)
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            if (f != null) addRow(arrayOf<Any>(f.name, f.length()))
        }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun dir(ctx: Context): File = File(ctx.filesDir, "photos").apply { mkdirs() }
        fun newFile(ctx: Context): File = File(dir(ctx), "meal_${System.currentTimeMillis()}.jpg")
        fun uriFor(ctx: Context, f: File): Uri = Uri.parse("content://${ctx.packageName}.photos/${f.name}")

        /**
         * Shrinks a freshly taken / picked photo in place to at most [maxPx] on the long side, upright, JPEG 85.
         * Run off the main thread. Keeps the original if anything goes wrong.
         */
        fun downsampleInPlace(path: String, maxPx: Int = 1280): Boolean = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) return false
            val rot = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
            val long = maxOf(o.outWidth, o.outHeight)
            if (long <= maxPx && rot == 0f) return true
            var s = 1
            while (long / (s * 2) >= maxPx) s *= 2
            var bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return false
            val k = maxPx.toFloat() / maxOf(bmp.width, bmp.height)
            val m = Matrix()
            if (k < 1f) m.postScale(k, k)
            if (rot != 0f) m.postRotate(rot)
            if (!m.isIdentity) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            val tmp = File("$path.tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
            tmp.renameTo(File(path))
        }.getOrDefault(false)

        /** Decodes a small, upright thumbnail for display. */
        fun thumb(path: String, maxPx: Int): Bitmap? = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= maxPx && o.outHeight / (s * 2) >= maxPx) s *= 2
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
            val rot = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
            if (rot == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
        }.getOrNull()
    }
}
