package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** 侧栏格子里的一项:图标、名字、测试标签和点了做什么。 */
internal data class DrawerEntry(val icon: ImageVector, val label: String, val tag: String, val onClick: () -> Unit)

/** 格子一排几个。 */
internal const val DRAWER_GRID_COLUMNS = 4

/**
 * 侧栏顶部的功能格子:用户会回来用、里面是自己东西的功能都在这里(定时任务、小应用、文件、常用任务、浏览器、教 Mika、AI 电话、
 * 记忆与技能,开了个人助手再加一格),一排四个。设置里只放改一次就不管的配置(见 docs/dev/ui.md「东西放哪」)。
 */
@Composable
internal fun DrawerShortcuts(entries: List<DrawerEntry>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.chunked(DRAWER_GRID_COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { Shortcut(it, Modifier.weight(1f)) }
                // 最后一排不满时留空位,格子宽度和上面一样
                repeat(DRAWER_GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val ShortcutShape = RoundedCornerShape(14.dp)

/** 一格:浅灰底,图标在上、名字在下,都居中;名字长(如英文)时折成两行。 */
@Composable
private fun Shortcut(entry: DrawerEntry, modifier: Modifier) {
    val c = MikaTheme.colors
    Column(
        modifier.height(64.dp).clip(ShortcutShape).background(c.fill)
            .clickable(role = Role.Button, onClick = entry.onClick).testTag(entry.tag)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(entry.icon, null, Modifier.size(20.dp), tint = c.ink)
        Text(
            entry.label, style = MikaType.Hint.copy(fontSize = 11.5.sp, lineHeight = 13.sp), color = c.ink,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** 底部的设置:浅灰圆底的齿轮 + 文字。 */
@Composable
internal fun SettingsEntry(onClick: () -> Unit) {
    val c = MikaTheme.colors
    Row(
        Modifier.height(46.dp).clip(ShortcutShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp).testTag("drawer-settings"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(MikaIcons.Gear, null, Modifier.size(18.dp), tint = c.ink)
        }
        Text(stringResource(R.string.settings_title), style = MikaType.Body, color = c.ink)
    }
}
