package com.yuxuan.lingo.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun LearnScreen(state: AppUiState, wide: Boolean, onAction: (AppAction) -> Unit) {
    val calibrating = (state.placement.active || state.calibrationFeedback) && !state.reviewMode
    val latestWordId by rememberUpdatedState(state.currentWord?.wordId)
    val latestAnswer by rememberUpdatedState(state.answerIsKnown)
    val latestIsWorking by rememberUpdatedState(state.isWorking)
    val navigationInset = if (wide) 0.dp else LingoDimens.NavigationClearance
    val density = LocalDensity.current
    var actionHeight by remember { mutableStateOf(54.dp) }
    val actionBackdrop = if (Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
    var contentOrigin by remember { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize()) {
        LearnHeader(state, wide, calibrating)
        LearningModeSwitch(
            state = state,
            modifier = Modifier.padding(horizontal = if (wide) 24.dp else 16.dp),
            onAction = onAction,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.currentWord == null && (state.isWorking || state.isLoading) -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            Modifier.size(24.dp),
                            strokeWidth = 2.2.dp,
                            color = LingoColors.Brand,
                            trackColor = LingoColors.Hairline,
                        )
                    }
                }
                state.sessionComplete || state.currentWord == null -> {
                    Box(Modifier.fillMaxSize().padding(bottom = navigationInset)) {
                        MessageState(
                            icon = { Icon(Icons.Outlined.CheckCircleOutline, null, Modifier.size(36.dp)) },
                            title = if (state.reviewMode) "暂时没有待复习的易错词" else "暂时没有可安排的单词",
                            body = if (state.reviewMode) {
                                "当前没有到期的易错词。你可以返回无限学习，或稍后再来复习。"
                            } else {
                                "当前没有符合等级权重和复习时间的候选。今天的 ${state.stats.todayReviewed} 次练习和 ${formatStudyTime(state.stats.todayStudySeconds)} 学习用时已记录。"
                            },
                            actionLabel = if (state.reviewMode) "继续学习" else "重新检查",
                            onClick = { onAction(AppAction.ContinueLearning) },
                        )
                    }
                }
                else -> {
                    // Only the body is recorded. The opaque page backdrop makes the sampled
                    // button region replace sharp text underneath; controls never record themselves.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { contentOrigin = it.positionInRoot() }
                            .drawWithContent {
                                if (actionBackdrop != null) {
                                    actionBackdrop.record { this@drawWithContent.drawContent() }
                                    drawLayer(actionBackdrop)
                                } else {
                                    drawContent()
                                }
                            },
                    ) {
                        AppBackdrop()
                        AnimatedContent(
                            targetState = state.currentWord,
                            contentKey = { it.wordId },
                            transitionSpec = {
                                (fadeIn(tween(170, 25)) + slideInVertically(tween(190)) { it / 80 }) togetherWith
                                    fadeOut(tween(90)) using null
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "下一个单词",
                        ) { word ->
                            val isCurrent = word.wordId == state.currentWord.wordId
                            var retainedAnswer by remember(word.wordId) { mutableStateOf<Boolean?>(null) }
                            if (isCurrent) SideEffect { retainedAnswer = state.answerIsKnown }
                            val answer = if (isCurrent) state.answerIsKnown else retainedAnswer
                            val position = if (calibrating) {
                                state.placement.answered + if (answer == null) 1 else 0
                            } else {
                                state.sessionPosition
                            }
                            val scrollInset = navigationInset + actionHeight + 24.dp
                            if (wide) {
                                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .verticalScroll(rememberScrollState())
                                            .padding(start = 8.dp, bottom = scrollInset),
                                    ) {
                                        WordCard(word, answer, position, calibrating, Modifier.fillMaxWidth(), enabled = isCurrent)
                                    }
                                    Box(Modifier.weight(1f).fillMaxHeight()) {
                                        if (answer != null) {
                                            Column(
                                                Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(top = 12.dp, end = 24.dp, bottom = scrollInset),
                                            ) {
                                                WordDetails(word, showMeaning = false)
                                            }
                                        } else {
                                            StudyOverview(state, bottomClearance = scrollInset)
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    Modifier.fillMaxSize().testTag("learningContent"),
                                    contentPadding = PaddingValues(top = 6.dp, bottom = scrollInset),
                                ) {
                                    item {
                                        WordCard(word, answer, position, calibrating, Modifier.fillMaxWidth(), enabled = isCurrent)
                                    }
                                    if (answer != null) {
                                        item {
                                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                                WordDetails(word, showMeaning = false)
                                            }
                                        }
                                    } else {
                                        item { StudyHint(state, calibrating) }
                                    }
                                }
                            }
                        }
                    }
                    if (!wide) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(navigationInset + actionHeight + 36.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            LingoColors.Canvas.copy(alpha = .58f),
                                            LingoColors.Canvas.copy(alpha = .96f),
                                            LingoColors.Canvas,
                                        ),
                                    ),
                                ),
                        )
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 18.dp, end = 18.dp, bottom = navigationInset + 6.dp)
                            .widthIn(max = 396.dp)
                            .fillMaxWidth()
                            .onSizeChanged { actionHeight = with(density) { it.height.toDp() } },
                    ) {
                        AnswerControls(
                            wordId = state.currentWord.wordId,
                            answer = state.answerIsKnown,
                            enabled = !state.isWorking,
                            canUndo = state.canUndo,
                            backdrop = actionBackdrop,
                            contentOrigin = contentOrigin,
                        ) { action ->
                            if (!latestIsWorking && latestWordId == state.currentWord.wordId &&
                                (action !is AppAction.Answer || latestAnswer == null) &&
                                (action != AppAction.NextWord || latestAnswer != null)
                            ) {
                                onAction(action)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LearnHeader(state: AppUiState, wide: Boolean, calibrating: Boolean) {
    val placement = state.placement
    val progress by animateFloatAsState(
        (placement.answered.toFloat() / placement.total.coerceAtLeast(1)).coerceIn(0f, 1f),
        tween(450, easing = FastOutSlowInEasing),
        label = "校准进度",
    )
    val levelValue = state.stats.currentLevelLabel.substringBefore(" ").toFloatOrNull()
    val horizontalPad = if (wide) 24.dp else 16.dp
    Column(Modifier.fillMaxWidth().padding(start = horizontalPad, end = horizontalPad, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        "知词",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = LingoColors.Ink,
                        letterSpacing = (-0.3).sp,
                    )
                    Text(
                        "无限流",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LingoColors.BrandDeep,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LingoColors.BrandSoft)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        if (calibrating) "水平校准" else "当前词汇水平",
                        fontSize = 11.sp,
                        color = LingoColors.InkTertiary,
                    )
                    Text(
                        if (placement.active) "校准中" else state.stats.currentLevelLabel.takeIf { it.contains("级") } ?: "初步了解中",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LingoColors.BrandDeep,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusPill(
                    text = if (calibrating) "${placement.answered} / ${placement.total}"
                    else if (state.reviewMode) "待复习 ${state.dueCount}"
                    else "今日 ${state.stats.todayReviewed} 次",
                    icon = if (calibrating) Icons.Outlined.Tune else if (state.reviewMode) Icons.Outlined.Refresh else Icons.Outlined.Schedule,
                    background = LingoColors.Surface,
                    contentColor = LingoColors.Ink,
                    borderColor = LingoColors.Hairline,
                )
                if (state.stats.streakDays > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(12.dp), tint = LingoColors.Ochre)
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "连续 ${state.stats.streakDays} 天",
                            fontSize = 10.sp,
                            color = LingoColors.OchreDeep,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        if (calibrating) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(LingoColors.SurfaceMuted)) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(LingoColors.Brand),
                )
            }
            Text(
                "先判断，再查看中文与例句 · 不计入学习统计",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = LingoColors.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else if (levelValue != null) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(2.5.dp).clip(CircleShape).background(LingoColors.SurfaceMuted)) {
                Box(
                    Modifier
                        .fillMaxWidth((levelValue / 10f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(LingoColors.Brand, LingoColors.Ochre))),
                )
            }
        }
    }
}

