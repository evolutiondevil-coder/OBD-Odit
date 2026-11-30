package com.odit.obd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.odit.obd.R
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the start animation plays before the app shows (the fade-out comes on top). */
const val SPLASH_MS = 1_500L

/**
 * The start screen, about 1.5 s at every launch, always in the logo's navy (Android 12+ shows the same
 * navy and logo before the app draws, so the two join without a flash):
 * the logo comes up, the green arrow runs once around it, the engine lamp glows, the tick pops, the
 * name rises, a thin line fills underneath; then everything fades into the app. A tap skips it.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val logo = remember { Animatable(0f) }
    val arc = remember { Animatable(0f) }
    val lamp = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val line = remember { Animatable(0f) }
    val out = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val finishing = remember { booleanArrayOf(false) }

    fun finish() {
        if (finishing[0]) return
        finishing[0] = true
        scope.launch {
            out.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            onDone()
        }
    }

    LaunchedEffect(Unit) {
        listOf(
            async { logo.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow)) },
            async { delay(150); arc.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) },
            async { delay(350); lamp.animateTo(1f, tween(500)) },
            async { delay(780); tick.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)) },
            async { delay(420); title.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) },
            async { delay(200); line.animateTo(1f, tween((SPLASH_MS - 250).toInt(), easing = LinearEasing)) },
        ).awaitAll()
        val rest = SPLASH_MS - 1_250
        if (rest > 0) delay(rest)
        finish()
    }

    val c = NightColors
    Box(
        Modifier
            .fillMaxSize()
            .alpha(out.value)
            .background(c.background)
            .drawBehind {
                // The same soft green light as the app's background, a little stronger.
                drawCircle(
                    Brush.radialGradient(
                        listOf(c.primary.copy(alpha = 0.20f * lamp.value), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.42f),
                        radius = size.width * 0.75f,
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width / 2, size.height * 0.42f),
                )
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(196.dp)) {
                // The orange glow of the engine lamp behind the logo.
                Box(
                    Modifier
                        .size(170.dp)
                        .alpha(lamp.value)
                        .background(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.28f), Color.Transparent)), CircleShape),
                )
                // The logo's green arrow, drawn once around it.
                Canvas(Modifier.size(188.dp)) {
                    val stroke = size.minDimension * 0.03f
                    drawArc(
                        brush = Brush.sweepGradient(listOf(c.primary.copy(alpha = 0.15f), c.primary)),
                        startAngle = -90f,
                        sweepAngle = 360f * arc.value,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Image(
                    painterResource(R.drawable.odit_logo),
                    contentDescription = "Check OBD",
                    modifier = Modifier
                        .size(132.dp)
                        .graphicsLayer {
                            val s = 0.6f + 0.4f * logo.value
                            scaleX = s
                            scaleY = s
                            alpha = logo.value.coerceIn(0f, 1f)
                        }
                        .clip(RoundedCornerShape(30.dp)),
                )
                // A ring that pops with the tick.
                Box(
                    Modifier
                        .size(132.dp)
                        .scale(1f + 0.25f * tick.value)
                        .alpha(if (tick.value > 0f) (1f - tick.value).coerceIn(0f, 1f) * 0.8f else 0f)
                        .background(Brush.radialGradient(listOf(Color.Transparent, c.ok.copy(alpha = 0.45f))), RoundedCornerShape(36.dp)),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Check OBD",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = c.text,
                modifier = Modifier.graphicsLayer {
                    alpha = title.value
                    translationY = (1f - title.value) * 24.dp.toPx()
                },
            )
            Text(
                "Диагностика през OBD2",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
                modifier = Modifier.graphicsLayer {
                    alpha = title.value
                    translationY = (1f - title.value) * 32.dp.toPx()
                },
            )
            Spacer(Modifier.height(26.dp))
            Box(
                Modifier
                    .width(120.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.surfaceHigh),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(line.value)
                        .height(3.dp)
                        .background(Brush.horizontalGradient(listOf(c.primaryDeep, c.primary))),
                )
            }
        }
        Text(
            "Натиснете, за да продължите",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted.copy(alpha = 0.6f * title.value),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
        )
    }
}
