@file:androidx.annotation.OptIn(UnstableApi::class)

package com.pwnall.pwnger

import android.content.ContentResolver
import android.media.MediaDataSource
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.muxer.SeekableMuxerOutput
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import uniffi.msgr.Session
import uniffi.msgr.largest

/** The database keeps files in pieces of this size: reading less costs the same. */
private const val PIECE = 7 * 16_384

/** A file of the encrypted database by its number. Nothing here ever lies open on the phone. */
fun blobUri(blob: Long): Uri = "blob://$blob".toUri()

/** Errors of the core as the errors of files that players and writers expect. */
private inline fun <T> io(work: () -> T): T = try {
    work()
} catch (e: IOException) {
    throw e
} catch (e: Exception) {
    // A closed database throws whatever it likes.
    throw IOException(e)
}

/** Reads a file of the database from any place. Keeps the last piece: players ask for a few bytes at a time. */
class Pieces(private val session: Session, private val blob: Long) {
    val size = io { session.fileSize(blob) }
    private var first = -1L
    private var piece = ByteArray(0)

    /** How many bytes were read, or -1 at the end. */
    fun read(at: Long, into: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (at >= size) return -1
        val start = at / PIECE * PIECE
        if (start != first) {
            piece = io { session.readFile(blob, start, PIECE) }
            first = start
        }
        val from = (at - start).toInt()
        val got = minOf(length, piece.size - from)
        if (got <= 0) return -1
        piece.copyInto(into, offset, from, from + got)
        return got
    }
}

/** The same for ExoPlayer and Transformer. */
class BlobSource(private val session: Session) : BaseDataSource(false) {
    private var uri: Uri? = null
    private var file: Pieces? = null
    private var at = 0L
    private var left = 0L

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        val file = Pieces(session, spec.uri.host.orEmpty().toLongOrNull() ?: throw IOException())
        if (spec.position > file.size) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        this.file = file
        uri = spec.uri
        at = spec.position
        left = file.size - at
        if (spec.length != C.LENGTH_UNSET.toLong()) left = minOf(left, spec.length)
        transferStarted(spec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val got = file!!.read(at, buffer, offset, minOf(length.toLong(), left).toInt())
        if (got < 0) return C.RESULT_END_OF_INPUT
        at += got
        left -= got
        bytesTransferred(got)
        return got
    }

    override fun getUri() = uri

    override fun close() {
        if (file != null) transferEnded()
        file = null
        uri = null
    }
}

/** Opens our files itself and leaves the others to `rest`. */
class Sources(private val session: Session, private val rest: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val ours = BlobSource(session)
        val theirs = rest.createDataSource()
        return object : DataSource by theirs {
            private var now: DataSource = theirs
            override fun open(spec: DataSpec): Long {
                now = if (spec.uri.scheme == "blob") ours else theirs
                return now.open(spec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int) = now.read(buffer, offset, length)
            override fun getUri() = now.uri
            override fun getResponseHeaders() = now.responseHeaders
            override fun close() = now.close()
        }
    }
}

/** The same for the system: it takes the picture and the length out of a video. */
class BlobMedia(session: Session, blob: Long) : MediaDataSource() {
    private val file = Pieces(session, blob)
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) = file.read(position, buffer, offset, size)
    override fun getSize() = file.size
    override fun close() {}
}

/** Where a video is written. The writer goes back to correct the beginning and leaves room for more behind the end. */
class BlobOutput(private val session: Session, private val blob: Long) : SeekableMuxerOutput {
    private var open = true

    /** How much is in the database. */
    private var size = 0L

    /** Not written yet: many small writes cost as much as one. */
    private val ready = ByteBuffer.allocateDirect(PIECE)
    private var start = 0L

    override fun write(from: ByteBuffer): Int {
        if (!open) throw ClosedChannelException()
        val all = from.remaining()
        while (from.hasRemaining()) {
            val part = minOf(from.remaining(), ready.remaining())
            ready.put(from.slice().limit(part) as ByteBuffer)
            from.position(from.position() + part)
            if (!ready.hasRemaining()) flush()
        }
        return all
    }

