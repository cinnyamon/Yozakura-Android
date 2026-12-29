package dev.toyai.yozakura.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** At most this many photos ride along with one send. */
const val MAX_ATTACHMENTS = 3

/** Longest side an attachment keeps after downscaling. */
private const val MAX_ATTACHMENT_SIDE = 768

/**
 * One attached photo as a rounded tile. [onRemove] adds the little X badge;
 * sent bubbles pass null so the tile is display-only.
 */
@Composable
fun AttachmentTile(
    url: String,
    tileSize: Dp,
    onRemove: (() -> Unit)? = null,
) {
    val bitmap = remember(url) { decodeDataUrlBitmap(url) }
    Box(modifier = Modifier.size(tileSize)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = if (onRemove != null) "Attached photo" else "Photo in this message",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Lucide.X,
                    contentDescription = "Remove photo",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

/** A row of attachment tiles, e.g. above a sent bubble. */
@Composable
fun AttachmentThumbnails(images: List<String>, tileSize: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        images.forEach { url -> AttachmentTile(url, tileSize) }
    }
}

/**
 * Reads one picked photo, downscales it so its longest side fits the budget,
 * and returns it as a JPEG data URL. Done off the main thread; null when the
 * URI cannot be read.
 */
suspend fun encodeAttachment(resolver: ContentResolver, uri: Uri): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            // Sample down by powers of two first so a 12MP photo never lands
            // whole in memory, then scale exactly to the budget side.
            var sample = 1
            val halfW = bounds.outWidth / 2
            val halfH = bounds.outHeight / 2
            while (halfW / sample >= MAX_ATTACHMENT_SIDE &&
                   halfH / sample >= MAX_ATTACHMENT_SIDE) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null
            val scale = minOf(
                1f,
                MAX_ATTACHMENT_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height),
            )
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else bitmap
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            if (scaled !== bitmap) {
                bitmap.recycle()
                scaled.recycle()
            }
            "data:image/jpeg;base64," + android.util.Base64.encodeToString(
                out.toByteArray(), android.util.Base64.NO_WRAP,
            )
        }.getOrNull()
    }

/** Decodes a stored data URL back into a bitmap for display. */
fun decodeDataUrlBitmap(url: String): Bitmap? = runCatching {
    val comma = url.indexOf(',')
    if (comma < 0) return null
    val bytes = android.util.Base64.decode(
        url.substring(comma + 1), android.util.Base64.DEFAULT,
    )
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()