package com.arena.wrapper.webview

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import com.arena.wrapper.R
import java.io.File
import java.io.FileOutputStream

class BlobDownloadBridge(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun saveBase64File(base64Data: String, fileName: String, mimeType: String) {
        try {
            val payload = base64Data.substringAfter("base64,", base64Data)
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val cleanName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "export_${System.currentTimeMillis()}" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert failed")

                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(bytes)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val outFile = File(dir, cleanName)
                FileOutputStream(outFile).use { it.write(bytes) }
                MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), null, null)
            }

            mainHandler.post {
                Toast.makeText(
                    context,
                    context.getString(R.string.download_saved, cleanName),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (_: Exception) {
            mainHandler.post {
                Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val BRIDGE_NAME = "AppDownloadBridge"

        const val INJECTION_SCRIPT = """
            (function() {
                if (window.__appBlobHookInstalled) return;
                window.__appBlobHookInstalled = true;
            })();
        """

        fun buildDownloadScript(blobUrl: String, fileName: String, mimeType: String): String {
            val escapedUrl = blobUrl.replace("'", "\\'")
            val escapedName = fileName.replace("'", "\\'")
            val escapedMime = mimeType.replace("'", "\\'")
            return """
                (function() {
                    fetch('$escapedUrl')
                        .then(function(res) { return res.blob(); })
                        .then(function(blob) {
                            var reader = new FileReader();
                            reader.onloadend = function() {
                                if (window.$BRIDGE_NAME) {
                                    window.$BRIDGE_NAME.saveBase64File(
                                        reader.result,
                                        '$escapedName',
                                        blob.type || '$escapedMime'
                                    );
                                }
                            };
                            reader.readAsDataURL(blob);
                        });
                })();
            """.trimIndent()
        }
    }
}
