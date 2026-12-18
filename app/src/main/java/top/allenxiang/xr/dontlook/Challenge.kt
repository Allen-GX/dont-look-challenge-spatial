package top.allenxiang.xr.dontlook

import top.allenxiang.xr.dontlook.domain.model.*

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private const val ET = "com.picovr.permission.EYE_TRACKING"
private const val TAG = "DontLook"

internal class Table(val panelFrame: Frame) {
    var frame by mutableStateOf(panelFrame)
    var count by mutableIntStateOf(3)
    private val trail = GazeTrail()
    var trailFrame by mutableStateOf<List<Spot>?>(null)
    var trailOpacity by mutableFloatStateOf(1f)
    var dragging = false
    var window by mutableStateOf<WindowPlane?>(null)
    var stage by mutableStateOf<Entity?>(null)
    var visible by mutableStateOf(false)
    var exit: () -> Unit = {}
    var bitmap by mutableStateOf<ImageBitmap?>(null)
    var round by mutableIntStateOf(1)
    var red by mutableStateOf(false)
    var valid by mutableLongStateOf(0L)
    var penalty by mutableLongStateOf(0L)
    var gaze: Spot? = null
    var gazeTime = -1000L
    private var consumed = -1L
    var game: Game? = null
    var closing = false

    fun resetInput() {
        gaze = null
        gazeTime = -1000L
        consumed = -1L
        clearTrail()
        red = false
        game?.pause()
    }

    fun clearTrail() {
        trail.clear()
        trailFrame = null
    }

    fun showTrail(now: Long, point: Spot) {
        trail.advance(now, point)
        trailOpacity = 1f
        trailFrame = trail.points.toList()
    }

    fun update(now: Long) {
        val run = game ?: return
        val point = gaze
        val age = now - gazeTime
        if (dragging) {
            run.pause()
            if (trailFrame != null) clearTrail()
        } else if (point == null || age !in 0..99) {
            run.pause()
            // Blink grace is visual only. A stale sample never earns or costs time.
            val missing = now - consumed
            if (missing >= 230) {
                if (trailFrame != null) clearTrail()
            } else trailOpacity = ((230 - missing) / 110f).coerceIn(0f, 1f)
        } else {
            showTrail(now, point)
            if (gazeTime != consumed) {
                consumed = gazeTime
                run.tick(gazeTime, frame.project(point))
            }
        }
        red = run.red
        valid = run.elapsed
        penalty = run.penalty
    }
}

