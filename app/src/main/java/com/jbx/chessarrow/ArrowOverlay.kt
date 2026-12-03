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

class ArrowOverlay(context: Context) : View(context) {
    private var startPoint: PointF? = null
    private var endPoint: PointF? = null
    
    private val paint = Paint().apply {
        color = Color.parseColor("#00BFFF") // Warna Biru
        style = Paint.Style.STROKE
        strokeWidth = 20f
        isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
    }

    fun drawArrow(from: PointF, to: PointF) {
        startPoint = from
        endPoint = to
        invalidate()
    }

    fun clearArrow() {
        startPoint = null
        endPoint = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val start = startPoint ?: return
        val end = endPoint ?: return

        val dx = end.x - start.x
        val dy = end.y - start.y
        val midX = start.x + (dx / 2f)
        val midY = start.y + (dy / 2f)
        
        // Bikin lengkungan
        val offsetX = -dy * 0.2f
        val offsetY = dx * 0.2f
        val controlPoint = PointF(midX + offsetX, midY + offsetY)

        val path = Path()
        path.moveTo(start.x, start.y)
        path.quadTo(controlPoint.x, controlPoint.y, end.x, end.y)
        canvas.drawPath(path, paint)

        // Ujung panah
        val angle = atan2(end.y - controlPoint.y, end.x - controlPoint.x)
        val arrowSize = 50f
        
        val p1x = end.x - arrowSize * cos(angle - Math.PI / 6).toFloat()
        val p1y = end.y - arrowSize * sin(angle - Math.PI / 6).toFloat()
        val p2x = end.x - arrowSize * cos(angle + Math.PI / 6).toFloat()
        val p2y = end.y - arrowSize * sin(angle + Math.PI / 6).toFloat()

        val headPath = Path()
        headPath.moveTo(end.x, end.y)
        headPath.lineTo(p1x, p1y)
        headPath.moveTo(end.x, end.y)
        headPath.lineTo(p2x, p2y)
        canvas.drawPath(headPath, paint)
    }
}
