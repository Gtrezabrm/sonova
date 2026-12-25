package app.unstream.android.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.unstream.android.core.Track
import app.unstream.android.data.mimeForExt
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class SavedFile(val uri: String, val path: String?, val fileName: String)

/**
 * Moves a finished download into Music/Unstream.
 * API 29 and up: MediaStore insert with RELATIVE_PATH and IS_PENDING, so no
 * storage permission is needed for our own files.
 * API 26 to 28: write to the public Music/Unstream directory (needs the
 * legacy write permission the manifest already declares) and ask the media
 * scanner to index it.
 */
class MediaStoreSaver(context: Context) {
    private val appContext = context.applicationContext

    fun save(source: File, displayName: String, track: Track): SavedFile {
        val ext = source.extension.lowercase()
        val fileName = if (displayName.endsWith(".$ext", ignoreCase = true)) {
            displayName
        } else {
            "$displayName.$ext"
        }
        return if (Build.VERSION.SDK_INT >= 29) {
            saveViaMediaStore(source, fileName, ext, track)
        } else {
            saveLegacy(source, fileName)
        }
    }

    /** Roll back a saved file (cancel landed during save). */
    fun delete(saved: SavedFile) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                appContext.contentResolver.delete(Uri.parse(saved.uri), null, null)
            } else {
                saved.path?.let { File(it).delete() }
                saved.path?.let {
                    MediaScannerConnection.scanFile(
                        appContext, arrayOf(it), null, null,
                    )
                }
            }
        }
    }

    private fun saveViaMediaStore(
        source: File,
        fileName: String,
        ext: String,
        track: Track,
    ): SavedFile {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeForExt(ext))
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Unstream")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Audio.Media.TITLE, track.title)
            put(MediaStore.Audio.Media.ARTIST, track.artistLine)
            track.album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
            track.trackNumber?.takeIf { it > 0 }?.let {
                put(MediaStore.Audio.Media.TRACK, it)
            }
            track.releaseDate?.take(4)?.toIntOrNull()?.let {
                put(MediaStore.Audio.Media.YEAR, it)
            }
            track.durationSec?.takeIf { it > 0 }?.let {
                put(MediaStore.Audio.Media.DURATION, it * 1000L)
            }
        }
        val uri: Uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore insert failed for $fileName")
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Could not open $uri for writing")
            out.use { output ->
                FileInputStream(source).use { input -> input.copyTo(output, 64 * 1024) }
            }
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            // If finalize fails the row stays pending and invisible to
            // other apps: treat it as a failed save and roll it back.
            val updated = resolver.update(uri, done, null, null)
            if (updated <= 0) throw IOException("Could not finalize $fileName in MediaStore")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        // MediaStore may have renamed on a name clash. Read the real name
        // back, but never fail the save because a metadata query failed
        // after the file is already committed and visible.
        val queried = runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.MediaColumns.DATA),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val realName = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: fileName
                    SavedFile(uri.toString(), cursor.getString(1), realName)
                } else {
                    null
                }
            }
        }.getOrNull()
        return queried ?: SavedFile(uri.toString(), null, fileName)
    }

    private fun saveLegacy(source: File, fileName: String): SavedFile {
        @Suppress("DEPRECATION")
        val musicDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_MUSIC,
        )
        val dir = File(musicDir, "Unstream")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create ${dir.absolutePath}")
        }
        var dest = File(dir, fileName)
        var n = 2
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "")
        while (dest.exists()) {
            dest = File(dir, if (ext.isEmpty()) "$stem ($n)" else "$stem ($n).$ext")
            n++
        }
        try {
            FileInputStream(source).use { input ->
                dest.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
        } catch (e: Exception) {
            // Never leave a half copied file in the music folder.
            runCatching { dest.delete() }
            throw e
        }
        MediaScannerConnection.scanFile(
            appContext, arrayOf(dest.absolutePath), null, null,
        )
        return SavedFile(Uri.fromFile(dest).toString(), dest.absolutePath, dest.name)
    }
}