private suspend fun Table.track(plane: WindowPlane, root: Entity, ready: CompletableDeferred<Boolean>) {
    val provider = EyeTrackingProvider()
    try {
        provider.start()
        provider.dataFlow.conflate().collect {
            val pose = it.eyePose
            gazeTime = SystemClock.elapsedRealtime()
            dragging = plane.moving(root, gazeTime)
            gaze = plane.project(root, pose.position, pose.rotation)
            if (!ready.isCompleted && gaze != null) {
                ready.complete(true)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Eye provider unavailable", e)
        ready.complete(false)
    } finally {
        provider.stop()
    }
}

@Composable
fun Challenge(session: Session) {
    val navigator = LocalSpatialNavigator.current
    val activity = LocalActivity.current
    val context = LocalContext.current.applicationContext
    val audio = remember(context) { GameAudio(context) }
    DisposableEffect(audio) { onDispose { audio.release() } }
    val table = remember { Table(session.panel) }
    val scope = rememberCoroutineScope()
    val library = session.library
    var permission by remember { mutableStateOf<Boolean?>(null) }
    var active by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
    }

    fun finish(end: End) {
        if (table.closing) return
        table.closing = true
        audio.pause()
        table.game?.let {
            val score = it.score(library.nickname)
            session.settle(score, end)
            Log.i(TAG, "Round ended $end, passed ${score.passed}")
        }
        scope.launch {
            navigator.closeStage()
        }
    }
    BackHandler { finish(End.EXIT) }

    DisposableEffect(activity) {
        val life = (activity as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, _ ->
            active = life?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
            if (!active) table.resetInput()
        }
        life?.addObserver(observer)
        if (life == null) active = true
        onDispose {
            life?.removeObserver(observer)
            table.resetInput()
            session.revision++
            session.opening = false
            if (session.table === table) session.table = null
            table.exit = {}
        }
    }
    LaunchedEffect(Unit) {
        if (!session.canStart) { finish(End.EXIT); return@LaunchedEffect }
        table.exit = { finish(End.EXIT) }
        session.table = table
        if (activity?.checkSelfPermission(ET) == PackageManager.PERMISSION_GRANTED) permission = true
        else request.launch(ET)
    }
    LaunchedEffect(permission, active) {
        if (active && permission == false) {
            session.error = "请允许眼动追踪后再试"
            finish(End.EXIT)
        }
    }
    OutsideCursor(table)
    LaunchedEffect(active, table.visible, table.window, table.stage, permission) {
        val plane = table.window ?: return@LaunchedEffect
        val root = table.stage ?: return@LaunchedEffect
        if (!active || !table.visible || permission != true || table.closing) return@LaunchedEffect
        Log.i(TAG, "Window and Stage ready")
        val ready = CompletableDeferred<Boolean>()
        val tracking = launch { table.track(plane, root, ready) }
        try {
            if (withTimeoutOrNull(6000) { ready.await() } != true) {
                session.error = "未检测到眼动信号"
                finish(End.EXIT)
                return@LaunchedEffect
            }
            if (table.game == null) {
                val deck = withContext(Dispatchers.IO) { photoDeck(session.photos()) }
                val first = withContext(Dispatchers.IO) { library.image(deck.first()) }
                if (table.closing) return@LaunchedEffect
                table.frame = deck.first().frame
                table.bitmap = first
                // Keep the first frame covered until the countdown has actually rendered.
                for (number in 3 downTo 1) {
                    table.count = number
                    withFrameNanos { }
                    delay(1000)
                    if (table.closing) return@LaunchedEffect
                }
                if (SystemClock.elapsedRealtime() - table.gazeTime >= 500L) {
                    session.error = "眼动信号中断"
                    finish(End.EXIT)
                    return@LaunchedEffect
                }
                table.game = Game(deck, session.endless)
                table.count = 0
                session.revision++
            }
            val game = table.game!!
            audio.resume()
            while (isActive && !table.closing) {
                // A paused transition resumes on the intended image, without charging decode time.
                if (table.round != game.passed + 1) {
                    table.bitmap = withContext(Dispatchers.IO) { library.image(game.current) }
                    table.round = game.passed + 1
                    table.valid = game.elapsed
                }
                table.frame = game.current.frame
                val next = game.deck.getOrNull(game.passed + 1)?.let {
                    async(Dispatchers.IO) { runCatching { library.image(it) } }
                }
                val current = game.passed
                withFrameNanos { }
                game.pause()
                while (current == game.passed && game.end == null && !table.closing) {
                    val before = game.penalty
                    withFrameNanos { table.update(SystemClock.elapsedRealtime()) }
                    if (lostHeart(before, game.penalty)) session.feedback?.heartLost()
                }
                if (game.end != null) {
                    finish(game.end!!)
                    break
                }
                if (!table.closing) {
                    table.valid = TARGET
                    withFrameNanos { }
                    val decoded = next!!.await().getOrThrow()
                    if (table.closing) break
                    table.bitmap = decoded
                    table.valid = 0L
                    audio.nextPhoto()
                    table.round = game.passed + 1
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Photo unavailable: " + e.javaClass.simpleName)
            session.error = "图片加载失败"
            finish(End.EXIT)
        } finally {
            audio.pause()
            tracking.cancel()
            table.resetInput()
        }
    }
}