@Composable
private fun LearningModeSwitch(state: AppUiState, modifier: Modifier = Modifier, onAction: (AppAction) -> Unit) {
    val enabled = !state.placement.active && !state.calibrationFeedback
    val canChange = enabled && !state.isWorking
    val trackShape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(LingoColors.SurfaceSubtle)
            .border(1.dp, LingoColors.Hairline, trackShape)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModeSegment(
            label = "无限学习",
            icon = Icons.Outlined.AllInclusive,
            selected = !state.reviewMode,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) {
            if (canChange) onAction(if (state.reviewMode) AppAction.ContinueLearning else AppAction.FeedbackTap)
        }
        ModeSegment(
            label = "易错词复习",
            icon = Icons.Outlined.Refresh,
            selected = state.reviewMode,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) {
            if (canChange) onAction(if (!state.reviewMode) AppAction.ReviewMistakes else AppAction.FeedbackTap)
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val background by animateColorAsState(
        if (selected) LingoColors.Surface else Color.Transparent,
        tween(200, easing = FastOutSlowInEasing),
        label = "模式底色",
    )
    val foreground by animateColorAsState(
        if (selected) LingoColors.Ink else LingoColors.InkSecondary,
        tween(200, easing = FastOutSlowInEasing),
        label = "模式文字",
    )
    val iconColor by animateColorAsState(
        if (selected) LingoColors.Brand else LingoColors.InkTertiary,
        tween(200, easing = FastOutSlowInEasing),
        label = "模式图标",
    )
    val borderColor by animateColorAsState(
        if (selected) LingoColors.Hairline else Color.Transparent,
        tween(200, easing = FastOutSlowInEasing),
        label = "模式边框",
    )
    val compact = LocalDensity.current.fontScale > 1.3f
    val segmentShape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(segmentShape)
            .background(background)
            .border(1.dp, borderColor, segmentShape)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .padding(horizontal = if (compact) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (!compact) {
            Icon(icon, null, Modifier.size(16.dp), tint = iconColor)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = foreground,
            textAlign = TextAlign.Center,
            modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
        )
    }
}

@Composable
private fun WordCard(
    word: WordUi,
    answer: Boolean?,
    position: Int,
    calibrating: Boolean,
    modifier: Modifier,
    enabled: Boolean,
) {
    val speak = LocalSpeak.current
    val accent = LocalPronunciationAccent.current
    val cardShape = LingoDimens.HeroShape
    val easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val cardBg by animateColorAsState(
        targetValue = when (answer) {
            true -> LingoColors.KnownSoft
            false -> LingoColors.UnknownSoft
            null -> LingoColors.Surface
        },
        animationSpec = tween(320, easing = easing),
        label = "单词卡片底色",
    )
    val cardBorder by animateColorAsState(
        targetValue = when (answer) {
            true -> LingoColors.KnownBorder
            false -> LingoColors.UnknownBorder
            null -> LingoColors.Hairline
        },
        animationSpec = tween(320, easing = easing),
        label = "单词卡片边框",
    )
    val dotColor = when (answer) {
        true -> LingoColors.Known
        false -> LingoColors.Unknown
        null -> LingoColors.Brand
    }
    Column(
        modifier
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .shadow(
                elevation = 6.dp,
                shape = cardShape,
                ambientColor = LingoColors.Ink.copy(alpha = .04f),
                spotColor = LingoColors.Ink.copy(alpha = .06f),
            )
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape)
            .clickable(enabled = enabled, onClickLabel = "播放 ${word.word} 发音", role = Role.Button) {
                speak(word.word, accent)
            }
            .testTag("wordCard")
            .padding(horizontal = 24.dp, vertical = 22.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(LingoColors.SurfaceSubtle.copy(alpha = if (answer == null) 1f else .75f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(6.dp))
                Text(
                    word.difficulty,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = LingoColors.InkSecondary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${if (calibrating) "校准" else "WORD"} ${position.coerceAtLeast(1).toString().padStart(2, '0')}",
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                color = LingoColors.InkTertiary,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(22.dp))
        AutoSizedWord(word.word, 1f)
        WordPronunciation(word, Modifier.padding(top = 12.dp), showSpeakButton = false)
        if (answer != null && word.meaning.isNotBlank()) {
            Spacer(Modifier.height(22.dp))
            WordMeaningPanel(word, answer)
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StudyHint(state: AppUiState, calibrating: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (calibrating) {
            ModernCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LingoDimens.CompactCardShape,
                color = LingoColors.Surface,
                borderColor = LingoColors.Hairline,
                elevation = 0.dp,
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(LingoColors.BrandSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Lightbulb, null, Modifier.size(18.dp), tint = LingoColors.BrandDeep)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("凭第一反应判断就好", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LingoColors.Ink)
                        Text(
                            "不确定也没关系，校准会继续找到合适的起点。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = LingoColors.InkSecondary,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
        } else {
            val rate = if (state.stats.todayReviewed == 0) "—" else
                "${state.stats.todayKnown * 100 / state.stats.todayReviewed}%"
            ModernCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LingoDimens.CompactCardShape,
                color = LingoColors.Surface,
                borderColor = LingoColors.Hairline,
                elevation = 0.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HintMetric("今日练习", "${state.stats.todayReviewed} 次", Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(28.dp).background(LingoColors.Hairline))
                    HintMetric("认识率", rate, Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(28.dp).background(LingoColors.Hairline))
                    HintMetric("待复习", "${state.dueCount} 词", Modifier.weight(1f))
                }
            }
            Text(
                "先回想词义再判断 · 点击卡片可重复听发音",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = LingoColors.InkTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun HintMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink, maxLines = 1)
        Text(label, fontSize = 11.sp, color = LingoColors.InkTertiary, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun GlassActionButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    backdrop: GraphicsLayer?,
    contentOrigin: Offset,
    tint: Color = LingoColors.Surface,
    contentColor: Color = LingoColors.Ink,
    borderColor: Color = contentColor.copy(alpha = .35f),
    filled: Boolean = false,
    keepSteadyAppearanceWhenDisabled: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    if (filled) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 52.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = tint,
                contentColor = contentColor,
                // The 300 ms input guard disables the control briefly on every card.
                // Keep its appearance steady while semantics and input remain disabled.
                disabledContainerColor = tint,
                disabledContentColor = contentColor,
            ),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                disabledElevation = 0.dp,
            ),
            content = content,
        )
        return
    }
    Box(modifier.clip(CircleShape)) {
        FrostedCapsuleBackdrop(backdrop, contentOrigin, tint)
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = CircleShape,
            border = BorderStroke(1.dp, borderColor),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                contentColor = contentColor,
                disabledContentColor = if (keepSteadyAppearanceWhenDisabled) contentColor else contentColor.copy(alpha = .45f),
            ),
            content = content,
        )
    }
}

