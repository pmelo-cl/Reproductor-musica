package com.example.reproductormusica.utils

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class AlbumCoverPalette(
    val primary: Color,
    val secondary: Color
)

object AlbumCoverColorExtractor {
    suspend fun extract(context: Context, uri: Uri?): AlbumCoverPalette? =
        withContext(Dispatchers.IO) {
            if (uri == null) return@withContext null
            runCatching {
                val resolver = context.applicationContext.contentResolver
                resolver.openInputStream(uri)?.use { input ->
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = 8
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    val bitmap = BitmapFactory.decodeStream(input, null, options)
                        ?: return@use null
                    val buckets = HashMap<Int, Bucket>()
                    val hsv = FloatArray(3)
                    for (y in 0 until bitmap.height step 2) {
                        for (x in 0 until bitmap.width step 2) {
                            val pixel = bitmap.getPixel(x, y)
                            AndroidColor.colorToHSV(pixel, hsv)
                            val saturation = hsv[1]
                            val value = hsv[2]
                            if (saturation < 0.22f || value < 0.18f || value > 0.96f) continue
                            val red = AndroidColor.red(pixel)
                            val green = AndroidColor.green(pixel)
                            val blue = AndroidColor.blue(pixel)
                            val key = ((red shr 4) shl 8) or ((green shr 4) shl 4) or (blue shr 4)
                            val bucket = buckets.getOrPut(key) { Bucket() }
                            bucket.count++
                            bucket.red += red
                            bucket.green += green
                            bucket.blue += blue
                            bucket.saturation += saturation
                        }
                    }
                    bitmap.recycle()
                    val candidates = buckets.values
                        .sortedByDescending { it.count * (0.65f + it.saturation / it.count.coerceAtLeast(1)) }
                    val primary = candidates.firstOrNull()?.toColor() ?: return@use null
                    val primaryHsv = FloatArray(3).also {
                        AndroidColor.colorToHSV(primary.toArgb(), it)
                    }
                    val secondary = candidates.firstOrNull { candidate ->
                        val color = candidate.toColor()
                        val hsvCandidate = FloatArray(3).also {
                            AndroidColor.colorToHSV(color.toArgb(), it)
                        }
                        val hueDistance = abs(primaryHsv[0] - hsvCandidate[0]).let { minOf(it, 360f - it) }
                        hueDistance >= 24f && candidate.count >= 2
                    }?.toColor() ?: primary.copy(alpha = 0.82f)
                    AlbumCoverPalette(primary, secondary)
                }
            }.getOrNull()
        }

    private data class Bucket(
        var count: Int = 0,
        var red: Long = 0,
        var green: Long = 0,
        var blue: Long = 0,
        var saturation: Float = 0f
    ) {
        fun toColor(): Color = Color(
            AndroidColor.rgb(
                (red / count.coerceAtLeast(1)).toInt(),
                (green / count.coerceAtLeast(1)).toInt(),
                (blue / count.coerceAtLeast(1)).toInt()
            )
        )
    }
}
