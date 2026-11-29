package com.nettwork.policethief.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.presentation.theme.LocalDimens
import com.nettwork.policethief.shared.model.PlayerRole

/*
 * 여러 화면에서 반복되는 UI 조각. 화면별 상태(기본·로딩·비어 있음·오류·부분)를 같은 모양으로 보여 주기 위해 사용한다.
 */

/** 주 버튼. 홈은 72dp, 경기 화면은 64dp 높이(보고서 터치 영역 규격). */
@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = LocalDimens.current.gamePrimaryButton,
    enabled: Boolean = true,
    containerColor: Color = AppColors.Police,
    contentColor: Color = AppColors.OnAccent,
    leading: (@Composable () -> Unit)? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = height),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** QR 아이콘(장식): 모서리 세 칸 + 점. 버튼 글자가 의미를 말해 주므로 읽지 않는다. */
@Composable
fun QrIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp).clearAndSetSemantics { }) {
        val u = size.width / 7f
        fun finder(x: Float, y: Float) {
            drawRect(tint, Offset(x * u, y * u), Size(3 * u, 3 * u), style = Stroke(width = u * 0.8f))
            drawRect(tint, Offset((x + 1) * u, (y + 1) * u), Size(u, u))
        }
        finder(0f, 0f); finder(4f, 0f); finder(0f, 4f)
        drawRect(tint, Offset(4 * u, 4 * u), Size(u, u))
        drawRect(tint, Offset(6 * u, 5 * u), Size(u, u))
        drawRect(tint, Offset(5 * u, 6 * u), Size(u, u))
    }
}

/** 보조 버튼(최소 48dp). */
@Composable
fun SecondaryActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = LocalDimens.current.minTouch),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, AppColors.Outline),
        colors = ButtonDefaults.outlinedButtonColors(
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** 로딩 상태. 스크린리더가 진행 상황을 읽도록 liveRegion 을 지정한다. */
@Composable
fun LoadingState(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator()
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/** 오류 상태: 원인 문구 + 다음 행동 버튼. */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    primaryLabel: String? = "다시 시도",
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Assertive },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("⚠ $message", color = AppColors.Error, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (primaryLabel != null && onPrimary != null) SecondaryActionButton(primaryLabel, onPrimary)
            if (secondaryLabel != null && onSecondary != null) SecondaryActionButton(secondaryLabel, onSecondary)
        }
    }
}

/** 데이터 없음 상태. */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) SecondaryActionButton(actionLabel, onAction)
    }
}

