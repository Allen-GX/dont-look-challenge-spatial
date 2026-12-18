package top.allenxiang.xr.dontlook.content

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import java.util.Locale

@Composable
fun Label(value: String, size: Int, color: Color = paper, bold: Boolean = false,
          spacing: Float = 0f, modifier: Modifier = Modifier) {
    Text(value, modifier = modifier, color = color, fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        letterSpacing = spacing.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Action(title: String, modifier: Modifier = Modifier, primary: Boolean = false,
           size: Int = 21, enabled: Boolean = true, mark: String = "", compact: Boolean = false, avatar: String? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg by animateColorAsState(when {
        !enabled -> Color.White.copy(.09f)
        pressed -> if (primary) pressedGold else Color.White.copy(.34f)
        primary -> gold
        else -> Color.White.copy(.095f)
    }, label = "button")
    val shape = RoundedCornerShape(60.dp)
    val fg = if (!enabled) quiet.copy(.65f) else if (primary) ink else paper
    Row(modifier.clip(shape).background(bg)
        .border(1.dp, if (primary) Color.Transparent else Color.White.copy(.19f), shape)
        .then(if (enabled) Modifier.spatialHoverEffect() else Modifier)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = if (compact) 9.dp else 18.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        if (mark.isNotEmpty()) {
            if (mark == "person") Avatar(avatar, 32) else Glyph(mark, fg, size + 3)
            Spacer(Modifier.width(if (mark == "lock" || mark == "done") 3.dp else 12.dp))
        }
        Label(title, size, fg, primary, 1f)
    }
}

@Composable
fun Glyph(name: String, color: Color, side: Int) {
    Canvas(Modifier.size(side.dp)) {
        val q = size.width / 24
        fun path(vararg points: Pair<Int, Int>) {
            val line = Path()
            points.forEachIndexed { i, p ->
                if (i == 0) line.moveTo(p.first*q, p.second*q) else line.lineTo(p.first*q, p.second*q)
            }
            drawPath(line, color, style = Stroke(1.8f*q, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (name) {
            "series" -> {
                path(2 to 7, 12 to 2, 22 to 7, 12 to 12, 2 to 7)
                path(2 to 12, 12 to 17, 22 to 12)
                path(2 to 17, 12 to 22, 22 to 17)
            }
            "plus" -> { path(4 to 12, 20 to 12); path(12 to 4, 12 to 20) }
            "link" -> { path(5 to 19, 18 to 6); path(7 to 6, 18 to 6, 18 to 17) }
            "down" -> path(5 to 9, 12 to 16, 19 to 9)
            "up" -> path(5 to 15, 12 to 8, 19 to 15)
            "download" -> {
                path(12 to 3, 12 to 15)
                path(6 to 10, 12 to 16, 18 to 10)
                path(3 to 16, 3 to 21, 21 to 21, 21 to 16)
            }
            "done" -> path(4 to 12, 10 to 18, 20 to 6)
            "lock" -> {
                drawRoundRect(color, Offset(5*q, 10*q), androidx.compose.ui.geometry.Size(14*q, 11*q),
                    androidx.compose.ui.geometry.CornerRadius(3*q), style = Stroke(1.8f*q))
                drawArc(color, 180f, 180f, false, Offset(8*q, 3*q),
                    androidx.compose.ui.geometry.Size(8*q, 12*q), style = Stroke(1.8f*q))
                path(12 to 14, 12 to 17)
            }
            "play" -> drawPath(Path().apply {
                moveTo(6*q, 3*q); lineTo(21*q, 12*q); lineTo(6*q, 21*q); close()
            }, color)
            "board" -> {
                path(6 to 4, 18 to 4, 18 to 10, 16 to 14, 12 to 16, 8 to 14, 6 to 10, 6 to 4)
                path(6 to 6, 2 to 6, 3 to 10, 7 to 12)
                path(18 to 6, 22 to 6, 21 to 10, 17 to 12)
                path(12 to 16, 12 to 21); path(7 to 21,17 to 21)
            }
            "exit" -> {
                path(10 to 3, 4 to 3, 4 to 21, 10 to 21)
                path(10 to 12, 22 to 12, 17 to 7); path(22 to 12, 17 to 17)
            }
            "back" -> path(14 to 5, 7 to 12, 14 to 19)
            "person" -> {
                drawCircle(color, 4*q, Offset(12*q, 7*q), style = Stroke(1.7f*q))
                drawArc(color, 180f, 180f, false, Offset(4*q,14*q),
                    androidx.compose.ui.geometry.Size(16*q,14*q), style = Stroke(1.7f*q))
            }
            else -> {
                drawPath(Path().apply {
                    moveTo(q, 12*q); quadraticTo(12*q, -q, 23*q, 12*q)
                    quadraticTo(12*q, 25*q, q, 12*q)
                }, color, style = Stroke(1.5f*q))
                drawCircle(color, 3.4f*q, style = Stroke(1.5f*q))
                path(5 to 22, 19 to 2)
            }
        }
    }
}

// Truncate to tenths so a live timer never shows the limit before it is reached.
fun time(ms: Long) = String.format(Locale.ROOT, "%.1f", (ms / 100) / 10.0)
