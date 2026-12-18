package top.allenxiang.xr.dontlook.ui.lobby

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import com.pico.spatial.ui.design.menu.Menu
import com.pico.spatial.ui.design.menu.MenuItem
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pico.spatial.ui.design.windows.LocalSnackbarHostState
import top.allenxiang.xr.dontlook.*
import top.allenxiang.xr.dontlook.content.*
import top.allenxiang.xr.dontlook.data.*
import top.allenxiang.xr.dontlook.domain.model.*
import top.allenxiang.xr.dontlook.ui.lobby.components.*

@Composable
internal fun browserLink(url: String): () -> Unit {
    val context = LocalContext.current
    return {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            val manager = context.getSystemService(android.content.ClipboardManager::class.java)
            manager?.setPrimaryClip(android.content.ClipData.newPlainText("不要看挑战", url))
            Toast.makeText(context, "链接已复制，可在浏览器中打开", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun LobbyScreen(session: Session, start: () -> Unit) {
    val model = viewModel<LobbyViewModel> { LobbyViewModel(session) }
    val state by model.state.collectAsState()
    val result = session.result
    val external = session.external
    val snacks = LocalSnackbarHostState.current
    LaunchedEffect(external, session.level, session.restoring) {
        if (!session.restoring) model.loadCover()
    }
    LaunchedEffect(state.notification) {
        val text = state.notification ?: return@LaunchedEffect
        snacks.show(message = text)
        model.dismissNotification()
    }
    LaunchedEffect(result) {
        when (session.cue) {
            End.FAILED -> session.feedback?.defeat()
            End.CLEARED -> session.feedback?.victory()
            else -> Unit
        }
        session.cue = null
        val message = session.notice ?: return@LaunchedEffect
        session.notice = null
        snacks.show(message = message)
    }
    fun home() = model.open(Page.HOME)
    fun back() = if (state.page == Page.CREDITS) model.open(Page.PROFILE) else home()
    BackHandler(enabled = state.page != Page.HOME || result != null) { back() }

    Box(Modifier.size(1120.dp, 650.dp).clip(RoundedCornerShape(36.dp)).background(lobbyBase)) {
        state.cover?.let {
            val wide = it.width > it.height
            Image(it, null, Modifier.align(Alignment.CenterEnd).size(if (wide) 1120.dp else 644.dp, 650.dp),
                contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            .10f to coverShade, .43f to coverShade, .55f to coverMid, .70f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to coverTop, .25f to Color.Transparent, .65f to Color.Transparent, 1f to coverFoot)))
        when {
            result?.externalTitle != null -> ExternalRecord(session, result) { home() }
            state.page == Page.BOARD || result != null -> Board(session, result) { home() }
            state.page == Page.PROFILE -> Profile(session, { model.open(Page.CREDITS) }) { home() }
            state.page == Page.CREDITS -> Credits(session) { back() }
            state.page == Page.WORKSHOP -> WorkshopScreen(model, state, session)
            state.page == Page.GAZE -> GazeNotice({ home() }) {
                session.library.gazeNoticeAccepted = true
                home()
                start()
            }
            else -> Home(session, model, state) {
                if (session.library.gazeNoticeAccepted) start() else model.open(Page.GAZE)
            }
        }
    }
}

private const val BUILTIN_TITLE = "日常人像"
private val controlSurface = Color.Black.copy(.53f)

@Composable
private fun Home(session: Session, model: LobbyViewModel, state: LobbyUiState, start: () -> Unit) {
    val level = session.level
    val series = session.series
    val best = remember(session.revision, session.result) { session.library.progress() }
    val available = series != null || level.available(best)
    val ready = !session.opening && !session.signingIn && !session.restoring
    val multipleRows = (series?.levels?.size ?: 0) > 6
    Column(Modifier.fillMaxSize().padding(horizontal = 54.dp, vertical = 30.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph("eye", gold, 36)
            Spacer(Modifier.width(15.dp))
            Label("DON’T LOOK", 18, gold, true, 4f)
            Spacer(Modifier.weight(1f))
            val glass = Modifier.height(50.dp).background(controlSurface, RoundedCornerShape(50))
            if (series == null) {
                Action("排行榜", glass, size = 17, enabled = ready, mark = "board") { model.open(Page.BOARD) }
                Spacer(Modifier.width(12.dp))
            }
            Action("用户名：" + session.library.nickname, glass.widthIn(max = 328.dp),
                size = 17, mark = "person", avatar = session.account?.avatar, enabled = ready) { model.open(Page.PROFILE) }
        }
        Spacer(Modifier.weight(1f))
        Label("不要看挑战", if (multipleRows) 62 else 72, paper, true, 1.5f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(33.dp, 2.dp).background(gold))
            Spacer(Modifier.width(14.dp))
            Label("眼动追踪版", 20, gold, true, 4f)
            if (session.endless) Label("   ·   无限模式", 18, gold, true)
        }
        Spacer(Modifier.height(if (multipleRows) 9.dp else 15.dp))
        Label(if (session.endless) "每张看满 4 秒，规避胸臀，挑战 20 张。"
            else "每张看满 4 秒，规避胸臀，罚时满 10 秒出局。", 19, quiet)
        Spacer(Modifier.height(if (multipleRows) 16.dp else 25.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("关卡系列", 19, paper, true, modifier = Modifier.width(105.dp))
            SeriesPicker(model, state, session, ready)
        }
        Spacer(Modifier.height(13.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("选择关卡", 19, paper, true, modifier = Modifier.width(105.dp))
            if (series == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Level.entries.forEach { choice ->
                        val mark = when {
                            choice in best.best -> "done"
                            !choice.available(best) -> "lock"
                            else -> ""
                        }
                        Action(choice.label + "  " + choice.title, Modifier.size(187.dp, 52.dp),
                            level == choice, 17, ready, mark, compact = true) { model.choose(choice) }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    series.levels.chunked(6).forEachIndexed { line, levels ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            levels.forEachIndexed { column, item ->
                                val number = (line * 6 + column + 1).toString().padStart(2, '0')
                                val selected = item.id == session.external?.id
                                Action(number, Modifier.size(56.dp, 50.dp).semantics {
                                    contentDescription = "第 $number 关，${item.name}"
                                    this.selected = selected
                                }, selected, 19, ready && !session.editingSelection, compact = true) {
                                    model.chooseChapter(item.id)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(if (multipleRows) 17.dp else 24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Action(when {
                session.restoring -> "正在载入…"
                session.signingIn -> "正在登录…"
                session.opening -> "准备中…"
                session.editingSelection -> "正在同步…"
                !available -> "通关 01 后解锁"
                else -> "开始挑战"
            }, Modifier.size(224.dp, 66.dp), true, 23, ready && available && !session.editingSelection,
                if (available) "play" else "lock", onClick = start)
            val current = session.external
            if (current != null) {
                Column(Modifier.width(275.dp)) {
                    Label(current.name, 19, paper, true)
                    Spacer(Modifier.height(3.dp))
                    Label("第三方系列不参与排行榜", 16, quiet)
                }
            } else {
                Label("每关 20 张   ·   已通关 ${best.count} / ${Level.entries.size}", 17, quiet)
            }
        }
        if (session.error.isNotEmpty()) Label(session.error, 17, alarm, modifier = Modifier.padding(top = 5.dp))
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val online = when {
                state.busy && state.total > 0 -> "${state.status}  ${state.completed}/${state.total}"
                state.busy -> state.status
                else -> "在线关卡管理"
            }
            Action(online, Modifier.height(50.dp), size = 17, mark = "download", enabled = !session.opening) {
                model.open(Page.WORKSHOP)
            }
            Action("创意工坊开发指南", Modifier.height(50.dp), size = 17, mark = "link", onClick = browserLink(GUIDE))
            Action("隐私政策", Modifier.height(50.dp), size = 17, onClick = browserLink(PRIVACY))
        }
    }
}

@Composable
private fun SeriesPicker(model: LobbyViewModel, state: LobbyUiState, session: Session, enabled: Boolean) {
    val active = session.series
    val expanded = state.page == Page.SERIES
    val shape = RoundedCornerShape(18.dp)
    Box {
        Row(Modifier.size(384.dp, 60.dp).clip(shape).background(gold.copy(.115f))
            .border(1.5.dp, gold.copy(if (expanded) 1f else .65f), shape)
            .spatialHoverEffect()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "切换关卡系列") {
                model.open(if (expanded) Page.HOME else Page.SERIES)
            }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("series", gold, 25)
            Spacer(Modifier.width(12.dp))
            Label(active?.name ?: BUILTIN_TITLE, 21, paper, true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Label(if (active == null) "内置 · 2 关" else "${active.levels.size} 关", 16, gold)
            Spacer(Modifier.width(16.dp))
            Glyph(if (expanded) "up" else "down", gold, 24)
        }
        if (expanded) {
            Menu(onDismissRequest = { model.open(Page.HOME) },
                modifier = Modifier.width(384.dp).heightIn(max = 310.dp).background(creditsShade, shape)) {
                SeriesEntry(BUILTIN_TITLE, "内置  ·  2 关  ·  40 张", active == null) { model.useSeries(null) }
                state.local.forEach { item ->
                    val locked = session.editingKey == item.key
                    val origin = when {
                        item.legacy -> "旧版缓存"
                        state.local.count { it.name == item.name } > 1 -> item.source
                        item.source.startsWith("github.com/") -> "GitHub"
                        else -> item.source.substringBefore('/')
                    }
                    val info = if (locked) "正在同步…" else "$origin  ·  ${item.summary}"
                    SeriesEntry(item.name, info, item.key == active?.key, locked) { model.useSeries(item) }
                }
                MenuItem(title = { Label("在线关卡管理", 18, gold, true) },
                    leadingIcon = { Glyph("download", gold, 22) }, onClick = { model.open(Page.WORKSHOP) })
            }
        }
    }
}

@Composable
private fun SeriesEntry(name: String, info: String, chosen: Boolean, disabled: Boolean = false, use: () -> Unit) {
    MenuItem(title = { Label(name, 19, if (chosen) gold else paper, true) },
        subtitle = { Label(info, 15, quiet) },
        trailingIcon = { if (chosen) Glyph("done", gold, 22) },
        onClick = if (disabled) null else use)
}

@Composable
private fun GazeNotice(cancel: () -> Unit, accept: () -> Unit) {
    Column(Modifier.fillMaxSize().background(boardShade).padding(start = 92.dp),
        verticalArrangement = Arrangement.Center) {
        Glyph("eye", gold, 52)
        Spacer(Modifier.height(24.dp))
        Label("允许使用眼动追踪？", 38, bold = true)
        Spacer(Modifier.height(22.dp))
        Label("挑战时，设备会根据你的视线绘制光圈，计算进度和罚时。", 21, paper)
        Spacer(Modifier.height(8.dp))
        Label("眼动轨迹仅在本机实时处理，不保存、不上传。录屏时光圈也会出现在画面里。", 19, quiet)
        Spacer(Modifier.height(8.dp))
        Label("可在系统权限设置中随时关闭。拒绝后仍可浏览大厅和关卡。", 19, quiet)
        Spacer(Modifier.height(42.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Action("同意并继续", Modifier.height(62.dp), true, onClick = accept)
            Action("暂不使用", Modifier.height(62.dp), onClick = cancel)
            Action("隐私政策", Modifier.height(62.dp), mark = "link", onClick = browserLink(PRIVACY))
        }
    }
}
