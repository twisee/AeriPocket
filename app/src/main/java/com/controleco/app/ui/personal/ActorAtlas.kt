package com.controleco.app.ui.personal

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

internal data class ActorPoseSpec(
    val path: String,
    val minBudgetPercent: Int = 0,
    val photo: PhotoFraming = PhotoFraming(1f, 1f, 0f, 0f),
)

/** Pose IDs name the artwork; the pack defines the actual budget boundaries separately. */
internal fun actorStageForProgress(progress: Float, poses: Map<Int, ActorPoseSpec>): Int =
    poses.entries.filter { progress >= it.value.minBudgetPercent / 100f }
        .maxByOrNull { it.value.minBudgetPercent }?.key
        ?: poses.entries.minByOrNull { it.value.minBudgetPercent }?.key ?: 0

internal data class PhotoFraming(val height: Float, val maxWidth: Float, val offsetX: Float, val offsetY: Float)

internal data class ActorAtlas(
    val image: ImageBitmap,
    val frameWidth: Int,
    val openAnchor: Float,
    val closedAnchor: Float,
) {
    fun placement(width: Float, height: Float, photo: PhotoFraming, closed: Boolean): ActorPlacement {
        val aspect = frameWidth.toFloat() / image.height
        val drawHeight = minOf(height * photo.height, width * photo.maxWidth / aspect)
        val drawWidth = (drawHeight * aspect).roundToInt().coerceAtLeast(1)
        val frameHeight = drawHeight.roundToInt().coerceAtLeast(1)
        val registration = if (closed) (openAnchor - closedAnchor) * drawWidth / frameWidth else 0f
        return ActorPlacement(
            ((width - drawWidth) / 2 + width * photo.offsetX + registration).roundToInt(),
            (height - frameHeight + height * photo.offsetY).roundToInt(),
            drawWidth, frameHeight,
        )
    }

    companion object {
        fun load(context: Context, path: String): ActorAtlas {
            val bitmap = context.assets.open(path).use { BitmapFactory.decodeStream(it) }
            val frameWidth = bitmap.width / 2
            require(bitmap.width % 2 == 0) { "Character atlas must contain two equal-width frames" }
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            // Align the body's alpha-weighted horizontal centre, excluding the expressive face.
            // Registration happens once per loaded atlas, never during animation frames.
            fun anchor(frame: Int): Float {
                var weightedX = 0.0; var weight = 0.0
                for (y in bitmap.height / 3 until bitmap.height step 6) for (x in 0 until frameWidth step 6) {
                    val alpha = (pixels[y * bitmap.width + frame * frameWidth + x] ushr 24) and 255
                    if (alpha > 32) { weightedX += x.toDouble() * alpha; weight += alpha }
                }
                return if (weight == 0.0) frameWidth / 2f else (weightedX / weight).toFloat()
            }
            return ActorAtlas(bitmap.asImageBitmap(), frameWidth, anchor(0), anchor(1))
        }
    }
}

internal data class ActorPlacement(val left: Int, val top: Int, val width: Int, val height: Int)
