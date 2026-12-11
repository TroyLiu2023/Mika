package com.wangzan101.mika.settings.ui

import com.wangzan101.mika.ui.components.MikaSwitch
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.wangzan101.mika.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wangzan101.mika.core.device.shell.HelperRestart
import com.wangzan101.mika.core.device.shell.ShellTransport
import com.wangzan101.mika.ui.components.SelectChip
import com.wangzan101.mika.ui.components.MikaDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.core.device.shell.BuiltinShellStatus
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.settings.Problem
import com.wangzan101.mika.settings.SystemStatus
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.DetailNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.components.focusHighlightTarget
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.memory.ui.Link

/** 设置 › 手机操作:权限与配对的状态,重新配对、解除配对。Root 能力集中在高级与其他的独立页面。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhoneOpsScreen(
    status: SystemStatus,
    androidRelease: String,
    onProblem: (Problem) -> Unit,
    onRepair: () -> Unit,
    onUnpair: () -> Unit,
    onBack: () -> Unit,
    onSelectTransport: (ShellTransport) -> Unit = {},
    onGrantShizuku: () -> Unit = {},
    onOpenShizukuGuide: () -> Unit = {},
    onRefreshShizuku: () -> Unit = {},
    /** 「自动跳过开屏广告」:Mika 替你操作手机时的行为,所以放在这一页;为空时不显示。 */
    splashSkip: Boolean = true,
    onSplashSkip: ((Boolean) -> Unit)? = null,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshShizuku() }
    val check = Prerequisites.check(status, hasMainModel = true)
    var confirmUnpair by remember { mutableStateOf(false) }
    // 从上往下:能不能用(状态)→ 能多做什么(手机数据)→ 做事时怎么做(操作时)→ 怎么连上的(连接,平时不用看)
    PageScaffold(stringResource(R.string.settings_phone_ops), onBack) {
        val modern = status.sdkInt >= Prerequisites.MIN_SDK
        val shizuku = status.shizuku
        GroupLabel(stringResource(R.string.settings_status))
        GroupCard {
            val (a11yText, a11yTone) = StatusCopy.accessibilityValue(status.accessibility)
            ListRow(
                MikaIcons.Hand, stringResource(R.string.settings_a11y), first = true,
                onClick = check.problems.firstOrNull { it is Problem.Accessibility }?.let { { onProblem(it) } },
                modifier = Modifier.focusHighlightTarget(SettingsFocusKey.ACCESSIBILITY),
            ) { RowValue(a11yText, a11yTone) }
            // 安卓 12 以下手机功能不可用,不列这一行(系统版本那一行已说明)
            if (modern) {
                val helper = status.builtinShell
                val (hText, hTone) = PhoneSetupCopy.statusValue(helper)
                val reconnect = PhoneSetupCopy.canReconnect(helper)
                // 连上了顺带写经哪条路连的;App 别处都叫它「内置助手」,不和页面标题「手机操作」撞名
                val via = if (helper == BuiltinShellStatus.Running) helperChannel(status) else null
                ListRow(
                    MikaIcons.Link, stringResource(R.string.selfcheck_check_helper),
                    // 右边的值已说明状态;只有连不上时才在下面说原因
                    if (reconnect && helper is BuiltinShellStatus.Failed) PhoneSetupCopy.failure(helper.reason).title else null,
                    onClick = { onProblem(Problem.PhoneHelper(helper)) },
                ) {
                    if (reconnect) RowValue(PhoneSetupCopy.RECONNECT, ValueTone.Link)
                    else RowValue(if (via != null) "$hText · $via" else hText, hTone)
                }
            }
            // 系统版本只在有话要说时出现:太旧用不了,或切 App 时可能抢焦点
            val tooOld = !modern
            val focusWarning = Problem.FocusMayLeak in check.problems
            if (tooOld || focusWarning) {
                ListRow(
                    MikaIcons.Phone, stringResource(R.string.settings_system_version),
                    stringResource(if (tooOld) R.string.settings_android else R.string.settings_android_focus, androidRelease),
                    onClick = { onProblem(if (tooOld) Problem.SystemTooOld else Problem.FocusMayLeak) },
                ) {
                    if (tooOld) RowValue(stringResource(R.string.pill_unsupported), ValueTone.Bad)
                    else RowValue(stringResource(R.string.pill_available), ValueTone.Plain)
                }
            }
        }
        if (modern) {
            PhoneDataSection()

            onSplashSkip?.let { change ->
                GroupLabel(stringResource(R.string.phone_ops_group_during))
                GroupCard {
                    val label = stringResource(R.string.settings_splash_skip)
                    ListRow(
                        MikaIcons.Phone, label, stringResource(R.string.settings_splash_skip_sub), first = true,
                        modifier = Modifier.focusHighlightTarget(SettingsFocusKey.SPLASH_SKIP),
                    ) {
                        MikaSwitch(splashSkip, change, Modifier.semantics { contentDescription = label })
                    }
                }
            }

            // 连接:怎么连上的、出了岔子怎么重连,都在这一组;Shizuku 只在这里出现一行
            GroupLabel(stringResource(R.string.phone_ops_group_connection))
            GroupCard {
                Column(Modifier.fillMaxWidth().focusHighlightTarget(SettingsFocusKey.SHELL_TRANSPORT)) {
                    ListRow(MikaIcons.Route, stringResource(R.string.phone_transport_title), stringResource(R.string.phone_transport_sub), first = true)
                    // 固定三选一,和其它页面一样用分段控件
                    val options = listOf(
                        ShellTransport.Auto to stringResource(R.string.phone_transport_auto),
                        ShellTransport.WirelessDebugging to stringResource(R.string.phone_transport_wireless),
                        ShellTransport.Shizuku to stringResource(R.string.phone_transport_shizuku),
                    )
                    SegmentedControl(
                        options.map { it.second },
                        options.indexOfFirst { it.first == status.shellTransport },
                        { onSelectTransport(options[it].first) },
                        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        tags = options.map { "phone-transport-${it.first.name}" },
                    )
                }
                // 装了或者选了 Shizuku 才有这一行;点了:要授权就授权、装了就打开它、没装就看教程
                val chosen = status.shellTransport == ShellTransport.Shizuku
                if (shizuku.installed || shizuku.running || chosen) {
                    val shizukuValue = stringResource(
                        when {
                            !shizuku.installed -> R.string.phone_shizuku_not_installed
                            !shizuku.running -> R.string.phone_shizuku_not_running
                            !shizuku.permissionGranted -> R.string.phone_shizuku_perm_needed
                            else -> R.string.phone_shizuku_ready
                        }
                    )
                    // 选了 Shizuku 它却没就绪,才算出了问题
                    val bad = !shizuku.ready && (chosen || (shizuku.running && !shizuku.permissionGranted))
                    ListRow(
                        MikaIcons.Shield,
                        stringResource(R.string.phone_shizuku_group),
                        // 状态写在标题下面(「已安装 · 未运行」放右边会被截断);选了它却没就绪时再说一句 Mika 不会替你启动它
                        subtitle = if (chosen && !shizuku.ready) shizukuValue + "\n" + stringResource(R.string.phone_shizuku_footer) else shizukuValue,
                        tone = if (shizuku.ready) TileTone.Ok else if (bad) TileTone.Bad else TileTone.Neutral,
                        onClick = if (shizuku.installed || shizuku.running) onGrantShizuku else onOpenShizukuGuide,
                        modifier = Modifier.testTag("phone-shizuku-status").focusHighlightTarget(SettingsFocusKey.SHIZUKU),
                    ) { RowChevron() }
                }
                ListRow(MikaIcons.Link, PhoneSetupCopy.REPAIR, onClick = onRepair) {
                    RowChevron()
                }
                val paired = status.wirelessPaired ?: (status.builtinShell != BuiltinShellStatus.NotPaired)
                ListRow(
                    MikaIcons.Close, PhoneSetupCopy.UNPAIR,
                    titleColor = if (paired) MikaTheme.colors.bad else MikaTheme.colors.ink3,
                    tone = if (paired) TileTone.Bad else TileTone.Neutral,
                    onClick = if (paired) ({ confirmUnpair = true }) else null,
                )
            }
            DetailNote(
                PhoneSetupCopy.usageSummary(status.helperRestart),
                PhoneSetupCopy.usageNote(status.helperRestart),
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
    if (confirmUnpair) {
        MikaDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(PhoneSetupCopy.UNPAIR_TITLE) },
            text = { Text(PhoneSetupCopy.UNPAIR_BODY) },
            confirmButton = {
                TextButton({ confirmUnpair = false; onUnpair() }) { Text(PhoneSetupCopy.UNPAIR_CONFIRM, color = MikaTheme.colors.bad) }
            },
            dismissButton = { TextButton({ confirmUnpair = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------- 通知 ----------

/** 内置助手此刻经哪条路连着:Shizuku 就绪且没限定只用无线调试时走它,否则看它是怎么起的;说不准就不写。 */
@Composable
private fun helperChannel(status: SystemStatus): String? = when {
    status.shizuku.ready && status.shellTransport != ShellTransport.WirelessDebugging -> stringResource(R.string.phone_transport_shizuku)
    status.helperRestart == HelperRestart.Wireless -> stringResource(R.string.phone_transport_wireless)
    status.helperRestart == HelperRestart.UsbCommand || status.helperRestart == HelperRestart.LocalPort -> stringResource(R.string.phone_via_usb)
    else -> null
}
