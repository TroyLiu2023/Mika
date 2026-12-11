package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.frontdesk.DeskTaskPhase
import com.wangzan101.mika.core.frontdesk.DeskTaskView
import com.wangzan101.mika.ui.components.cardSurface
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** 卡片展开时最多列出最近这么多步,更早的收成一行「前面还有 N 步」,全程看「查看过程」。 */
private const val CARD_STEPS_SHOWN = 6

/**
 * 前台派出的每件事在发起它那一轮下面一张卡片(行 key 见 [deskCardKey]):
 * 在做、排队时是状态点、名字、阶段、此刻这一步和用时,点卡头展开最近几步;要你处理时卡片描橙边,
 * 问题和按钮就在卡里([DeskNeedCard] 画成内嵌的一块);办完(办好、没办成、取消)收成一行,结果接在后面的回话里。
 */
internal fun LazyListScope.deskTaskCards(
    cards: List<DeskTaskView>, highlightKey: String?, reduceMotion: Boolean, vm: ChatViewModel, onDetail: (String) -> Unit,
) {
    cards.forEach { view ->
        val key = deskCardKey(view.taskId)
        item(key) {
            JumpHighlight(highlightKey == key, reduceMotion) {
                if (view.inProgress) DeskTaskCard(view, key, reduceMotion, vm, onDetail)
                else DeskTaskDone(view, key) { onDetail(view.taskId) }
            }
        }
    }
}

@Composable
private fun DeskTaskCard(view: DeskTaskView, key: String, reduceMotion: Boolean, vm: ChatViewModel, onDetail: (String) -> Unit) {
    val c = MikaTheme.colors
    val style = deskPhaseStyle(view)
    val needsYou = view.state == DeskTaskPhase.NeedsYou && view.need != null
    var expanded by rememberSaveable(view.taskId) { mutableStateOf(true) }
    val now = rememberNow(view.startedAt != null)
    val shape = MikaShapes.Card
    Column(
        Modifier.fillMaxWidth().padding(bottom = ReplyGap).testTag(key)
            .cardSurface(c, shape)
            .then(if (needsYou) Modifier.border(1.dp, c.warnSolid, shape) else Modifier)
            .clip(shape),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (expanded) R.string.desk_tray_collapse else R.string.desk_tray_expand),
                ) { expanded = !expanded }
                .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusDot(view.state, reduceMotion)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        view.title, Modifier.weight(1f, fill = false), style = MikaType.BodyStrong.copy(fontSize = 15.sp, lineHeight = 20.sp),
                        color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        style.label, Modifier.background(style.bg, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp),
                        style = MikaType.Micro, fontWeight = FontWeight.Medium, color = style.fg, maxLines = 1,
                    )
                }
                // 此刻这一步;还没有步骤时写交给后台的原话(不重复阶段名),都没有就不写。等手机座位时点这一句跳到占着手机的那个对话
                val step = view.line ?: view.steps.lastOrNull()?.text ?: view.goal?.takeIf { it.isNotBlank() }
                if (step != null) Text(
                    step,
                    Modifier.padding(top = 1.dp).then(view.jumpTo?.let { to -> Modifier.clickable(role = Role.Button) { vm.openConversation(to) } } ?: Modifier),
                    style = TrayText, color = if (view.state == DeskTaskPhase.NeedsYou) c.warn else c.ink2,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            view.startedAt?.let { Text(ChatCopy.clock((now - it).coerceAtLeast(0L)), style = ClockText, color = c.ink3, maxLines = 1) }
            Icon(MikaIcons.Chevron, null, Modifier.size(16.dp).rotate(if (expanded) 90f else -90f), tint = c.ink3)
        }
        if (needsYou) {
            Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) {
                CompositionLocalProvider(LocalNeedInline provides true) {
                    DeskNeedCard(view, needCardKey(view.taskId), { vm.answerDeskTask(view.taskId, it) }, { vm.cancelDeskTask(view.taskId) }, vm)
                }
            }
        }
        if (expanded && view.steps.isNotEmpty()) {
            val earlier = (view.steps.size - CARD_STEPS_SHOWN).coerceAtLeast(0)
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
                if (earlier > 0) {
                    Text(
                        stringResource(R.string.desk_card_earlier, earlier), Modifier.padding(start = 18.dp, bottom = 2.dp),
                        style = MikaType.Hint, color = c.ink3,
                    )
                }
                val shown = view.steps.takeLast(CARD_STEPS_SHOWN)
                shown.forEachIndexed { i, step ->
                    val last = i == shown.lastIndex
                    val kind = when {
                        !last -> StepKind.Done
                        view.state == DeskTaskPhase.NeedsYou -> StepKind.Waiting
                        else -> StepKind.Current
                    }
                    DeskStepRow(step, view.startedAt, kind, last)
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = c.hair)
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.desk_tray_stop),
                Modifier.clip(MikaShapes.Pill).clickable(role = Role.Button) { vm.cancelDeskTask(view.taskId) }.padding(vertical = 9.dp),
                style = TrayText, fontWeight = FontWeight.Medium, color = c.bad,
            )
            Text(
                stringResource(R.string.desk_card_detail),
                Modifier.clip(MikaShapes.Pill).clickable(role = Role.Button) { onDetail(view.taskId) }.padding(vertical = 9.dp),
                style = TrayText, fontWeight = FontWeight.Medium, color = c.accent,
            )
        }
    }
}

/** 办完的一件收成一行:✓/✕ 名字 · 阶段 · 几步 · 用时,右边「查看过程」。 */
@Composable
private fun DeskTaskDone(view: DeskTaskView, key: String, onDetail: () -> Unit) {
    val c = MikaTheme.colors
    val style = deskPhaseStyle(view)
    val ok = view.state == DeskTaskPhase.Done
    val took = view.startedAt?.let { (view.updatedAt - it).takeIf { d -> d > 0L } }
    val facts = buildList {
        add(view.title)
        add(style.label)
        if (view.steps.isNotEmpty()) add(stringResource(R.string.desk_card_steps, view.steps.size))
        took?.let { add(ChatCopy.clock(it)) }
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().padding(start = 2.dp, bottom = ReplyGap - 4.dp).testTag(key)
            .clip(MikaShapes.Chip).clickable(role = Role.Button, onClick = onDetail).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(18.dp).background(style.bg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (ok) MikaIcons.Check else MikaIcons.Close, null, Modifier.size(11.dp), tint = style.fg)
        }
        Text(facts, Modifier.weight(1f), style = TrayText, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.desk_card_detail), style = TrayText, color = c.accent, maxLines = 1)
    }
}