/** 부분 데이터/지연 안내 띠(예: "오프라인 · 이전 정보 기준"). */
@Composable
fun NoticeBanner(message: String, modifier: Modifier = Modifier, color: Color = AppColors.Jail) {
    Text(
        text = message,
        color = AppColors.Background,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .fillMaxWidth()
            .background(color, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * Mock 데이터임을 알리는 배지. 개발 모드에서 Mock 기능을 실제 기능으로 오해하지 않도록 모든 Mock 화면에 붙인다.
 */
@Composable
fun MockBadge(text: String = "MOCK 데이터", modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = AppColors.Background,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
            .background(AppColors.Mock, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = "모의 데이터 화면: $text" },
    )
}

/** 상태 표시등 + 문구. 색만으로 구분하지 않도록 항상 문구를 함께 표시한다. */
@Composable
fun StatusIndicator(label: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier = modifier.sizeIn(minHeight = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 역할 표시: 색 + 글자("경"/"도")로 색맹 사용자도 구분 가능. */
@Composable
fun RoleBadge(role: PlayerRole, modifier: Modifier = Modifier) {
    val (label, color, onColor) = when (role) {
        PlayerRole.POLICE -> Triple("경찰", AppColors.Police, AppColors.OnAccent)
        PlayerRole.THIEF -> Triple("도둑", AppColors.Thief, AppColors.OnThief)
    }
    Text(
        text = label,
        color = onColor,
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier.background(color, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * 화면 오른쪽 위 설정 버튼: 톱니바퀴 + "설정" 글자(높이 48dp). 시작·로그인·홈이 같은 위치에 쓴다.
 * 글자가 함께 있어 스크린리더도 "설정"으로 읽는다.
 */
@Composable
fun SettingsIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = LocalDimens.current.minTouch)
            .clip(shape)
            .background(AppColors.Surface)
            .border(1.dp, AppColors.Outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GearIcon(AppColors.TextPrimary, Modifier.size(20.dp))
        Text("설정", style = MaterialTheme.typography.bodyLarge, color = AppColors.TextPrimary)
    }
}

/** 표준 톱니바퀴(톱니 8개 + 가운데 구멍). 구멍은 버튼 배경색으로 칠한다. */
@Composable
private fun GearIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        repeat(8) { index ->
            rotate(index * 45f, pivot = center) {
                drawRoundRect(
                    tint,
                    topLeft = Offset(center.x - r * 0.2f, center.y - r),
                    size = Size(r * 0.4f, r * 0.5f),
                    cornerRadius = CornerRadius(r * 0.08f),
                )
            }
        }
        drawCircle(tint, radius = r * 0.72f)
        drawCircle(AppColors.Surface, radius = r * 0.3f)
    }
}

/**
 * 앱 로고(글자 로고): 경찰 별 배지 + "경찰"(파랑) 과 "도둑"(주황) + 도둑 복면.
 * 외부 이미지 없이 Compose 로만 그리므로 모든 플랫폼에서 같게 보인다. 로고가 화면 제목 역할도 한다.
 */
@Composable
fun AppLogo(modifier: Modifier = Modifier, height: Dp = 56.dp) {
    // 로고는 그림이므로 사용자 글자 크기 설정과 관계없이 같은 비율을 유지한다.
    val wordSize = with(LocalDensity.current) { (height * 0.6f).toSp() }
    val joinSize = with(LocalDensity.current) { (height * 0.4f).toSp() }
    Row(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "경찰과 도둑"
            heading()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(height * 0.12f),
    ) {
        PoliceStarBadge(Modifier.size(height * 0.72f))
        LogoWord("경찰", AppColors.PoliceText, AppColors.Police, wordSize, height)
        Text("과", color = AppColors.TextPrimary, fontSize = joinSize, fontWeight = FontWeight.Bold)
        LogoWord("도둑", AppColors.Thief, AppColors.Thief, wordSize, height)
        ThiefMask(Modifier.size(height * 0.72f))
    }
}

@Composable
private fun LogoWord(text: String, color: Color, underline: Color, fontSize: androidx.compose.ui.unit.TextUnit, height: Dp) {
    // 밑줄이 글자 폭만큼만 차지하도록 Row 안에서 폭을 글자에 맞춘다(그렇지 않으면 남는 폭을 전부 먹는다).
    Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = color, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1)
        Box(Modifier.fillMaxWidth().heightIn(min = height * 0.1f).background(underline, RoundedCornerShape(50)))
    }
}

/** 경찰 별 배지: 파란 원 + 노란 별. */
@Composable
private fun PoliceStarBadge(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(AppColors.Police, radius = r)
        val star = Path()
        repeat(10) { i ->
            val radius = if (i % 2 == 0) r * 0.68f else r * 0.3f
            val angle = (-90.0 + i * 36.0) * kotlin.math.PI / 180.0
            val x = center.x + radius * kotlin.math.cos(angle).toFloat()
            val y = center.y + radius * kotlin.math.sin(angle).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        drawPath(star, AppColors.Jail)
    }
}

/** 도둑 복면: 주황 원 + 검은 눈가리개 띠 + 흰 눈 두 개. */
@Composable
private fun ThiefMask(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(AppColors.Thief, radius = r)
        val bandHeight = r * 0.56f
        drawRoundRect(
            AppColors.Background,
            topLeft = Offset(center.x - r * 0.95f, center.y - bandHeight / 2),
            size = Size(r * 1.9f, bandHeight),
            cornerRadius = CornerRadius(bandHeight / 2),
        )
        val eye = Size(r * 0.4f, r * 0.3f)
        drawOval(AppColors.TextPrimary, topLeft = Offset(center.x - r * 0.5f - eye.width / 2, center.y - eye.height / 2), size = eye)
        drawOval(AppColors.TextPrimary, topLeft = Offset(center.x + r * 0.5f - eye.width / 2, center.y - eye.height / 2), size = eye)
    }
}

