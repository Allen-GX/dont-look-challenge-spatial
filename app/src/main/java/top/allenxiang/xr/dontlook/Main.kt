package top.allenxiang.xr.dontlook

import top.allenxiang.xr.dontlook.domain.model.*
import top.allenxiang.xr.dontlook.data.*

import androidx.compose.runtime.*
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.*
import com.pico.spatial.ui.platform.containers.*
import kotlinx.coroutines.launch
import top.allenxiang.xr.dontlook.ui.lobby.LobbyScreen

const val STAGE = "Challenge"

data class Result(
    val level: Level, val score: Score, val end: End, val improved: Boolean,
    val opened: List<Level>, val externalTitle: String? = null
)
class Session(val library: Library) {
    internal var table by mutableStateOf<Table?>(null)
    private data class Selection(val series: LocalSeries, val level: LocalLevel)
    private var selected by mutableStateOf<Selection?>(null)
    internal val series get() = selected?.series
    internal val external get() = selected?.level
    internal var restoring by mutableStateOf(library.lastSeries != null)
    internal var editingKey by mutableStateOf<String?>(null)
    internal val editingSelection get() = series != null && series?.key == editingKey
    var level by mutableStateOf(Level.ONE)
    var opening by mutableStateOf(false)
    var endless by mutableStateOf(false)
    var result by mutableStateOf<Result?>(null)
    var error by mutableStateOf("")
    var revision by mutableIntStateOf(0)
    internal var feedback: FeedbackSounds? = null
    internal var notice: String? = null
    internal var cue: End? = null
    internal var account by mutableStateOf<Account?>(null)
    internal var signingIn by mutableStateOf(true)
    internal var authAttempt by mutableIntStateOf(0)
    internal var board by mutableStateOf(BoardData())
    internal var refresh by mutableIntStateOf(0)

    val panel get() = external?.panel ?: Frame.AI
    val canStart get() = !restoring && !editingSelection && (external != null || level.available(library.progress()))
    val canPlayEndless get() = external == null && level in library.progress().best
    fun photos() = external?.photos ?: library.photos(level)

    private fun selectable() = !opening && table == null && result == null

    internal fun choose(next: Level) {
        if (!selectable()) return
        useSeries(null)
        level = next
    }

    internal fun useSeries(value: LocalSeries?) {
        if (!selectable()) return
        val chapterId = value?.let { library.lastChapter(it.key) }
        selected = value?.let {
            Selection(it, it.levels.firstOrNull { level -> level.id == chapterId } ?: it.levels.first())
        }
        selected?.let {
            if (it.level.id != chapterId) library.rememberChapter(it.series.key, it.level.id)
        }
        if (value == null && !level.available(library.progress())) level = Level.ONE
        library.lastSeries = value?.key
        endless = false
        error = ""
        notice = null
    }

    internal fun chooseChapter(id: String) {
        if (!selectable() || editingSelection) return
        val current = series ?: return
        val chapter = current.levels.firstOrNull { it.id == id } ?: return
        selected = Selection(current, chapter)
        library.rememberChapter(current.key, id)
        error = ""
    }

    internal fun settle(score: Score, end: End) {
        notice = null
        result = null
        cue = null
        if (end == End.EXIT) return
        val finished = level
        cue = end
        external?.let {
            result = Result(finished, score, end, false, emptyList(), it.name)
            return
        }
        val next = Level.entries.getOrNull(finished.ordinal + 1)
        val before = library.progress()
        val improved = library.save(finished, score, end)
        val after = library.progress()
        val opened = Level.entries.filter { !it.available(before) && it.available(after) }
        result = Result(finished, score, end, improved, opened)
        if (end != End.CLEARED || score.endless) return
        revision++
        if (improved && account != null) refresh++
        notice = when {
            next == null -> "全部关卡已通关"
            next in opened -> "已解锁下一关"
            else -> "已选中第 ${next.label} 关"
        }
        if (next != null) {
            level = next
            endless = false
        }
    }
}

fun mainApp(scope: SpatialAppScope) = with(scope) {
    val session = Session(Library(context.applicationContext))
    DefaultWindowContainer {
        val navigator = LocalSpatialNavigator.current
        val job = rememberCoroutineScope()
        val platform = remember { PicoServices(context.applicationContext) }
        LaunchedEffect(session.authAttempt) { session.connect(platform) }
        LaunchedEffect(session.series?.key, session.restoring, session.account, session.refresh) {
            if (!session.restoring && session.series == null) session.sync(platform)
        }
        DisposableEffect(session) {
            val sounds = FeedbackSounds(context.applicationContext)
            session.feedback = sounds
            onDispose {
                if (session.feedback === sounds) session.feedback = null
                sounds.release()
            }
        }
        PicoTheme {
            val game = session.table
            if (game != null) GameWindow(game) else LobbyScreen(session) {
                if (!session.signingIn && !session.opening && session.canStart) {
                    session.opening = true
                    session.error = ""
                    job.launch {
                        // FullSpace does not inherit the system environment. Without our own
                        // skybox, full immersion would leave everything behind the window black.
                        val result = runCatching { navigator.openStage(STAGE, StageStyle.Mixed) }.getOrNull()
                        if (result !is OpenStageResult.Allowed) {
                            session.error = "暂时无法进入，请重试"
                            session.opening = false
                        }
                    }
                }
            }
        }
    }
    Stage(id = STAGE) {
        PicoTheme { Challenge(session) }
    }
}
