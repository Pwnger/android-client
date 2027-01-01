package com.pwnall.pwnger

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.StringRes
import androidx.core.graphics.scale
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import uniffi.msgr.StickerPack
import uniffi.msgr.Trouble
import uniffi.msgr.bridges
import uniffi.msgr.heaviestPack
import uniffi.msgr.isChannel
import uniffi.msgr.openPack

private const val SIDE = 2048
private const val LARGEST = 64 shl 20
private const val BLUR = 9

/** QR code cells without the quiet zone. `null` means the text is too long. */
fun qr(text: String): ByteMatrix? =
    runCatching { Encoder.encode(text, ErrorCorrectionLevel.L).matrix }.getOrNull()

/** Other people's codes in the frame do not get in the way. */
fun ours(text: String) =
    text.startsWith("msgr:") || text.startsWith("msgrsee:") || text.startsWith("msgrbox:") || isChannel(text) || bridges(text).isNotEmpty()

fun findQr(picture: LuminanceSource): String? = try {
    val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
    MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(picture)), hints).text.takeIf(::ours)
} catch (_: ReaderException) {
    null
}

/** A camera frame: luminance, rows with a stride. */
fun findQr(grey: ByteArray, stride: Int, width: Int, height: Int) =
    findQr(PlanarYUVLuminanceSource(grey, stride, height, 0, 0, width, height, false))

/** A tiny copy: stretched back, it is the blurred photo. */
fun blurred(photo: Bitmap): Bitmap = photo.scale(BLUR, (BLUR * photo.height / photo.width).coerceIn(1, 4 * BLUR))

fun shrunk(files: ContentResolver, uri: Uri) = shrunk(ImageDecoder.createSource(files, uri.theirs()), SIDE)

fun shrunk(from: ImageDecoder.Source, side: Int): Bitmap =
    foreign {
        ImageDecoder.decodeBitmap(from) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = side.toFloat() / maxOf(info.size.width, info.size.height)
            if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    }

/** A code from a picture: a screenshot or a photo of a printed sheet. */
@Throws(IOException::class)
fun findQr(files: ContentResolver, uri: Uri): String? {
    val picture = shrunk(files, uri)
    val points = IntArray(picture.width * picture.height)
    picture.getPixels(points, 0, picture.width, 0, 0, picture.width, picture.height)
    return findQr(RGBLuminanceSource(picture.width, picture.height, points))
}

/**
  * A photo for the core. The core reads JPEG, PNG and WebP itself and strips what is extra. HEIC and huge pictures
  * are first scaled down by the system: otherwise decoding would take hundreds of megabytes.
 */
@Throws(IOException::class)
fun photoOf(files: ContentResolver, uri: Uri): ByteArray {
    val seen = files.glance(uri)
    val known = seen.outMimeType in setOf("image/jpeg", "image/png", "image/webp")
    return if (known && maxOf(seen.outWidth, seen.outHeight) <= SIDE) files.read(uri).whole() else jpeg(shrunk(files, uri))
}

/** The kind and the size of a picture, without reading all of it. */
@Throws(IOException::class)
fun ContentResolver.glance(uri: Uri) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { seen -> read(uri).use { BitmapFactory.decodeStream(it, null, seen) } }

/** A picture for a sticker, whole: it may move. What the core does not read, such as HEIC, is made anew by the system. */
@Throws(IOException::class)
fun stickerOf(files: ContentResolver, uri: Uri): ByteArray {
    val other = files.glance(uri).outMimeType !in setOf(null, "image/gif", "image/jpeg", "image/png", "image/webp")
    return if (other) ByteArrayOutputStream().also { shrunk(files, uri).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() else files.read(uri).whole()
}

fun jpeg(photo: Bitmap): ByteArray = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()

/** What another program has answered. A path instead of an address could point at our own files. */
@Throws(IOException::class)
fun Uri.theirs() = also { if (scheme != ContentResolver.SCHEME_CONTENT) throw IOException("not an address") }

@Throws(IOException::class)
fun ContentResolver.read(uri: Uri): InputStream = foreign { openInputStream(uri.theirs()) }

/** All of it or nothing: a piece of a file would look like a whole one there. Until it is opened, a former file under this name is whole. */
@Throws(IOException::class)
fun writeFile(files: ContentResolver, uri: Uri, write: (OutputStream) -> Unit) {
    val to = foreign { files.openOutputStream(uri.theirs(), "wt") }
    try {
        to.use(write)
    } catch (e: Exception) {
        quietly { DocumentsContract.deleteDocument(files, uri) }
        throw e
    }
}

/** What to say about a file that has not been read or written. */
@StringRes
fun failure(e: IOException): Int {
    val full = generateSequence<Throwable>(e) { it.cause }.any { it is ErrnoException && it.errno in listOf(OsConstants.ENOSPC, OsConstants.EDQUOT) }
    return if (full) R.string.disk_full else R.string.file_failed
}

/** Another program refuses with `null`, with a `SecurityException` or with whatever its author did not think of. For us all of that means: the file has not opened. */
@Throws(IOException::class)
fun <T> foreign(open: () -> T?): T = try {
    open() ?: throw IOException("no stream")
} catch (e: RuntimeException) {
    throw IOException(e)
}

class Oversize : IOException("too large")

/** A file from outside: the size is checked while reading, not taken on trust. */
@Throws(IOException::class)
fun InputStream.pour(to: OutputStream, most: Int = LARGEST) = use { from ->
    val piece = ByteArray(64 shl 10)
    var left = most
    while (true) {
        val got = from.read(piece)
        if (got < 0) break
        left -= got
        if (left < 0) throw Oversize()
        to.write(piece, 0, got)
    }
}

@Throws(IOException::class)
fun InputStream.whole(most: Int = LARGEST): ByteArray = ByteArrayOutputStream().also { pour(it, most) }.toByteArray()

/** A set of stickers from a file with this [name]. */
@Throws(IOException::class, Trouble::class)
fun InputStream.pack(name: String): StickerPack {
    // No set is that large, and the core says so.
    val raw = try { whole(heaviestPack()) } catch (_: Oversize) { ByteArray(0) }
    return openPack(name, raw)
}
