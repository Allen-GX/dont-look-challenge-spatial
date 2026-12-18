package top.allenxiang.xr.dontlook

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.Material
import top.allenxiang.xr.dontlook.content.*
import top.allenxiang.xr.dontlook.domain.model.*

private const val MARGIN = .032f
private val frost = Brush.linearGradient(listOf(frostBlue, frostDeep, frostIris))
private val rim = Brush.verticalGradient(listOf(upperRim, lowerRim))

// Retain the lobby's native window, including its OS caption, pose and scale.
@Composable
internal fun GameWindow(table: Table) {
    val activity = LocalActivity.current
    BackHandler { table.exit() }
    DisposableEffect(table, activity) {
        val life = (activity as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            table.visible = life?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
            if (event == Lifecycle.Event.ON_DESTROY) table.exit()
        }
        life?.addObserver(observer)
        table.visible = life == null || life.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose {
            life?.removeObserver(observer)
            table.visible = false
            table.window = null
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val bar = 104.dp
        val frame = table.panelFrame
        val unit = minOf(maxWidth / (frame.width + 2 * MARGIN),
            (maxHeight - bar) / (frame.height + 2 * MARGIN))
        val density = LocalDensity.current
        val metres = LocalPhysicalLengthConverter.current.dpToLength(unit, LengthUnit.Meters)
        val layout = WindowLayout(maxWidth / unit, maxHeight / unit, bar / unit / 2f, metres)
        key(layout) {
            val anchor = remember { Entity() }
            // convertPosition must run after measurement. Initial may see a 0x0 SpatialView.
            SpatialView(modifier = Modifier.fillMaxSize(), initial = { content, _ ->
                content.addEntity(anchor)
                val center = with(density) {
                    Vector3(maxWidth.toPx()/2, (maxHeight + bar).toPx()/2, 0f)
                }
                while (true) {
                    kotlinx.coroutines.delay(16)
                    val local = content.convertPosition(center, ViewCoordinateSpace.Local,
                        content.localSpatialCoordinateSpace)
                    if (kotlin.math.abs(local.x) < .002f && local.z < 0f) {
                        anchor.components[TransformComponent::class.java]?.setPosition(local)
                        table.window = WindowPlane(anchor, layout)
                        break
                    }
                }
            })
        }
        Box(Modifier.fillMaxSize().padding(top = bar), contentAlignment = Alignment.Center) {
            Box(Modifier.size(unit * (frame.width + 2 * MARGIN), unit * (frame.height + 2 * MARGIN))) {
                PhotoFrame(table)
            }
        }
        Box(Modifier.width(638.dp).height(bar)) { StatusBar(table, table.exit) }
        WindowDroplet(table, layout)
    }
}

@Composable
private fun StatusBar(table: Table, exit: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    Box(Modifier.fillMaxSize().clip(shape)
        .backgroundMaterial(enable = true, style = Material.Regular)
        .background(frost).border(1.5.dp, rim, shape)) {
        Column(Modifier.fillMaxSize().padding(start = 26.dp, end = 26.dp, top = 9.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.SpaceEvenly) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val tenths by remember { derivedStateOf { table.penalty / 100 } }
                Label("累计罚时", 21, light)
                Spacer(Modifier.width(14.dp))
                Label(time(tenths * 100) + " s", 28, Color.White, true)
                Spacer(Modifier.weight(1f))
                Hearts(heartsLeft(tenths * 100))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label(table.round.toString().padStart(2, '0'), 26, Color.White, true)
                Label(" / $ROUNDS", 20, light)
                Spacer(Modifier.width(20.dp))
                Canvas(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50))) {
                    drawRect(track)
                    val width = size.width * table.valid / TARGET
                    drawRoundRect(Brush.horizontalGradient(listOf(ice, Color.White)),
                        size = size.copy(width = width), cornerRadius = CornerRadius(size.height / 2))
                }
                Spacer(Modifier.width(18.dp))
                val ticks by remember { derivedStateOf { table.valid / 100 } }
                Label(time(ticks * 100) + " s", 23, light, true, modifier = Modifier.width(78.dp))
                Action("退出", Modifier.height(48.dp), size = 19, mark = "exit", onClick = exit)
            }
        }
    }
}

@Composable
private fun Hearts(left: Int) {
    Canvas(Modifier.fillMaxWidth(.86f).height(30.dp)) {
        val step = size.width / HEARTS
        val side = minOf(step * .82f, size.height)
        repeat(HEARTS) { i ->
            val x = (i + .5f) * step
            val path = Path().apply {
                moveTo(x, side * .94f)
                cubicTo(x - side * .94f, side * .34f, x - side * .32f, -side * .24f, x, side * .19f)
                cubicTo(x + side * .32f, -side * .24f, x + side * .94f, side * .34f, x, side * .94f)
                close()
            }
            drawPath(path, if (i < left) glowRed else Color.Gray)
            drawPath(path, Color.White.copy(.34f), style = Stroke(side * .034f))
        }
    }
}

@Composable
internal fun PhotoFrame(table: Table) {
    val panel = table.panelFrame
    val frame = table.frame
    val fullWidth = panel.width + 2 * MARGIN
    val fullHeight = panel.height + 2 * MARGIN
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val bitmap = table.bitmap ?: return@Box
        if (frame == Frame.INSET) {
            Image(bitmap, null, Modifier.fillMaxWidth(panel.width / fullWidth).fillMaxHeight(panel.height / fullHeight)
                .clip(shape).blur(36.dp), contentScale = ContentScale.Crop, alpha = .55f)
        }
        if (table.red && table.count == 0) {
            Canvas(Modifier.fillMaxSize()) {
                val h = size.height * frame.height / fullHeight
                val w = size.width * frame.width / fullWidth
                val extent = size.height * MARGIN / fullHeight
                val step = extent / 24
                // Concentric strokes start outside the crop. The photo is composited last.
                for (i in 0 until 24) {
                    val pad = (i + .55f) * step
                    val alpha = 1f - i / 24f
                    drawRoundRect(glowRed.copy(alpha * alpha * .88f),
                        Offset((size.width-w)/2-pad, (size.height-h)/2-pad),
                        Size(w + pad*2, h + pad*2), CornerRadius(24.dp.toPx() + pad), style = Stroke(step * 1.4f))
                }
            }
        }
        Box(Modifier.fillMaxHeight(frame.height / fullHeight).fillMaxWidth(frame.width / fullWidth)
            .clip(shape).background(photoBase)) {
            val mask = if (table.count > 0) Modifier.blur(30.dp) else Modifier
            Image(bitmap, "第 ${table.round} 张", Modifier.fillMaxSize().then(mask), contentScale = ContentScale.FillBounds)
            if (table.count > 0) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(mistTop, mistMiddle, mistFoot)))
                    .border(1.5.dp, rim, shape), contentAlignment = Alignment.Center) {
                    Label(table.count.toString(), 114, Color.White, true)
                }
            }
        }
    }
}
