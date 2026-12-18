package com.example.arkanoid

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

class GameView(context: Context, attrs: AttributeSet?) : GameSurface(context, attrs) {
    private data class Ball(var x: Float, var y: Float, var vx: Float, var vy: Float)
    private enum class Kind(val color: Int, val symbol: String) {
        EXTRA(0xFF2184FF.toInt(), "+"),
        WIDE(0xFF0DAF55.toInt(), "↔"),
        BOMB(0xFFE62446.toInt(), "✦")
    }
    private data class Bonus(val x: Float, val originY: Float, val kind: Kind, var y: Float = originY)
    private data class Wave(val x: Float, val y: Float, var age: Long = 0)

    private val rows = intArrayOf(3, 5, 7)
    private val colors = listOf("#E53935", "#FB8C00", "#FDD835", "#43A047",
        "#1E88E5", "#9C62E9", "#F05CA0").map { Color.parseColor(it) }
    private val bricks = mutableListOf<Brick>()
    private val balls = mutableListOf<Ball>()
    private val bonuses = mutableListOf<Bonus>()
    private val waves = mutableListOf<Wave>()
    private var level = 0
    private var score = 0
    private var best = prefs.getInt("best", 0)
    private var paused = false
    private var gameOver = false
    private var gameWin = false
    private var paddleX = 0f
    private var wideTime = 0L
    private var transition = 0L
    private var lastWidth = 0f
    private var lastHeight = 0f
    private val paddleY get() = h - 38f * unit
    private val paddleWidth get() = minOf(w, w * 0.21f * if (wideTime > 0) 1.5f else 1f)
    private val radius get() = minOf(w / 53f, h / 55f)
    private val speedUnit get() = minOf(w / 1000f, h / 1350f)
    private val bonusRadius get() = 12f * unit

    override fun resize() {
        if (lastWidth == 0f) {
            resetGame()
        } else {
            val sx = w / lastWidth
            val sy = h / lastHeight
            paddleX *= sx
            for (brick in bricks) {
                val r = brick.bounds
                r.set(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy)
            }
            for (ball in balls) {
                ball.x *= sx
                ball.y *= sy
                ball.vx *= sx
                ball.vy *= sy
            }
            for (i in bonuses.indices) {
                val b = bonuses[i]
                bonuses[i] = Bonus(b.x * sx, b.originY * sy, b.kind, b.y * sy)
            }
            waves.clear()
        }
        lastWidth = w
        lastHeight = h
    }

    fun resetGame() {
        synchronized(lock) {
            level = 0
            score = 0
            gameWin = false
            gameOver = false
            paused = false
            transition = 0
            if (w > 0) startLevel()
        }
    }

    private fun startLevel() {
        bricks.clear()
        balls.clear()
        bonuses.clear()
        waves.clear()
        wideTime = 0
        paddleX = w / 2
        val top = 60f * unit
        val cell = w / 8f
        val height = minOf(80f, (paddleY - top) * 0.48f / 7f)
        val gap = minOf(2f * unit, height * 0.09f)
        for (row in 0 until rows[level]) {
            for (column in 0 until 8) {
                val left = column * cell
                val y = top + row * height
                val bounds = RectF(left + gap, y + gap, left + cell - gap, y + height - gap)
                bricks.add(Brick(bounds, colors[row]))
            }
        }
        balls.add(Ball(paddleX, paddleY - radius * 3, 10f * speedUnit, -10f * speedUnit))
    }

