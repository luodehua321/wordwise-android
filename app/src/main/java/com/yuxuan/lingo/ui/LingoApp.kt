package com.yuxuan.lingo.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuxuan.lingo.speech.SpeechStatus
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

@Composable
fun LingoApp(state: AppUiState, onAction: (AppAction) -> Unit) =
    LingoApp(state, onSpeak = { _, _ -> }, onAction = onAction)

@Composable
fun LingoApp(
    state: AppUiState,
    onSpeak: (String, PronunciationAccent) -> Unit,
    speechStatus: SpeechStatus = SpeechStatus.UNKNOWN,
    onOpenTtsSettings: (() -> Unit)? = null,
    onProbeSpeech: () -> Unit = {},
    onStopSpeech: () -> Unit = {},
    onExportBackup: (() -> Unit)? = null,
    onImportBackup: (() -> Unit)? = null,
    onAction: (AppAction) -> Unit,
) {
    BackHandler(enabled = state.selectedTab != AppTab.LEARN && state.selectedWord == null) {
        onAction(AppAction.SelectTab(AppTab.LEARN))
    }
    // One automatic pronunciation for each newly displayed question. Keep the
    // last key across ordinary recompositions, navigation, and configuration changes.
    var lastSpokenQuestion by rememberSaveable { mutableStateOf<String?>(null) }
    val studyWord = state.currentWord
    val studyVisible = state.selectedTab == AppTab.LEARN && !state.isLoading &&
        state.errorMessage == null && !state.sessionComplete && state.selectedWord == null
    val questionKey = studyWord?.let { "${state.reviewMode}:${state.sessionPosition}:${it.wordId}" }
    val currentSpeak by rememberUpdatedState(onSpeak)
    val currentAccent by rememberUpdatedState(state.feedback.pronunciationAccent)
    val currentProbeSpeech by rememberUpdatedState(onProbeSpeech)
    val currentStopSpeech by rememberUpdatedState(onStopSpeech)
    LaunchedEffect(studyVisible, questionKey, state.answerIsKnown) {
        if (studyVisible && state.answerIsKnown == null && studyWord != null &&
            questionKey != lastSpokenQuestion
        ) {
            lastSpokenQuestion = questionKey
            currentSpeak(studyWord.word, currentAccent)
        }
    }
    LaunchedEffect(state.selectedTab, speechStatus) {
        if (state.selectedTab.isDestination(AppTab.PROFILE) && speechStatus == SpeechStatus.UNKNOWN) {
            currentProbeSpeech()
        }
    }
    LaunchedEffect(state.selectedTab) {
        if (!state.selectedTab.isDestination(AppTab.LEARN)) {
            currentStopSpeech()
        }
    }
    val currentAction by rememberUpdatedState(onAction)
    val currentTab by rememberUpdatedState(state.selectedTab)
    val pager = rememberPagerState(initialPage = state.selectedTab.pageIndex(), pageCount = { AppPages.size })
    LaunchedEffect(state.selectedTab) {
        val target = state.selectedTab.pageIndex()
        if (pager.currentPage != target || pager.currentPageOffsetFraction != 0f || pager.settledPage != target) {
            pager.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { index ->
            if (!currentTab.isDestination(AppPages[index])) {
                currentAction(AppAction.SelectTab(AppPages[index]))
            }
        }
    }
    LingoTheme(
        accent = state.feedback.pronunciationAccent,
        onSpeak = onSpeak,
        onFeedbackTap = { onAction(AppAction.FeedbackTap) },
    ) {
        Surface(color = LingoColors.Canvas, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val wide = maxWidth >= 840.dp
                val navigationBackdrop = if (Build.VERSION.SDK_INT >= 31 && !wide) rememberGraphicsLayer() else null
                var pageOrigin by remember { mutableStateOf(Offset.Zero) }
                val railBackdrop = if (wide && Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
                var railOrigin by remember { mutableStateOf(Offset.Zero) }
                if (wide) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { railOrigin = it.positionInRoot() }
                            .drawWithContent {
                                if (railBackdrop != null) {
                                    railBackdrop.record { this@drawWithContent.drawContent() }
                                    drawLayer(railBackdrop)
                                } else {
                                    drawContent()
                                }
                            },
                    ) { AppBackdrop() }
                }
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        AppNavigation(
                            selected = state.selectedTab,
                            rail = true,
                            onAction = onAction,
                            backdrop = railBackdrop,
                            contentOrigin = railOrigin,
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        // Navigation samples only the page beneath it, never itself.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { pageOrigin = it.positionInRoot() }
                                .drawWithContent {
                                    if (navigationBackdrop != null) {
                                        navigationBackdrop.record { this@drawWithContent.drawContent() }
                                        drawLayer(navigationBackdrop)
                                    } else {
                                        drawContent()
                                    }
                                },
                        ) {
                            AppBackdrop()
                            var hasCompletedInitialLoad by remember { mutableStateOf(!state.isLoading) }
                            if (!state.isLoading) hasCompletedInitialLoad = true
                            when {
                                state.isLoading && !hasCompletedInitialLoad -> LoadingScreen()
                                state.errorMessage != null -> MessageState(
                                    icon = { Icon(Icons.Outlined.CloudOff, null, Modifier.size(34.dp)) },
                                    title = "暂时没有准备好",
                                    body = state.errorMessage,
                                    actionLabel = "重新加载",
                                    onClick = { onAction(AppAction.Retry) },
                                    bottomClearance = if (wide) 0.dp else LingoDimens.NavigationClearance,
                                )
                                else -> HorizontalPager(
                                    state = pager,
                                    beyondViewportPageCount = 0,
                                    key = { AppPages[it].name },
                                    modifier = Modifier.fillMaxSize().testTag("appPager"),
                                ) { page ->
                                    val pageAction: (AppAction) -> Unit = { action ->
                                        if (pager.currentPage == page && !pager.isScrollInProgress) onAction(action)
                                    }
                                    when (AppPages[page]) {
                                        AppTab.LEARN -> LearnScreen(state, wide, pageAction)
                                        AppTab.MISTAKES -> MistakesScreen(state, wide, pageAction)
                                        else -> ProfileScreen(
                                            profile = state.profile,
                                            stats = state.stats,
                                            feedback = state.feedback,
                                            wide = wide,
                                            isWorking = state.isWorking,
                                            speechStatus = speechStatus,
                                            onOpenTtsSettings = onOpenTtsSettings,
                                            onExportBackup = onExportBackup,
                                            onImportBackup = onImportBackup,
                                            onAction = pageAction,
                                        )
                                    }
                                }
                            }
                        }
                        if (!wide) {
                            AppNavigation(
                                selected = state.selectedTab,
                                rail = false,
                                onAction = onAction,
                                modifier = Modifier.align(Alignment.BottomCenter),
                                backdrop = navigationBackdrop,
                                contentOrigin = pageOrigin,
                                pagePosition = if (state.errorMessage != null) {
                                    state.selectedTab.pageIndex().toFloat()
                                } else {
                                    pager.currentPage + pager.currentPageOffsetFraction
                                },
                            )
                        }
                    }
                }
                if (state.errorMessage == null) {
                    state.selectedWord?.let { word ->
                        WordDialog(
                            word = word,
                            learned = word.wordId in state.excludedWordIds,
                            enabled = !state.isWorking,
                            onToggle = {
                                onAction(
                                    if (word.wordId in state.excludedWordIds) {
                                        AppAction.UnmarkLearned(word.wordId)
                                    } else {
                                        AppAction.MarkLearned(word.wordId)
                                    },
                                )
                            },
                        ) {
                            onStopSpeech()
                            onAction(AppAction.DismissWord)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppNavigation(
    selected: AppTab,
    rail: Boolean,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GraphicsLayer? = null,
    contentOrigin: Offset = Offset.Zero,
    pagePosition: Float = selected.pageIndex().toFloat(),
) {
    val tabs = AppPages
    val labels = listOf("学习", "易错本", "我的")
    val icons = listOf(Icons.Outlined.AutoStories, Icons.Outlined.Bookmarks, Icons.Outlined.PersonOutline)
    if (rail) {
        Box(modifier.fillMaxHeight().width(104.dp).clip(RectangleShape).border(1.dp, LingoColors.Hairline)) {
            FrostedCapsuleBackdrop(backdrop, contentOrigin, LingoColors.Surface)
            NavigationRail(containerColor = Color.Transparent, modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.height(28.dp))
                BrandMark(40.dp)
                Spacer(Modifier.height(44.dp))
                tabs.forEachIndexed { i, tab ->
                    NavigationRailItem(
                        selected = selected.isDestination(tab),
                        onClick = { onAction(AppAction.SelectTab(tab)) },
                        icon = { Icon(icons[i], labels[i], Modifier.size(20.dp)) },
                        label = { Text(labels[i], fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                        colors = NavigationRailItemDefaults.colors(
                            indicatorColor = LingoColors.BrandSoft,
                            selectedIconColor = LingoColors.BrandDeep,
                            selectedTextColor = LingoColors.BrandDeep,
                            unselectedIconColor = LingoColors.InkSecondary,
                            unselectedTextColor = LingoColors.InkSecondary,
                        ),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "知词",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LingoColors.InkTertiary,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
            }
        }
    } else {
        // One frosted capsule outlines all three destinations; the foreground stays sharp.
        Box(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .widthIn(max = 368.dp)
                    .fillMaxWidth()
                    .height(58.dp)
                    .shadow(
                        elevation = 12.dp,
                        shape = CircleShape,
                        ambientColor = LingoColors.Ink.copy(alpha = .06f),
                        spotColor = LingoColors.Ink.copy(alpha = .10f),
                    )
                    .clip(CircleShape)
                    .border(1.dp, LingoColors.Surface.copy(alpha = .95f), CircleShape)
                    .testTag("floatingNavigation"),
            ) {
                FrostedCapsuleBackdrop(backdrop, contentOrigin, LingoColors.Surface)
                BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
                    val cellWidth = maxWidth / tabs.size
                    Box(
                        Modifier
                            .offset(x = cellWidth * pagePosition.coerceIn(0f, 2f))
                            .padding(horizontal = 2.dp)
                            .width(cellWidth - 4.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(LingoColors.Ink),
                    )
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        val compactNav = LocalDensity.current.fontScale > 1.3f
                        tabs.forEachIndexed { index, tab ->
                            val amount = (1f - abs(pagePosition - index)).coerceIn(0f, 1f)
                            val active = selected.isDestination(tab)
                            TextButton(
                                onClick = { onAction(AppAction.SelectTab(tab)) },
                                modifier = Modifier.weight(1f).fillMaxHeight().semantics { this.selected = active },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = if (compactNav) 2.dp else 4.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = lerp(LingoColors.InkSecondary, LingoColors.Surface, amount),
                                ),
                            ) {
                                if (!compactNav) {
                                    Icon(icons[index], null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    labels[index],
                                    fontSize = if (compactNav) 11.sp else 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