@Composable
private fun AnswerControls(
    wordId: String,
    answer: Boolean?,
    enabled: Boolean,
    canUndo: Boolean,
    backdrop: GraphicsLayer?,
    contentOrigin: Offset,
    onAction: (AppAction) -> Unit,
) {
    // A new word and a revealed answer each get a fresh protection window. Early
    // taps are ignored, never queued: a double tap must not answer then skip a card,
    // or double-tap "Next"/"Undo" into "Unknown" on the incoming card.
    var previouslyAnswered by remember { mutableStateOf(answer != null) }
    val guardUnknown = remember(wordId, answer) {
        val shouldGuard = answer == null && previouslyAnswered
        previouslyAnswered = answer != null
        shouldGuard
    }
    var guardedActionReady by remember(wordId, answer) { mutableStateOf(false) }
    LaunchedEffect(wordId, answer) {
        delay(300)
        guardedActionReady = true
    }
    var submitted by remember(wordId, answer) { mutableStateOf(false) }
    LaunchedEffect(wordId, answer, submitted) {
        // The local lock prevents double taps, but must not remain stuck if the
        // upstream state rejects a stale click without changing the word or answer.
        if (submitted) {
            delay(300)
            submitted = false
        }
    }
    val canSubmit = enabled && !submitted
    fun submit(action: AppAction) {
        val guarded = (action is AppAction.Answer && (action.known || guardUnknown)) || action == AppAction.NextWord
        if (enabled && !submitted && (!guarded || guardedActionReady)) {
            submitted = true
            onAction(action)
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("learningActions"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (answer == null) {
            val unknownGuarded = guardUnknown && !guardedActionReady
            GlassActionButton(
                onClick = { submit(AppAction.Answer(false)) },
                enabled = canSubmit && !unknownGuarded,
                modifier = Modifier.weight(1f),
                backdrop = backdrop,
                contentOrigin = contentOrigin,
                tint = LingoColors.UnknownSoft,
                contentColor = LingoColors.Unknown,
                borderColor = LingoColors.UnknownBorder,
                keepSteadyAppearanceWhenDisabled = unknownGuarded && canSubmit,
            ) {
                Icon(Icons.Outlined.Close, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("不认识", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            GlassActionButton(
                onClick = { submit(AppAction.Answer(true)) },
                enabled = canSubmit && guardedActionReady,
                modifier = Modifier.weight(1f).testTag("known-button"),
                backdrop = backdrop,
                contentOrigin = contentOrigin,
                tint = LingoColors.Ink,
                contentColor = LingoColors.Surface,
                filled = true,
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("认识", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            if (canUndo) {
                FilledTonalButton(
                    onClick = { submit(AppAction.UndoAnswer) },
                    enabled = canSubmit,
                    modifier = Modifier.widthIn(min = 80.dp).heightIn(min = 54.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LingoColors.HairlineStrong),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = LingoColors.Surface,
                        contentColor = LingoColors.Ink,
                        disabledContainerColor = LingoColors.Surface.copy(alpha = .6f),
                        disabledContentColor = LingoColors.Ink.copy(alpha = .45f),
                    ),
                ) {
                    Text("反悔", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            GlassActionButton(
                onClick = { submit(AppAction.NextWord) },
                enabled = canSubmit && guardedActionReady,
                modifier = Modifier.weight(1f).heightIn(min = 54.dp).testTag("next-button"),
                backdrop = backdrop,
                contentOrigin = contentOrigin,
                tint = LingoColors.Ink,
                contentColor = LingoColors.Surface,
                filled = true,
            ) {
                Text(
                    "下一个单词",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.width(7.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StudyOverview(state: AppUiState, bottomClearance: Dp = 0.dp) {
    if (state.placement.active && !state.reviewMode) {
        CalibrationOverview(state.placement, bottomClearance)
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, top = 16.dp, end = 28.dp, bottom = 28.dp + bottomClearance),
    ) {
        Text("你的学习节奏", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
        Text(
            "不设每日上限，按自己的节奏持续积累。",
            color = LingoColors.InkSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("今日练习", animatedCount(state.stats.todayReviewed).toString(), "次", Modifier.weight(1f))
            MiniStat("待复习", state.dueCount.toString(), "词", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("今日接触", state.stats.todayLearnedWords.toString(), "词", Modifier.weight(1f))
            MiniStat("今日用时", formatStudyTime(state.stats.todayStudySeconds), "", Modifier.weight(1f))
        }
        Spacer(Modifier.height(20.dp))
        ModernCard(modifier = Modifier.fillMaxWidth(), elevation = 0.dp) {
            Column(Modifier.padding(20.dp)) {
                Text("适合你的单词，会自然出现", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LingoColors.Ink)
                Text(
                    "新词优先选择最贴近当前水平且常用度更高的词，范围为上下两级；复习优先照顾近期易错和逾期词。系统会根据待复习积压和近期掌握情况动态调节新旧词比例（默认 35% 复习，高压时提高到 55%，轻松时降为 25%），并防止同类型连续过长。认识后逐步安排到 1 小时、1 天、3 天及更长时间再见；不认识的词 5 分钟后可复习。",
                    color = LingoColors.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun CalibrationOverview(placement: PlacementUi, bottomClearance: Dp = 0.dp) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, top = 16.dp, end = 28.dp, bottom = 28.dp + bottomClearance),
    ) {
        StatusPill("独立水平校准", Icons.Outlined.Tune, LingoColors.BrandSoft, LingoColors.BrandDeep)
        Text(
            "用不同难度的词，\n了解你的学习起点。",
            fontSize = 24.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            color = LingoColors.Ink,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            "从 3 级起步，多次认识后才逐步提高难度，不认识时会回到更合适的难度。${placement.total} 词用于了解学习起点，不代表真实词汇量。",
            color = LingoColors.InkSecondary,
            fontSize = 14.sp,
            lineHeight = 24.sp,
            modifier = Modifier.padding(top = 14.dp),
        )
        HorizontalDivider(color = LingoColors.Hairline, modifier = Modifier.padding(vertical = 22.dp))
        Text("已完成 ${placement.answered} / ${placement.total}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = LingoColors.BrandDeep)
        Text(
            "校准答案和用时不计入学习统计。每题判断后可查看中文和例句，点击下一词继续。",
            color = LingoColors.InkSecondary,
            fontSize = 13.sp,
            lineHeight = 22.sp,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            "之后会根据日常学习反馈逐步调整水平，无需再次校准。",
            color = LingoColors.InkSecondary,
            fontSize = 13.sp,
            lineHeight = 22.sp,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}
