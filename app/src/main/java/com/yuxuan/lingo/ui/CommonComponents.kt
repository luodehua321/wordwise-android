package com.yuxuan.lingo.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuxuan.lingo.R

internal val AppPages = listOf(AppTab.LEARN, AppTab.MISTAKES, AppTab.PROFILE)

internal fun AppTab.pageIndex(): Int =
    if (this == AppTab.RECORDS) AppPages.lastIndex else AppPages.indexOf(this).coerceAtLeast(0)

internal fun AppTab.isDestination(tab: AppTab): Boolean =
    this == tab || (this == AppTab.RECORDS && tab == AppTab.PROFILE)

/** Shared by navigation and floating learning actions; only the background is blurred. */
@Composable
internal fun BoxScope.FrostedCapsuleBackdrop(
    backdrop: GraphicsLayer?,
    contentOrigin: Offset,
    tint: Color,
) {
    var sampleOrigin by remember { mutableStateOf(Offset.Zero) }
    if (backdrop != null) Canvas(
        Modifier.matchParentSize()
            // Sample beyond the final capsule, then clip the finished blur in its parent.
            .layout { measurable, constraints ->
                val inset = 36.dp.roundToPx()
                val sample = measurable.measure(
                    Constraints.fixed(
                        constraints.maxWidth + inset * 2,
                        constraints.maxHeight + inset * 2,
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) { sample.place(-inset, -inset) }
            }
            .onGloballyPositioned { sampleOrigin = it.positionInRoot() }
            .blur(12.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
    ) {
        drawRect(LingoColors.Canvas)
        val relative = sampleOrigin - contentOrigin
        translate(-relative.x, -relative.y) { drawLayer(backdrop) }
    }
    // Android 8–11 has no RenderEffect blur, so use a near-opaque surface fallback to keep text legible.
    val tintAlpha = if (backdrop != null) .25f else .94f
    Box(Modifier.matchParentSize().background(tint.copy(alpha = tintAlpha)))
}

@Composable
internal fun BrandMark(size: Dp = 36.dp) {
    Image(
        painterResource(R.drawable.ic_wordwise_mark),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

@Composable
internal fun ModernCard(
    modifier: Modifier = Modifier,
    shape: Shape = LingoDimens.CardShape,
    color: Color = LingoColors.Surface,
    borderColor: Color = LingoColors.Hairline,
    elevation: Dp = 0.5.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = elevation,
    ) {
        Column(content = content)
    }
}

@Composable
internal fun PageHeader(
    title: String,
    wide: Boolean,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(
            horizontal = if (wide) 32.dp else 20.dp,
            vertical = if (wide) 20.dp else 14.dp,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = if (wide) 28.sp else 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = LingoColors.Ink,
                    letterSpacing = (-0.5).sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        color = LingoColors.InkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

@Composable
internal fun StatusPill(
    text: String,
    icon: ImageVector? = null,
    background: Color = LingoColors.BrandSoft,
    contentColor: Color = LingoColors.BrandDeep,
    borderColor: Color? = null,
) {
    val shape = CircleShape
    Row(
        Modifier
            .clip(shape)
            .background(background)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(13.dp), tint = contentColor)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SpeakButton(word: String, modifier: Modifier = Modifier) {
    val speak = LocalSpeak.current
    val accent = LocalPronunciationAccent.current
    IconButton(
        onClick = { speak(word, accent) },
        modifier = modifier.size(48.dp).testTag("speak-$word"),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(LingoColors.BrandSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.VolumeUp,
                contentDescription = "播放 $word 发音",
                tint = LingoColors.BrandDeep,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** Long words shrink until they fit on a single line; they never wrap. */
@Composable
internal fun AutoSizedWord(text: String, scale: Float, maxInitialSize: Float? = null) {
    val startSize = (maxInitialSize ?: Float.MAX_VALUE).let { cap -> minOf(initialWordFontSize(text.length), cap) }
    var fontSize by remember(text, startSize) { mutableFloatStateOf(startSize) }
    Text(
        text = text,
        fontFamily = FontFamily.Serif,
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Bold,
        color = LingoColors.Ink,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        letterSpacing = (-0.5).sp,
        modifier = Modifier.fillMaxWidth().scale(scale),
        onTextLayout = { result ->
            if (result.didOverflowWidth && fontSize > 12f) {
                fontSize = (fontSize - 2f).coerceAtLeast(12f)
            }
        },
    )
}

private fun initialWordFontSize(length: Int): Float = when {
    length <= 8 -> 42f
    length <= 12 -> 36f
    length <= 16 -> 31f
    length <= 22 -> 25f
    length <= 30 -> 20f
    else -> 16f
}

@Composable
internal fun MiniStat(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    ModernCard(
        modifier = modifier,
        shape = LingoDimens.CompactCardShape,
        color = LingoColors.Surface,
        borderColor = LingoColors.Hairline,
        elevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp)) {
            Text(label, fontSize = 11.sp, color = LingoColors.InkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    value,
                    fontSize = if (value.length > 7) 16.sp else if (value.length > 5) 20.sp else 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = LingoColors.Ink,
                    letterSpacing = (-0.3).sp,
                )
                if (unit.isNotBlank()) {
                    Text(
                        unit,
                        fontSize = 11.sp,
                        color = LingoColors.InkTertiary,
                        modifier = Modifier.padding(start = 3.dp, bottom = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MessageState(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    actionLabel: String,
    onClick: () -> Unit,
    bottomClearance: Dp = 0.dp,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 40.dp, bottom = 40.dp + bottomClearance),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(LingoColors.Surface)
                .border(1.dp, LingoColors.Hairline, RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides LingoColors.Brand) { icon() }
        }
        Text(
            title,
            color = LingoColors.Ink,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            letterSpacing = (-0.3).sp,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            body,
            color = LingoColors.InkSecondary,
            fontSize = 14.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp).padding(top = 10.dp),
        )
        Button(
            onClick = onClick,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = LingoColors.Ink,
                contentColor = LingoColors.Surface,
            ),
            modifier = Modifier.padding(top = 26.dp).widthIn(min = 168.dp).heightIn(min = 52.dp),
        ) {
            Text(actionLabel, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun LoadingScreen() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(LingoColors.Surface)
                .border(1.dp, LingoColors.Hairline, RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BrandMark(54.dp)
        }
        Spacer(Modifier.height(22.dp))
        Text("为你准备第一个单词", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
        Text(
            "词汇与学习记录均保存在本地",
            fontSize = 13.sp,
            color = LingoColors.InkSecondary,
            modifier = Modifier.padding(top = 8.dp),
        )
        CircularProgressIndicator(
            modifier = Modifier.padding(top = 26.dp).size(24.dp),
            strokeWidth = 2.2.dp,
            color = LingoColors.Brand,
            trackColor = LingoColors.Hairline,
        )
    }
}

/** Keep keyboard/accessibility focus above the floating navigation without clipping the page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FocusAboveNavigation(wide: Boolean, content: @Composable () -> Unit) {
    val parent = LocalBringIntoViewSpec.current
    val density = LocalDensity.current
    val clearance = with(density) { if (wide) 0f else LingoDimens.NavigationClearance.toPx() }
    val spec = remember(parent, clearance) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                parent.calculateScrollDistance(offset, size, (containerSize - clearance).coerceAtLeast(1f))
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Animate changes and initial statistics with the platform motion-duration scale. */
@Composable
internal fun animatedCount(value: Int): Int {
    var target by remember { mutableIntStateOf(0) }
    LaunchedEffect(value) { target = value }
    val count by animateIntAsState(target, tween(550, easing = FastOutSlowInEasing), label = "统计数字")
    return count
}

internal fun formatStudyTime(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3_600
    val minutes = safe % 3_600 / 60
    val remaining = safe % 60
    return when {
        hours > 0 -> "${hours}小时${minutes}分"
        minutes > 0 -> "${minutes}分${remaining}秒"
        else -> "${remaining}秒"
    }
}
