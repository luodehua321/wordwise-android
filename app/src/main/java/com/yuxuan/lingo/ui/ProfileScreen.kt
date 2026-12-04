package com.yuxuan.lingo.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yuxuan.lingo.domain.LearningAbilityUpdater
import com.yuxuan.lingo.domain.LearningStreamPolicy
import com.yuxuan.lingo.domain.ProfileNames
import com.yuxuan.lingo.speech.SpeechStatus
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileScreen(
    profile: ProfileUi,
    stats: StatsUi,
    feedback: FeedbackUi,
    wide: Boolean,
    isWorking: Boolean,
    speechStatus: SpeechStatus = SpeechStatus.UNKNOWN,
    onOpenTtsSettings: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onImportBackup: (() -> Unit)? = null,
    onAction: (AppAction) -> Unit,
) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    val feedbackTap = LocalFeedbackTap.current
    Column(Modifier.fillMaxSize()) {
        PageHeader("我的", wide)
        FocusAboveNavigation(wide) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = if (wide) 0.dp else LingoDimens.NavigationClearance)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (wide) 32.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                IdentityCard(profile, stats) {
                    feedbackTap()
                    edit = true
                }
                LevelSummary(stats)
                SettingsPanel(feedback, onAction, speechStatus, onOpenTtsSettings)
                StudyRecords(stats)
                LearningMethodCard()
                if (onExportBackup != null || onImportBackup != null) {
                    BackupCard(
                        enabled = !isWorking,
                        onExport = onExportBackup?.let { action ->
                            {
                                feedbackTap()
                                action()
                            }
                        },
                        onImport = onImportBackup?.let {
                            {
                                feedbackTap()
                                confirmImport = true
                            }
                        },
                    )
                }
                PrivacyCard {
                    feedbackTap()
                    showLicenses = true
                }
                Column(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BrandMark(40.dp)
                    Text(
                        "知词",
                        color = LingoColors.Ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        "本地自适应词库学习",
                        color = LingoColors.InkTertiary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
    if (edit) {
        ProfileDialog(
            profile = profile,
            isWorking = isWorking,
            onDismiss = {
                feedbackTap()
                edit = false
            },
        ) { name ->
            if (!isWorking) {
                onAction(AppAction.SaveProfile(name, profile.dailyGoal))
                edit = false
            }
        }
    }
    if (confirmImport && onImportBackup != null) {
        ImportConfirmDialog(
            onDismiss = {
                feedbackTap()
                confirmImport = false
            },
            onConfirm = {
                confirmImport = false
                onImportBackup()
            },
        )
    }
    if (showLicenses) {
        LicensesDialog {
            feedbackTap()
            showLicenses = false
        }
    }
}

@Composable
private fun IdentityCard(profile: ProfileUi, stats: StatsUi, onEdit: () -> Unit) {
    ModernCard(modifier = Modifier.fillMaxWidth(), shape = LingoDimens.HeroShape, elevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(LingoColors.Brand, LingoColors.BrandDeep))),
                    )
                    Text(
                        ProfileNames.initial(profile.displayName),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = LingoColors.Surface,
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(LingoColors.Surface)
                            .padding(2.5.dp)
                            .clip(CircleShape)
                            .background(LingoColors.Ochre),
                    )
                }
                Column(Modifier.weight(1f).padding(start = 15.dp)) {
                    Text(
                        profile.displayName,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = LingoColors.Ink,
                        letterSpacing = (-0.3).sp,
                    )
                    Text(
                        if (profile.createdAtLabel.isBlank()) "你的专属学习空间" else "自 ${profile.createdAtLabel} 开始积累",
                        fontSize = 12.sp,
                        color = LingoColors.InkSecondary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(LingoColors.SurfaceSubtle)
                            .border(1.dp, LingoColors.Hairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Edit, "修改资料", tint = LingoColors.Ink, modifier = Modifier.size(17.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LingoColors.SurfaceSubtle)
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IdentityMetric("已学", "${stats.learnedWords}", "词", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(24.dp).background(LingoColors.HairlineStrong))
                IdentityMetric("已巩固", "${stats.masteredWords}", "词", Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(24.dp).background(LingoColors.HairlineStrong))
                IdentityMetric("连续", "${stats.streakDays}", "天", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun IdentityMetric(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
            Text(unit, fontSize = 10.sp, color = LingoColors.InkTertiary, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
        }
        Text(label, fontSize = 11.sp, color = LingoColors.InkSecondary, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun LevelSummary(stats: StatsUi) {
    val levelValue = stats.currentLevelLabel.substringBefore(" ").toFloatOrNull()
    ModernCard(modifier = Modifier.fillMaxWidth().testTag("level-summary")) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "当前词汇水平",
                    fontSize = 13.sp,
                    color = LingoColors.InkSecondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).alignByBaseline().testTag("level-title"),
                )
                Text(
                    stats.currentLevelLabel,
                    fontSize = 27.sp,
                    color = LingoColors.Ink,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    modifier = Modifier.alignByBaseline().testTag("level-score"),
                )
            }
            if (stats.currentLevelStage.isNotBlank()) {
                Row(modifier = Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stats.currentLevelStage,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LingoColors.BrandDeep,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LingoColors.BrandSoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (levelValue != null) {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (band in 1..10) {
                        val fill = (levelValue - (band - 1)).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(LingoColors.SurfaceMuted),
                        ) {
                            if (fill > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(fill)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(if (band >= 8) LingoColors.Ochre else LingoColors.Brand),
                                )
                            }
                        }
                    }
                }
            }
            if (stats.currentLevelDescription.isNotBlank()) {
                Text(
                    stats.currentLevelDescription,
                    fontSize = 13.sp,
                    lineHeight = 22.sp,
                    color = LingoColors.InkSecondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Text(
                "词库学习带估计，非考试等级。",
                fontSize = 11.sp,
                color = LingoColors.InkTertiary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun StudyRecords(stats: StatsUi) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("已学单词", stats.learnedWords, "词", Icons.Outlined.AutoStories, LingoColors.BrandSoft, LingoColors.BrandDeep, Modifier.weight(1f))
            StatCard("已巩固", stats.masteredWords, "词", Icons.Outlined.CheckCircleOutline, LingoColors.KnownSoft, LingoColors.Known, Modifier.weight(1f))
        }
        ModernCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LingoColors.BrandSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(17.dp), tint = LingoColors.BrandDeep)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("专注学习时间", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StudyTimeTile("今日用时", stats.todayStudySeconds, Modifier.weight(1f))
                    StudyTimeTile("累计用时", stats.totalStudySeconds, Modifier.weight(1f))
                }
                HorizontalDivider(color = LingoColors.Hairline, modifier = Modifier.padding(vertical = 16.dp))
                Text(
                    "今日接触 ${stats.todayLearnedWords} 个不同单词 · ${stats.todayReviewed} 次练习",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                    color = LingoColors.BrandDeep,
                )
                Text(
                    "仅统计前台学习页的活跃用时；切到后台，或连续 60 秒没有操作时暂停。",
                    fontSize = 11.sp,
                    lineHeight = 18.sp,
                    color = LingoColors.InkTertiary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        ModernCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("最近 7 天", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
                        Text("每次回答，都是一次练习", color = LingoColors.InkSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                    Text(
                        "学习次数",
                        fontSize = 11.sp,
                        color = LingoColors.InkTertiary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(LingoColors.SurfaceSubtle)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(20.dp))
                WeekChart(stats.week)
                if (stats.week.all { it.reviewed == 0 }) {
                    Text(
                        "开始学习后，你的足迹会出现在这里。",
                        fontSize = 12.sp,
                        color = LingoColors.InkSecondary,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("累计练习", stats.totalReviewed.toString(), "次", Modifier.weight(1f))
            MiniStat("学习天数", stats.learningDays.toString(), "天", Modifier.weight(1f))
            val rate = if (stats.todayReviewed == 0) "—" else "${animatedCount(stats.todayKnown * 100 / stats.todayReviewed)}%"
            MiniStat("今日认识率", rate, "", Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeekChart(days: List<StudyDayUi>) {
    val values = if (days.isEmpty()) List(7) { StudyDayUi("—", 0, 0) } else days.takeLast(7)
    val max = values.maxOf { it.reviewed }.coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 166.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { index, day ->
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { entered = true }
            val fraction by animateFloatAsState(
                if (entered) day.reviewed.toFloat() / max else 0f,
                tween(520, delayMillis = index * 32, easing = FastOutSlowInEasing),
                label = "一周学习柱图",
            )
            val isToday = index == values.lastIndex
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    animatedCount(day.reviewed).toString(),
                    fontSize = 11.sp,
                    color = if (day.reviewed > 0) (if (isToday) LingoColors.BrandDeep else LingoColors.Ink) else LingoColors.InkTertiary,
                    fontWeight = if (isToday && day.reviewed > 0) FontWeight.Bold else FontWeight.Medium,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .height(108.dp)
                        .widthIn(max = 32.dp)
                        .fillMaxWidth(.72f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LingoColors.SurfaceSubtle),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (day.reviewed == 0) 4.dp else (fraction * 108).dp.coerceAtLeast(6.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    day.reviewed == 0 -> LingoColors.SurfaceMuted
                                    isToday -> LingoColors.Brand
                                    else -> LingoColors.Brand.copy(alpha = .42f)
                                },
                            ),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    day.label,
                    color = if (isToday) LingoColors.Ink else LingoColors.InkTertiary,
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: Int,
    unit: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    modifier: Modifier,
) {
    ModernCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint = iconTint)
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 16.dp)) {
                Text(
                    animatedCount(value).toString(),
                    color = LingoColors.Ink,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                )
                Text(
                    unit,
                    fontSize = 12.sp,
                    color = LingoColors.InkTertiary,
                    modifier = Modifier.padding(start = 5.dp, bottom = 6.dp),
                )
            }
            Text(label, color = LingoColors.InkSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun StudyTimeTile(label: String, seconds: Long, modifier: Modifier = Modifier) {
    val value = formatStudyTime(seconds)
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(LingoColors.SurfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(label, fontSize = 11.sp, color = LingoColors.InkSecondary)
        Text(
            value,
            fontSize = if (value.length > 8) 17.sp else 21.sp,
            fontWeight = FontWeight.Bold,
            color = LingoColors.Ink,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun LearningMethodCard() {
    val minPct = (LearningStreamPolicy.LOW_PRESSURE_REVIEW_PROBABILITY * 100).toInt()
    val maxPct = (LearningStreamPolicy.HIGH_PRESSURE_REVIEW_PROBABILITY * 100).toInt()
    val maxStep = String.format(Locale.ROOT, "%.2f", LearningAbilityUpdater.MAX_STEP)
    ModernCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LingoColors.BrandSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.AllInclusive, null, tint = LingoColors.BrandDeep, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("学习方式", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
                    Text("无限流 · 无每日上限", fontSize = 12.sp, color = LingoColors.InkSecondary, modifier = Modifier.padding(top = 2.dp))
                }
            }
            HorizontalDivider(color = LingoColors.Hairline, modifier = Modifier.padding(vertical = 14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MethodItem("起点校准", "首次从 3 级起步，用最多 20 词逐步定位初始学习带。")
                MethodItem("动态配比", "新词按上下两级对称距离与常用度加权抽取；复习比例随积压与表现自动在 $minPct%–$maxPct% 间调节。")
                MethodItem("能力更新", "仅独立新词首答调整水平，单题最多变化 $maxStep 级；复习不改变能力等级。")
                MethodItem("间隔巩固", "认识后间隔逐步拉长至最长 90 天，不认识回到 5 分钟；随时可标为已学会停止推送。")
            }
            Text(
                "单词难度仅用于词库学习安排，不等同 CEFR 或考试成绩。",
                fontSize = 11.sp,
                color = LingoColors.InkTertiary,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun MethodItem(title: String, body: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = LingoColors.BrandDeep,
            modifier = Modifier
                .padding(top = 2.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(LingoColors.BrandSoft)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(body, fontSize = 12.sp, lineHeight = 19.sp, color = LingoColors.InkSecondary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BackupCard(
    enabled: Boolean,
    onExport: (() -> Unit)?,
    onImport: (() -> Unit)?,
) {
    ModernCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LingoColors.BrandSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Download, null, tint = LingoColors.BrandDeep, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("本地备份与恢复", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LingoColors.Ink)
            }
            Text(
                "可将昵称、学习进度、易错词与学习用时导出为本地 JSON 文件，换机或重装前随时留档，全程离线。",
                color = LingoColors.InkSecondary,
                fontSize = 12.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onExport != null) {
                    OutlinedButton(
                        onClick = onExport,
                        enabled = enabled,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, LingoColors.HairlineStrong),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = LingoColors.Surface,
                            contentColor = LingoColors.Ink,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Upload, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导出记录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (onImport != null) {
                    OutlinedButton(
                        onClick = onImport,
                        enabled = enabled,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, LingoColors.BrandBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = LingoColors.BrandSoft,
                            contentColor = LingoColors.BrandDeep,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入恢复", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyCard(onShowLicenses: () -> Unit) {
    ModernCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LingoColors.SurfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Lock, null, tint = LingoColors.BrandDeep, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("学习只属于你", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LingoColors.Ink)
            }
            Text(
                "无需注册或登录。你的昵称、学习记录和易错词都保存在当前设备中。",
                color = LingoColors.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 22.sp,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                "卸载应用或清除应用数据会同时移除这些记录。",
                color = LingoColors.InkTertiary,
                fontSize = 11.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
            HorizontalDivider(color = LingoColors.Hairline, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))
            OutlinedButton(
                onClick = onShowLicenses,
                shape = CircleShape,
                border = BorderStroke(1.dp, LingoColors.HairlineStrong),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = LingoColors.Surface,
                    contentColor = LingoColors.Ink,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("open-licenses-button"),
            ) {
                Icon(Icons.Outlined.Description, null, Modifier.size(16.dp), tint = LingoColors.BrandDeep)
                Spacer(Modifier.width(6.dp))
                Text("开源许可与声明", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ImportConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入本地备份", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink) },
        text = {
            Text(
                "导入备份会用所选文件覆盖当前设备的昵称、学习进度、易错词与学习用时。建议先导出当前记录留存，再继续导入。",
                fontSize = 13.sp,
                lineHeight = 21.sp,
                color = LingoColors.InkSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LingoColors.Ink,
                    contentColor = LingoColors.Surface,
                ),
            ) {
                Text("选择备份文件", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LingoColors.InkSecondary)
            }
        },
        containerColor = LingoColors.Surface,
        shape = LingoDimens.HeroShape,
    )
}

@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var paragraphs by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) {
        paragraphs = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("dictionary_licenses.txt").bufferedReader(Charsets.UTF_8).use { reader ->
                    reader.readText().split("\n\n").map { it.trimEnd() }.filter { it.isNotBlank() }
                }
            }.getOrElse { listOf("无法加载随包许可说明文件。") }
        }
    }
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
                .fillMaxHeight(.86f)
                .testTag("licenses-dialog"),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "开源许可与声明",
                        fontSize = 16.sp,
                        color = LingoColors.Ink,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(LingoColors.Surface)
                                .border(1.dp, LingoColors.Hairline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Close, "关闭许可说明", Modifier.size(18.dp), tint = LingoColors.Ink)
                        }
                    }
                }
                HorizontalDivider(color = LingoColors.Hairline)
                val itemsList = paragraphs
                if (itemsList == null) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            Modifier.size(24.dp),
                            strokeWidth = 2.2.dp,
                            color = LingoColors.Brand,
                            trackColor = LingoColors.Hairline,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(itemsList) { paragraph ->
                            Text(
                                text = paragraph,
                                fontSize = 12.sp,
                                lineHeight = 20.sp,
                                color = LingoColors.InkSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileDialog(
    profile: ProfileUi,
    isWorking: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable(profile.displayName) { mutableStateOf(profile.displayName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改昵称", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = ProfileNames.limit(it) },
                label = { Text("你的昵称") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim()) },
                enabled = name.isNotBlank() && !isWorking,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LingoColors.Ink,
                    contentColor = LingoColors.Surface,
                ),
            ) {
                Text("保存", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LingoColors.InkSecondary)
            }
        },
        containerColor = LingoColors.Surface,
        shape = LingoDimens.HeroShape,
    )
}
