package de.thonktank.autosecretary.presentation.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.domain.model.FlowTileGraph

/** Each edge uses the shared lane of its endpoints. Five starts over one successor get five arrows. */
internal fun DrawScope.drawFlowArrows(graph: FlowTileGraph, spans: Map<String, FlowTileSpan>,
                                     boxes: Map<String, Rect>, color: Color) {
    val stroke = 1.5.dp.toPx()
    val head = 4.dp.toPx()
    fun line(a: Offset, b: Offset) = drawLine(color, a, b, stroke, StrokeCap.Round)
    for (edge in graph.links) {
        val from = boxes[edge.source] ?: continue
        val to = boxes[edge.target] ?: continue
        val left = maxOf(from.left, to.left)
        val right = minOf(from.right, to.right)
        val shared = (left + right) / 2
        val startX = if (left < right) shared else from.center.x
        val endX = if (left < right) shared else to.center.x
        val tip = Offset(endX, to.top - stroke)
        val start = Offset(startX, from.bottom + stroke)
        if (spans.getValue(edge.source).endRow < spans.getValue(edge.target).row) {
            // Legacy cross-links can skip occupied rows. Run those edges outside the tiles.
            val rail = if (startX + endX < size.width) head else size.width - head
            val out = Offset(startX, start.y + head * 2)
            val into = Offset(endX, tip.y - head * 2)
            line(start, out)
            line(out, Offset(rail, out.y))
            line(Offset(rail, out.y), Offset(rail, into.y))
            line(Offset(rail, into.y), into)
            line(into, tip)
        } else {
            val mid = (start.y + tip.y) / 2
            line(start, Offset(startX, mid))
            if (startX != endX) line(Offset(startX, mid), Offset(endX, mid))
            line(Offset(endX, mid), tip)
        }
        drawPath(Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(tip.x - head, tip.y - head * 1.5f)
            lineTo(tip.x + head, tip.y - head * 1.5f)
            close()
        }, color)
    }
}
