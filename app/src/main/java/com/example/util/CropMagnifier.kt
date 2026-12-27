package com.example.util

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** CamScanner-style zoom circle showing the point being dragged. */
fun DrawScope.drawCropMagnifier(image: ImageBitmap, quad: DocumentQuad, handle: String) {
    val q = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        .map { Offset(it.x * size.width, it.y * size.height) }
    fun mid(a: Int, b: Int) = Offset((q[a].x + q[b].x) / 2f, (q[a].y + q[b].y) / 2f)
    val p = when (handle) {
        "TL" -> q[0]
        "TR" -> q[1]
        "BR" -> q[2]
        "BL" -> q[3]
        "T_MID" -> mid(0, 1)
        "R_MID" -> mid(1, 2)
        "B_MID" -> mid(2, 3)
        else -> mid(3, 0)
    }
    val r = 52.dp.toPx()
    val onLeft = p.x < size.width / 2f && p.y < size.height / 2f
    val center = Offset(if (onLeft) size.width - r else r, r)
    val zoom = 2.5f
    fun map(o: Offset) = Offset(center.x + (o.x - p.x) * zoom, center.y + (o.y - p.y) * zoom)
    val circle = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(center.x - r, center.y - r, center.x + r, center.y + r))
    }
    clipPath(circle) {
        drawCircle(Color.Black, r, center)
        val origin = map(Offset.Zero)
        drawImage(
            image = image,
            dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
            dstSize = IntSize((size.width * zoom).toInt(), (size.height * zoom).toInt())
        )
        for (i in 0..3) drawLine(Color(0xFF16C7B5), map(q[i]), map(q[(i + 1) % 4]), 3.dp.toPx())
    }
    drawCircle(Color.White, r, center, style = Stroke(2.dp.toPx()))
    drawCircle(Color(0xFF16C7B5), 4.dp.toPx(), center)
}
