package com.untangle.feature.settings.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.UntangleToggle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

private val ROW_HEIGHT = 60.dp

/** 흰 카드 안에 [rows]를 세로로 쌓고 사이마다 [SettingsDivider]를 끼운다. */
@Composable
internal fun SettingsGroup(
    rows: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
) {
    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        rows.forEachIndexed { index, row ->
            row()
            if (index != rows.lastIndex) SettingsDivider()
        }
    }
}

@Composable
private fun SettingsDivider() {
    Spacer(
        modifier = Modifier
            .padding(start = UntangleTheme.dimens.space13)
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.background.darkgray),
    )
}

@Composable
private fun SettingsRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = UntangleTheme.colors.label.strong,
    trailing: (@Composable () -> Unit)? = { SettingsChevron() },
) {
    val dimens = UntangleTheme.dimens
    // 행은 카드 배경을 공유해 press-shrink로는 내용만 움찔한다 — 행 전체에 눌림 배경을 깐다.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(if (pressed) UntangleTheme.colors.background.darkgray else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = dimens.space5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(UntangleIconSize.medium),
        )
        Spacer(Modifier.width(dimens.space3))
        Text(
            text = title,
            style = UntangleTheme.typography.body1,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun SettingsChevron() {
    Icon(
        imageVector = UntangleIcons.ArrowRight,
        contentDescription = null,
        tint = UntangleTheme.colors.label.assistive,
        modifier = Modifier.size(UntangleIconSize.medium),
    )
}

@Composable
internal fun SettingsNavRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsRow(title = title, icon = icon, onClick = onClick, modifier = modifier)
}

@Composable
internal fun ExternalLinkRow(
    title: String,
    icon: ImageVector,
    url: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current

    SettingsNavRow(
        title = title,
        icon = icon,
        // openUri는 처리할 앱이 없으면 던진다 — 법적 문서로 가는 길의 크래시가 최악이라 삼킨다.
        onClick = {
            onClick()
            runCatching { uriHandler.openUri(url) }
        },
        modifier = modifier,
    )
}

/** [note]는 토글 상태를 풀어 쓰는 보조 문구라 본문([body])과 달리 회색 블록으로 갈라 둔다. */
@Composable
internal fun SettingsToggleRow(
    title: String,
    body: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    UntangleCard(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.label.neutral,
                modifier = Modifier.size(UntangleIconSize.large),
            )
            Spacer(Modifier.width(dimens.space3))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = UntangleTheme.typography.body1,
                    color = colors.label.strong,
                )
                Spacer(Modifier.height(dimens.space1))
                Text(
                    text = body,
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.neutral,
                )
            }
            Spacer(Modifier.width(dimens.space3))
            UntangleToggle(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (note != null) {
            Spacer(Modifier.height(dimens.space3))
            Text(
                text = note,
                style = UntangleTheme.typography.caption1,
                color = colors.label.alternative,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(UntangleTheme.shapes.sm)
                    .background(colors.background.gray)
                    .padding(dimens.space3),
            )
        }
    }
}

/** [enabled]=false는 색만 뮤트한다 — 클릭은 막지 않으므로 호출부가 탭을 흘려보내야 한다. */
@Composable
internal fun DangerActionRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    val contentColor = if (enabled) colors.priorityHigh.strong else colors.label.disable

    SettingsRow(
        title = title,
        icon = icon,
        onClick = onClick,
        modifier = modifier,
        contentColor = contentColor,
        trailing = null,
    )
}
