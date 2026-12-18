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
    LaunchedEffect(external, session.level) { model.loadCover() }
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

@Composable
private fun Home(session: Session, model: LobbyViewModel, state: LobbyUiState, start: () -> Unit) {
    val level = session.level
    val external = session.external
    val best = remember(session.revision, session.result) { session.library.progress() }
    val available = external != null || level.available(best)
    val ready = !session.opening && !session.signingIn
    Column(Modifier.fillMaxSize().padding(horizontal = 58.dp, vertical = 37.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph("eye", gold, 36)
            Spacer(Modifier.width(15.dp))
            Label("DON’T LOOK", 18, gold, true, 4f)
            Spacer(Modifier.weight(1f))
            Action("用户名：" + session.library.nickname,
                Modifier.widthIn(max = 342.dp).height(54.dp).background(Color.Black.copy(.56f), RoundedCornerShape(50)),
                size = 18, mark = "person", avatar = session.account?.avatar, enabled = ready) { model.open(Page.PROFILE) }
        }
        Spacer(Modifier.weight(1f))
        Label("不要看挑战", 80, paper, true, 1.5f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(33.dp, 2.dp).background(gold))
            Spacer(Modifier.width(14.dp))
            Label("眼动追踪版", 20, gold, true, 4f)
            if (session.endless) Label("   ·   无限模式", 18, gold, true)
        }
        Spacer(Modifier.height(17.dp))
        Label(if (session.endless) "每张看满 4 秒，规避胸臀，挑战 20 张。"
            else "每张看满 4 秒，规避胸臀，罚时满 10 秒出局。", 19, quiet)
        Spacer(Modifier.height(33.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Label("选择关卡", 19, paper, true)
            if (external == null) {
                Level.entries.forEach { choice ->
                    val mark = when {
                        choice in best.best -> "done"
                        !choice.available(best) -> "lock"
                        else -> ""
                    }
                    Action(choice.label + "  " + choice.title, Modifier.width(176.dp).height(53.dp),
                        level == choice, 17, ready, mark, compact = true) { model.choose(choice) }
                }
            } else {
                Action(external.name, Modifier.widthIn(max = 348.dp).height(53.dp), true, 18, ready, "down") {
                    model.open(Page.WORKSHOP)
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Action(when {
                session.signingIn -> "正在登录…"
                session.opening -> "准备中…"
                !available -> "通关 01 后解锁"
                else -> "开始挑战"
            }, Modifier.size(236.dp, 70.dp), true, 23, ready && available, if (available) "play" else "lock", onClick = start)
            if (external == null) {
                Action("排行榜", Modifier.size(190.dp, 70.dp), enabled = ready, mark = "board") { model.open(Page.BOARD) }
            } else {
                Action("内置关卡", Modifier.size(190.dp, 70.dp), enabled = ready, mark = "back") { model.choose(level) }
            }
        }
        if (session.error.isNotEmpty()) Label(session.error, 17, alarm, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val online = if (state.busy && state.total > 0) "下载 ${state.completed}/${state.total}" else "在线关卡"
            Action(online, Modifier.height(50.dp), size = 17, mark = "down", enabled = ready) { model.open(Page.WORKSHOP) }
            Action("开发指南", Modifier.height(50.dp), size = 17, mark = "link", onClick = browserLink(GUIDE))
            Action("隐私政策", Modifier.height(50.dp), size = 17, onClick = browserLink(PRIVACY))
            Spacer(Modifier.weight(1f))
            Label(if (external == null) "AI 人像   ·   20 张   /   已通关 ${best.count} 关" else "第三方关卡不参与排行榜",
                17, paper, true)
        }
    }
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
