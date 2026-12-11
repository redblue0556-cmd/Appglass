package com.bubbleapps.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class SparkKind { STAR4, STAR5, DOT }

private data class StarParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var size: Float,
    var rotationDeg: Float,
    var spinRate: Float,
    var age: Float,
    val lifetime: Float,
    val color: Color,
    val kind: SparkKind
)

private data class LiquidRipple(
    val x: Float,
    val y: Float,
    var age: Float,
    val lifetime: Float,
    val maxRadius: Float,
    val color: Color
)

class StarBurstController {
    private val particles = ArrayList<StarParticle>(160)
    private val ripples = ArrayList<LiquidRipple>(16)
    internal var rootOffset: Offset = Offset.Zero

    private val palette = listOf(
        Color(0xFFFFFFFF),
        Color(0xFF7FE7FF),
        Color(0xFFFFA6EE),
        Color(0xFFFFEA8A),
        Color(0xFF8CFFCE),
        Color(0xFFB3A4FF)
    )

    fun hasActive(): Boolean = particles.isNotEmpty() || ripples.isNotEmpty()

    /**
     * Spawns a burst of 4-point stars, 5-point stars, glowing particles, and a liquid ripple
     * at coordinates relative to root window.
     */
    fun burstAt(rootPos: Offset, dramatic: Boolean = false) {
        val local = rootPos - rootOffset
        val count = if (dramatic) 20 else 12
        val speedScale = if (dramatic) 1.35f else 1f
        val sizeScale = if (dramatic) 1.25f else 1f

        if (ripples.size < 20) {
            ripples.add(
                LiquidRipple(
                    x = local.x,
                    y = local.y,
                    age = 0f,
                    lifetime = if (dramatic) 0.58f else 0.44f,
                    maxRadius = if (dramatic) 150f else 98f,
                    color = palette[Random.nextInt(palette.size)]
                )
            )
        }

        for (i in 0 until count) {
            if (particles.size >= 220) particles.removeAt(0)
            val angle = (i.toFloat() / count) * (2f * PI.toFloat()) + (Random.nextFloat() - 0.5f) * 0.45f
            val speed = (110f + Random.nextFloat() * 240f) * speedScale
            val kind = when (i % 4) {
                0, 1 -> SparkKind.STAR4
                2 -> SparkKind.STAR5
                else -> SparkKind.DOT
            }
            particles.add(
                StarParticle(
                    x = local.x,
                    y = local.y,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 40f,
                    size = (if (kind == SparkKind.DOT) 4.5f + Random.nextFloat() * 4.5f else 9f + Random.nextFloat() * 11f) * sizeScale,
                    rotationDeg = Random.nextFloat() * 360f,
                    spinRate = (Random.nextFloat() - 0.5f) * 280f,
                    age = 0f,
                    lifetime = 0.55f + Random.nextFloat() * 0.35f,
                    color = palette[Random.nextInt(palette.size)],
                    kind = kind
                )
            )
        }
    }

    fun trailAt(localPos: Offset) {
        if (particles.size >= 220) particles.removeAt(0)
        val angle = Random.nextFloat() * 2f * PI.toFloat()
        val speed = 35f + Random.nextFloat() * 75f
        val kind = if (Random.nextInt(3) == 0) SparkKind.DOT else SparkKind.STAR4
        particles.add(
            StarParticle(
                x = localPos.x + (Random.nextFloat() - 0.5f) * 14f,
                y = localPos.y + (Random.nextFloat() - 0.5f) * 14f,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed - 25f,
                size = if (kind == SparkKind.DOT) 4f + Random.nextFloat() * 4f else 7f + Random.nextFloat() * 8f,
                rotationDeg = Random.nextFloat() * 360f,
                spinRate = (Random.nextFloat() - 0.5f) * 200f,
                age = 0f,
                lifetime = 0.42f + Random.nextFloat() * 0.25f,
                color = palette[Random.nextInt(palette.size)],
                kind = kind
            )
        )
    }

    internal fun step(dt: Float) {
        if (particles.isEmpty() && ripples.isEmpty()) return
        val clampedDt = dt.coerceIn(0f, 0.05f)

        val rIter = ripples.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.age += clampedDt
            if (r.age >= r.lifetime) {
                rIter.remove()
            }
        }