    fun togglePause(): Boolean = synchronized(lock) {
        if (!gameOver && !gameWin) paused = !paused
        paused
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            synchronized(lock) {
                if (!paused && !gameWin && !gameOver) {
                    paddleX = event.x.coerceIn(paddleWidth / 2, w - paddleWidth / 2)
                }
            }
        }
        return true
    }

    override fun update(delta: Long) {
        if (paused || gameOver) return
        for (wave in waves) wave.age += delta
        waves.removeAll { it.age >= 500 }
        if (gameWin) return
        if (transition > 0) {
            transition = (transition - delta).coerceAtLeast(0L)
            if (transition == 0L) {
                level++
                startLevel()
            }
            return
        }
        wideTime = (wideTime - delta).coerceAtLeast(0L)
        val frames = delta / 16.67f
        val steps = ceil(frames * 25f * speedUnit / radius).toInt().coerceAtLeast(1)
        repeat(steps) {
            for (ball in balls) updateBall(ball, frames / steps)
            balls.removeAll { it.y - radius > h }
            updateBonuses(frames / steps)
            if (bricks.isEmpty()) {
                if (level == rows.lastIndex) gameWin = true else transition = 800L
                return
            }
            if (balls.isEmpty()) {
                gameOver = true
                return
            }
        }
    }

    private fun speedUpBall(ball: Ball, factor: Float) {
        val speed = hypot(ball.vx, ball.vy)
        val multiplier = minOf(factor, 25f * speedUnit / speed)
        ball.vx *= multiplier
        ball.vy *= multiplier
    }

    private fun updateBall(ball: Ball, step: Float) {
        val previousY = ball.y
        ball.x += ball.vx * step
        ball.y += ball.vy * step
        if (ball.x < radius || ball.x > w - radius) {
            ball.x = ball.x.coerceIn(radius, w - radius)
            ball.vx = -ball.vx
        }
        val ceiling = 44f * unit + radius
        if (ball.y < ceiling) {
            ball.y = ceiling
            ball.vy = abs(ball.vy)
        }
        if (ball.vy > 0 && previousY + radius <= paddleY && ball.y + radius >= paddleY &&
            abs(ball.x - paddleX) < paddleWidth / 2 + radius
        ) {
            val speed = hypot(ball.vx, ball.vy)
            val offset = ((ball.x - paddleX) / (paddleWidth / 2)).coerceIn(-1f, 1f)
            ball.y = paddleY - radius
            ball.vx = speed * offset * 0.84f
            ball.vy = -sqrt((speed * speed - ball.vx * ball.vx).coerceAtLeast(0f))
            speedUpBall(ball, 1.02f)
        }
        val brick = bricks.firstOrNull {
            val r = it.bounds
            val dx = ball.x - ball.x.coerceIn(r.left, r.right)
            val dy = ball.y - ball.y.coerceIn(r.top, r.bottom)
            dx * dx + dy * dy <= radius * radius
        } ?: return
        val r = brick.bounds
        if (previousY <= r.top || previousY >= r.bottom) {
            ball.y = if (ball.vy > 0) r.top - radius else r.bottom + radius
            ball.vy = -ball.vy
        } else {
            ball.x = if (ball.vx > 0) r.left - radius else r.right + radius
            ball.vx = -ball.vx
        }
        speedUpBall(ball, 1.05f)
        destroy(brick)
    }

    private fun destroy(brick: Brick) {
        bricks.remove(brick)
        score++
        if (score > best) {
            best = score
            prefs.edit().putInt("best", best).apply()
        }
        val r = brick.bounds
        if (score % 5 == 0) {
            val source = bricks.randomOrNull()?.bounds ?: r
            bonuses.add(Bonus(source.centerX(), source.centerY(), Kind.EXTRA))
        }
        when (score % 5) {
            2 -> bonuses.add(Bonus(r.centerX(), r.centerY(), Kind.WIDE))
            4 -> bonuses.add(Bonus(r.centerX(), r.centerY(), Kind.BOMB))
        }
    }

    private fun updateBonuses(step: Float) {
        for (index in bonuses.lastIndex downTo 0) {
            val bonus = bonuses[index]
            bonus.y += 7f * speedUnit * step
            if (bonus.y - bonusRadius > paddleY + 10f * unit) {
                bonuses.removeAt(index)
            } else if (bonus.y + bonusRadius >= paddleY &&
                abs(bonus.x - paddleX) < paddleWidth / 2 + bonusRadius
            ) {
                bonuses.removeAt(index)
                when (bonus.kind) {
                    Kind.EXTRA -> balls.add(Ball(paddleX, paddleY - radius * 2,
                        -10f * speedUnit, -10f * speedUnit))
                    Kind.WIDE -> {
                        wideTime = 10000
                        paddleX = paddleX.coerceIn(paddleWidth / 2, w - paddleWidth / 2)
                    }
                    Kind.BOMB -> {
                        waves.add(Wave(bonus.x, bonus.originY))
                        val nearby = bricks.filter {
                            val r = it.bounds
                            val dx = bonus.x - bonus.x.coerceIn(r.left, r.right)
                            val dy = bonus.originY - bonus.originY.coerceIn(r.top, r.bottom)
                            hypot(dx, dy) <= 100f
                        }
                        for (brick in nearby) destroy(brick)
                    }
                }
            }
        }
    }

    override fun render(canvas: Canvas) {
        canvas.drawColor(0xFF1A237E.toInt())
        paint.style = Paint.Style.FILL
        for (brick in bricks) {
            paint.color = brick.color
            canvas.drawRoundRect(brick.bounds, 3f * unit, 3f * unit, paint)
        }
        paint.color = Color.WHITE
        canvas.drawRoundRect(paddleX - paddleWidth / 2, paddleY, paddleX + paddleWidth / 2,
            paddleY + 10f * unit, 5f * unit, 5f * unit, paint)
        for (ball in balls) canvas.drawCircle(ball.x, ball.y, radius, paint)
        for (bonus in bonuses) {
            paint.color = bonus.kind.color
            canvas.drawCircle(bonus.x, bonus.y, bonusRadius, paint)
            label(canvas, bonus.kind.symbol, bonus.x, bonus.y, 16f * unit)
        }
        for (wave in waves) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f * unit
            paint.color = Color.RED
            paint.alpha = (255 * (1f - wave.age / 500f)).toInt()
            canvas.drawCircle(wave.x, wave.y, 100f * wave.age / 500f, paint)
        }
        label(canvas, "Счёт: $score", w * 0.16f, 23f * unit, 15f * unit)
        label(canvas, "Уровень ${level + 1}", w / 2, 23f * unit, 15f * unit)
        label(canvas, "Рекорд: $best", w * 0.83f, 23f * unit, 15f * unit)
        if (wideTime > 0) {
            label(canvas, "${(wideTime + 999) / 1000} с", paddleX, paddleY + 23f * unit, 12f * unit)
        }
        when {
            paused -> message(canvas, "ПАУЗА", Color.WHITE)
            gameWin -> message(canvas, "ПОБЕДА!", 0xFF90FF80.toInt())
            gameOver -> message(canvas, "ИГРА ОКОНЧЕНА", 0xFFFF7171.toInt())
            transition > 0 -> message(canvas, "УРОВЕНЬ ${level + 2}", Color.WHITE)
        }
    }
}
