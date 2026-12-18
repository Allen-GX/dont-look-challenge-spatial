package top.allenxiang.xr.dontlook

import androidx.compose.runtime.*
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.platform.LengthUnit
import top.allenxiang.xr.dontlook.domain.model.Spot
import top.allenxiang.xr.dontlook.domain.model.RADIUS
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest

// Logical photo units remain invariant when the OS changes the window's distance or scale.
internal data class WindowLayout(val width: Float, val height: Float, val shift: Float, val metres: Float) {
    fun outside(points: List<Spot>): Boolean = points.any {
        abs(it.x) + RADIUS * 1.25f > width / 2 || abs(it.y - shift) + RADIUS * 1.25f > height / 2
    }
}

internal class WindowPlane(val anchor: Entity, val layout: WindowLayout) {
    private var lastCenter: Vector3? = null
    private var lastEdge: Vector3? = null
    private var movingUntil = -1L

    fun moving(root: Entity, now: Long): Boolean {
        val center = anchor.convertPositionTo(Vector3.ZERO, root)
        val edge = anchor.convertPositionTo(Vector3(.25f, .15f, 0f), root)
        fun changed(a: Vector3?, b: Vector3) = a != null &&
            (abs(a.x - b.x) > .002f || abs(a.y - b.y) > .002f || abs(a.z - b.z) > .002f)
        if (lastCenter == null || changed(lastCenter, center) || changed(lastEdge, edge)) {
            lastCenter = center
            lastEdge = edge
            movingUntil = now + 120
        }
        return now < movingUntil
    }

    fun project(root: Entity, position: Vector3, rotation: Quat): Spot? {
        // null means this entity's own container. ET samples are in Stage world space.
        val origin = anchor.convertPositionFrom(root.convertPositionFrom(position, null), root)
        val ray = anchor.convertRotationFrom(root.convertRotationFrom(rotation, null), root)
            .rotateVector(Vector3(0f, 0f, -1f))
        if (ray.z >= -1e-5f || origin.z <= 0f) return null
        val t = -origin.z / ray.z
        return Spot((origin.x + ray.x * t) / layout.metres, (origin.y + ray.y * t) / layout.metres)
            .takeIf { it.x.isFinite() && it.y.isFinite() }
    }
}

// The Stage only draws the portion beyond the native window. It never handles drags.
@Composable
internal fun OutsideCursor(table: Table) {
    val space = remember { Entity() }
    val size = panelSize(TRAIL_SIZE, TRAIL_SIZE, LengthUnit.Meters)
    var cursor by remember { mutableStateOf<Entity?>(null) }
    SpatialView(
        attachments = {
            AttachmentPanel(id = "spill", size = size) { OutsideDroplet(table) }
        },
        initial = { content, attachments ->
            content.addEntity(space)
            val spill = requireNotNull(attachments.entity("spill"))
            space.addChild(spill)
            cursor = spill
            table.stage = space
        }
    )
    LaunchedEffect(table.window, cursor) {
        val plane = table.window ?: return@LaunchedEffect
        val transform = cursor?.components?.get(TransformComponent::class.java) ?: return@LaunchedEffect
        val anchor = plane.anchor
        val scale = plane.layout.metres
        // Native window transforms can settle after initial layout and can change
        // independently of gaze. Follow them even during a stationary fixation.
        snapshotFlow { table.trailFrame?.let(plane.layout::outside) == true }.collectLatest { outside ->
            if (!outside) return@collectLatest
            while (true) {
                withFrameNanos { }
                val head = table.trailFrame?.firstOrNull() ?: break
                val local = Vector3(head.x * scale, head.y * scale, 0f)
                transform.setPosition(anchor.convertPositionTo(local, space))
                transform.setQuaternion(anchor.convertRotationTo(Quat.identity(), space))
                transform.setScaleVector(anchor.convertScaleTo(Vector3(scale, scale, scale), space))
            }
        }
    }
}