        val pIter = particles.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.age += clampedDt
            if (p.age >= p.lifetime) {
                pIter.remove()
                continue
            }
            p.x += p.vx * clampedDt
            p.y += p.vy * clampedDt
            p.vx *= (1f - 1.9f * clampedDt).coerceAtLeast(0.75f)
            p.vy = p.vy * (1f - 1.5f * clampedDt).coerceAtLeast(0.75f) + 180f * clampedDt
            p.rotationDeg += p.spinRate * clampedDt
        }
    }

    internal fun draw(drawScope: androidx.compose.ui.graphics.drawscope.DrawScope, reusablePath: Path) {
        for (r in ripples) {
            val t = (r.age / r.lifetime).coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t)
            val alpha = ((1f - t) * 0.72f).coerceIn(0f, 1f)
            val rad = 14f + r.maxRadius * ease
            drawScope.drawCircle(
                color = r.color.copy(alpha = alpha),
                radius = rad,
                center = Offset(r.x, r.y),
                style = Stroke(width = (3.2f * (1f - t * 0.65f)).coerceAtLeast(0.8f))
            )
            drawScope.drawCircle(
                color = Color.White.copy(alpha = alpha * 0.55f),
                radius = rad * 0.72f,
                center = Offset(r.x, r.y),
                style = Stroke(width = 1.4f)
            )
        }

        for (p in particles) {
            val t = (p.age / p.lifetime).coerceIn(0f, 1f)
            val twinkle = 0.78f + 0.22f * sin(t * 18f)
            val alpha = ((1f - t * t) * twinkle).coerceIn(0f, 1f)
            val curSize = p.size * (1f - t * 0.45f)

            when (p.kind) {
                SparkKind.DOT -> {
                    drawScope.drawCircle(
                        color = p.color.copy(alpha = alpha * 0.45f),
                        radius = curSize * 1.7f,
                        center = Offset(p.x, p.y)
                    )
                    drawScope.drawCircle(
                        color = p.color.copy(alpha = alpha),
                        radius = curSize,
                        center = Offset(p.x, p.y)
                    )
                }
                SparkKind.STAR4 -> {
                    drawStarPolygon(drawScope, reusablePath, p.x, p.y, curSize, 0.30f, 4, p.rotationDeg, p.color, alpha)
                }
                SparkKind.STAR5 -> {
                    drawStarPolygon(drawScope, reusablePath, p.x, p.y, curSize, 0.42f, 5, p.rotationDeg, p.color, alpha)
                }
            }
        }
    }

    private fun drawStarPolygon(
        drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
        path: Path,
        cx: Float,
        cy: Float,
        outerRadius: Float,
        innerRatio: Float,
        points: Int,
        rotDeg: Float,
        color: Color,
        alpha: Float
    ) {
        val innerRadius = outerRadius * innerRatio
        val total = points * 2
        val baseAngle = Math.toRadians(rotDeg.toDouble())
        val step = PI / points
        path.reset()
        for (i in 0 until total) {
            val r = if (i % 2 == 0) outerRadius else innerRadius
            val a = baseAngle + i * step
            val px = cx + (cos(a) * r).toFloat()
            val py = cy + (sin(a) * r).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        // Soft halo behind star
        drawScope.drawCircle(
            color = color.copy(alpha = alpha * 0.28f),
            radius = outerRadius * 0.9f,
            center = Offset(cx, cy)
        )
        drawScope.drawPath(path = path, color = color.copy(alpha = alpha))
        // Crisp white core glint
        drawScope.drawCircle(
            color = Color.White.copy(alpha = alpha * 0.85f),
            radius = (outerRadius * 0.16f).coerceAtLeast(1.2f),
            center = Offset(cx, cy)
        )
    }
}

val LocalStarBurst = compositionLocalOf<StarBurstController?> { null }

/**
 * Wraps any Compose hierarchy so every touch on panels, icons, cards, or background spawns
 * sparkling stars, stardust particles, and liquid ripples without intercepting clicks or scrolls.
 */
@Composable
fun LiquidStarTouchHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val controller = remember { StarBurstController() }
    var frameTick by remember { mutableLongStateOf(0L) }
    val path = remember { Path() }

    LaunchedEffect(controller) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f else (now - lastNanos) / 1_000_000_000f
                lastNanos = now
                if (controller.hasActive()) {
                    controller.step(dt)
                    frameTick = now
                }
            }
        }
    }

    CompositionLocalProvider(LocalStarBurst provides controller) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    controller.rootOffset = coords.positionInRoot()
                }
                .pointerInput(controller) {
                    var lastTrailAt = 0L
                    var lastTrailPos = Offset.Zero
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val now = System.currentTimeMillis()
                            for (change in event.changes) {
                                if (change.pressed && !change.previousPressed) {
                                    controller.burstAt(controller.rootOffset + change.position, dramatic = false)
                                    lastTrailAt = now
                                    lastTrailPos = change.position
                                } else if (change.pressed && change.previousPressed) {
                                    val dist = (change.position - lastTrailPos).getDistance()
                                    if (dist > 26f && now - lastTrailAt > 28L) {
                                        controller.trailAt(change.position)
                                        lastTrailAt = now
                                        lastTrailPos = change.position
                                    }
                                } else if (!change.pressed && change.previousPressed) {
                                    controller.trailAt(change.position)
                                }
                            }
                        }
                    }
                }
        ) {
            content()

            Canvas(modifier = Modifier.fillMaxSize()) {
                // Read frameTick so Compose invalidates this Canvas cleanly when active
                @Suppress("UNUSED_EXPRESSION")
                frameTick
                controller.draw(this, path)
            }
        }
    }
}
