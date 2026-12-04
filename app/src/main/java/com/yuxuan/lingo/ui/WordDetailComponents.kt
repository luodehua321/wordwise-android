package com.yuxuan.lingo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** ECDICT already embeds the part of speech in most Chinese meanings, so show it as-is. */
internal fun WordUi.meaningWithPartOfSpeech(): String =
    meaning.ifBlank { "尚未收录中文释义" }.trim()

@Composable
internal fun WordPronunciation(
    word: WordUi,
    modifier: Modifier = Modifier,
    showSpeakButton: Boolean = true,
) {
    val accent = LocalPronunciationAccent.current
    val preferred = if (accent == PronunciationAccent.US) word.americanIpa else word.britishIpa
    val alternate = if (accent == PronunciationAccent.US) word.britishIpa else word.americanIpa
    val reading = PronunciationDisplay.primary(preferred.ifBlank { alternate })
    if (reading.isBlank() && !showSpeakButton) return
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val accentLabel = when {
            preferred.isBlank() && accent == PronunciationAccent.US -> "英式（美式待补）"
            preferred.isBlank() -> "美式（英式待补）"
            accent == PronunciationAccent.UK -> "英式音标"
            else -> ""
        }
        if (accentLabel.isNotEmpty()) {
            Text(
                accentLabel,
                fontSize = 11.sp,
                color = LingoColors.InkTertiary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (showSpeakButton) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (reading.isNotBlank()) {
                    Text(
                        reading,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 18.sp,
                        color = LingoColors.BrandDeep,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                SpeakButton(word.word)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LingoColors.SurfaceSubtle.copy(alpha = .92f))
                    .border(1.dp, LingoColors.Hairline, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                if (reading.isNotBlank()) {
                    Text(
                        reading,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 16.sp,
                        color = LingoColors.BrandDeep,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(7.dp))
                }
                Icon(
                    Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = null,
                    tint = LingoColors.Brand,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** The Chinese explanation lives inside the card so it is visible without scrolling. */
@Composable
internal fun WordMeaningPanel(word: WordUi, answer: Boolean? = null) {
    var expanded by remember(word.wordId) { mutableStateOf(false) }
    var overflowed by remember(word.wordId) { mutableStateOf(false) }
    val barColor = when (answer) {
        true -> LingoColors.Known
        false -> LingoColors.Unknown
        null -> LingoColors.Brand
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(18.dp))
            .background(LingoColors.Surface.copy(alpha = .88f))
            .border(1.dp, LingoColors.Hairline, RoundedCornerShape(18.dp))
            .animateContentSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(barColor))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "中文释义",
                    fontSize = 11.sp,
                    color = LingoColors.InkTertiary,
                    fontWeight = FontWeight.SemiBold,
                )
                word.additionalPartOfSpeech().takeIf { it.isNotBlank() }?.let { part ->
                    Text(
                        part,
                        fontSize = 11.sp,
                        color = LingoColors.BrandDeep,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(LingoColors.BrandSoft)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                word.meaningWithPartOfSpeech(),
                fontSize = 16.sp,
                lineHeight = 25.sp,
                color = LingoColors.Ink,
                fontWeight = FontWeight.Medium,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded && it.hasVisualOverflow) overflowed = true },
            )
            if (overflowed || expanded) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    modifier = Modifier.padding(top = 2.dp).heightIn(min = 48.dp),
                ) {
                    Text(
                        if (expanded) "收起释义" else "展开全部释义",
                        fontSize = 12.sp,
                        color = LingoColors.Brand,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WordDetails(word: WordUi, showMeaning: Boolean = true) {
    if (showMeaning && word.meaning.isNotBlank()) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(LingoColors.SurfaceSubtle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            word.additionalPartOfSpeech().takeIf { it.isNotBlank() }?.let { part ->
                Text(
                    part,
                    color = LingoColors.BrandDeep,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(bottom = 5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(LingoColors.BrandSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            Text(
                word.meaningWithPartOfSpeech(),
                color = LingoColors.Ink,
                fontSize = 16.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
    val examples = word.examples.filter { it.english.isNotBlank() }
    val speak = LocalSpeak.current
    val accent = LocalPronunciationAccent.current
    if (examples.isNotEmpty()) {
        DetailSection("在句子里记住", Icons.Outlined.FormatQuote) {
            examples.forEachIndexed { index, example ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = { speak(example.english, accent) },
                    shape = LingoDimens.SubtleShape,
                    color = LingoColors.SurfaceSubtle,
                    border = BorderStroke(1.dp, LingoColors.Hairline),
                ) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Box(
                            Modifier
                                .padding(vertical = 12.dp, horizontal = 0.dp)
                                .padding(start = 12.dp)
                                .width(2.5.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(LingoColors.Brand.copy(alpha = .55f)),
                        )
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Text(
                                    example.english,
                                    fontSize = 15.sp,
                                    lineHeight = 24.sp,
                                    color = LingoColors.Ink,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.AutoMirrored.Outlined.VolumeUp,
                                    contentDescription = "朗读例句",
                                    tint = LingoColors.Brand.copy(alpha = .75f),
                                    modifier = Modifier.padding(top = 4.dp).size(16.dp),
                                )
                            }
                            if (example.chinese.isNotBlank()) {
                                Text(
                                    example.chinese,
                                    fontSize = 13.sp,
                                    lineHeight = 21.sp,
                                    color = LingoColors.InkSecondary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (word.wordForms.any { it.text.isNotBlank() }) {
        DetailSection("词形变化", Icons.Outlined.SwapVert) { NoteList(word.wordForms) }
    }
    if (word.collocations.any { it.text.isNotBlank() }) {
        DetailSection("搭配与短语", Icons.Outlined.Link) { NoteList(word.collocations) }
    }
    if (word.derivatives.any { it.text.isNotBlank() }) {
        DetailSection("派生与词族", Icons.Outlined.AccountTree) { NoteList(word.derivatives) }
    }
    if (word.synonyms.any { it.text.isNotBlank() }) {
        DetailSection("同义与近义词", Icons.AutoMirrored.Outlined.CompareArrows) { NoteList(word.synonyms) }
    }
    if (word.confusables.any { it.text.isNotBlank() }) {
        DetailSection("易错词", Icons.AutoMirrored.Outlined.CompareArrows) { NoteList(word.confusables) }
    }
    if (word.similarWords.any { it.text.isNotBlank() }) {
        DetailSection("形近词", Icons.Outlined.Spellcheck) { NoteList(word.similarWords) }
    }
}

@Composable
private fun DetailSection(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModernCard(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        shape = LingoDimens.CompactCardShape,
        color = LingoColors.Surface,
        borderColor = LingoColors.Hairline,
        elevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                Box(
                    Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(LingoColors.BrandSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, Modifier.size(14.dp), tint = LingoColors.BrandDeep)
                }
                Spacer(Modifier.width(9.dp))
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LingoColors.Ink)
            }
            content()
        }
    }
}

@Composable
private fun NoteList(notes: List<WordNoteUi>) {
    val speak = LocalSpeak.current
    val accent = LocalPronunciationAccent.current
    val valid = notes.filter { it.text.isNotBlank() }
    valid.forEachIndexed { index, note ->
        if (index > 0) {
            HorizontalDivider(
                color = LingoColors.Hairline,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
        val target = note.text.trim()
        val rowModifier = if (note.pronunciationExpected) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "播放 $target 发音") { speak(target, accent) }
                .padding(vertical = 2.dp)
        } else {
            Modifier.fillMaxWidth()
        }
        Row(rowModifier, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                val reading = PronunciationDisplay.related(note.americanIpa, note.britishIpa, accent)
                    .ifBlank { if (note.pronunciationExpected) "音标待补" else "" }
                Text(
                    buildAnnotatedString {
                        append(target)
                        if (reading.isNotBlank()) {
                            withStyle(
                                SpanStyle(
                                    color = LingoColors.BrandDeep,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                ),
                            ) {
                                append("  ")
                                append(reading)
                            }
                        }
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LingoColors.Ink,
                    lineHeight = 23.sp,
                )
                if (note.meaning.isNotBlank()) {
                    Text(
                        note.meaning.trim(),
                        fontSize = 13.sp,
                        color = LingoColors.InkSecondary,
                        lineHeight = 21.sp,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            if (note.pronunciationExpected) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .padding(top = 2.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(LingoColors.SurfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = LingoColors.InkSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun WordDialog(
    word: WordUi,
    learned: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = LingoDimens.HeroShape,
            color = LingoColors.Canvas,
            border = BorderStroke(1.dp, LingoColors.Hairline),
            shadowElevation = 16.dp,
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth(.93f)
                .fillMaxHeight(.88f)
                .testTag("word-dialog"),
        ) {
            Column {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(LingoColors.HairlineStrong))
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "单词详情",
                        fontSize = 13.sp,
                        color = LingoColors.InkSecondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = LingoColors.Surface,
                            border = BorderStroke(1.dp, LingoColors.Hairline),
                        ) {
                            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Close, "关闭单词详情", Modifier.size(18.dp), tint = LingoColors.Ink)
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                ) {
                    ModernCard(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                        shape = LingoDimens.CardShape,
                        color = LingoColors.Surface,
                        borderColor = LingoColors.Hairline,
                        elevation = 0.dp,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                Modifier.fillMaxWidth().testTag("word-dialog-heading"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AutoSizedWord(word.word, 1f, maxInitialSize = 38f)
                                Text(
                                    word.difficulty,
                                    fontSize = 11.sp,
                                    color = LingoColors.InkSecondary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .clip(CircleShape)
                                        .background(LingoColors.SurfaceSubtle)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            WordPronunciation(
                                word,
                                Modifier.padding(top = 10.dp).testTag("word-dialog-ipa"),
                            )
                        }
                    }
                    WordDetails(word)
                    if (learned) {
                        OutlinedButton(
                            onClick = onToggle,
                            enabled = enabled,
                            border = BorderStroke(1.dp, LingoColors.HairlineStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = LingoColors.Surface,
                                contentColor = LingoColors.Ink,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 22.dp)
                                .heightIn(min = 52.dp)
                                .testTag("learned-${word.wordId}"),
                            shape = CircleShape,
                        ) {
                            Text("撤销已学会", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = onToggle,
                            enabled = enabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LingoColors.Ink,
                                contentColor = LingoColors.Surface,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 22.dp)
                                .heightIn(min = 52.dp)
                                .testTag("learned-${word.wordId}"),
                            shape = CircleShape,
                        ) {
                            Text("已学会", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
