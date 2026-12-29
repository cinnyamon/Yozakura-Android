package dev.toyai.yozakura.data

import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.ByteArrayOutputStream

/**
 * Shrinks MuSe catalog photos on the fly. The vendor CDN serves full-size
 * PNGs (hundreds of KB, some megabytes) but the UI never renders one larger
 * than the 120dp dashboard hero, so the interceptor downscales every catalog
 * image to [MAX_SIDE] and re-encodes it before Coil sees it. Coil's disk
 * cache then stores the small copy: a few KB per device, instant offline
 * replays, and no APK bloat.
 *
 * Only the vendor image host is touched; character avatars and anything else
 * pass through byte for byte.
 */
internal object DeviceImageShrinker : Interceptor {

    /** Longest side kept; covers the largest render slot with room to spare. */
    private const val MAX_SIDE = 384

    /** Lossy quality; at 384px the difference from the original is invisible. */
    private const val QUALITY = 80

    /** Catalog photos live on this host, and nothing else is rewritten. */
    private const val HOST_SUFFIX = "zlmicro.com"

    private val PNG = "image/png".toMediaType()
    private val WEBP = "image/webp".toMediaType()

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (!response.isSuccessful) return response
        if (!response.request.url.host.endsWith(HOST_SUFFIX, ignoreCase = true)) return response
        if (response.body?.contentType()?.type != "image") return response
        // The body can only be read once, so keep the bytes and rebuild the
        // response from them whether or not shrinking succeeds.
        val original = response.body?.bytes() ?: return response
        val shrunk = runCatching { shrink(original) }.getOrNull()
        val body = if (shrunk != null) {
            shrunk.first.toResponseBody(shrunk.second)
        } else {
            original.toResponseBody(response.body?.contentType())
        }
        return response.newBuilder()
            .body(body)
            .header("Content-Length", body.contentLength().toString())
            .build()
    }

    /**
     * Downscale to [MAX_SIDE] and re-encode: opaque photos become small lossy
     * WebP, images with transparency stay PNG so the alpha survives
     * (flattening them would paint a white box into the dark UI). Null when
     * the bytes are not a decodable image.
     */
    private fun shrink(bytes: ByteArray): Pair<ByteArray, MediaType>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Sample down by powers of two first so a huge photo never lands
        // whole in memory, then scale exactly to the budget.
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE &&
               bounds.outHeight / (sample * 2) >= MAX_SIDE) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        val format = if (hasTransparency(bitmap)) CompressFormat.PNG else CompressFormat.WEBP
        val encoded = bitmap.compress(format, QUALITY, out)
        if (bitmap !== decoded) bitmap.recycle()
        if (!encoded) return null
        return out.toByteArray() to if (format == CompressFormat.PNG) PNG else WEBP
    }

    /** True when any pixel is meaningfully transparent (alpha below 250). */
    private fun hasTransparency(bitmap: Bitmap): Boolean {
        val width = bitmap.width
        val pixels = IntArray(width * bitmap.height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, bitmap.height)
        return pixels.any { it ushr 24 < 250 }
    }
}