/** 시안의 작은 영문 눈썹 글자("MATCHING", "VICTORY" 등). 장식이므로 제목 앞에 두고 색은 강조색을 쓴다. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = AppColors.PoliceText) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 1.5.sp,
        modifier = modifier.clearAndSetSemantics { },
    )
}

/** 시안의 둥근 16dp 카드: 얇은 테두리 + 어두운 면. */
@Composable
fun OutlinedCard16(
    modifier: Modifier = Modifier,
    containerColor: Color = AppColors.Surface,
    borderColor: Color = AppColors.Border,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier.fillMaxWidth().clip(shape).background(containerColor).border(1.dp, borderColor, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** 얇은 진행 막대. [segments]가 2 이상이면 칸으로 나눠 채운다(매칭 4칸 등). */
@Composable
fun SegmentedProgress(filled: Int, segments: Int, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(segments) { i ->
            Box(
                Modifier.weight(1f).heightIn(min = 6.dp).background(if (i < filled) color else AppColors.SurfaceHigh, RoundedCornerShape(50)),
            )
        }
    }
}

/** 연속 진행 막대(0f..1f). */
@Composable
fun LinearBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().heightIn(min = 6.dp).background(AppColors.SurfaceHigh, RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).heightIn(min = 6.dp).background(color, RoundedCornerShape(50)))
    }
}

/** 어두운 지도/레이더 느낌의 배경: 중심에서 퍼지는 동심원. */
@Composable
fun RadarCircles(modifier: Modifier = Modifier, color: Color = AppColors.Border, rings: Int = 4) {
    Canvas(modifier) {
        val max = size.minDimension / 2
        repeat(rings) { i ->
            drawCircle(color, radius = max * (i + 1) / rings, style = Stroke(width = 1.dp.toPx()))
        }
        drawLine(color, Offset(center.x - max, center.y), Offset(center.x + max, center.y), 1.dp.toPx())
        drawLine(color, Offset(center.x, center.y - max), Offset(center.x, center.y + max), 1.dp.toPx())
    }
}

/** 역할 엠블럼: 경찰은 파란 방패+별, 도둑은 주황 복면. */
@Composable
fun RoleEmblem(role: PlayerRole, modifier: Modifier = Modifier) {
    val label = if (role == PlayerRole.POLICE) "경찰 엠블럼" else "도둑 엠블럼"
    if (role == PlayerRole.POLICE) PoliceStarBadge(modifier.semantics { contentDescription = label })
    else ThiefMask(modifier.semantics { contentDescription = label })
}

/** 지도 위 상태 칩(체포 1/2, 속도 경고 등). 기본은 중립색, 주의할 값은 색을 넘겨 강조한다. */
@Composable
fun StatusChip(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = AppColors.SurfaceHigh,
    contentColor: Color = AppColors.TextPrimary,
) {
    Text(
        text = text,
        color = contentColor,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier.background(containerColor, RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** 알림 한 칸: 가장 급한 알림 하나만 보이고, 나머지는 "+N" 으로 접어 알린다. */
@Composable
fun AlertSlot(message: String, color: Color, extraCount: Int, modifier: Modifier = Modifier) {
    // 시안: 어두운 바탕 + 알림 색 테두리의 알약 모양, 왼쪽에 종 아이콘. 글자도 알림 색이라 색만으로 구분하지 않는다(문구가 곧 내용).
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.5.dp, color, shape)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BellIcon(color, Modifier.size(18.dp).padding(end = 0.dp))
        Spacer(Modifier.size(8.dp))
        Text(
            message,
            color = color,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (extraCount > 0) {
            Text(
                "+$extraCount",
                color = color,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .background(color.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .semantics { contentDescription = "다른 알림 ${extraCount}개 더 있음" },
            )
        }
    }
}

/** 종 아이콘(장식: 알림 문구가 바로 옆에 있어 읽지 않는다). */
@Composable
fun BellIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.15f, h * 0.78f)
            lineTo(w * 0.22f, h * 0.7f)
            lineTo(w * 0.22f, h * 0.45f)
            cubicTo(w * 0.22f, h * 0.15f, w * 0.78f, h * 0.15f, w * 0.78f, h * 0.45f)
            lineTo(w * 0.78f, h * 0.7f)
            lineTo(w * 0.85f, h * 0.78f)
            close()
        }
        drawPath(body, tint)
        drawCircle(tint, radius = w * 0.1f, center = Offset(w * 0.5f, h * 0.88f))
    }
}

/** 확인 대화상자(D-01 매칭 취소, D-02 게임 나가기, D-03 호송 제한). */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = message?.let { { Text(it, style = MaterialTheme.typography.bodyLarge) } },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) { Text(confirmLabel, color = AppColors.Error) }
        },
        dismissButton = dismissLabel?.let {
            { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(it) } }
        },
    )
}

/** 화면 공통 틀: 좌우 16dp 여백, 최대 폭 제한(태블릿·가로 화면에서 너무 넓어지지 않게). */
@Composable
fun ScreenContainer(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = LocalDimens.current.screenPadding),
            verticalArrangement = Arrangement.spacedBy(LocalDimens.current.itemGap),
            content = content,
        )
    }
}
