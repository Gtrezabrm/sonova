package app.unstream.android.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import app.unstream.android.data.EmbeddedArt
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import okio.Buffer

/** Loads the cover stored inside an audio file. */
class EmbeddedArtFetcher(
    private val data: Uri,
    private val context: Context,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val track = Uri.parse(requireNotNull(data.getQueryParameter(EmbeddedArt.PARAM_TRACK)))
        val retriever = MediaMetadataRetriever()
        val picture = try {
            runCatching {
                retriever.setDataSource(context, track)
                retriever.embeddedPicture
            }.getOrNull()
        } finally {
            retriever.release()
        }
        val source = Buffer().write(picture ?: error("No embedded cover"))
        return SourceResult(ImageSource(source, context), null, DataSource.DISK)
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == EmbeddedArt.SCHEME) {
                EmbeddedArtFetcher(data, options.context)
            } else {
                null
            }
    }
}
