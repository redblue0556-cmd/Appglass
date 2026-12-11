package com.bubbleapps.ui.theme

import android.graphics.Matrix
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SweepGradientShader
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private val PRISM_COLORS = listOf(
    Color(0xD866E6FF),
    Color(0xCC9F8BFF),
    Color(0xDCFF7AE0),
    Color(0xDCFFE47A),
    Color(0xCC7AFFCB),
    Color(0xD866E6FF)
)

@Composable
fun rememberLiquidPhase(): Float {
    val transition = rememberInfiniteTransition(label = "liquid_phase")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "prism_angle"
    )
    return phase
}

fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = 24.dp,
    phaseDeg: Float = 0f,
    pressed: Boolean = false,
    tintAlpha: Float = 0.22f,
    prismAlpha: Float = 0.85f
): Modifier = this.drawWithCache {
    val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val cr = CornerRadius(radiusPx, radiusPx)
    val outerStrokePx = (1.9.dp.toPx() * if (pressed) 1.35f else 1f)
    val innerStrokePx = 1.05.dp.toPx()

    onDrawBehind {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@onDrawBehind

        // Subtle shadow cushion under glass
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0x14000000), Color(0x36000000))
            ),
            topLeft = Offset(0f, 3.dp.toPx()),
            size = Size(w, h),
            cornerRadius = cr
        )

        // Readability + ultra-clear optical body wash
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0A1432).copy(alpha = tintAlpha + 0.04f),
                    Color(0xFF0C183A).copy(alpha = tintAlpha * 0.72f),
                    Color(0xFF070F28).copy(alpha = tintAlpha + 0.06f)
                )
            ),
            cornerRadius = cr
        )

        // Translucent crystal glass specular wash (clear top + bright inner edge bounce)
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (pressed) 0.42f else 0.30f),
                0.28f to Color(0xFFE5F6FF).copy(alpha = 0.12f),
                0.72f to Color.White.copy(alpha = 0.05f),
                1f to Color.White.copy(alpha = 0.22f)
            ),
            cornerRadius = cr
        )

        // Convex lens highlight bloom (top-left)
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (pressed) 0.34f else 0.22f),
                    Color.Transparent
                ),
                center = Offset(w * 0.22f, h * 0.10f),
                radius = maxOf(w, h) * 0.85f
            ),
            cornerRadius = cr
        )

        // Chromatic rainbow edge refraction (matching liquid glass video fringe)
        val cx = w / 2f
        val cy = h / 2f
        val sweep = SweepGradientShader(
            center = Offset(cx, cy),
            colors = PRISM_COLORS.map { it.copy(alpha = (it.alpha * prismAlpha).coerceIn(0f, 1f)) },
            colorStops = null
        )
        val mat = Matrix().apply { setRotate(phaseDeg, cx, cy) }
        sweep.setLocalMatrix(mat)
        val prismBrush = ShaderBrush(sweep)

        drawRoundRect(
            brush = prismBrush,
            topLeft = Offset(outerStrokePx * 0.5f, outerStrokePx * 0.5f),
            size = Size(w - outerStrokePx, h - outerStrokePx),
            cornerRadius = cr,
            style = Stroke(width = outerStrokePx)
        )

        // Crisp white Fresnel specular edge highlight
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.86f),
                0.45f to Color.White.copy(alpha = 0.32f),
                1f to Color.White.copy(alpha = 0.64f)
            ),
            topLeft = Offset(innerStrokePx * 0.6f, innerStrokePx * 0.6f),
            size = Size(w - innerStrokePx * 1.2f, h - innerStrokePx * 1.2f),
            cornerRadius = cr,
            style = Stroke(width = innerStrokePx)
        )
    }
}

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    phaseDeg: Float = rememberLiquidPhase(),
    tintAlpha: Float = 0.26f,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val starBurst = LocalStarBurst.current
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }

    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 1.018f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "card_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "card_sy"
    )

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = {
                starBurst?.burstAt(centerInRoot, dramatic = false)
                onClick()
            }
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                centerInRoot = Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
            }
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
            .clip(RoundedCornerShape(cornerRadius))
            .liquidGlassSurface(
                cornerRadius = cornerRadius,
                phaseDeg = phaseDeg,
                pressed = pressed,
                tintAlpha = tintAlpha
            )
            .then(clickMod)
            .padding(contentPadding)
    ) {
        Column(content = content)
    }
}

@Composable
fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    phaseDeg: Float = rememberLiquidPhase(),
    tintAlpha: Float = 0.24f,
    pressed: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .liquidGlassSurface(
                cornerRadius = 999.dp,
                phaseDeg = phaseDeg,
                pressed = pressed,
                tintAlpha = tintAlpha,
                prismAlpha = 0.92f
            ),
        content = content
    )
}

