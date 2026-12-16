package com.example.camera

import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import com.example.hardware.AspectRatioMode
import com.example.hardware.SizeSpec
import kotlin.math.max
import kotlin.math.min

/**
 * Distortion-free TextureView for Camera2 preview across 4:3, 16:9, 9:16, and Full-Screen modes.
 * Computes an explicit scale + rotation Matrix so the sensor buffer is never stretched.
 */
class AutoFitTextureView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextureView(context, attrs, defStyleAttr) {

    private var aspectRatioMode: AspectRatioMode = AspectRatioMode.RATIO_4_3
    private var previewBufferSize: SizeSpec? = null
    private var displayRotation: Int = Surface.ROTATION_0

    fun setAspectRatioMode(mode: AspectRatioMode) {
        if (aspectRatioMode != mode) {
            aspectRatioMode = mode
            requestLayout()
            applyPreviewTransform()
        }
    }

    fun updatePreviewGeometry(bufferSize: SizeSpec, rotation: Int) {
        previewBufferSize = bufferSize
        displayRotation = rotation
        applyPreviewTransform()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availWidth = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
        val availHeight = MeasureSpec.getSize(heightMeasureSpec).coerceAtLeast(1)

        if (aspectRatioMode == AspectRatioMode.FULL_SCREEN) {
            setMeasuredDimension(availWidth, availHeight)
            return
        }

        val isPortrait = availHeight >= availWidth
        val targetWidthOverHeight = when (aspectRatioMode) {
            AspectRatioMode.RATIO_4_3 -> if (isPortrait) 3f / 4f else 4f / 3f
            AspectRatioMode.RATIO_16_9 -> if (isPortrait) 16f / 9f else 16f / 9f
            AspectRatioMode.RATIO_9_16 -> if (isPortrait) 9f / 16f else 16f / 9f
            AspectRatioMode.FULL_SCREEN -> availWidth.toFloat() / availHeight.toFloat()
        }

        val measuredW: Int
        val measuredH: Int
        if (availWidth.toFloat() / availHeight.toFloat() > targetWidthOverHeight) {
            measuredH = availHeight
            measuredW = (availHeight * targetWidthOverHeight).toInt().coerceIn(1, availWidth)
        } else {
            measuredW = availWidth
            measuredH = (availWidth / targetWidthOverHeight).toInt().coerceIn(1, availHeight)
        }

        setMeasuredDimension(measuredW, measuredH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyPreviewTransform()
    }

    fun applyPreviewTransform() {
        val buffer = previewBufferSize ?: return
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f || buffer.width <= 0 || buffer.height <= 0) return

        val matrix = Matrix()
        val centerX = viewW / 2f
        val centerY = viewH / 2f

        val isLandscapeDisplay = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270

        // Natural buffer orientation in Camera2 is landscape (buffer.width > buffer.height).
        // When rendered on portrait display, TextureView implicitly rotates buffer by 90 deg,
        // meaning effective upright dimensions are (buffer.height x buffer.width) in portrait.
        val uprightBufferW = if (isLandscapeDisplay) buffer.width.toFloat() else buffer.height.toFloat()
        val uprightBufferH = if (isLandscapeDisplay) buffer.height.toFloat() else buffer.width.toFloat()

        // Scale to center-crop (fill viewport without any distortion/stretching)
        val scaleXToMatch = uprightBufferW / viewW
        val scaleYToMatch = uprightBufferH / viewH
        val fillFactor = if (aspectRatioMode == AspectRatioMode.FULL_SCREEN) {
            1f / min(scaleXToMatch, scaleYToMatch)
        } else {
            // Center-crop slightly if buffer ratio differs from requested frame aspect
            1f / min(scaleXToMatch, scaleYToMatch)
        }

        if (isLandscapeDisplay) {
            val viewRect = RectF(0f, 0f, viewW, viewH)
            val bufferRect = RectF(0f, 0f, buffer.height.toFloat(), buffer.width.toFloat())
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = max(viewH / buffer.height.toFloat(), viewW / buffer.width.toFloat())
            matrix.postScale(scale, scale, centerX, centerY)
            val rotationDegrees = 90f * (displayRotation - 2)
            matrix.postRotate(rotationDegrees, centerX, centerY)
        } else {
            val sx = scaleXToMatch * fillFactor
            val sy = scaleYToMatch * fillFactor
            matrix.setScale(sx, sy, centerX, centerY)
            if (displayRotation == Surface.ROTATION_180) {
                matrix.postRotate(180f, centerX, centerY)
            }
        }

        post { setTransform(matrix) }
    }
}
