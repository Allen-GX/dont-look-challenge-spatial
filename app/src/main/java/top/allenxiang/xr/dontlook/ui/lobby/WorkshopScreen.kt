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
import com.pico.spatial.ui.design.menu.Menu
import com.pico.spatial.ui.design.menu.MenuItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import top.allenxiang.xr.dontlook.domain.model.Frame
import top.allenxiang.xr.dontlook.Session
import top.allenxiang.xr.dontlook.content.*
import top.allenxiang.xr.dontlook.data.*

private const val EXAMPLES = "github.com/user/repo   或   example.com/gallery/series1"

@Composable
internal fun WorkshopScreen(model: LobbyViewModel, state: LobbyUiState, session: Session) {
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize().background(creditsShade).padding(horizontal = 48.dp, vertical = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Action("返回大厅", Modifier.height(50.dp), size = 17, mark = "back") { model.open(Page.HOME) }
            Spacer(Modifier.width(22.dp))
            Label("在线关卡管理", 32, bold = true)
            Spacer(Modifier.weight(1f))
            Action("创意工坊开发指南", Modifier.height(50.dp), size = 17, mark = "link", onClick = browserLink(GUIDE))
        }
        Spacer(Modifier.height(26.dp))
        Label("添加系列", 21, gold, true)
        Spacer(Modifier.height(13.dp))
        SeriesAddress(model, state) { pendingDelete = null }
        Spacer(Modifier.height(12.dp))
        val remote = state.remote
        when {
            state.busy -> TransferProgress(state)
            remote != null -> {
                val exists = state.local.any { it.key == remote.key }
                Row(Modifier.fillMaxWidth().height(86.dp).background(gold.copy(.085f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("series", gold, 30)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Label(remote.name, 21, bold = true)
                        Spacer(Modifier.height(3.dp))
                        Label("${remote.levels.size} 关   ·   ${remote.count} 张", 17, quiet)
                    }
                    Spacer(Modifier.width(18.dp))
                    Action(if (exists) "更新整个系列" else "下载整个系列",
                        Modifier.height(54.dp), true, 18, mark = "download") {
                        pendingDelete = null
                        model.download()
                    }
                }
            }
        }
        if (!state.busy && state.message.isNotBlank()) {
            Label(state.message, 17, if (state.failed) alarm else gold, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(23.dp))
        val preview = remote?.takeIf { state.local.isEmpty() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (preview != null) {
                Label("系列内容", 21, gold, true)
            } else {
                Label("已下载系列", 21, gold, true)
                if (state.local.isNotEmpty()) Label("   ${state.local.size}", 18, quiet)
            }
            Spacer(Modifier.weight(1f))
            Label("第三方系列不参与排行榜", 16, quiet)
        }
        Spacer(Modifier.height(13.dp))
        if (preview != null) {
            SeriesContents(preview)
        } else if (state.local.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f).background(Color.White.copy(.04f), RoundedCornerShape(22.dp)),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Glyph("series", gold, 38)
                Spacer(Modifier.height(14.dp))
                Label(if (state.busy) "正在读取系列…" else "还没有下载系列", 21, bold = true)
                Spacer(Modifier.height(7.dp))
                Label("一个地址对应一个系列，整套下载后可在大厅选关。", 17, quiet)
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(state.local, key = { it.key }) { item ->
                    val current = item.key == session.series?.key
                    val confirm = pendingDelete == item.key
                    Row(Modifier.fillMaxWidth().height(94.dp).background(
                        if (current) gold.copy(.085f) else Color.White.copy(.065f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 19.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(if (current) "done" else "series", gold, 26)
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label(item.name, 20, bold = true, modifier = Modifier.weight(1f, false))
                                Label("    ${item.summary}", 16, quiet)
                            }
                            Spacer(Modifier.height(4.dp))
                            Label(when {
                                confirm -> "移除后，本系列的所有图片都会从本机删除"
                                item.legacy -> "旧版缓存   ·   同步可补全系列"
                                else -> item.source
                            }, 16, if (confirm) alarm else quiet)
                        }
                        if (confirm) {
                            Action("取消", Modifier.height(48.dp), size = 17) { pendingDelete = null }
                            Action("确认移除系列", Modifier.height(48.dp), true, 17, !state.busy) {
                                pendingDelete = null
                                model.remove(item)
                            }
                        } else {
                            Action(if (item.legacy) "同步系列" else "更新", Modifier.height(48.dp),
                                size = 17, enabled = !state.busy) {
                                focus.clearFocus()
                                pendingDelete = null
                                model.update(item)
                            }
                            Action("移除", Modifier.height(48.dp), size = 17, enabled = !state.busy) {
                                pendingDelete = item.key
                            }
                            Action(if (current) "返回选关" else "使用系列", Modifier.size(136.dp, 52.dp),
                                true, 18, item.key != session.editingKey) { model.useSeries(item) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesAddress(model: LobbyViewModel, state: LobbyUiState, reset: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun readAddress() {
        if (state.busy || state.address.isBlank()) return
        focus.clearFocus()
        expanded = false
        reset()
        model.inspect()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.weight(1f).height(62.dp).background(Color.White.copy(.09f), RoundedCornerShape(22.dp))
            .border(1.dp, Color.White.copy(.19f), RoundedCornerShape(22.dp)).padding(start = 20.dp, end = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Glyph("link", gold, 23)
            Spacer(Modifier.width(14.dp))
            BasicTextField(state.address, { model.address(it); expanded = false; reset() },
                Modifier.weight(1f).padding(vertical = 12.dp).semantics { contentDescription = "系列地址，$EXAMPLES" },
                enabled = !state.busy, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { readAddress() }),
                textStyle = TextStyle(color = paper, fontSize = 19.sp), cursorBrush = SolidColor(gold),
                decorationBox = { field ->
                    Box {
                        if (state.address.isEmpty()) Label(EXAMPLES, 18, quiet)
                        field()
                    }
                })
            Spacer(Modifier.width(8.dp))
            if (state.address.isNotBlank()) {
                Action("清空", Modifier.height(46.dp), size = 16, enabled = !state.busy, compact = true) {
                    model.address("")
                    expanded = false
                }
                Spacer(Modifier.width(7.dp))
            }
            if (state.local.isNotEmpty()) {
                Box {
                    Action("来源", Modifier.height(46.dp), size = 16, enabled = !state.busy,
                        mark = if (expanded) "up" else "down", compact = true) {
                        focus.clearFocus()
                        expanded = !expanded
                    }
                    if (expanded) {
                        Menu(onDismissRequest = { expanded = false },
                            modifier = Modifier.width(448.dp).heightIn(max = 290.dp)
                                .background(creditsShade, RoundedCornerShape(20.dp))) {
                            state.local.forEach { item ->
                                MenuItem(title = { Label(item.name, 18, bold = true) },
                                    subtitle = { Label(item.source, 15, quiet) },
                                    onClick = {
                                        expanded = false
                                        reset()
                                        model.address(item.source)
                                    })
                            }
                        }
                    }
                }
            }
        }
        if (state.busy) {
            Action("取消", Modifier.size(148.dp, 60.dp), size = 19) { model.cancel() }
        } else {
            Action("读取系列", Modifier.size(148.dp, 60.dp), state.remote == null, 19, state.address.isNotBlank()) {
                readAddress()
            }
        }
    }
}

@Composable
private fun TransferProgress(state: LobbyUiState) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val title = state.remote?.name?.let { "${state.status}  ·  $it" } ?: state.status
            Label(title, 18, gold, true)
            Spacer(Modifier.weight(1f))
            if (state.total > 0) Label("${state.completed} / ${state.total} 张", 17, paper)
        }
        if (state.total > 0) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(.17f))) {
                Box(Modifier.fillMaxWidth(state.completed.toFloat() / state.total).fillMaxHeight().background(gold))
            }
        }
    }
}

/** Read-only overview. Download, update, removal and selection always apply to the entire series. */
@Composable
private fun ColumnScope.SeriesContents(series: RemoteSeries) {
    val columns = when (series.levels.size) {
        1 -> 1
        2, 4 -> 2
        else -> 3
    }
    val rows = series.levels.chunked(columns)
    Column(Modifier.fillMaxWidth().weight(1f).background(Color.White.copy(.045f), RoundedCornerShape(22.dp))
        .padding(horizontal = 25.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
        rows.forEachIndexed { index, chapters ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.09f)))
            Row(Modifier.fillMaxWidth().weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                chapters.forEach { chapter ->
                    val wide = chapter.panel == Frame.WIDE
                    Row(Modifier.weight(1f).height(78.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            val frameSize = if (wide) Modifier.size(22.dp, 14.dp) else Modifier.size(14.dp, 22.dp)
                            Box(frameSize.border(1.5.dp, gold.copy(.85f), RoundedCornerShape(4.dp)))
                        }
                        Label(chapter.name, 18, paper, true, modifier = Modifier.weight(1f))
                        Label("${chapter.items.size} 张", 16, quiet)
                    }
                }
                repeat(columns - chapters.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
