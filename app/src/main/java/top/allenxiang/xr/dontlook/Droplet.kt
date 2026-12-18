package top.allenxiang.xr.dontlook

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import top.allenxiang.xr.dontlook.domain.model.*
import kotlin.math.hypot
import kotlin.math.sqrt

internal const val TRAIL_SIZE = .40f

// Signed distance to the convex hull of two circles. If the smaller disc fits
// completely inside its neighbour there is no tangent and only one arc is visible.
private const val WATER = """
uniform float2 a;
uniform float2 b;
uniform float2 c;
uniform float2 d;
uniform float2 e;
uniform float r;
float segment(float2 p, float2 start, float2 end, float left, float right) {
    float2 v = end - start;
    float2 q = p - start;
    float len = length(v);
    float diff = (left-right)*r;
    if (len <= diff + 0.001) return length(q) - left*r;
    float2 axis = v / len;
    float slope = diff / len;
    float normal = sqrt(max(0.0, 1.0 - slope*slope));
    float x = dot(q, axis);
    float y = abs(dot(q, float2(-axis.y,axis.x)));
    float along = x*normal - y*slope;
    if (along <= 0.0) return length(q) - left*r;
    if (along >= len*normal) return length(p-end) - right*r;
    return x*slope + y*normal - left*r;
}
float joinDrops(float u, float v) {
    float k = r * 0.13;
    float t = max(k - abs(u-v), 0.0) / k;
    return min(u,v) - 0.25*k*t*t;
}
half4 main(float2 p) {
    float s = segment(p,a,b,1.0,0.80);
    s = joinDrops(s,segment(p,b,c,0.80,0.60));
    s = joinDrops(s,segment(p,c,d,0.60,0.40));
    s = joinDrops(s,segment(p,d,e,0.40,0.20));
    float z = s/r;
    float2 q = (p-a)/r;
    float2 n = q / max(length(q), 0.001);
    float light = 0.5 + 0.5*dot(n,float2(-0.60,-0.80));
    // A fine, antialiased white contour with a soft, directional reflection.
    float aa = 0.8/r;
    float line = max(0.014, 0.62/r);
    float edge = (0.78+0.18*light)*(1.0-smoothstep(line-aa,line+aa,abs(z)));
    float width = 0.115 + 0.024*sin(q.x*3.5+q.y*1.7);
    float inside = (0.08 + 0.14*light*light)*(1.0-smoothstep(0.0,width,-z));
    float outside = 0.085*(1.0-smoothstep(0.0,0.085,z));
    float frost = mix(inside,outside,smoothstep(-0.018,0.018,z));
    float tint = edge + (1.0-edge)*frost;
    float shadow = 0.14*(1.0-smoothstep(0.0,0.08,abs(z-0.015)));
    return half4(tint,tint,tint,tint + shadow*(1.0 - tint));
}
"""

internal class Watermark {
    private val shader = RuntimeShader(WATER)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slots = arrayOf("a", "b", "c", "d", "e")

    fun draw(canvas: NativeCanvas, width: Float, points: List<Spot>, opacity: Float = 1f) {
        val scale = width / TRAIL_SIZE
        val r = scale * RADIUS
        fun x(i: Int) = width * .5f + (points[i].x - points[0].x) * scale
        fun y(i: Int) = width * .5f - (points[i].y - points[0].y) * scale
        ink.color = android.graphics.Color.WHITE
        ink.alpha = (opacity * 255).toInt().coerceIn(0, 255)
        if (canvas.isHardwareAccelerated) {
            for (i in slots.indices) shader.setFloatUniform(slots[i], x(i), y(i))
            shader.setFloatUniform("r", r)
            ink.style = Paint.Style.FILL
            ink.shader = shader
            canvas.drawRect(0f, 0f, width, width, ink)
        } else {
            // Software captures use the same tangent geometry, with no overlapping strokes.
            val outline = Path().apply { addCircle(x(0), y(0), r, Path.Direction.CW) }
            for (i in 0..3) {
                val dx = x(i + 1) - x(i)
                val dy = y(i + 1) - y(i)
                val length = hypot(dx, dy)
                if (length <= .2f * r) continue
                val a = r * (1f - .2f * i)
                val b = a - .2f * r
                val u = .2f * r / length
                val v = sqrt(1f - u*u)
                val bridge = Path()
                for (side in listOf(v, -v)) {
                    val nx = (dx * u - dy * side) / length
                    val ny = (dy * u + dx * side) / length
                    val from = if (side > 0) i else i + 1
                    val to = if (side > 0) i + 1 else i
                    val start = if (side > 0) a else b
                    val end = if (side > 0) b else a
                    if (side > 0) bridge.moveTo(x(from)+start*nx, y(from)+start*ny)
                    else bridge.lineTo(x(from)+start*nx, y(from)+start*ny)
                    bridge.lineTo(x(to)+end*nx, y(to)+end*ny)
                }
                bridge.close()
                outline.op(bridge, Path.Op.UNION)
                outline.op(Path().apply { addCircle(x(i+1), y(i+1), b, Path.Direction.CW) }, Path.Op.UNION)
            }
            ink.shader = null
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = maxOf(1.28f, r * .028f)
            canvas.drawPath(outline, ink)
        }
    }
}

@Composable
internal fun WindowDroplet(table: Table, layout: WindowLayout) {
    val drop = remember { Watermark() }
    Canvas(Modifier.fillMaxSize()) {
        val points = table.trailFrame ?: return@Canvas
        val head = points.first()
        val scale = size.width / layout.width
        val side = TRAIL_SIZE * scale
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            val save = canvas.save()
            canvas.translate(size.width/2 + head.x*scale - side/2,
                size.height/2 + (layout.shift-head.y)*scale - side/2)
            drop.draw(canvas, side, points, table.trailOpacity)
            canvas.restoreToCount(save)
        }
    }
}

@Composable
internal fun OutsideDroplet(table: Table) {
    val drop = remember { Watermark() }
    Canvas(Modifier.fillMaxSize()) {
        val layout = table.window?.layout ?: return@Canvas
        val points = table.trailFrame ?: return@Canvas
        if (!layout.outside(points)) return@Canvas
        val scale = size.width / TRAIL_SIZE
        val cx = size.width/2 - points[0].x*scale
        val cy = size.height/2 + (points[0].y - layout.shift)*scale
        val dx = layout.width*scale/2
        val dy = layout.height*scale/2
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            val save = canvas.save()
            canvas.clipOutRect(cx-dx, cy-dy, cx+dx, cy+dy)
            drop.draw(canvas, size.width, points, table.trailOpacity)
            canvas.restoreToCount(save)
        }
    }
}
