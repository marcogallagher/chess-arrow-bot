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

    @Volatile
    private var startPoint: PointF? = null

    @Volatile
    private var endPoint: PointF? = null

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00FFFF")
        style = Paint.Style.STROKE
        strokeWidth = 40f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        alpha = 100
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 18f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun drawArrow(from: PointF, to: PointF) {
        post {
            startPoint = PointF(from.x, from.y)
            endPoint = PointF(to.x, to.y)
            invalidate()
        }
    }

    fun clearArrow() {
        post {
            startPoint = null
            endPoint = null
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val start = startPoint ?: return
        val end = endPoint ?: return

        if (width == 0 || height == 0) return

        val dx = end.x - start.x
        val dy = end.y - start.y

        val midX = start.x + dx / 2f
        val midY = start.y + dy / 2f

        val control = PointF(
            midX - dy * 0.25f,
            midY + dx * 0.25f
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

        val arrowSize = 60f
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
