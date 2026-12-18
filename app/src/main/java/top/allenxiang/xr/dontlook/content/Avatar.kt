package top.allenxiang.xr.dontlook.content

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private val memory = LruCache<String, ImageBitmap>(24)

private fun fetchAvatar(url: String): ImageBitmap? {
    memory[url]?.let { return it }
    val connection = URL(url).openConnection() as? HttpsURLConnection ?: return null
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 3500
        connection.readTimeout = 4000
        if (connection.responseCode != 200) return null
        val max = 2 * 1024 * 1024
        val bytes = connection.inputStream.use { it.readNBytes(max + 1) }
        if (bytes.size > max) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..8192 || options.outHeight !in 1..8192) return null
        options.inJustDecodeBounds = false
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 240) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
            ?.also { memory.put(url, it) }
    } finally { connection.disconnect() }
}

@Composable
fun Avatar(url: String?, side: Int) {
    key(url) {
        val portrait by produceState<ImageBitmap?>(null, url) {
            if (url?.startsWith("https://") == true) {
                value = withContext(Dispatchers.IO) { runCatching { fetchAvatar(url) }.getOrNull() }
            }
        }
        Box(Modifier.size(side.dp).clip(CircleShape).background(gold.copy(.16f)), contentAlignment = Alignment.Center) {
            val image = portrait
            if (image == null) Glyph("person", gold, side * 2 / 3)
            else Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
