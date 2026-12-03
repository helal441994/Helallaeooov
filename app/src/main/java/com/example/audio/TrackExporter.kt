package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

object TrackExporter {

    fun saveToDownloadsOrShare(
        context: Context,
        sourcePath: String,
        displayName: String,
        mimeType: String
    ): Result<String> {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) {
            return Result.failure(IllegalStateException("الملف غير موجود"))
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AlhanStudio")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("تعذر إنشاء الملف في التنزيلات"))

                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("تم الحفظ في Downloads/AlhanStudio/$displayName")
            } catch (e: Exception) {
                Result.failure(e)
            }
        } else {
            val shared = shareTrack(context, sourcePath, mimeType, "حفظ أو مشاركة المقطوعة")
            if (shared) {
                Result.success("تم فتح نافذة الحفظ والمشاركة للملف $displayName")
            } else {
                Result.failure(IllegalStateException("تعذر مشاركة الملف"))
            }
        }
    }

    fun shareTrack(
        context: Context,
        sourcePath: String,
        mimeType: String,
        chooserTitle: String
    ): Boolean {
        val file = File(sourcePath)
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
