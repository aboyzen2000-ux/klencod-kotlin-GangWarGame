package com.example.gen

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var game: GameView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = GameView(this)
        setContentView(game)
    }
    override fun onPause() { super.onPause(); game.pause() }
}

private const val W = 1600f
private const val H = 900f

class Actor(var x: Float, var y: Float, var hp: Float, val speed: Float) {
    var angle = 0f
    var cooldown = 1f
}
class Bullet(var x: Float, var y: Float, val dx: Float, val dy: Float, val mine: Boolean)
class Stick { var id = -1; var ox = 0f; var oy = 0f; var dx = 0f; var dy = 0f }

class GameView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val prefs = context.getSharedPreferences("game", Context.MODE_PRIVATE)
    private val walls = listOf(
        RectF(220f, 150f, 470f, 330f), RectF(1130f, 150f, 1380f, 330f),
        RectF(220f, 570f, 470f, 750f), RectF(1130f, 570f, 1380f, 750f),
        RectF(700f, 200f, 900f, 260f), RectF(700f, 640f, 900f, 700f)
    )
    private val player = Actor(W / 2, H / 2, 100f, 330f)
    private val enemies = mutableListOf<Actor>()
    private val bullets = mutableListOf<Bullet>()
    private val medkits = mutableListOf<PointF>()
    private val move = Stick()
    private val aim = Stick()
    private var wave = 0
    private var score = 0
    private var ammo = 24
    private var reload = 0f
    private var started = false
    private var over = false
    private var last = 0L
    private var scale = 1f
    private var offX = 0f
    private var offY = 0f

    fun pause() {
        move.id = -1; aim.id = -1
        move.dx = 0f; move.dy = 0f; aim.dx = 0f; aim.dy = 0f
        last = 0L
    }

    private fun restart() {
        enemies.clear(); bullets.clear(); medkits.clear()
        player.x = W / 2; player.y = H / 2; player.hp = 100f
        wave = 0; score = 0; ammo = 24; reload = 0f
        over = false; started = true
    }

    private fun nextWave() {
        wave++
        repeat(2 + wave) {
            val left = Random.nextBoolean()
            val x = if (left) 30f else W - 30f
            val y = 60f + Random.nextFloat() * (H - 120f)
            enemies.add(Actor(x, y, if (wave > 3) 60f else 40f, 110f + min(wave, 10) * 8f))
        }
        if (wave > 1) medkits.add(PointF(W / 2, if (wave % 2 == 0) 90f else H - 90f))
    }

    private fun blocked(x: Float, y: Float, r: Float) =
        x < r || y < r || x > W - r || y > H - r ||
        walls.any { x > it.left - r && x < it.right + r && y > it.top - r && y < it.bottom + r }

    private fun walk(a: Actor, dx: Float, dy: Float) {
        if (!blocked(a.x + dx, a.y, 24f)) a.x += dx
        if (!blocked(a.x, a.y + dy, 24f)) a.y += dy
    }

    private fun sees(a: Actor, b: Actor): Boolean {
        for (i in 1..30) {
            val t = i / 30f
            if (blocked(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, 2f)) return false
        }
        return true
    }

    private fun shoot(a: Actor, angle: Float, mine: Boolean) {
        val speed = if (mine) 1100f else 520f
        bullets.add(Bullet(a.x, a.y, cos(angle) * speed, sin(angle) * speed, mine))
    }

    private fun update(dt: Float) {
        if (enemies.isEmpty()) nextWave()

        walk(player, move.dx * player.speed * dt, move.dy * player.speed * dt)
        if (move.dx != 0f || move.dy != 0f) player.angle = atan2(move.dy, move.dx)

        player.cooldown -= dt
        if (reload > 0) {
            reload -= dt
            if (reload <= 0) ammo = 24
        }
        if (hypot(aim.dx, aim.dy) > 0.3f) {
            player.angle = atan2(aim.dy, aim.dx)
            if (player.cooldown <= 0 && reload <= 0) {
                shoot(player, player.angle + (Random.nextFloat() - .5f) * .06f, true)
                player.cooldown = .16f
                if (--ammo == 0) reload = 1.2f
            }
        }

        for (e in enemies) {
            val dist = hypot(player.x - e.x, player.y - e.y)
            val visible = sees(e, player)
            e.angle = atan2(player.y - e.y, player.x - e.x)
            if (!visible || dist > 380f) {
                val oldX = e.x
                val oldY = e.y
                walk(e, cos(e.angle) * e.speed * dt, sin(e.angle) * e.speed * dt)
                // slide around a wall when stuck
                if (hypot(e.x - oldX, e.y - oldY) < e.speed * dt * .4f) {
                    walk(e, 0f, (if (e.y < H / 2) 1 else -1) * e.speed * dt)
                }
            }
            e.cooldown -= dt
            if (visible && dist < 600f && e.cooldown <= 0) {
                shoot(e, e.angle + (Random.nextFloat() - .5f) * .2f, false)
                e.cooldown = 1f + Random.nextFloat()
            }
        }

        val it = bullets.iterator()
        while (it.hasNext()) {
            val b = it.next()
            var dead = false
            for (step in 1..4) {
                b.x += b.dx * dt / 4
                b.y += b.dy * dt / 4
                if (blocked(b.x, b.y, 4f)) { dead = true; break }
                if (b.mine) {
                    val hit = enemies.firstOrNull { e -> hypot(e.x - b.x, e.y - b.y) < 28f }
                    if (hit != null) {
                        hit.hp -= 20f
                        if (hit.hp <= 0) { enemies.remove(hit); score += 10 }
                        dead = true; break
                    }
                } else if (hypot(player.x - b.x, player.y - b.y) < 26f) {
                    player.hp -= 8f
                    dead = true; break
                }
            }
            if (dead) it.remove()
        }

        if (player.hp < 100f) {
            val kit = medkits.firstOrNull { hypot(it.x - player.x, it.y - player.y) < 45f }
            if (kit != null) { medkits.remove(kit); player.hp = min(100f, player.hp + 40f) }
        }
        if (player.hp <= 0) {
            over = true
            if (score > prefs.getInt("best", 0)) prefs.edit().putInt("best", score).apply()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (!started || over) { restart(); return true }
                val stick = if (event.getX(index) < width / 2) move else aim
                stick.id = id
                stick.ox = event.getX(index)
                stick.oy = event.getY(index)
            }
            MotionEvent.ACTION_MOVE -> for (stick in listOf(move, aim)) {
                val i = event.findPointerIndex(stick.id)
                if (i < 0) continue
                val dx = (event.getX(i) - stick.ox) / (height * .15f)
                val dy = (event.getY(i) - stick.oy) / (height * .15f)
                val len = max(1f, hypot(dx, dy))
                stick.dx = dx / len
                stick.dy = dy / len
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL ->
                for (stick in listOf(move, aim)) if (stick.id == id) {
                    stick.id = -1; stick.dx = 0f; stick.dy = 0f
                }
        }
        return true
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE) {
        paint.color = color
        paint.textSize = size
        paint.textAlign = Paint.Align.CENTER
        c.drawText(s, x, y, paint)
    }

    private fun person(c: Canvas, a: Actor, body: Int) {
        paint.color = 0x55000000
        c.drawCircle(a.x + 6, a.y + 8, 26f, paint)
        c.save()
        c.rotate(Math.toDegrees(a.angle.toDouble()).toFloat(), a.x, a.y)
        paint.color = Color.rgb(30, 30, 30)
        c.drawRect(a.x + 8, a.y + 6, a.x + 46, a.y + 16, paint)
        paint.color = body
        c.drawOval(a.x - 18, a.y - 26, a.x + 18, a.y + 26, paint)
        paint.color = Color.rgb(210, 160, 120)
        c.drawCircle(a.x, a.y, 14f, paint)
        c.restore()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else min((now - last) / 1e9f, .05f)
        last = now
        if (started && !over) update(dt)

        scale = min(width / W, height / H)
        offX = (width - W * scale) / 2
        offY = (height - H * scale) / 2
        canvas.drawColor(Color.BLACK)
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)

        paint.color = Color.rgb(62, 64, 68)
        canvas.drawRect(0f, 0f, W, H, paint)
        paint.color = Color.rgb(200, 180, 80)
        var x = 20f
        while (x < W) { canvas.drawRect(x, H / 2 - 4, x + 50, H / 2 + 4, paint); x += 100 }
        for (w in walls) {
            paint.color = Color.rgb(105, 62, 48)
            canvas.drawRect(w, paint)
            paint.color = Color.rgb(140, 90, 70)
            canvas.drawRect(w.left + 10, w.top + 10, w.right - 10, w.bottom - 10, paint)
        }
        for (m in medkits) {
            paint.color = Color.WHITE
            canvas.drawRect(m.x - 22, m.y - 22, m.x + 22, m.y + 22, paint)
            paint.color = Color.rgb(40, 170, 80)
            canvas.drawRect(m.x - 6, m.y - 16, m.x + 6, m.y + 16, paint)
            canvas.drawRect(m.x - 16, m.y - 6, m.x + 16, m.y + 6, paint)
        }
        for (e in enemies) person(canvas, e, Color.rgb(170, 40, 40))
        person(canvas, player, Color.rgb(40, 100, 190))
        paint.color = Color.rgb(255, 220, 90)
        for (b in bullets) canvas.drawCircle(b.x, b.y, 6f, paint)

        paint.color = Color.DKGRAY
        canvas.drawRect(30f, 25f, 330f, 55f, paint)
        paint.color = Color.rgb(220, 60, 60)
        canvas.drawRect(30f, 25f, 30f + 3 * max(0f, player.hp), 55f, paint)
        text(canvas, "الموجة $wave   النقاط $score", W / 2, 55f, 36f)
        text(canvas, if (reload > 0) "تعبئة..." else "الرصاص $ammo", W - 150, 55f, 36f)

        if (!started || over) {
            paint.color = 0xCC000000.toInt()
            canvas.drawRect(0f, 0f, W, H, paint)
            text(canvas, if (over) "انتهت اللعبة" else "حرب الشوارع", W / 2, 320f, 100f, Color.rgb(255, 200, 60))
            text(canvas, "الإصبع اليسار للحركة واليمين للتصويب وإطلاق النار", W / 2, 460f, 40f)
            text(canvas, "أعلى نتيجة: ${prefs.getInt("best", 0)}", W / 2, 540f, 40f)
            text(canvas, "المس الشاشة لتبدأ", W / 2, 660f, 50f)
        }
        canvas.restore()

        paint.color = 0x55FFFFFF
        for (stick in listOf(move, aim)) if (stick.id >= 0) {
            val r = height * .15f
            canvas.drawCircle(stick.ox, stick.oy, r, paint)
            canvas.drawCircle(stick.ox + stick.dx * r, stick.oy + stick.dy * r, r * .4f, paint)
        }
        postInvalidateOnAnimation()
    }
}