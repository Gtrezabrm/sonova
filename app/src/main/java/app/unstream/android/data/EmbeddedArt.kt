package app.unstream.android.data

import android.net.Uri

/**
 * Cover address for a local file. MediaStore album art is shared by every
 * file with the same album tag, so songs tagged "Single" all showed one
 * cover. This address points at the file itself; the image loader reads the
 * picture embedded in it.
 */
object EmbeddedArt {
    const val SCHEME = "audioart"
    const val PARAM_TRACK = "track"
    const val PARAM_ALBUM = "album"

    private const val LEGACY_PREFIX = "content://media/external/audio/albumart/"

    /** Album tags that do not name a real album. */
    private val GENERIC_ALBUM = Regex(
        "^[\\s\\[(\\-]*(singles?|unknown( album)?|<unknown>|تک ?آهنگ|سینگل)" +
            "([\\s\\])\\-|.].*)?$",
        RegexOption.IGNORE_CASE,
    )

    fun isGenericAlbum(album: String?): Boolean =
        album.isNullOrBlank() || GENERIC_ALBUM.matches(album.trim())

    /** [albumId] is only a fallback, and only for real albums. */
    fun url(trackUri: String, album: String?, albumId: Long): String {
        val builder = Uri.Builder().scheme(SCHEME).authority("local")
            .appendQueryParameter(PARAM_TRACK, trackUri)
        if (albumId > 0 && !isGenericAlbum(album)) {
            builder.appendQueryParameter(PARAM_ALBUM, LEGACY_PREFIX + albumId)
        }
        return builder.build().toString()
    }

    /** True for the shared album art addresses saved by older versions. */
    fun isLegacy(url: String?): Boolean = url?.startsWith(LEGACY_PREFIX) == true
}