@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentGlow: Color = CyanGlow,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val starBurst = LocalStarBurst.current
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    val phase = rememberLiquidPhase()

    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "btn_sx"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "btn_sy"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                centerInRoot = Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
            }
            .graphicsLayer {
                this.scaleX = scaleX
                this.scaleY = scaleY
                alpha = if (enabled) 1f else 0.52f
            }
            .clip(RoundedCornerShape(999.dp))
            .drawBehind {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentGlow.copy(alpha = 0.38f), Color.Transparent),
                        center = center,
                        radius = maxOf(size.width, size.height) * 0.8f
                    ),
                    cornerRadius = CornerRadius(999f, 999f)
                )
            }
            .liquidGlassSurface(
                cornerRadius = 999.dp,
                phaseDeg = phase,
                pressed = pressed,
                tintAlpha = 0.20f,
                prismAlpha = 1f
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button
            ) {
                starBurst?.burstAt(centerInRoot, dramatic = true)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        content()
    }
}

data class LiquidDockTab(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Floating crystal liquid-glass navigation dock inspired directly by the reference video:
 * a clear prismatic pill container with a jelly-stretching droplet bubble that morphs smoothly
 * between tabs on tap.
 */
@Composable
fun LiquidGlassDock(
    tabs: List<LiquidDockTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val phase = rememberLiquidPhase()
    val starBurst = LocalStarBurst.current
    var dockOrigin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .height(64.dp)
            .onGloballyPositioned { coords ->
                dockOrigin = coords.positionInRoot()
            }
            .clip(RoundedCornerShape(999.dp))
            .liquidGlassSurface(
                cornerRadius = 999.dp,
                phaseDeg = phase,
                pressed = false,
                tintAlpha = 0.20f,
                prismAlpha = 1f
            )
            .padding(5.dp)
    ) {
        val count = tabs.size.coerceAtLeast(1)
        val innerWidth = maxWidth - 10.dp
        val slotWidth = innerWidth / count
        val targetOffset = slotWidth * selectedIndex

        val animatedOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = spring(
                dampingRatio = 0.56f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "droplet_offset"
        )

        // Liquid stretch deformation while droplet travels between slots (like metaball merge in video)
        val travelDelta = abs(animatedOffset.value - targetOffset.value)
        val stretchFactor = (travelDelta / slotWidth.value.coerceAtLeast(1f)).coerceIn(0f, 1f)

        // Sliding liquid lens droplet
        Box(
            modifier = Modifier
                .offset(x = animatedOffset)
                .width(slotWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleX = 1f + stretchFactor * 0.24f
                    scaleY = 1f - stretchFactor * 0.14f
                }
                .drawBehind {
                    val cr = CornerRadius(size.height / 2f, size.height / 2f)
                    // Magnified bright lens interior
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.48f),
                            0.45f to Color(0xFFD8F6FF).copy(alpha = 0.22f),
                            1f to Color.White.copy(alpha = 0.34f)
                        ),
                        cornerRadius = cr
                    )
                    // Strong chromatic dispersion halo around sliding droplet
                    val sweep = SweepGradientShader(
                        center = center,
                        colors = PRISM_COLORS
                    )
                    sweep.setLocalMatrix(Matrix().apply { setRotate(-phase * 1.2f, center.x, center.y) })
                    drawRoundRect(
                        brush = ShaderBrush(sweep),
                        cornerRadius = cr,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    // Specular upper crest highlight
                    val path = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                3.dp.toPx(),
                                2.dp.toPx(),
                                size.width - 3.dp.toPx(),
                                size.height * 0.42f,
                                cr
                            )
                        )
                    }
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.42f), Color.Transparent)
                        )
                    )
                }
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isSelected = idx == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val iconScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.86f
                        isSelected -> 1.12f
                        else -> 0.96f
                    },
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                    label = "dock_icon_scale"
                )

                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) {
                            val tapPos = Offset(
                                dockOrigin.x + (slotWidth.value * (idx + 0.5f) * 3f),
                                dockOrigin.y + 80f
                            )
                            starBurst?.burstAt(
                                Offset(
                                    dockOrigin.x + (idx + 0.5f) * (slotWidth.value * 2.5f),
                                    dockOrigin.y + 60f
                                ),
                                dramatic = true
                            )
                            onSelect(idx)
                        }
                        .testTag("dock_tab_${tab.id}")
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) Color.White else Color(0xCCFFFFFF),
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    if (isSelected) {
                        Text(
                            text = tab.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
