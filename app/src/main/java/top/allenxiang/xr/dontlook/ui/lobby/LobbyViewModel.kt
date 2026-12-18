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
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        try {
            val list = store.installed()
            mutable.update { it.copy(local = list) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutable.update { it.copy(message = "无法读取本地图库", failed = true) }
        }
    }

    fun open(page: Page) {
        if (session.opening || (page == Page.BOARD && session.external != null)) return
        if (page == Page.HOME) session.result = null
        mutable.update { it.copy(page = page) }
    }

    fun choose(level: Level, external: LocalLevel? = null) {
        if (session.opening || (external != null && state.value.busy)) return
        session.choose(level, external)
        loadCover()
        open(Page.HOME)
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
                session.error = "封面读取失败，请重新下载关卡"
            }
        }
    }

    fun address(text: String) {
        if (!state.value.busy) mutable.update {
            it.copy(address = text.take(360), remote = emptyList(), message = "", failed = false)
        }
    }

    private fun work(label: String, block: suspend () -> String) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, failed = false, message = label, completed = 0, total = 0) }
        transfer = viewModelScope.launch {
            try {
                val done = block()
                mutable.update { it.copy(message = done) }
            } catch (e: CancellationException) {
                mutable.update { it.copy(message = "已取消，已下载的关卡仍可使用") }
                throw e
            } catch (e: Exception) {
                val reason = when {
                    e.message == "Capacity" -> "空间不足或已达上限，请先删除部分关卡"
                    e.message == "HTTP 404" -> "未找到清单或图片，请核对公开地址"
                    e.message == "Size" -> "文件超过大小限制，请检查图库"
                    e is IOException -> "网络连接失败，请稍后重试"
                    else -> "地址、清单或图片校验未通过，请核对开发指南"
                }
                mutable.update { it.copy(message = reason, failed = true) }
            } finally {
                withContext(NonCancellable) {
                    reload()
                    mutable.update { it.copy(busy = false, completed = 0, total = 0) }
                }
            }
        }
    }

    fun inspect() = work("正在读取清单…") {
        val list = store.inspect(state.value.address)
        mutable.update { it.copy(remote = list, address = list.first().source.input) }
        "找到 ${list.size} 关，选择要下载的关卡"
    }

    fun download(levels: List<RemoteLevel>) {
        if (levels.isEmpty() || state.value.busy) return
        // Never replace a directory in use by a running challenge.
        if (session.external?.key in levels.map { it.key }) {
            session.choose(session.level)
            loadCover()
        }
        work("准备下载…") {
            val total = levels.sumOf { it.items.size }
            var base = 0
            for (level in levels) {
                store.install(level) { n, _ ->
                    mutable.update { it.copy(message = "下载中  ·  " + level.name,
                        completed = maxOf(it.completed, base + n), total = total) }
                }
                base += level.items.size
            }
            "已保存到本地，选择关卡即可游玩"
        }
    }

    fun cancel() { transfer?.cancel() }

    fun remove(item: LocalLevel) {
        if (state.value.busy) return
        if (session.external?.key == item.key) {
            session.choose(session.level)
            loadCover()
        }
        work("正在删除…") {
            store.remove(item.key)
            "已删除本地关卡"
        }
    }
}