    private fun flush() {
        val next = position
        ready.flip()
        if (ready.hasRemaining()) {
            // The database keeps no holes, while the writer jumps over the room it reserves.
            while (size < start) {
                val gap = ByteBuffer.allocateDirect(minOf(start - size, 8L * PIECE).toInt())
                io { session.writeFile(blob, size, gap) }
                size += gap.capacity()
            }
            io { session.writeFile(blob, start, ready) }
            size = maxOf(size, next)
        }
        ready.clear()
        start = next
    }

    override fun getPosition() = start + ready.position()

    override fun setPosition(position: Long) {
        if (position == getPosition()) return
        flush()
        start = position
    }

    override fun getSize() = if (ready.position() > 0) maxOf(size, position) else size

    override fun truncate(size: Long) {
        flush()
        if (size >= this.size) return
        io { session.cutFile(blob, size) }
        this.size = size
        start = minOf(start, size)
    }
    override fun isOpen() = open
    override fun close() {
        if (open) flush()
        open = false
    }
}

/** What another program calls its file and how much is in it, if it knows. */
class Offered(val name: String, val size: Long?)

fun ContentResolver.about(file: Uri): Offered {
    var name: String? = null
    var size: Long? = null
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    try {
        foreign {
            query(file, columns, null, null, null)?.use { row ->
                // Not every program gives all that was asked for, or in that order.
                fun at(column: String) = row.getColumnIndex(column).takeIf { it >= 0 && !row.isNull(it) }
                if (row.moveToFirst()) {
                    name = at(OpenableColumns.DISPLAY_NAME)?.let(row::getString)
                    size = at(OpenableColumns.SIZE)?.let(row::getLong)
                }
            }
        }
    } catch (_: IOException) {
        // It says nothing about the file, but the file itself may still open.
    }
    return Offered(name ?: file.named(), size?.takeIf { it > 0 })
}

/** How much is in a file whose program does not tell it. */
fun ContentResolver.room(file: Uri) = runCatching { openAssetFileDescriptor(file.theirs(), "r")?.use { it.length } }.getOrNull()?.takeIf { it > 0 }

/** What the address itself says. */
fun Uri.named() = lastPathSegment?.substringAfterLast('/') ?: "file"

/** A cloud may be silent for ever: whoever no longer waits for it is let go only by a closed stream. */
suspend fun <T> InputStream.wanted(read: suspend (InputStream) -> T): T = coroutineScope {
    use { stream ->
        val guard = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { quietly { stream.close() } } }
        read(stream).also { guard.cancel() }
    }
}

/** Copies an open file of another program into the database as it is, and closes it. `progress` gets the number of bytes. */
suspend fun Session.take(file: InputStream, progress: (Long) -> Unit): Long {
    var blob: Long? = null
    try {
        // Cancelled while it waits for the guard at the very end, it throws too.
        return file.wanted { stream ->
            val to = newFile().also { blob = it }
            val part = ByteArray(8 * PIECE)
            val out = ByteBuffer.allocateDirect(part.size)
            var at = 0L
            do {
                var got = 0
                while (got < part.size) got += stream.read(part, got, part.size - got).takeIf { it > 0 } ?: break
                if (at + got > largest()) throw TooLong()
                if (got > 0) writeFile(to, at, out.apply { clear() }.put(part, 0, got).apply { flip() })
                at += got
                progress(at)
            } while (got == part.size)
            to
        }
    } catch (e: Throwable) {
        quietly { blob?.let(::dropFile) }
        throw e
    }
}

/** Copies a file out of the database by parts: a whole one would not fit into memory. */
fun Session.give(blob: Long, to: OutputStream) {
    val size = fileSize(blob)
    var at = 0L
    while (at < size) {
        val part = readFile(blob, at, 8 * PIECE)
        if (part.isEmpty()) throw IOException()
        to.write(part)
        at += part.size
    }
}

/** More than a letter can carry. */
class TooLong : IOException()
