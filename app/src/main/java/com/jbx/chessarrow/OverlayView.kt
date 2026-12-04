
package com.jbx.chessarrow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class OverlayView(context: Context) : View(context) {

    private data class ArrowState(
        val from: PointF,
        val to: PointF,
        val sourceWidth: Int,
        val sourceHeight: Int
    )

    @Volatile
    private var arrowState: ArrowState? = null

    private val density = resources.displayMetrics.density

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00FFFF")
        style = Paint.Style.STROKE
        strokeWidth = 24f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        alpha = 90
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 8f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun drawArrow(
        from: PointF,
        to: PointF,
        fullWidth: Int,
        fullHeight: Int
    ) {
        if (fullWidth <= 0 || fullHeight <= 0) return

        post {
            arrowState = ArrowState(
                PointF(from.x, from.y),
                PointF(to.x, to.y),
                fullWidth,
                fullHeight
            )

            invalidate()
        }
    }

    fun clearArrow() {
        post {
            arrowState = null
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val arrow = arrowState ?: return

        if (width <= 0 || height <= 0) return

        // Konversi koordinat screenshot ke koordinat OverlayView.
        val scaleX = width.toFloat() / arrow.sourceWidth
        val scaleY = height.toFloat() / arrow.sourceHeight

        val start = PointF(
            arrow.from.x * scaleX,
            arrow.from.y * scaleY
        )

        val end = PointF(
            arrow.to.x * scaleX,
            arrow.to.y * scaleY
        )

        val dx = end.x - start.x
        val dy = end.y - start.y

        val midX = start.x + dx / 2f
        val midY = start.y + dy / 2f

        val control = PointF(
            midX - dy * 0.18f,
            midY + dx * 0.18f
        )

        val path = Path().apply {
            moveTo(start.x, start.y)
            quadTo(
                control.x,
                control.y,
                end.x,
                end.y
            )
        }

        canvas.drawPath(path, glowPaint)
        canvas.drawPath(path, paint)

        val angle = atan2(
            end.y - control.y,
            end.x - control.x
        )

        val arrowSize = 30f * density
        val spread = Math.PI / 5

        val p1x = end.x -
            arrowSize * cos(angle - spread).toFloat()

        val p1y = end.y -
            arrowSize * sin(angle - spread).toFloat()

        val p2x = end.x -
            arrowSize * cos(angle + spread).toFloat()

        val p2y = end.y -
            arrowSize * sin(angle + spread).toFloat()

        val head = Path().apply {
            moveTo(p1x, p1y)
            lineTo(end.x, end.y)
            lineTo(p2x, p2y)
        }

        canvas.drawPath(head, glowPaint)
        canvas.drawPath(head, paint)
    }
}
