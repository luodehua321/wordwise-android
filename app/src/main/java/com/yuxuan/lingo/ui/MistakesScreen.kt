package com.yuxuan.lingo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MistakesScreen(state: AppUiState, wide: Boolean, onAction: (AppAction) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val feedbackTap = LocalFeedbackTap.current
    val filtered = remember(state.mistakes, filter) {
        state.mistakes.filter { filter == 0 || if (filter == 1) it.knownCount == 0 else it.knownCount > 0 }
    }
    val dueMistakes = remember(state.mistakes) {
        state.mistakes.count { it.nextReviewLabel.contains("优先复习") }
    }
    val subtitle = if (dueMistakes > 0) {
        "${state.mistakes.size} 个待巩固 · $dueMistakes 个到期可复习"
    } else {
        "${state.mistakes.size} 个待巩固单词"
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("易错本", wide, subtitle) {
            if (dueMistakes > 0) {
                FilledTonalButton(
                    onClick = { onAction(AppAction.ReviewMistakes) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = LingoColors.BrandSoft,
                        contentColor = LingoColors.BrandDeep,
                    ),
                ) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("复习到期", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        val pad = if (wide) 32.dp else 16.dp
        if (state.mistakes.isEmpty() && state.excludedWords.isEmpty()) {
            Box(Modifier.weight(1f)) {
                MessageState(
                    icon = { Icon(Icons.Outlined.Bookmarks, null, Modifier.size(34.dp)) },
                    title = "易错本还是空白的",
                    body = "学习时选择「不认识」的单词会自动收录在这里。",
                    actionLabel = "去学习",
                    onClick = { onAction(AppAction.SelectTab(AppTab.LEARN)) },
                    bottomClearance = if (wide) 0.dp else LingoDimens.NavigationClearance,
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = pad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("全部", "尚未认识", "认识过", "已学会 ${state.excludedWords.size}").forEachIndexed { index, text ->
                    FilterChip(
                        selected = filter == index,
                        onClick = {
                            feedbackTap()
                            filter = index
                        },
                        modifier = if (index == 3) Modifier.testTag("learned-filter") else Modifier,
                        label = { Text(text, fontSize = 12.sp, fontWeight = if (filter == index) FontWeight.SemiBold else FontWeight.Medium) },
                        shape = CircleShape,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter == index,
                            borderColor = LingoColors.Hairline,
                            selectedBorderColor = LingoColors.Ink,
                        ),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LingoColors.Ink,
                            selectedLabelColor = LingoColors.Surface,
                            containerColor = LingoColors.Surface,
                            labelColor = LingoColors.InkSecondary,
                        ),
                    )
                }
            }
            Text(
                if (filter == 3) "点开单词可撤销已学会，恢复复习" else "点开单词查看释义，可标记已学会并随时撤销",
                fontSize = 11.sp,
                color = LingoColors.InkTertiary,
                modifier = Modifier.padding(horizontal = pad, vertical = 8.dp),
            )
            val bottomPad = if (wide) 16.dp else LingoDimens.NavigationClearance + 12.dp
            if (filter == 3) {
                if (state.excludedWords.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("暂无已学会的单词", color = LingoColors.InkSecondary, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(top = 2.dp, bottom = bottomPad),
                    ) {
                        items(state.excludedWords, key = { it.wordId }) { word ->
                            ExcludedWordCard(word) { onAction(AppAction.OpenWord(word)) }
                        }
                    }
                }
            } else if (filtered.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("暂无符合条件的单词", color = LingoColors.InkSecondary, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = pad),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = bottomPad),
                ) {
                    items(filtered, key = { it.word.wordId }) { progress ->
                        MistakeCard(progress, Modifier.fillMaxWidth()) {
                            onAction(AppAction.OpenWord(progress.word))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExcludedWordCard(word: WordUi, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = LingoColors.Surface,
        shape = LingoDimens.CompactCardShape,
        border = BorderStroke(1.dp, LingoColors.Hairline),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    word.word,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = LingoColors.Ink,
                )
                if (word.meaning.isNotBlank()) {
                    Text(
                        word.meaning.trim(),
                        fontSize = 12.sp,
                        color = LingoColors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                "查看并恢复",
                color = LingoColors.BrandDeep,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LingoColors.BrandSoft)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun MistakeCard(progress: WordProgressUi, modifier: Modifier, onClick: () -> Unit) {
    val percent = progress.masteryPercent.coerceIn(0, 100)
    val ringColor = when {
        percent < 40 -> LingoColors.Unknown
        percent < 60 -> LingoColors.Ochre
        else -> LingoColors.Known
    }
    val dueNow = progress.nextReviewLabel.contains("优先复习")
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = LingoColors.Surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, LingoColors.Hairline),
    ) {
        Row(
            Modifier.padding(start = 18.dp, end = 14.dp, top = 15.dp, bottom = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        progress.word.word,
                        fontFamily = FontFamily.Serif,
                        fontSize = 21.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = LingoColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        progress.word.difficulty,
                        fontSize = 10.sp,
                        color = LingoColors.InkSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LingoColors.SurfaceSubtle)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                val reading = PronunciationDisplay.related(
                    progress.word.americanIpa,
                    progress.word.britishIpa,
                    LocalPronunciationAccent.current,
                )
                if (reading.isNotBlank()) {
                    Text(
                        reading,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = LingoColors.BrandDeep,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                Text(
                    "认识 ${progress.knownCount} 次 · 不认识 ${progress.unknownCount} 次",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = LingoColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp),
                )
                if (progress.nextReviewLabel.isNotBlank()) {
                    Row(
                        Modifier
                            .padding(top = 7.dp)
                            .clip(CircleShape)
                            .background(if (dueNow) LingoColors.OchreSoft else LingoColors.SurfaceSubtle)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (dueNow) LingoColors.Ochre else LingoColors.InkTertiary),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            progress.nextReviewLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (dueNow) LingoColors.OchreDeep else LingoColors.InkSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            SpeakButton(progress.word.word)
            Spacer(Modifier.width(6.dp))
            val largeFont = LocalDensity.current.fontScale > 1.3f
            val ringBoxSize = if (largeFont) 58.dp else 48.dp
            val ringSize = if (largeFont) 56.dp else 46.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(ringBoxSize), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.size(ringSize),
                        strokeWidth = 3.5.dp,
                        strokeCap = StrokeCap.Round,
                        color = ringColor,
                        trackColor = LingoColors.SurfaceMuted,
                    )
                    Text(
                        "$percent%",
                        color = LingoColors.Ink,
                        fontSize = if (largeFont) 10.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Text("认识率", color = LingoColors.InkTertiary, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
