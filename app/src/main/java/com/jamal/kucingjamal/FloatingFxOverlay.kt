package com.jamal.kucingjamal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

data class FloatingFxEvent(
    val id: Long,
    val text: String,
    val color: Color,
    val normX: Float = 0.50f,
    val normY: Float = 0.40f,
    val isSleepZzz: Boolean = false
)

@Composable
fun FloatingFxOverlay(
    events: List<FloatingFxEvent>,
    onEventFinished: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        events.forEach { ev ->
            val progress = remember(ev.id) { Animatable(0f) }
            LaunchedEffect(ev.id) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = if (ev.isSleepZzz) 2100 else 1150,
                        easing = FastOutSlowInEasing
                    )
                )
                onEventFinished(ev.id)
            }

            val p = progress.value
            val risePx = with(density) { (if (ev.isSleepZzz) 96.dp else 118.dp).toPx() }
            val swayPx = with(density) { (if (ev.isSleepZzz) 16.dp else 10.dp).toPx() }
            val scale = when {
                p < 0.18f -> 0.65f + (p / 0.18f) * 0.50f
                else -> 1.15f - ((p - 0.18f) / 0.82f) * 0.20f
            }
            val alpha = when {
                p < 0.12f -> p / 0.12f
                p > 0.65f -> (1f - p) / 0.35f
                else -> 1f
            }.coerceIn(0f, 1f)

            val xDp = (maxWidth * ev.normX - 38.dp).coerceAtLeast(8.dp)
            val yDp = (maxHeight * ev.normY - 18.dp).coerceAtLeast(48.dp)

            Box(
                modifier = Modifier
                    .offset(x = xDp, y = yDp)
                    .graphicsLayer {
                        translationY = -p * risePx
                        translationX = sin(p * Math.PI * 2.0).toFloat() * swayPx
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
            ) {
                if (ev.isSleepZzz) {
                    Text(
                        text = ev.text,
                        color = Color(0xFFD6E4FF),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.92f))
                            .border(2.dp, ev.color, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = ev.text,
                            color = ev.color,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
