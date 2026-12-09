package com.richardforjoe.oware.board

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.richardforjoe.oware.R
import com.richardforjoe.oware.engine.Player
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The board's art at the size one board draws it: the slab baked whole, and each carved piece
 * scaled once. The pictures come from the iOS asset catalogue (`scripts/export-android-assets.py`)
 * and the sizes from the iOS `BoardScene.relayout`, so both boards are the same object.
 * Made again only when the board changes size.
 */
internal class BoardSprites(
    val slab: ImageBitmap,
    val pit: ImageBitmap,
    val trough: ImageBitmap,
    /** Indexed by `Player.rawValue`: gold for South, red for North. */
    val rings: List<ImageBitmap>,
    /** Null when the board has no rails (it lies wide, or is too narrow). */
    val rails: List<ImageBitmap?>,
    val plaques: List<ImageBitmap?>,
    val seeds: List<ImageBitmap>,
) {
    companion object {
        private val seedArt = listOf(
            R.drawable.seed1, R.drawable.seed2, R.drawable.seed3, R.drawable.seed4,
            R.drawable.seed5, R.drawable.seed6, R.drawable.seed7, R.drawable.seed8,
        )

        /**
         * The last boards baked, by size: a new screen with a board the same size as the last one
         * (the next lesson step, the next riddle, back to a game) draws at once instead of decoding
         * and scaling every picture again. Two: the phone upright and on its side.
         */
        private val baked = object : LinkedHashMap<Pair<BoardLayout, Float>, BoardSprites>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<BoardLayout, Float>, BoardSprites>) = size > 2
        }

        /** [make], or the sprites already baked for a board this size. */
        fun cached(resources: Resources, layout: BoardLayout, point: Float): BoardSprites =
            synchronized(baked) { baked.getOrPut(layout to point) { make(resources, layout, point) } }

        /** [point] is how many pixels one iOS point (one dp) is on this screen. */
        fun make(resources: Resources, layout: BoardLayout, point: Float): BoardSprites {
            fun art(id: Int): Bitmap = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
            fun piece(id: Int, width: Float, height: Float): ImageBitmap = art(id).scaledTo(width, height).asImageBitmap()

            val pit = layout.pitSpriteDiameter
            val ring = layout.ringDiameter
            val seed = layout.seedRadius * 2.3f
            // The trough keeps its own proportions and lies along the bowl's long side.
            val bowl = layout.storeRect(Player.South)
            val troughLength = max(bowl.width, bowl.height) / BoardLayout.TROUGH_BOWL_FRACTION
            return BoardSprites(
                slab = slab(art(R.drawable.wood), layout, point).asImageBitmap(),
                pit = piece(R.drawable.pit, pit, pit),
                trough = piece(R.drawable.trough, troughLength, troughLength / BoardLayout.TROUGH_ASPECT),
                rings = listOf(piece(R.drawable.ring_gold, ring, ring), piece(R.drawable.ring_red, ring, ring)),
                rails = listOf(R.drawable.rail_gold, R.drawable.rail_red).mapIndexed { side, id ->
                    layout.railRect(Player.entries[side])?.let { piece(id, it.width, it.height) }
                },
                plaques = listOf(R.drawable.plaque_gold, R.drawable.plaque_red).mapIndexed { side, id ->
                    layout.plaqueRect(Player.entries[side])?.let { piece(id, it.width, it.height) }
                },
                seeds = seedArt.map { piece(it, seed, seed) },
            )
        }

        /**
         * The slab, as the iOS `BoardTexture.make` bakes it: one tile of the wood over a rounded
         * silhouette, a warm key light from the upper left, a dark vignette so the hollows read
         * as depth, and a worn, slightly lighter edge where hands rest. Under it, the two soft
         * shadows the scene lays beneath the board.
         */
        private fun slab(wood: Bitmap, layout: BoardLayout, point: Float): Bitmap {
            val width = max(1, layout.width.roundToInt())
            val height = max(1, layout.height.roundToInt())
            val w = width.toFloat()
            val h = height.toFloat()
            val cell = layout.cell
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val corner = layout.cornerRadius

            // The lit wood, square-cornered; the silhouette is cut from it below.
            val lit = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(lit).apply {
                // One tile covers the whole slab, so no repeat is visible.
                val tile = max(w, h) * 1.02f
                drawBitmap(wood, null, RectF(0f, 0f, tile, tile), paint)

                // Key light: warm lift from the upper left, gentle fall-off to the lower right.
                paint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(Color.argb(46, 255, 217, 153), Color.argb(0, 0, 0, 0), Color.argb(71, 0, 0, 0)),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
                )
                drawRect(0f, 0f, w, h, paint)
                // Vignette toward the edges.
                paint.shader = RadialGradient(
                    w / 2, h / 2, max(w, h) * 0.62f,
                    intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(89, 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                )
                drawRect(0f, 0f, w, h, paint)
                paint.shader = null

                // Worn, slightly lighter edge where hands rest.
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2 * point
                paint.color = Color.argb(89, 140, 92, 51)
                drawRoundRect(RectF(point, point, w - point, h - point), corner - point, corner - point, paint)
                paint.style = Paint.Style.FILL
            }

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            fun shadow(dx: Float, dy: Float, grow: Float, radius: Float, alpha: Float) {
                paint.color = Color.argb((alpha * 255).roundToInt(), 0, 0, 0)
                canvas.drawRoundRect(RectF(dx - grow, dy - grow, w + dx + grow, h + dy + grow), radius, radius, paint)
            }
            shadow(cell * 0.06f, cell * 0.14f, cell * 0.08f, cell * 0.7f, 0.28f)
            shadow(cell * 0.03f, cell * 0.06f, cell * 0.02f, cell * 0.55f, 0.5f)

            paint.color = Color.WHITE
            paint.shader = BitmapShader(lit, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(0f, 0f, w, h), corner, corner, paint)
            return bitmap
        }

        /**
         * Scaled to a size in pixels. A carved pit is drawn at a fifth of its art's size; halving
         * first keeps its rim smooth, where one big step would leave it ragged.
         */
        private fun Bitmap.scaledTo(width: Float, height: Float): Bitmap {
            val w = max(1, width.roundToInt())
            val h = max(1, height.roundToInt())
            var current = this
            while (current.width >= w * 2 && current.height >= h * 2) {
                current = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
            }
            return if (current.width == w && current.height == h) current else Bitmap.createScaledBitmap(current, w, h, true)
        }
    }
}
