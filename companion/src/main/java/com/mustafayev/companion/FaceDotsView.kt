package com.mustafayev.companion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

internal class FaceDotsView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var points: List<Pair<Float, Float>> = emptyList()
    private var sourceWidth = 0f
    private var sourceHeight = 0f
    private var centerCrop = false
    private var mirrorX = false

    fun setLandmarks(
        points: List<Pair<Float, Float>>,
        sourceWidth: Float,
        sourceHeight: Float,
        centerCrop: Boolean = false,
        mirrorX: Boolean = false
    ) {
        this.points = points
        this.sourceWidth = sourceWidth
        this.sourceHeight = sourceHeight
        this.centerCrop = centerCrop
        this.mirrorX = mirrorX
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sourceWidth <= 0f || sourceHeight <= 0f) return
        val scale = if (centerCrop) {
            maxOf(width / sourceWidth, height / sourceHeight)
        } else {
            minOf(width / sourceWidth, height / sourceHeight)
        }
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f
        paint.color = Color.rgb(65, 225, 190)
        paint.setShadowLayer(3f, 0f, 0f, Color.BLACK)
        val radius = (resources.displayMetrics.density * 2.2f).coerceAtLeast(1.5f)
        points.forEach { (rawX, y) ->
            val x = if (mirrorX) sourceWidth - rawX else rawX
            canvas.drawCircle(offsetX + x * scale, offsetY + y * scale, radius, paint)
        }
        paint.clearShadowLayer()
    }
}
