package com.wdtt.client.ui.components.surface

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import android.os.Build

/**
 * Two gradients multiplied: the colours of one, kept as much as the other allows.
 *
 * Before Android 9 the system cannot put together two shaders of one kind: it drew the shape
 * in plain white, a circle over half of the main screen. There the second one is drawn into
 * a small picture first: a picture and a gradient it can. (A layer of its own for the light
 * did not do: Android 8 cuts it to the size of the button.)
 */
internal class MaskedLight(antiAlias: Boolean, private val gradients: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    private val paint = Paint().apply { isAntiAlias = antiAlias; isDither = true; isFilterBitmap = true }
    private var colours: Shader? = null
    private var keep: Shader? = null

    // The picture of [keep] and what it was made for.
    private var picture: Shader? = null
    private var pictureOf: Shader? = null
    private val place = FloatArray(4)

    constructor(colours: Shader, keep: Shader, antiAlias: Boolean, gradients: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) :
        this(antiAlias, gradients) {
        set(colours, keep)
    }

    fun set(colours: Shader, keep: Shader) {
        this.colours = colours
        this.keep = keep
        paint.shader = if (gradients) ComposeShader(colours, keep, PorterDuff.Mode.DST_IN) else null
    }

    /** 0..255. */
    var alpha: Int
        get() = paint.alpha
        set(value) { paint.alpha = value }

    fun rect(c: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        ready(left, top, right, bottom)
        c.drawRect(left, top, right, bottom, paint)
    }

    fun circle(c: Canvas, x: Float, y: Float, r: Float) {
        ready(x - r, y - r, x + r, y + r)
        c.drawCircle(x, y, r, paint)
    }

    private fun ready(left: Float, top: Float, right: Float, bottom: Float) {
        if (gradients) return
        val from = keep ?: return
        val fresh = pictureOf !== from || place[0] != left || place[1] != top || place[2] != right || place[3] != bottom
        if (fresh) {
            val w = (right - left).coerceAtLeast(1f)
            val h = (bottom - top).coerceAtLeast(1f)
            // Gradients are smooth: the picture may be smaller than what it is stretched over.
            val scale = minOf(1f, SIDE / maxOf(w, h))
            val bitmap = Bitmap.createBitmap((w * scale).toInt() + 1, (h * scale).toInt() + 1, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).run {
                scale(bitmap.width / w, bitmap.height / h)
                translate(-left, -top)
                drawPaint(Paint().apply { shader = from })
            }
            picture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(w / bitmap.width, h / bitmap.height); postTranslate(left, top) })
            }
            pictureOf = from
            place[0] = left; place[1] = top; place[2] = right; place[3] = bottom
        }
        if (fresh || paint.shader == null) paint.shader = ComposeShader(colours!!, picture!!, PorterDuff.Mode.DST_IN)
    }

    private companion object {
        const val SIDE = 384f
    }
}
