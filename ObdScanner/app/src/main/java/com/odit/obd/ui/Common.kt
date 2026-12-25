package com.odit.obd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.odit.obd.R
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.Severity

// ------------------------------------------------------------------ background

/** Night-sky background with soft glows in the logo's green and orange: the app's atmosphere. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    val glow = rememberInfiniteTransition(label = "glow")
    val breathe by glow.animateFloat(
        initialValue = 0.75f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Palette.BackgroundTop, Palette.Background, Palette.Background)))
                drawCircle(
                    Brush.radialGradient(
                        listOf(Palette.Primary.copy(alpha = 0.16f * breathe), Color.Transparent),
                        center = Offset(size.width * 0.1f, size.height * 0.05f),
                        radius = size.width * 0.9f,
                    ),
                    radius = size.width * 0.9f,
                    center = Offset(size.width * 0.1f, size.height * 0.05f),
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(Palette.Accent.copy(alpha = 0.09f * breathe), Color.Transparent),
                        center = Offset(size.width * 0.95f, size.height * 0.32f),
                        radius = size.width * 0.75f,
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.95f, size.height * 0.32f),
                )
            },
        content = content,
    )
}

// ------------------------------------------------------------------ page frame

/** Standard page: title bar with a round back button, an animated busy strip and the snackbar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageHost(snackbar: SnackbarHostState) {
    // Only fades, like everything else that comes and goes (Material's own host also grows it).
    Crossfade(snackbar.currentSnackbarData, animationSpec = tween(200), label = "message") { data ->
        if (data != null) {
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(18.dp),
                // The colours turned round: it stands out over the cards in both themes.
                containerColor = Palette.Text,
                contentColor = Palette.BackgroundTop,
            )
        }
    }
}

@Composable
fun Page(
    title: String,
    busy: String?,
    snackbar: SnackbarHostState,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { MessageHost(snackbar) },
        topBar = {
            // Not see-through: lists scroll under the bar, and their text must not show behind the title.
            Column(
                Modifier.background(Palette.BackgroundTop),
            ) {
                TopAppBar(
                    title = {
                        Text(
                            title.tidy(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(start = 6.dp),
                                colors = IconButtonDefaults.iconButtonColors(containerColor = Palette.Surface.copy(alpha = 0.8f)),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                            }
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Palette.Text,
                        actionIconContentColor = Palette.Text,
                        navigationIconContentColor = Palette.Text,
                    ),
                )
                BusyStrip(busy)
            }
        },
    ) { padding ->
        // On a tablet or a turned phone the cards keep a readable width, in the middle.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = MAX_WIDTH).fillMaxSize()) { content(padding) }
        }
    }
}

/** Widest the content of a page gets. */
val MAX_WIDTH = 640.dp

/** Room around a list that scrolls under the title bar. */
fun listPadding(page: PaddingValues) = PaddingValues(
    start = 18.dp, end = 18.dp,
    top = page.calculateTopPadding() + 6.dp, bottom = page.calculateBottomPadding() + 28.dp,
)

/** The share button of the title bar: the report as a PDF or as text. */
@Composable
fun ShareAction(vm: MainViewModel, actions: AppActions, enabled: Boolean) {
    var open by remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) { Icon(Icons.Filled.Share, contentDescription = "Сподели") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.SurfaceHigh, shape = RoundedCornerShape(18.dp)) {
            DropdownMenuItem(
                text = { Text("PDF отчет") },
                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = Palette.Primary) },
                onClick = { open = false; actions.sharePdf() },
            )
            DropdownMenuItem(
                text = { Text("Като текст") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null, tint = Palette.Info) },
                onClick = { open = false; actions.shareText(vm.report().toText()) },
            )
        }
    }
}

