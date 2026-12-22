package com.r7winterarc.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Anneau fin v2.2 : trait 10dp, extrémité ronde, piste = bordure du thème, chiffres tnum. */
class RingView(context: Context, private val pct: Int, private val tint: Int, private val track: Int,
               private val textColor: Int, private val label: String,
               private val mutedColor: Int = textColor) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val stroke = 10f * resources.displayMetrics.density
        val inset = stroke / 2f + 2f
        val rect = RectF(inset, inset, size - inset, size - inset)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
        }
        p.color = track; canvas.drawArc(rect, 0f, 360f, false, p)
        if (pct > 0) {
            p.color = tint
            canvas.drawArc(rect, -90f, 360f * pct.coerceIn(0, 100) / 100f, false, p)
        }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = textColor; textAlign = Paint.Align.CENTER; isFakeBoldText = true
            fontFeatureSettings = "tnum"
        }
        tp.textSize = size * 0.22f
        canvas.drawText("$pct %", size / 2, size / 2 + size * 0.03f, tp)
        tp.isFakeBoldText = false; tp.textSize = size * 0.08f; tp.color = mutedColor
        if (label.isNotEmpty()) canvas.drawText(label, size / 2, size / 2 + size * 0.17f, tp)
    }
}

/** Barres fines v2.2 : largeur plafonnée, coins arrondis, valeur faible en ambre. */
class BarsView(context: Context, private val values: List<Float>, private val maxV: Float,
               private val tint: Int, private val colorLow: Int, private val labels: List<String>,
               private val labelColor: Int, private val topLabels: List<String> = emptyList()) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val n = values.size
        val density = resources.displayMetrics.density
        val slot = width.toFloat() / n
        val bw = min(slot * 0.45f, 10f * density)
        val hasTop = topLabels.any { it.isNotEmpty() }
        val topH = if (hasTop) height * 0.14f else 0f
        val chartH = height * 0.80f - topH
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = labelColor; textAlign = Paint.Align.CENTER
            textSize = 10f * density; fontFeatureSettings = "tnum"
        }
        for (i in values.indices) {
            val v = if (maxV <= 0) 0f else (values[i] / maxV).coerceIn(0f, 1f)
            val h = maxOf(chartH * v, 3f * density)
            val x = slot * i + (slot - bw) / 2f
            val top = topH + chartH - h
            p.color = if (v < 0.55f) colorLow else tint
            canvas.drawRoundRect(RectF(x, top, x + bw, topH + chartH), bw / 2f, bw / 2f, p)
            if (i < labels.size && labels[i].isNotEmpty())
                canvas.drawText(labels[i], slot * i + slot / 2f, height * 0.97f, tp)
            if (i < topLabels.size && topLabels[i].isNotEmpty())
                canvas.drawText(topLabels[i], slot * i + slot / 2f, height * 0.11f, tp)
        }
    }
}

/** Graphique sommeil : ligne + points, objectif 7h30 en pointillés. Valeurs en heures (0 = absent). */
class SleepLineView(context: Context, private val hours: List<Float>, private val goalHours: Float,
                    private val tint: Int, private val goalColor: Int,
                    private val labels: List<String>, private val labelColor: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (hours.isEmpty()) return
        val density = resources.displayMetrics.density
        val maxV = 10f
        val padL = 6f * density; val padR = 6f * density
        val chartTop = 10f * density; val chartBottom = height - 22f * density
        fun x(i: Int) = if (hours.size == 1) width / 2f
            else padL + (width - padL - padR) * i / (hours.size - 1)
        fun y(v: Float) = chartBottom - (chartBottom - chartTop) * (v / maxV).coerceIn(0f, 1f)
        // objectif pointillé
        val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = goalColor; style = Paint.Style.STROKE; strokeWidth = 1.2f * density
            pathEffect = DashPathEffect(floatArrayOf(6f * density, 5f * density), 0f)
        }
        canvas.drawLine(padL, y(goalHours), width - padR, y(goalHours), gp)
        // ligne des nuits notées (segments entre points présents consécutifs)
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = tint; style = Paint.Style.STROKE; strokeWidth = 2f * density
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        var prev: Int? = null
        for (i in hours.indices) {
            if (hours[i] <= 0f) { prev = null; continue }
            val pIdx = prev
            if (pIdx != null) canvas.drawLine(x(pIdx), y(hours[pIdx]), x(i), y(hours[i]), lp)
            prev = i
        }
        val dp2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tint }
        for (i in hours.indices) if (hours[i] > 0f)
            canvas.drawCircle(x(i), y(hours[i]), 3.5f * density, dp2)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = labelColor; textAlign = Paint.Align.CENTER; textSize = 10f * density
        }
        for (i in labels.indices) canvas.drawText(labels[i], x(i), height - 6f * density, tp)
    }
}

