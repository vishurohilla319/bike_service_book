package com.mybikeservicebook.app.data.remote

import android.content.Context
import android.util.Base64
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.map.Mapper
import coil.request.Options
import com.mybikeservicebook.app.data.local.SessionManager
import okio.Buffer
import okio.source
import java.io.File

data class NeonFileRef(val fileId: String)

class NeonFileMapper : Mapper<String, NeonFileRef> {
    override fun map(data: String, options: Options): NeonFileRef? {
        if (!data.startsWith(NEON_FILE_SCHEME)) return null
        val id = data.removePrefix(NEON_FILE_SCHEME).trim()
        return if (id.isNotBlank()) NeonFileRef(id) else null
    }
}

class NeonImageFetcher(
    private val context: Context,
    private val ref: NeonFileRef
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val userId = SessionManager.currentUser.value?.uid ?: return null
        val cacheDir = File(context.cacheDir, "neon_media").apply { mkdirs() }
        val cachedFile = File(cacheDir, ref.fileId)

        if (cachedFile.exists() && cachedFile.length() > 0L) {
            return SourceResult(
                source = ImageSource(
                    source = Buffer().apply { writeAll(cachedFile.source()) },
                    context = context
                ),
                mimeType = "image/jpeg",
                dataSource = DataSource.DISK
            )
        }

        val rows = NeonDatabaseClient.query(
            sql = """
                SELECT mime_type, encode(data, 'base64') AS data_b64
                FROM media_files
                WHERE id = $1 AND user_id = $2
                LIMIT 1
            """.trimIndent(),
            params = listOf(ref.fileId, userId)
        )
        val row = rows.firstOrNull() ?: return null
        val b64 = row.getStringOrEmpty("data_b64").replace("\n", "").replace("\r", "")
        if (b64.isBlank()) return null

        val bytes = Base64.decode(b64, Base64.DEFAULT)
        runCatching { cachedFile.writeBytes(bytes) }

        val mime = row.getStringOrEmpty("mime_type").ifBlank { "image/jpeg" }
        return SourceResult(
            source = ImageSource(
                source = Buffer().apply { write(bytes) },
                context = context
            ),
            mimeType = mime,
            dataSource = DataSource.NETWORK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<NeonFileRef> {
        override fun create(data: NeonFileRef, options: Options, imageLoader: ImageLoader): Fetcher {
            return NeonImageFetcher(context, data)
        }
    }
}

const val NEON_FILE_SCHEME = "neon-file://"