/** A line of a list with a coloured dot. */
@Composable
fun Bullet(text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(color))
        Text(text.tidy(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** A thin moving light under the title while the app talks to the car, and what it is doing. */
@Composable
fun BusyStrip(busy: String?) {
    AnimatedVisibility(busy != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            FlowBar(progress = null, modifier = Modifier.fillMaxWidth())
            Text(
                (busy ?: "").tidy(),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

/**
 * Progress bar: [progress] 0..1 fills smoothly in the logo's green; null shows a light that runs
 * along the track while the length of the work is unknown.
 */
@Composable
fun FlowBar(progress: Float?, modifier: Modifier = Modifier, color: Color = Palette.Primary) {
    val shown by animateFloatAsState(progress ?: 0f, animationSpec = tween(450), label = "progress")
    val run = rememberInfiniteTransition(label = "run")
    val x by run.animateFloat(0f, 1f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "x")
    Box(
        modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(Palette.SurfaceHigh)
            .drawBehind {
                if (progress != null) {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Palette.PrimaryDeep, color)),
                        size = size.copy(width = size.width * shown.coerceIn(0f, 1f)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                } else {
                    val w = size.width * 0.35f
                    val left = -w + (size.width + w) * x
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent), startX = left, endX = left + w),
                        topLeft = Offset(left, 0f),
                        size = size.copy(width = w),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                }
            },
    )
}

// ------------------------------------------------------------------ cards

/** The basic card: deep navy glass with a fine border. */
@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    color: Color = Palette.Surface,
    border: Color = Palette.Outline.copy(alpha = 0.7f),
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = color.copy(alpha = if (color == Palette.Surface) 0.86f else color.alpha),
        contentColor = Palette.Text,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            Modifier.animateContentSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** A card that carries a message in a tone: tinted, with an icon in a soft circle. */
@Composable
fun StatusCard(
    tone: Tone,
    title: String,
    text: String? = null,
    icon: ImageVector = when (tone) {
        Tone.OK -> Icons.Filled.CheckCircle
        Tone.WARN, Tone.BAD -> Icons.Filled.Warning
        else -> Icons.Filled.Info
    },
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    InfoCard(
        modifier = modifier,
        color = tone.color.copy(alpha = 0.10f),
        border = tone.color.copy(alpha = 0.35f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlowIcon(icon, tone.color, size = 40.dp)
            Text(title.tidy(), style = MaterialTheme.typography.titleMedium, color = tone.color, modifier = Modifier.weight(1f))
        }
        text?.let { Text(it.tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Text) }
        content()
    }
}

/** An icon in a softly lit circle of its colour. */
@Composable
fun GlowIcon(icon: ImageVector, color: Color, size: Dp = 44.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0.10f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.52f))
    }
}

// ------------------------------------------------------------------ small pieces

/** A pill with a coloured dot: status of a code, a module, a monitor. */
@Composable
fun Chip(text: String, color: Color, dot: Boolean = true) {
    Surface(color = color.copy(alpha = 0.14f), shape = CircleShape, border = BorderStroke(1.dp, color.copy(alpha = 0.28f))) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (dot) Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Text(text.tidy(), color = color, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** A dot that breathes: something is live (connected, lamp on). */
@Composable
fun PulseDot(color: Color, size: Dp = 10.dp) {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(1f, 2.2f, infiniteRepeatable(tween(1_400), RepeatMode.Restart), label = "s")
    val a by t.animateFloat(0.45f, 0f, infiniteRepeatable(tween(1_400), RepeatMode.Restart), label = "a")
    Box(Modifier.size(size * 2.2f), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).scale(s).alpha(a).clip(CircleShape).background(color))
        Box(Modifier.size(size).clip(CircleShape).background(color))
    }
}

/**
 * Label and value on one line: the label on the left, the value on the right (and wrapping to the
 * left under itself when long), the same in every card. Only a really long value — a list of modules,
 * a calibration number — goes under its label over the full width.
 */
@Composable
fun KeyValue(key: String, value: String) {
    if (key.isEmpty()) {
        Text(value.tidy(), color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
        return
    }
    if (value.length > 70) {
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(key.tidy(), color = Palette.Muted, style = MaterialTheme.typography.bodyMedium)
            Text(value.tidy(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(key.tidy(), color = Palette.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(max = 150.dp))
        Text(
            value.tidy(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** A line of an information card: an icon in a soft circle, a title and a short text under it. */
@Composable
fun InfoLine(icon: ImageVector, color: Color, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        GlowIcon(icon, color, size = 38.dp)
        Column(Modifier.weight(1f).padding(top = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title.tidy(), style = MaterialTheme.typography.titleSmall)
            Text(text.tidy(), style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
    }
}

/** A thin line between groups inside a card. */
@Composable
fun CardDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Palette.Outline.copy(alpha = 0.6f)))
}

/** Small heading over a group: uppercase label with a green bar. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(width = 4.dp, height = 16.dp).clip(CircleShape).background(Palette.Primary))
        Text(text.tidy().uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Muted)
    }
}

/** Muted help text. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = Palette.Muted) {
    Text(text.tidy(), color = color, style = MaterialTheme.typography.bodySmall, modifier = modifier)
}

// ------------------------------------------------------------------ buttons

/** Buttons shrink a little while pressed. */
@Composable
private fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "press")
    return s
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color = Palette.Primary,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier.heightIn(min = 52.dp).scale(pressScale(source)),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = if (color == Palette.Bad) Color.White else Palette.OnPrimary,
            disabledContainerColor = Palette.SurfaceHigh,
            disabledContentColor = Palette.Muted,
        ),
    ) {
        icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text.tidy(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    color: Color = Palette.Text,
) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier.heightIn(min = 50.dp).scale(pressScale(source)),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (enabled) Palette.Outline else Palette.Outline.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Palette.SurfaceHigh.copy(alpha = 0.5f),
            contentColor = color,
            disabledContentColor = Palette.Muted.copy(alpha = 0.6f),
        ),
    ) {
        icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text.tidy(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, color: Color = Palette.Primary, icon: ImageVector? = null, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
        icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text.tidy(), color = if (enabled) color else Palette.Muted, style = MaterialTheme.typography.labelLarge)
    }
}

