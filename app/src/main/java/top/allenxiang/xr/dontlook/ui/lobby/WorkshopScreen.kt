package top.allenxiang.xr.dontlook.ui.lobby

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalFocusManager
import top.allenxiang.xr.dontlook.domain.model.Frame
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import top.allenxiang.xr.dontlook.Session
import top.allenxiang.xr.dontlook.content.*
import top.allenxiang.xr.dontlook.data.*

@Composable
internal fun WorkshopScreen(model: LobbyViewModel, state: LobbyUiState, session: Session) {
    var expanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val local = state.local
    val remote = state.remote
    val busy = state.busy
    val focus = LocalFocusManager.current
    fun readAddress() {
        if (busy || state.address.isBlank()) return
        focus.clearFocus()
        expanded = false
        model.inspect()
    }
    val history = remember(local) { local.map { it.source }.distinct() }
    Column(Modifier.fillMaxSize().background(creditsShade).padding(horizontal = 48.dp, vertical = 34.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Action("返回", Modifier.height(50.dp), size = 17, mark = "back") { model.open(Page.HOME) }
            Spacer(Modifier.width(22.dp))
            Label("在线关卡", 32, bold = true)
            Spacer(Modifier.weight(1f))
            Label("第三方关卡不参与排行榜", 17, quiet)
            Spacer(Modifier.width(18.dp))
            Action("开发指南", Modifier.height(50.dp), size = 17, mark = "link", onClick = browserLink(GUIDE))
        }
        Spacer(Modifier.height(27.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.weight(1f).height(62.dp).background(Color.White.copy(.09f), RoundedCornerShape(22.dp))
                .border(1.dp, Color.White.copy(.19f), RoundedCornerShape(22.dp)).padding(start = 20.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Glyph("link", gold, 23)
                Spacer(Modifier.width(14.dp))
                BasicTextField(state.address, { model.address(it); expanded = false },
                    Modifier.weight(1f).padding(vertical = 12.dp), enabled = !busy, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { readAddress() }),
                    textStyle = TextStyle(color = paper, fontSize = 19.sp), cursorBrush = SolidColor(gold),
                    decorationBox = { field ->
                        Box {
                            if (state.address.isEmpty()) Label("GitHub 用户名/仓库名  或  HTTPS 清单地址", 18, quiet)
                            field()
                        }
                    })
                Spacer(Modifier.width(8.dp))
                if (state.address.isNotBlank()) {
                    Action("清空", Modifier.height(46.dp), size = 16, enabled = !busy, compact = true) {
                        model.address("")
                        expanded = false
                    }
                    Spacer(Modifier.width(7.dp))
                }
                Action(if (expanded) "收起" else "来源", Modifier.height(46.dp), size = 16, enabled = !busy,
                    mark = if (expanded) "up" else "down", compact = true) { focus.clearFocus(); expanded = !expanded }
            }
            if (busy) {
                Action("取消", Modifier.size(146.dp, 60.dp), size = 19) { model.cancel() }
            } else {
                Action("读取关卡", Modifier.size(146.dp, 60.dp), true, 19,
                    enabled = state.address.isNotBlank()) { readAddress() }
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(state.message.ifBlank { "只读取你选择的公开来源。下载后可离线游玩。" }, 16,
                if (state.failed) alarm else quiet, modifier = Modifier.weight(1f))
            if (state.total > 0) {
                Label("${state.completed} / ${state.total} 张", 16, gold, true)
                Spacer(Modifier.width(15.dp))
                Box(Modifier.width(160.dp).height(6.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(.16f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(state.completed.toFloat() / state.total).background(gold))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        if (expanded) {
            Label("已下载的来源", 21, gold, true)
            Spacer(Modifier.height(12.dp))
            if (history.isEmpty()) Label("首次下载后，地址会保留在这里。", 18, quiet)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, key = { it }) { item ->
                    Action(item, Modifier.fillMaxWidth().height(56.dp), size = 18, mark = "link") {
                        model.address(item)
                        expanded = false
                    }
                }
            }
        } else Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(remote.firstOrNull()?.book ?: "在线图库", 22, gold, true, modifier = Modifier.weight(1f))
                    if (remote.size > 1) Action("全部下载", Modifier.height(44.dp), size = 16,
                        enabled = !busy, mark = "download") { model.download(remote) }
                }
                Spacer(Modifier.height(10.dp))
                if (remote.isEmpty()) {
                    EmptyCatalog("download", "输入图库地址，读取关卡清单")
                } else LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(remote, key = { it.key }) { level ->
                        val present = local.any { it.key == level.key }
                        Row(Modifier.fillMaxWidth().height(49.dp).background(Color.White.copy(.065f),
                            RoundedCornerShape(16.dp)).padding(start = 15.dp, end = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Label(level.name, 17, bold = true, modifier = Modifier.weight(1f))
                            Label("${level.items.size} 张  ·  " + if (level.panel == Frame.WIDE) "横屏" else "竖屏", 15, quiet)
                            Spacer(Modifier.width(16.dp))
                            Action(if (present) "更新" else "下载", Modifier.height(43.dp), !present, 16, !busy) {
                                model.download(listOf(level))
                            }
                        }
                    }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(.14f)))
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("本地关卡", 22, gold, true)
                    Spacer(Modifier.width(12.dp))
                    Label(local.size.toString(), 18, quiet)
                    Spacer(Modifier.weight(1f))
                    if (session.external != null)
                        Action("切回内置", Modifier.height(44.dp), size = 16) { model.choose(session.level) }
                }
                Spacer(Modifier.height(10.dp))
                if (local.isEmpty()) {
                    EmptyCatalog("done", "已下载的关卡会出现在这里")
                } else LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(local, key = { it.key }) { item ->
                        val confirming = item.key == pendingDelete
                        val current = item.key == session.external?.key
                        Row(Modifier.fillMaxWidth().height(49.dp).background(
                            if (current) gold.copy(.12f) else Color.White.copy(.065f), RoundedCornerShape(16.dp))
                            .padding(start = 15.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Column(Modifier.weight(1f)) {
                                Label(item.name, 16, if (current) gold else paper, true)
                                Label(if (confirming) "删除本机关卡？" else item.book + "  ·  " + item.photos.size + " 张",
                                    13, if (confirming) alarm else quiet)
                            }
                            Action(if (confirming) "取消" else "删除", Modifier.height(43.dp), size = 16,
                                enabled = !busy, compact = true) { pendingDelete = if (confirming) null else item.key }
                            Action(if (confirming) "确认删除" else "选用", Modifier.height(43.dp),
                                !confirming, 16, !busy) {
                                if (confirming) {
                                    pendingDelete = null
                                    model.remove(item)
                                } else model.choose(session.level, item)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCatalog(icon: String, text: String) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Glyph(icon, quiet.copy(.6f), 38)
        Spacer(Modifier.height(16.dp))
        Label(text, 17, quiet)
        Spacer(Modifier.height(44.dp))
    }
}
