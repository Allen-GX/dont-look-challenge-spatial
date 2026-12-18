package top.allenxiang.xr.dontlook.ui.lobby.components

import top.allenxiang.xr.dontlook.domain.model.*
import top.allenxiang.xr.dontlook.data.*
import top.allenxiang.xr.dontlook.ui.lobby.browserLink
import top.allenxiang.xr.dontlook.content.*


import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import top.allenxiang.xr.dontlook.*
import top.allenxiang.xr.dontlook.Result

@Composable
internal fun Profile(session: Session, credits: () -> Unit, back: () -> Unit) {
    val lib = session.library
    var name by remember(session.account) { mutableStateOf(lib.nickname) }
    var endless by remember { mutableStateOf(session.endless) }
    Column(Modifier.fillMaxSize().background(profileShade).padding(70.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Action("返回", Modifier.height(52.dp), size = 18, mark = "back", onClick = back)
            Spacer(Modifier.weight(1f))
            Action("隐私政策", Modifier.height(52.dp), size = 18, mark = "link", onClick = browserLink(PRIVACY))
            Spacer(Modifier.width(14.dp))
            Action("图片来源", Modifier.height(52.dp), size = 18, onClick = credits)
        }
        Spacer(Modifier.height(38.dp))
        Label("玩家设置", 38, bold = true)
        Spacer(Modifier.height(32.dp))
        Label("榜单昵称", 18, quiet)
        Spacer(Modifier.height(12.dp))
        BasicTextField(name, { name = it.take(24) }, Modifier.width(400.dp)
            .background(Color.White.copy(.12f), RoundedCornerShape(18.dp)).padding(18.dp),
            singleLine = true, textStyle = TextStyle(color = paper, fontSize = 22.sp), cursorBrush = SolidColor(gold))
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action("标准模式", Modifier.height(52.dp), !endless, 18) { endless = false }
            if (session.external == null) Action(if (session.canPlayEndless) "无限模式" else "通过本关 20 张解锁无限模式",
                Modifier.height(52.dp), endless, 18, session.canPlayEndless) { endless = true }
        }
        Spacer(Modifier.height(44.dp))
        Action("保存", Modifier.size(160.dp, 60.dp), true) {
            val previous = lib.nickname
            lib.nickname = name
            if (previous != lib.nickname) {
                session.level = Level.ONE
                session.revision++
                session.refresh++
            }
            session.endless = endless && session.canPlayEndless
            back()
        }
    }
}

private fun seconds(ms: Double) = java.lang.String.format(java.util.Locale.ROOT, "%.3f", ms / 1000)

