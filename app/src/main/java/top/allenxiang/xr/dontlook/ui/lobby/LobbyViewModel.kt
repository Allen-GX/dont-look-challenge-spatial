package top.allenxiang.xr.dontlook.ui.lobby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import top.allenxiang.xr.dontlook.Session
import top.allenxiang.xr.dontlook.data.*
import top.allenxiang.xr.dontlook.domain.model.*
import java.io.IOException

internal class LobbyViewModel(private val session: Session) : ViewModel() {
    private val mutable = MutableStateFlow(LobbyUiState())
    val state = mutable.asStateFlow()
    private var loading: Job? = null
    private var transfer: Job? = null
    private var coverKey: Photo? = null
    private val store get() = session.library.workshop

    init {
        viewModelScope.launch {
            try { reload(initial = true) }
            finally { session.restoring = false }
        }
    }

    private suspend fun reload(initial: Boolean = false) {
        try {
            val list = store.installed()
            mutable.update { it.copy(local = list) }
            val key = if (initial && session.restoring) session.library.lastSeries else session.series?.key
            if (key != null && (initial || key == session.editingKey)) {
                session.useSeries(list.firstOrNull { it.key == key })
                loadCover()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutable.update { it.copy(message = "无法读取已下载的系列", failed = true) }
        }
    }

    fun open(page: Page) {
        if (session.opening || (page == Page.BOARD && session.external != null)) return
        if (page == Page.HOME) session.result = null
        mutable.update { it.copy(page = page) }
    }

    fun useSeries(item: LocalSeries?) {
        if (session.opening || session.restoring || (item != null && item.key == session.editingKey)) return
        session.useSeries(item)
        loadCover()
        open(Page.HOME)
    }

    fun choose(level: Level) {
        session.choose(level)
        loadCover()
    }

    fun chooseChapter(id: String) {
        session.chooseChapter(id)
        loadCover()
    }

    fun loadCover() {
        val photo = session.photos().first()
        if (photo == coverKey) return
        coverKey = photo
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val cover = withContext(Dispatchers.IO) { session.library.image(photo) }
                mutable.update { it.copy(cover = cover) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                coverKey = null
                mutable.update { it.copy(cover = null) }
                session.error = "封面读取失败，请更新系列"
            }
        }
    }

    fun address(text: String) {
        if (!state.value.busy) mutable.update {
            it.copy(address = text.take(360), remote = null, message = "", failed = false)
        }
    }

    fun dismissNotification() {
        mutable.update { it.copy(notification = null) }
    }

    private fun work(label: String, key: String? = null, block: suspend () -> String) {
        if (state.value.busy || session.opening || session.table != null) return
        session.editingKey = key
        mutable.update { it.copy(busy = true, status = label, failed = false, message = "", notification = null, completed = 0, total = 0) }
        transfer = viewModelScope.launch {
            try {
                val done = block()
                mutable.update { it.copy(message = done) }
            } catch (e: CancellationException) {
                mutable.update { it.copy(message = "已取消，本地系列未变更") }
                throw e
            } catch (e: Exception) {
                val reason = when {
                    e.message == "Capacity" -> "空间不足或关卡总数已达上限，请先移除其他系列"
                    e.message == "HTTP 404" -> "未找到系列清单或图片，请核对地址"
                    e.message == "Size" -> "文件超过大小限制，请检查系列"
                    e is IOException -> "网络连接失败，请稍后重试"
                    else -> "地址、清单或图片未通过校验，请核对开发指南"
                }
                mutable.update { it.copy(message = reason, failed = true) }
            } finally {
                withContext(NonCancellable) {
                    if (key != null) reload()
                    session.editingKey = null
                    mutable.update {
                        val toast = if (key != null && it.page != Page.WORKSHOP) it.message else null
                        it.copy(busy = false, status = "", completed = 0, total = 0, notification = toast)
                    }
                }
            }
        }
    }

    fun inspect() {
        val text = state.value.address
        if (state.value.busy || text.isBlank()) return
        mutable.update { it.copy(remote = null) }
        work("正在读取系列…") {
            val series = store.inspect(text)
            mutable.update { it.copy(remote = series, address = series.source.input) }
            ""
        }
    }

    fun download() {
        val series = state.value.remote ?: return
        val update = state.value.local.any { it.key == series.key }
        work(if (update) "更新系列" else "下载系列", series.key) { install(series, update) }
    }

    fun update(item: LocalSeries) {
        if (state.value.busy) return
        address(item.source)
        work("更新系列", item.key) {
            val next = store.inspect(item.source)
            require(next.key == item.key)
            install(next, update = true)
        }
    }

    private suspend fun install(series: RemoteSeries, update: Boolean): String {
        store.install(series) { n, total ->
            mutable.update { it.copy(completed = maxOf(it.completed, n), total = total) }
        }
        mutable.update { it.copy(remote = null) }
        val verb = if (update) "已更新" else "已下载"
        return "$verb「${series.name}」  ·  共 ${series.levels.size} 关"
    }

    fun cancel() { transfer?.cancel() }

    fun remove(item: LocalSeries) {
        work("正在移除系列…", item.key) {
            store.remove(item.key)
            session.library.rememberChapter(item.key, null)
            "已移除「${item.name}」"
        }
    }
}
