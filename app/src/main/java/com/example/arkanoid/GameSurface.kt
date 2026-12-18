package com.example.arkanoid

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.SurfaceHolder
import android.view.SurfaceView

abstract class GameSurface(context: Context, attrs: AttributeSet?) :
    SurfaceView(context, attrs), SurfaceHolder.Callback, Runnable {

    protected val lock = Any()
    protected val prefs = context.getSharedPreferences("game", Context.MODE_PRIVATE)
    protected val density = resources.displayMetrics.density
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    protected var w = 0f
    protected var h = 0f
    protected val field = RectF()
    protected var unit = 0f
    @Volatile private var running = false
    private var thread: Thread? = null

    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        stopGame()
        if (width <= 0 || height <= 0) return
        w = width.toFloat()
        h = height.toFloat()
        unit = minOf(density, w / 340f, h / 280f)
        val header = 74f * unit
        val size = minOf(w - 32f * unit, h - header - 16f * unit)
        val left = (w - size) / 2f
        val top = header + (h - header - size) / 2f
        field.set(left, top, left + size, top + size)
        resize()
        running = true
        thread = Thread(this, "GameSurface").also { it.start() }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) = stopGame()

    private fun stopGame() {
        running = false
        thread?.join()
        thread = null
    }

    override fun run() {
        var previous = SystemClock.uptimeMillis()
        while (running) {
            val now = SystemClock.uptimeMillis()
            val canvas = holder.lockCanvas()
            if (canvas != null) {
                try {
                    synchronized(lock) {
                        update((now - previous).coerceIn(0L, 64L))
                        render(canvas)
                    }
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
            }
            previous = now
            SystemClock.sleep((16L - (SystemClock.uptimeMillis() - now)).coerceAtLeast(1L))
        }
    }

    protected open fun resize() = Unit
    protected open fun update(delta: Long) = Unit
    protected abstract fun render(canvas: Canvas)

    protected fun label(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size
        canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    protected fun message(canvas: Canvas, value: String, color: Int) {
        val y = field.centerY()
        val half = 36f * unit
        paint.color = 0xED10192E.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(field.left, y - half, field.right, y + half, 12f * unit, 12f * unit, paint)
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * unit
        canvas.drawRoundRect(field.left, y - half, field.right, y + half, 12f * unit, 12f * unit, paint)
        label(canvas, value, w / 2f, y, minOf(25f * unit, field.width() / 11f), color)
    }
}
