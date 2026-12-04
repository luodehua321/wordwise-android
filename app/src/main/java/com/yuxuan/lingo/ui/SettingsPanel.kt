package com.yuxuan.lingo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.SettingsVoice
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuxuan.lingo.speech.SpeechStatus

/** All local preferences share one section; changing pronunciation does not restart a word. */
@Composable
internal fun SettingsPanel(
    feedback: FeedbackUi,
    onAction: (AppAction) -> Unit,
    speechStatus: SpeechStatus = SpeechStatus.UNKNOWN,
    onOpenTtsSettings: (() -> Unit)? = null,
) {
    ModernCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(LingoColors.BrandSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(17.dp), tint = LingoColors.BrandDeep)
                }
                Spacer(Modifier.width(10.dp))
                Text("设置", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LingoColors.Ink)
                Spacer(Modifier.weight(1f))
                Text(
                    "本地偏好",
                    fontSize = 11.sp,
                    color = LingoColors.InkTertiary,
                    fontWeight = FontWeight.Medium,
                )
            }
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            ) {
                Box(
                    Modifier.padding(top = 2.dp).size(32.dp).clip(CircleShape).background(LingoColors.SurfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Translate, null, Modifier.size(17.dp), tint = LingoColors.InkSecondary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("音标与发音偏好", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LingoColors.Ink)
                    Text(
                        "朗读优先使用手机离线英语语音；如当前口音或引擎未就绪，可在下方进入系统设置下载或切换引擎。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = LingoColors.InkSecondary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentOption("美式音标", feedback.pronunciationAccent == PronunciationAccent.US, Modifier.weight(1f)) {
                    onAction(AppAction.SetPronunciationAccent(PronunciationAccent.US))
                }
                AccentOption("英式音标", feedback.pronunciationAccent == PronunciationAccent.UK, Modifier.weight(1f)) {
                    onAction(AppAction.SetPronunciationAccent(PronunciationAccent.UK))
                }
            }
            if (speechStatus != SpeechStatus.UNKNOWN || onOpenTtsSettings != null) {
                val (statusText, dotColor, bgColor, textColor) = when (speechStatus) {
                    SpeechStatus.READY_BOTH -> SpeechBannerStyle(
                        "离线英语语音已就绪（美式 / 英式均可用）",
                        LingoColors.Known,
                        LingoColors.KnownSoft,
                        LingoColors.Ink,
                    )
                    SpeechStatus.READY_US_ONLY -> SpeechBannerStyle(
                        "已就绪：离线美式英语语音（英式暂缺，将回退美式）",
                        LingoColors.Brand,
                        LingoColors.SurfaceSubtle,
                        LingoColors.InkSecondary,
                    )
                    SpeechStatus.READY_UK_ONLY -> SpeechBannerStyle(
                        "已就绪：离线英式英语语音（美式暂缺，将回退英式）",
                        LingoColors.Brand,
                        LingoColors.SurfaceSubtle,
                        LingoColors.InkSecondary,
                    )
                    SpeechStatus.READY_GENERIC -> SpeechBannerStyle(
                        "已就绪：系统离线英语语音",
                        LingoColors.Known,
                        LingoColors.SurfaceSubtle,
                        LingoColors.InkSecondary,
                    )
                    SpeechStatus.MISSING_VOICE -> SpeechBannerStyle(
                        "未检测到离线英语语音包，建议在系统语音设置中下载或切换引擎",
                        LingoColors.Unknown,
                        LingoColors.UnknownSoft,
                        LingoColors.UnknownDeep,
                    )
                    SpeechStatus.ENGINE_UNAVAILABLE -> SpeechBannerStyle(
                        "系统文字转语音引擎未启用，请前往系统设置开启",
                        LingoColors.Unknown,
                        LingoColors.UnknownSoft,
                        LingoColors.UnknownDeep,
                    )
                    SpeechStatus.UNKNOWN -> SpeechBannerStyle(
                        "可在系统文字转语音设置中管理离线英语语音包",
                        LingoColors.InkTertiary,
                        LingoColors.SurfaceSubtle,
                        LingoColors.InkSecondary,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    Icon(Icons.Outlined.SettingsVoice, null, Modifier.size(16.dp), tint = dotColor)
                    Text(
                        statusText,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = textColor,
                        modifier = Modifier.weight(1f),
                    )
                    if (onOpenTtsSettings != null) {
                        OutlinedButton(
                            onClick = onOpenTtsSettings,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, LingoColors.HairlineStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = LingoColors.Surface,
                                contentColor = LingoColors.Ink,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("系统语音设置", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            HorizontalDivider(color = LingoColors.Hairline, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
            SettingsToggleRow("操作音效", "切换、答题与完成时轻声提示", Icons.AutoMirrored.Outlined.VolumeUp, feedback.soundEnabled) {
                onAction(AppAction.SetSoundEnabled(it))
            }
            HorizontalDivider(color = LingoColors.Hairline)
            SettingsToggleRow("触感反馈", "轻触、答题与完成时短暂震动", Icons.Outlined.Vibration, feedback.hapticsEnabled) {
                onAction(AppAction.SetHapticsEnabled(it))
            }
            Text(
                "音效使用媒体音量；触感需要设备支持振动器。设置保存在当前设备，系统勿扰策略可能限制反馈。",
                fontSize = 11.sp,
                lineHeight = 18.sp,
                color = LingoColors.InkTertiary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private data class SpeechBannerStyle(
    val text: String,
    val dotColor: Color,
    val bgColor: Color,
    val textColor: Color,
)

@Composable
private fun AccentOption(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) LingoColors.BrandSoft else LingoColors.SurfaceSubtle)
            .border(1.dp, if (selected) LingoColors.BrandBorder else LingoColors.Hairline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.size(20.dp),
            colors = RadioButtonDefaults.colors(
                selectedColor = LingoColors.Brand,
                unselectedColor = LingoColors.InkTertiary,
            ),
        )
        Text(
            label,
            fontSize = 13.sp,
            color = if (selected) LingoColors.BrandDeep else LingoColors.Ink,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(LingoColors.SurfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(17.dp), tint = LingoColors.InkSecondary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LingoColors.Ink)
            Text(
                subtitle,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = LingoColors.InkSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LingoColors.Surface,
                checkedTrackColor = LingoColors.Brand,
                uncheckedThumbColor = LingoColors.Surface,
                uncheckedTrackColor = LingoColors.SurfaceDim,
                uncheckedBorderColor = LingoColors.HairlineStrong,
            ),
        )
    }
}