/** Case à cocher dessinée : carré arrondi, fond accent + coche quand coché, contour sinon. */
class CheckView(context: Context, var checked: Boolean, private val accent: Int,
                private val border: Int, private val onAccent: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val s = min(width, height).toFloat()
        val inset = 1.5f * d
        val rect = RectF(inset, inset, s - inset, s - inset)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (checked) {
            p.color = accent; p.style = Paint.Style.FILL
            canvas.drawRoundRect(rect, 6f * d, 6f * d, p)
            p.color = onAccent; p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val path = Path().apply {
                moveTo(s * 0.28f, s * 0.52f); lineTo(s * 0.44f, s * 0.68f); lineTo(s * 0.74f, s * 0.34f)
            }
            canvas.drawPath(path, p)
        } else {
            p.color = border; p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
            canvas.drawRoundRect(rect, 6f * d, 6f * d, p)
        }
    }
}

/**
 * Icônes filaires dessinées au Canvas (aucun emoji) :
 * home, plan (calendrier), tasks (coche cerclée), bilan (barres), gear (engrenage),
 * spark (étincelle coach), eye / eyeOff, pencil, fingerprint, face, plus, dots (⋮), moon.
 */
/** v2.9 : tint explicite, sinon le Paint gardait son noir par défaut (icônes navigation noires sur capture sur appareil). */
class IconView(context: Context, private val kind: String, private val tint: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val s = min(width, height).toFloat()
        val u = s / 24f // grille 24
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = tint; style = Paint.Style.STROKE
            strokeWidth = 2f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x1 * u, y1 * u, x2 * u, y2 * u, p)
        fun path(vararg pts: Float, close: Boolean = false) {
            val pa = Path()
            pa.moveTo(pts[0] * u, pts[1] * u)
            var i = 2
            while (i < pts.size) { pa.lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
            if (close) pa.close()
            canvas.drawPath(pa, p)
        }
        when (kind) {
            "home" -> { path(4f, 11f, 12f, 4f, 20f, 11f); path(6f, 9.5f, 6f, 20f, 18f, 20f, 18f, 9.5f) }
            "plan" -> {
                canvas.drawRoundRect(RectF(4f * u, 5f * u, 20f * u, 20f * u), 2.5f * u, 2.5f * u, p)
                line(4f, 10f, 20f, 10f); line(8f, 3f, 8f, 7f); line(16f, 3f, 16f, 7f)
            }
            "tasks" -> {
                canvas.drawCircle(12f * u, 12f * u, 8.5f * u, p)
                path(8.5f, 12.5f, 11f, 15f, 15.5f, 9.5f)
            }
            "bilan" -> { line(5f, 20f, 5f, 12f); line(12f, 20f, 12f, 5f); line(19f, 20f, 19f, 9f) }
            "gear" -> {
                canvas.drawCircle(12f * u, 12f * u, 3.2f * u, p)
                for (k in 0 until 8) {
                    val a = Math.PI * k / 4.0
                    line(12f + 5.6f * cos(a).toFloat(), 12f + 5.6f * sin(a).toFloat(),
                        12f + 8.4f * cos(a).toFloat(), 12f + 8.4f * sin(a).toFloat())
                }
            }
            "spark" -> path(12f, 3f, 13.8f, 10.2f, 21f, 12f, 13.8f, 13.8f, 12f, 21f, 10.2f, 13.8f, 3f, 12f, 10.2f, 10.2f, close = true)
            "eye" -> {
                val pa = Path().apply {
                    moveTo(2.5f * u, 12f * u)
                    quadTo(12f * u, 4.5f * u, 21.5f * u, 12f * u)
                    quadTo(12f * u, 19.5f * u, 2.5f * u, 12f * u)
                }
                canvas.drawPath(pa, p)
                canvas.drawCircle(12f * u, 12f * u, 3f * u, p)
            }
            "eyeOff" -> {
                val pa = Path().apply {
                    moveTo(2.5f * u, 12f * u)
                    quadTo(12f * u, 4.5f * u, 21.5f * u, 12f * u)
                    quadTo(12f * u, 19.5f * u, 2.5f * u, 12f * u)
                }
                canvas.drawPath(pa, p)
                line(4f, 20f, 20f, 4f)
            }
            "pencil" -> {
                path(4f, 20f, 5.2f, 15.8f, 16.5f, 4.5f, 19.5f, 7.5f, 8.2f, 18.8f, close = true)
                line(14.5f, 6.5f, 17.5f, 9.5f)
            }
            "fingerprint" -> {
                // arcs concentriques ouverts en bas, comme une empreinte stylisée
                for ((r, sweep) in listOf(9f to 250f, 6.8f to 260f, 4.6f to 270f)) {
                    canvas.drawArc(RectF((12f - r) * u, (12f - r) * u, (12f + r) * u, (12f + r) * u),
                        145f, sweep, false, p)
                }
                canvas.drawCircle(12f * u, 12f * u, 1.1f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tint })
                line(12f, 14.5f, 12f, 20f)
            }
            "face" -> {
                // visage filaire : contour ovale, yeux, nez discret, bouche, coins de cadrage
                canvas.drawOval(RectF(6.5f * u, 3.5f * u, 17.5f * u, 20.5f * u), p)
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tint }
                canvas.drawCircle(9.7f * u, 10.2f * u, 1.05f * u, fp)
                canvas.drawCircle(14.3f * u, 10.2f * u, 1.05f * u, fp)
                line(12f, 11f, 11.4f, 14f)
                canvas.drawArc(RectF(9.2f * u, 13.6f * u, 14.8f * u, 17.4f * u), 20f, 140f, false, p)
                path(3f, 7f, 3f, 3f, 7f, 3f); path(17f, 3f, 21f, 3f, 21f, 7f)
                path(21f, 17f, 21f, 21f, 17f, 21f); path(7f, 21f, 3f, 21f, 3f, 17f)
            }
            "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            "dots" -> {
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tint }
                for (yy in listOf(5.5f, 12f, 18.5f)) canvas.drawCircle(12f * u, yy * u, 1.7f * u, fp)
            }
            "lock" -> {
                canvas.drawRoundRect(RectF(5f * u, 11f * u, 19f * u, 21f * u), 2.5f * u, 2.5f * u, p)
                canvas.drawArc(RectF(8f * u, 3.5f * u, 16f * u, 14f * u), 180f, 180f, false, p)
                canvas.drawCircle(12f * u, 16f * u, 1.4f * u,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tint })
            }
            "check" -> path(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f)
            "user" -> {
                canvas.drawCircle(12f * u, 8f * u, 4f * u, p)
                canvas.drawArc(RectF(4.5f * u, 13f * u, 19.5f * u, 23f * u), 180f, 180f, false, p)
            }
            "clock" -> {
                canvas.drawCircle(12f * u, 12f * u, 8.5f * u, p)
                path(12f, 7.5f, 12f, 12f, 15.5f, 14f)
            }
            "moon" -> {
                val pa = Path().apply {
                    moveTo(20f * u, 14.5f * u)
                    arcTo(RectF(4f * u, 3f * u, 20f * u, 21f * u), 55f, 250f, false)
                    quadTo(13f * u, 12f * u, 20f * u, 14.5f * u)
                }
                canvas.drawPath(pa, p)
            }
            else -> canvas.drawCircle(12f * u, 12f * u, 8f * u, p)
        }
    }
}

/** v2.11 emblème splash : double arc fin violet + émeraude autour de « R7 ». */
class SplashEmblemView(context: Context, private val violet: Int, private val emerald: Int,
                       private val textColor: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val s = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.5f * d; strokeCap = Paint.Cap.ROUND
        }
        val r1 = s * 0.46f
        p.color = violet
        canvas.drawArc(RectF(cx - r1, cy - r1, cx + r1, cy + r1), -35f, 235f, false, p)
        val r2 = s * 0.405f
        p.color = emerald
        canvas.drawArc(RectF(cx - r2, cy - r2, cx + r2, cy + r2), 155f, 235f, false, p)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = textColor; textAlign = Paint.Align.CENTER; isFakeBoldText = true
            textSize = s * 0.30f; fontFeatureSettings = "tnum"
        }
        canvas.drawText("R7", cx, cy + s * 0.105f, tp)
    }
}
