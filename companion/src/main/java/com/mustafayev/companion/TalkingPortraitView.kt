package com.mustafayev.companion

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

internal class TalkingPortraitView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mouthPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imageDestination = RectF()
    private val mouthBounds = RectF()
    private var bitmap: Bitmap? = null
    private var faceBounds: RectF? = null
    private var mouthOpenAmount = 0f
    private var speaking = false
    private val mouthAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 190
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener {
            mouthOpenAmount = it.animatedValue as Float
            invalidate()
        }
    }

    fun setPortrait(bitmap: Bitmap, faceBounds: RectF) {
        this.bitmap = bitmap
        this.faceBounds = RectF(faceBounds)
        invalidate()
    }

    fun setSpeaking(speaking: Boolean) {
        if (this.speaking == speaking) return
        this.speaking = speaking
        if (speaking) {
            mouthAnimator.start()
        } else {
            mouthAnimator.cancel()
            mouthOpenAmount = 0f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = bitmap ?: return
        val scale = minOf(width / image.width.toFloat(), height / image.height.toFloat())
        val drawnWidth = image.width * scale
        val drawnHeight = image.height * scale
        val left = (width - drawnWidth) / 2f
        val top = (height - drawnHeight) / 2f
        imageDestination.set(left, top, left + drawnWidth, top + drawnHeight)
        canvas.drawBitmap(image, null, imageDestination, imagePaint)

        val face = faceBounds ?: return
        val faceScaleX = drawnWidth / image.width
        val faceScaleY = drawnHeight / image.height
        val centerX = left + face.centerX() * faceScaleX
        val centerY = top + (face.top + face.height() * 0.72f) * faceScaleY
        val mouthWidth = face.width() * faceScaleX * 0.38f
        val mouthHeight = face.height() * faceScaleY * (0.035f + mouthOpenAmount * 0.15f)
        mouthBounds.set(
            centerX - mouthWidth / 2f,
            centerY - mouthHeight / 2f,
            centerX + mouthWidth / 2f,
            centerY + mouthHeight / 2f
        )
        mouthPaint.color = Color.rgb(94, 29, 42)
        canvas.drawOval(mouthBounds, mouthPaint)
        if (mouthOpenAmount > 0.16f) {
            mouthPaint.color = Color.rgb(36, 20, 25)
            val inside = RectF(mouthBounds).apply {
                inset(mouthWidth * 0.12f, mouthHeight * 0.18f)
            }
            canvas.drawOval(inside, mouthPaint)
        }
    }

    override fun onDetachedFromWindow() {
        setSpeaking(false)
        super.onDetachedFromWindow()
    }
}