@Composable
internal fun ExternalRecord(session: Session, result: Result, back: () -> Unit) {
    Column(Modifier.fillMaxSize().background(boardShade).padding(68.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(listOfNotNull(session.series?.name, result.externalTitle).joinToString("   /   "), 24, gold, true, modifier = Modifier.weight(1f))
            Action("返回大厅", Modifier.height(54.dp), size = 18, mark = "back", onClick = back)
        }
        Spacer(Modifier.weight(1f))
        val failed = result.end == End.FAILED
        Label(if (failed) "挑战失败" else "挑战成功", 48, if (failed) alarm else paper, true)
        Spacer(Modifier.height(22.dp))
        Label(session.library.nickname, 22, bold = true)
        Spacer(Modifier.height(34.dp))
        Label("本次罚时   ·   ${result.score.passed} / $ROUNDS", 19, quiet)
        Label(seconds(result.score.penalty.toDouble()) + " 秒", 56, gold, true)
        Spacer(Modifier.height(16.dp))
        Label("第三方系列不参与排行榜", 19, quiet)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun Board(session: Session, result: Result?, back: () -> Unit) {
    val profile = session.account
    val board = session.board
    val lib = session.library
    val overall = remember(session.revision, result) { lib.progress() }
    LaunchedEffect(result) { if (profile != null && result?.improved != true && board.message != "正在同步…") session.refresh++ }
    Column(Modifier.fillMaxSize().background(boardShade).padding(horizontal = 56.dp, vertical = 38.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(when (result?.end) {
                End.FAILED -> "挑战失败"
                End.CLEARED -> "挑战成功"
                else -> "排行榜"
            }, 42, if (result?.end == End.FAILED) alarm else paper, true)
            Spacer(Modifier.weight(1f))
            Action("返回大厅", Modifier.height(54.dp), size = 18, mark = "back", onClick = back)
        }
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(Modifier.width(360.dp).fillMaxHeight().background(Color.White.copy(.06f),
                RoundedCornerShape(26.dp)).padding(26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile?.avatar, 46)
                    Spacer(Modifier.width(14.dp))
                    Label(lib.nickname, 22, bold = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(30.dp))
                if (result != null) {
                    val score = result.score
                    val type = if (score.endless) "无限" else "本次"
                    Label("$type   ·   第 ${result.level.label} 关   ·   ${score.passed} / 20", 18, quiet)
                    Spacer(Modifier.height(5.dp))
                    Label(seconds(score.penalty.toDouble()) + " 秒", 48, gold, true)
                    Label(when {
                        score.endless -> "无限模式罚时"
                        result.improved -> "本关最佳罚时"
                        result.end == End.FAILED -> "累计罚时"
                        else -> "本次罚时"
                    }, 17, quiet)
                    Spacer(Modifier.height(20.dp))
                    if (result.opened.isNotEmpty())
                        Label("新解锁   " + result.opened.joinToString("、") { it.label } + " 关", 20, gold, true)
                } else {
                    Label("我的闯关进度", 18, quiet)
                    Label("${overall.count} / 2", 50, gold, true)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.14f)))
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Level.entries.forEach {
                        val cleared = it in overall.best
                        Box(Modifier.size(42.dp).background(if (cleared) gold else Color.White.copy(.08f),
                            RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Label(it.label, 17, if (cleared) ink else quiet, true)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val avg = if (overall.count > 0) seconds(overall.average) + " 秒" else "—"
                Label("通关 ${overall.count} / 2    ·    平均罚时 $avg", 17, quiet)
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("排行榜", 27, gold, true)
                    Spacer(Modifier.weight(1f))
                    if (board.rows.isNotEmpty()) Label(board.message, 16, quiet)
                    Spacer(Modifier.width(14.dp))
                    if (profile != null) Action("刷新", Modifier.height(44.dp), size = 16,
                        enabled = board.message != "正在同步…") { session.refresh++ }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("名次", 16, quiet, modifier = Modifier.width(66.dp))
                    Label("玩家", 16, quiet, modifier = Modifier.weight(1f))
                    Label("通关数", 16, quiet, modifier = Modifier.width(95.dp))
                    Label("平均罚时 / 秒", 16, quiet, modifier = Modifier.width(121.dp))
                }
                if (board.rows.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(top = 98.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph("board", quiet.copy(.68f), 44)
                        Spacer(Modifier.height(18.dp))
                        Label(when {
                            session.signingIn -> "正在登录…"
                            profile == null -> "登录 PICO 查看排行榜"
                            else -> board.message
                        }, 18, quiet)
                        if (profile == null && !session.signingIn) {
                            Spacer(Modifier.height(18.dp))
                            Action("登录 PICO", Modifier.height(50.dp), true, 18) { session.authAttempt++ }
                        }
                    }
                }
                board.rows.forEach { row ->
                    val color = if (row.mine || row.rank == 1) gold else paper
                    val bg = if (row.mine) gold.copy(.12f) else Color.Transparent
                    Row(Modifier.fillMaxWidth().height(39.dp).background(bg, RoundedCornerShape(10.dp)),
                        verticalAlignment = Alignment.CenterVertically) {
                        Label(row.rank.toString().padStart(2, '0'), 18, color, true, modifier = Modifier.width(66.dp))
                        Avatar(row.avatar, 30)
                        Spacer(Modifier.width(12.dp))
                        Label(row.standing.name, 18, color, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Label(row.standing.progress.count.toString().padStart(2, '0'), 18, color,
                            modifier = Modifier.width(95.dp))
                        Label(seconds(row.standing.progress.average), 18, color, modifier = Modifier.width(121.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Credits(session: Session, back: () -> Unit) {
    Column(Modifier.fillMaxSize().background(creditsShade).padding(62.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("图片来源", 32, gold, true)
            Spacer(Modifier.weight(1f))
            Action("返回", Modifier.height(52.dp), size = 18, mark = "back", onClick = back)
        }
        Spacer(Modifier.height(48.dp))
        Label("内置关卡", 24, bold = true)
        Spacer(Modifier.height(18.dp))
        Label("01  城市漫游     /     02  周末来信", 21, gold)
        Spacer(Modifier.height(12.dp))
        Label("40 张 AI 生成人像，每关各 20 张。人物和场景均为虚构。", 19, quiet)
        Spacer(Modifier.height(52.dp))
        val current = session.series
        Label(current?.name ?: "在线系列", 24, bold = true)
        Spacer(Modifier.height(18.dp))
        Label(current?.source ?: "图片由你选择的图库提供，原作者保留各自权利。", 19, quiet)
        Spacer(Modifier.weight(1f))
        Action("创意工坊开发指南", Modifier.height(56.dp), size = 18, mark = "link", onClick = browserLink(GUIDE))
    }
}