// ------------------------------------------------------------------ logo and loading

/**
 * The logo. While [spinning], a green arc — the arrow of the logo — runs around it and the light
 * behind it breathes: the app is working.
 */
@Composable
fun LogoMark(size: Dp, spinning: Boolean = false, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "logo")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "angle")
    val glow by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1_600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    val ring = size * 1.28f
    Box(modifier.size(ring), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(ring)
                .alpha(if (spinning) glow else 0.7f)
                .background(Brush.radialGradient(listOf(Palette.Primary.copy(alpha = 0.30f), Color.Transparent)), CircleShape),
        )
        if (spinning) {
            Canvas(Modifier.size(ring * 0.94f).rotate(angle)) {
                val stroke = this.size.minDimension * 0.035f
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, Palette.Primary.copy(alpha = 0.6f), Palette.Primary)),
                    startAngle = 0f,
                    sweepAngle = 300f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Image(
            painterResource(R.drawable.odit_logo),
            contentDescription = "Check OBD",
            modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.23f)),
        )
    }
}

/** Waiting for the car: the spinning logo and what is being done, with running dots. */
@Composable
fun CenteredLoading(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            LogoMark(72.dp, spinning = true)
            Text(
                text.trimEnd('…', '.').tidy() + runningDots(),
                color = Palette.Muted,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "…" that grows one dot at a time. */
@Composable
fun runningDots(): String {
    val t = rememberInfiniteTransition(label = "dots")
    val n by t.animateFloat(0f, 3.99f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "n")
    return ".".repeat(n.toInt().coerceIn(0, 3)).padEnd(3, ' ')
}

/** A big, friendly empty / success state that pops in. */
@Composable
fun BigState(icon: ImageVector, tone: Tone, title: String, text: String?) {
    val appear = remember { androidx.compose.animation.core.Animatable(0.6f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    InfoCard(color = tone.color.copy(alpha = 0.08f), border = tone.color.copy(alpha = 0.3f)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.scale(appear.value)) { GlowIcon(icon, tone.color, size = 72.dp) }
            Text(title.tidy(), style = MaterialTheme.typography.headlineSmall, color = tone.color, textAlign = TextAlign.Center)
            text?.let { Text(it.tidy(), style = MaterialTheme.typography.bodyMedium, color = Palette.Muted, textAlign = TextAlign.Center) }
        }
    }
}

/**
 * Results of a list appear one after another (the first few; those further down are simply there). Each has its
 * place from the start and only fades in, so nothing below it jumps, and it does so once: not again when the
 * list is scrolled back.
 */
@Composable
fun AppearIn(index: Int = 0, content: @Composable () -> Unit) {
    var seen by rememberSaveable { androidx.compose.runtime.mutableStateOf(index > 7) }
    val alpha = remember { androidx.compose.animation.core.Animatable(if (seen) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        seen = true
        alpha.animateTo(1f, tween(260, delayMillis = index * 30))
    }
    Box(Modifier.graphicsLayer { this.alpha = alpha.value }) { content() }
}

/** "1 грешка", "2 грешки". */
fun errorsText(n: Int): String = if (n == 1) "1 грешка" else "$n грешки"

/** "1 модул", "7 модула". */
fun modulesText(n: Int): String = if (n == 1) "1 модул" else "$n модула"

fun severityColor(s: Severity): Color = when (s) {
    Severity.STOP, Severity.HIGH -> Palette.Bad
    Severity.MEDIUM -> Palette.Warn
    Severity.LOW -> Palette.Info
    Severity.UNKNOWN -> Palette.Muted
}

fun kindColor(kind: DtcKind): Color = when (kind) {
    DtcKind.ACTIVE, DtcKind.STORED -> Palette.Bad
    DtcKind.PENDING -> Palette.Warn
    DtcKind.PERMANENT -> Palette.Purple
    DtcKind.HISTORY -> Palette.Muted
}

/** A row of two equal cells of the same height. */
@Composable
fun TwoCells(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        a(Modifier.weight(1f).fillMaxHeight())
        b(Modifier.weight(1f).fillMaxHeight())
    }
}
