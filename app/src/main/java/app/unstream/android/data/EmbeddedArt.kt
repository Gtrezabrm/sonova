package app.unstream.android.data

import android.net.Uri

/**
 * Cover address for a local file. MediaStore album art is shared by every
 * file with the same album name (the "Single" tag, or the folder name for
 * untagged files), so unrelated songs showed one cover. This address points
 * at the file itself; only the picture embedded in it is shown.
 */
object EmbeddedArt {
    const val SCHEME = "audioart"
    const val PARAM_TRACK = "track"

    private const val LEGACY_PREFIX = "content://media/external/audio/albumart/"

    fun url(trackUri: String): String =
        Uri.Builder().scheme(SCHEME).authority("local")
            .appendQueryParameter(PARAM_TRACK, trackUri)
            .build().toString()

    /** True for the shared album art addresses saved by older versions. */
    fun isLegacy(url: String?): Boolean = url?.startsWith(LEGACY_PREFIX) == true
}
