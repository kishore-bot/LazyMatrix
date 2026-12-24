package bot.lazymatrix

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlin.math.roundToLong
import uniffi.grid_engine.Span

internal enum class GridAxes(val horizontal: Boolean, val vertical: Boolean) {
    X(true, false), Y(false, true), XY(true, true)
}

/** Shared pixel offsets and viewport bounds for one or more grid panes. */
class GridScrollState internal constructor(
    internal val geometry: NativeGeometry,
    initialPosition: PixelPosition
) {
    internal var position by mutableStateOf(initialPosition)
        private set

    val scrollX: Long get() = position.x
    val scrollY: Long get() = position.y

    var isReady by mutableStateOf(false)
        private set

    private data class PaneSize(val axes: GridAxes, val size: IntSize)
    private data class PaneWindow(
        val axes: GridAxes,
        val size: IntSize,
        val rows: List<Span>,
        val columns: List<Span>
    )

    private val extent = geometry.window(PixelPosition(0, 0), 0, 0)
    private val panes = mutableMapOf<Any, PaneSize>()
    private val windows = mutableStateMapOf<Any, PaneWindow>()
    private var maxX: Long? = null
    private var maxY: Long? = null
    private var fraction = Offset.Zero
    private var animation: Job? = null
    private data class PaneScroll(val pane: Any, val job: Job)
    private var ongoingScroll: PaneScroll? = null

    /** Layout information for an attached XY pane, or a single-axis pane if there is no XY pane. */
    val layoutInfo: GridLayoutInfo?
        get() = (windows.values.lastOrNull { it.axes == GridAxes.XY } ?: windows.values.lastOrNull())
            ?.let(::layoutFor)

    internal fun resize(pane: Any, axes: GridAxes, size: IntSize) = Snapshot.withoutReadObservation {
        if (size.width == 0 || size.height == 0) {
            remove(pane)
        } else {
            val measured = PaneSize(axes, size)
            if (panes[pane] == measured) return@withoutReadObservation
            panes[pane] = measured
            updateLimits()
        }
    }

    internal fun remove(pane: Any) {
        if (ongoingScroll?.pane === pane) stopPaneScroll()
        windows.remove(pane)
        if (panes.remove(pane) != null) updateLimits()
    }

    private fun updateLimits() {
        val width = panes.values.filter { it.axes.horizontal }.maxOfOrNull { it.size.width }
        val height = panes.values.filter { it.axes.vertical }.maxOfOrNull { it.size.height }
        maxX = width?.let { if (geometry.rowCount == 0L) 0 else (extent.maxX - it).coerceAtLeast(0) }
        maxY = height?.let { if (geometry.columnCount == 0L) 0 else (extent.maxY - it).coerceAtLeast(0) }
        moveTo(position)
        isReady = panes.isNotEmpty()
    }

    internal fun drag(pane: Any, delta: Offset): Offset {
        if (!isReady || delta == Offset.Zero) return Offset.Zero
        animation?.cancel()
        if (ongoingScroll?.pane !== pane) stopPaneScroll()
        val previous = position
        val nextX = maxX?.let { advance(previous.x, fraction.x, delta.x, it) } ?: AxisMove(previous.x, 0f, 0f)
        val nextY = maxY?.let { advance(previous.y, fraction.y, delta.y, it) } ?: AxisMove(previous.y, 0f, 0f)
        fraction = Offset(nextX.fraction, nextY.fraction)
        position = PixelPosition(nextX.position, nextY.position)
        return Offset(nextX.consumed, nextY.consumed)
    }

    internal suspend fun coordinatePaneScroll(pane: Any, block: suspend (() -> Boolean) -> Unit) =
        coroutineScope {
            stopPaneScroll()
            val operation = PaneScroll(pane, coroutineContext.job)
            ongoingScroll = operation
            try {
                block { ongoingScroll === operation && operation.job.isActive }
            } finally {
                if (ongoingScroll === operation) ongoingScroll = null
            }
        }

    internal fun interruptScroll() {
        animation?.cancel()
        stopPaneScroll()
    }

    private fun stopPaneScroll() {
        val previous = ongoingScroll
        ongoingScroll = null
        previous?.job?.cancel()
    }

    /** Moves the participating axes to the requested zero-based cell, within scroll bounds. */
    fun scrollToCell(row: Long, column: Long) {
        val target = geometry.originOf(row, column) ?: return
        scrollTo(target.x, target.y)
    }

    /** Jumps to pixel offsets on the axes that have a measured pane. */
    fun scrollTo(x: Long, y: Long) {
        animation?.cancel()
        stopPaneScroll()
        fraction = Offset.Zero
        moveTo(activeTarget(x, y))
    }

    /** Animates to pixel offsets. A gesture, jump, or new animation cancels the current one. */
    suspend fun animateScrollTo(
        x: Long,
        y: Long,
        animationSpec: AnimationSpec<Float> = tween(durationMillis = 400)
    ): Unit = coroutineScope {
        animation?.cancel()
        stopPaneScroll()
        val job = coroutineContext.job
        animation = job
        val start = position
        val end = activeTarget(x, y)
        fraction = Offset.Zero
        try {
            if (start != end) {
                animate(0f, 1f, animationSpec = animationSpec) { value, _ ->
                    val progress = value.coerceIn(0f, 1f).toDouble()
                    moveTo(PixelPosition(
                        start.x + ((end.x - start.x) * progress).roundToLong(),
                        start.y + ((end.y - start.y) * progress).roundToLong()
                    ))
                }
                moveTo(end)
            }
        } finally {
            if (animation === job) animation = null
        }
    }

    internal fun recordWindow(token: Any, axes: GridAxes, size: IntSize, rows: List<Span>, columns: List<Span>) {
        Snapshot.withoutReadObservation { windows[token] = PaneWindow(axes, size, rows, columns) }
    }

    internal fun layoutFor(token: Any): GridLayoutInfo? = windows[token]?.let(::layoutFor)

    internal fun prefetchFor(token: Any): GridPrefetchRange? = windows[token]?.let { pane ->
        GridPrefetchRange(pane.rows.indexRange(), pane.columns.indexRange())
    }

    private fun layoutFor(pane: PaneWindow): GridLayoutInfo {
        val scroll = positionFor(pane.axes)
        return GridLayoutInfo(
            pane.size,
            pane.rows.visibleRange(scroll.y, pane.size.height),
            pane.columns.visibleRange(scroll.x, pane.size.width),
            geometry.rowCount,
            geometry.columnCount
        )
    }

    private fun List<Span>.indexRange(): LongRange =
        if (isEmpty()) LongRange.EMPTY else first().index..last().index

    private fun List<Span>.visibleRange(offset: Long, size: Int): LongRange {
        val spans = visibleSpanIndices(offset, size)
        return if (spans.isEmpty()) LongRange.EMPTY else this[spans.first].index..this[spans.last].index
    }

    internal fun positionFor(axes: GridAxes): PixelPosition =
        PixelPosition(if (axes.horizontal) position.x else 0, if (axes.vertical) position.y else 0)

    private fun activeTarget(x: Long, y: Long) = PixelPosition(
        maxX?.let { x.coerceIn(0, it) } ?: position.x,
        maxY?.let { y.coerceIn(0, it) } ?: position.y
    )

    private fun moveTo(target: PixelPosition) {
        position = activeTarget(target.x, target.y)
    }

    private data class AxisMove(val position: Long, val fraction: Float, val consumed: Float)

    private fun advance(current: Long, remainder: Float, delta: Float, maximum: Long): AxisMove {
        if (delta == 0f) return AxisMove(current, remainder, 0f)
        val requested = remainder - delta
        val steps = requested.toLong().coerceIn(-current, maximum - current)
        val next = current + steps
        val atEdge = (next == 0L && requested < 0f) || (next == maximum && requested > 0f)
        return if (atEdge) {
            val consumed = (remainder - steps.toFloat()).coerceIn(minOf(0f, delta), maxOf(0f, delta))
            AxisMove(next, 0f, consumed)
        } else {
            AxisMove(next, requested - steps.toFloat(), delta)
        }
    }
}

internal fun List<Span>.visibleSpanIndices(offset: Long, viewportSize: Int): IntRange {
    val end = offset + viewportSize.toLong().coerceAtMost(Long.MAX_VALUE - offset)
    val first = firstSpanMatching { it.start + it.size > offset }
    val after = firstSpanMatching { it.start >= end }
    return first until after
}

private inline fun List<Span>.firstSpanMatching(predicate: (Span) -> Boolean): Int {
    var first = 0
    var end = size
    while (first < end) {
        val middle = first + (end - first) / 2
        if (predicate(this[middle])) end = middle else first = middle + 1
    }
    return first
}
