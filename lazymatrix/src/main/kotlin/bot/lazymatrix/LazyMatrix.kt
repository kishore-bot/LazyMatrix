package bot.lazymatrix

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.Scroll2DScope
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.Scrollable2DState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.rememberScrollable2DState
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.scrollable2D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filterNotNull
import uniffi.grid_engine.GeometryException
import uniffi.grid_engine.Span
import java.io.Serializable

private class SavedGridPosition(private val restored: PixelPosition) {
    var state: GridScrollState? = null
    val position: PixelPosition get() = state?.position ?: restored
}

/** Creates grid geometry and shared scroll offsets. Size override keys are zero-based. */
@Composable
fun rememberGridScrollState(
    rowCount: Long,
    columnCount: Long,
    rowHeight: Dp = 42.dp,
    columnWidth: Dp = 124.dp,
    rowHeightOverrides: Map<Long, Dp> = emptyMap(),
    columnWidthOverrides: Map<Long, Dp> = emptyMap()
): GridScrollState {
    val density = LocalDensity.current
    fun createState(position: PixelPosition): GridScrollState = with(density) {
        GridScrollState(
            NativeGeometry(
                rowCount, columnCount, rowHeight.roundToPx(), columnWidth.roundToPx(),
                rowHeightOverrides.mapValues { it.value.roundToPx() },
                columnWidthOverrides.mapValues { it.value.roundToPx() }
            ),
            position
        )
    }
    val saved = rememberSaveable(
        saver = listSaver<SavedGridPosition, Long>(
            save = { saved -> saved.position.let { listOf(it.x, it.y) } },
            restore = { SavedGridPosition(PixelPosition(it[0], it[1])) }
        )
    ) { SavedGridPosition(PixelPosition(0, 0)) }
    val state = remember(
        saved, rowCount, columnCount, rowHeight, columnWidth, rowHeightOverrides, columnWidthOverrides, density
    ) { createState(saved.position) }
    SideEffect { saved.state = state }
    DisposableEffect(state) { onDispose(state.geometry::dispose) }
    return state
}

/** A horizontal grid. [cellContent] receives zero-based row and column indices. */
@Composable
fun LazyMatrixX(
    state: GridScrollState,
    modifier: Modifier = Modifier,
    flingBehavior: FlingBehavior? = null,
    prefetchPadding: Dp = 160.dp,
    onPrefetch: ((GridPrefetchRange) -> Unit)? = null,
    onLayoutInfo: ((GridLayoutInfo) -> Unit)? = null,
    cellContent: @Composable (row: Long, column: Long) -> Unit
) = Matrix(state, GridAxes.X, modifier, flingBehavior, prefetchPadding, onPrefetch, onLayoutInfo, cellContent)

/** A vertical grid. [cellContent] receives zero-based row and column indices. */
@Composable
fun LazyMatrixY(
    state: GridScrollState,
    modifier: Modifier = Modifier,
    flingBehavior: FlingBehavior? = null,
    prefetchPadding: Dp = 160.dp,
    onPrefetch: ((GridPrefetchRange) -> Unit)? = null,
    onLayoutInfo: ((GridLayoutInfo) -> Unit)? = null,
    cellContent: @Composable (row: Long, column: Long) -> Unit
) = Matrix(state, GridAxes.Y, modifier, flingBehavior, prefetchPadding, onPrefetch, onLayoutInfo, cellContent)

/** A two-axis grid. [cellContent] receives zero-based row and column indices. */
@Composable
fun LazyMatrixXY(
    state: GridScrollState,
    modifier: Modifier = Modifier,
    flingBehavior: FlingBehavior? = null,
    prefetchPadding: Dp = 160.dp,
    onPrefetch: ((GridPrefetchRange) -> Unit)? = null,
    onLayoutInfo: ((GridLayoutInfo) -> Unit)? = null,
    cellContent: @Composable (row: Long, column: Long) -> Unit
) = Matrix(state, GridAxes.XY, modifier, flingBehavior, prefetchPadding, onPrefetch, onLayoutInfo, cellContent)

private data class CellKey(val row: Long, val column: Long) : Serializable

private data class VisibleCells(val rows: IntRange, val columns: IntRange)

@OptIn(ExperimentalFoundationApi::class)
private class MatrixItems(
    private val content: @Composable (Long, Long) -> Unit
) : LazyLayoutItemProvider {
    private var rows: List<Span> = emptyList()
    private var columns: List<Span> = emptyList()

    override val itemCount: Int get() = rows.size * columns.size

    fun update(rows: List<Span>, columns: List<Span>) {
        this.rows = rows
        this.columns = columns
    }

    override fun getKey(index: Int): Any = CellKey(
        rows[index / columns.size].index,
        columns[index % columns.size].index
    )

    override fun getIndex(key: Any): Int {
        if (key !is CellKey || rows.isEmpty() || columns.isEmpty()) return -1
        val row = key.row - rows.first().index
        val column = key.column - columns.first().index
        if (row !in 0L until rows.size.toLong() || column !in 0L until columns.size.toLong()) return -1
        return row.toInt() * columns.size + column.toInt()
    }

    @Composable
    override fun Item(index: Int, key: Any) {
        val cell = key as CellKey
        Box(propagateMinConstraints = true) { content(cell.row, cell.column) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Matrix(
    state: GridScrollState,
    axes: GridAxes,
    modifier: Modifier,
    flingBehavior: FlingBehavior?,
    prefetchPadding: Dp,
    onPrefetch: ((GridPrefetchRange) -> Unit)?,
    onLayoutInfo: ((GridLayoutInfo) -> Unit)?,
    cellContent: @Composable (row: Long, column: Long) -> Unit
) {
    val token = remember(state, axes) { Any() }
    DisposableEffect(state, token) { onDispose { state.remove(token) } }

    val padding = with(LocalDensity.current) { prefetchPadding.roundToPx().coerceAtLeast(0) }
    val prefetchCallback = rememberUpdatedState(onPrefetch)
    val layoutCallback = rememberUpdatedState(onLayoutInfo)
    if (onPrefetch != null) {
        LaunchedEffect(state, token) {
            snapshotFlow { state.prefetchFor(token) }.filterNotNull().collect {
                prefetchCallback.value?.invoke(it)
            }
        }
    }
    if (onLayoutInfo != null) {
        LaunchedEffect(state, token) {
            snapshotFlow { state.layoutFor(token) }.filterNotNull().collect {
                layoutCallback.value?.invoke(it)
            }
        }
    }

    // Let the pane translate across a full buffer between measure passes.
    // Dense grids can retry with less reserve before measuring pixel by pixel.
    val step = padding.coerceIn(1, 256).toLong()
    val compactStep = (padding / 2).coerceIn(1, 256).toLong()
    val anchor = remember(state, axes, step) {
        derivedStateOf(structuralEqualityPolicy()) {
            val position = state.positionFor(axes)
            PixelPosition(position.x / step * step, position.y / step * step)
        }
    }
    val compactAnchor = remember(state, axes, compactStep) {
        derivedStateOf(structuralEqualityPolicy()) {
            val position = state.positionFor(axes)
            PixelPosition(position.x / compactStep * compactStep, position.y / compactStep * compactStep)
        }
    }
    val gestures = when (axes) {
        GridAxes.X, GridAxes.Y -> {
            val delegate = rememberScrollableState {
                if (axes.horizontal) state.drag(token, Offset(it, 0f)).x
                else state.drag(token, Offset(0f, it)).y
            }
            val scrollable = remember(token, delegate) {
                object : ScrollableState by delegate {
                    override suspend fun scroll(
                        scrollPriority: MutatePriority,
                        block: suspend ScrollScope.() -> Unit
                    ) {
                        delegate.scroll(scrollPriority) {
                            val scope = this
                            if (scrollPriority != MutatePriority.Default) {
                                state.interruptScroll()
                                scope.block()
                            } else state.coordinatePaneScroll(token) { isCurrent ->
                                block(object : ScrollScope {
                                    override fun scrollBy(pixels: Float): Float =
                                        if (isCurrent()) scope.scrollBy(pixels) else 0f
                                })
                            }
                        }
                    }
                }
            }
            Modifier.scrollable(
                scrollable,
                if (axes.horizontal) Orientation.Horizontal else Orientation.Vertical,
                flingBehavior = flingBehavior
            )
        }
        GridAxes.XY -> {
            val delegate = rememberScrollable2DState { state.drag(token, it) }
            val scrollable = remember(token, delegate) {
                object : Scrollable2DState by delegate {
                    override suspend fun scroll(
                        scrollPriority: MutatePriority,
                        block: suspend Scroll2DScope.() -> Unit
                    ) {
                        delegate.scroll(scrollPriority) {
                            val scope = this
                            if (scrollPriority != MutatePriority.Default) {
                                state.interruptScroll()
                                scope.block()
                            } else state.coordinatePaneScroll(token) { isCurrent ->
                                block(object : Scroll2DScope {
                                    override fun scrollBy(delta: Offset): Offset =
                                        if (isCurrent()) scope.scrollBy(delta) else Offset.Zero
                                })
                            }
                        }
                    }
                }
            }
            Modifier.scrollable2D(scrollable, flingBehavior = flingBehavior)
        }
    }

    val latestContent = rememberUpdatedState(cellContent)
    // LazyLayout caches content by cell key while the pane is attached. Keep its
    // provider across geometry replacements so existing slots can resolve their keys.
    val items = remember {
        MatrixItems { row, column -> latestContent.value(row, column) }
    }
    val layerOrigin = remember(state, axes) { mutableStateOf(PixelPosition(0, 0)) }
    Box(modifier.clipToBounds().then(gestures), propagateMinConstraints = true) {
        LazyLayout(
            itemProvider = { items },
            modifier = Modifier.graphicsLayer {
                val position = state.positionFor(axes)
                val origin = layerOrigin.value
                translationX = (origin.x - position.x).toFloat()
                translationY = (origin.y - position.y).toFloat()
            }
        ) { constraints ->
            require(constraints.hasBoundedWidth && constraints.hasBoundedHeight) {
                "LazyMatrix needs a bounded width and height"
            }
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            state.resize(token, axes, IntSize(width, height))
            if (width == 0 || height == 0) {
                items.update(emptyList(), emptyList())
                return@LazyLayout layout(width, height) {}
            }

            var origin = anchor.value
            val window = try {
                try {
                    state.geometry.window(origin, width, height, padding, axes, slack = step - 1)
                } catch (error: GeometryException.ViewportTooDense) {
                    if (compactStep == step) throw error
                    origin = compactAnchor.value
                    state.geometry.window(origin, width, height, padding, axes, slack = compactStep - 1)
                }
            } catch (_: GeometryException.ViewportTooDense) {
                // At the limit, the exact viewport still has to fit.
                try {
                    origin = state.positionFor(axes)
                    state.geometry.window(origin, width, height, padding, axes)
                } catch (error: GeometryException.ViewportTooDense) {
                    throw IllegalArgumentException("A LazyMatrix pane can display at most 4096 cells", error)
                }
            }
            val rows = window.rows
            val columns = window.columns
            layerOrigin.value = origin
            state.recordWindow(token, axes, IntSize(width, height), rows, columns)
            items.update(rows, columns)
            val placeables = buildList(items.itemCount) {
                var index = 0
                for (row in rows) {
                    val cellHeight = row.size.toInt()
                    for (column in columns) {
                        val cellWidth = column.size.toInt()
                        val cellConstraints = Constraints.fitPrioritizingWidth(cellWidth, cellWidth, cellHeight, cellHeight)
                        add(compose(index++).single().measure(cellConstraints))
                    }
                }
            }
            // A pixel of scroll moves the shared layer. Only a change in viewport
            // membership needs to run placement for the visible cells.
            val visible = derivedStateOf(structuralEqualityPolicy()) {
                val position = state.positionFor(axes)
                VisibleCells(
                    rows.visibleSpanIndices(position.y, height),
                    columns.visibleSpanIndices(position.x, width)
                )
            }
            layout(width, height) {
                val (visibleRows, visibleColumns) = visible.value
                for (row in visibleRows) {
                    val y = (rows[row].start - origin.y).toInt()
                    val rowStart = row * columns.size
                    for (column in visibleColumns) {
                        val x = (columns[column].start - origin.x).toInt()
                        placeables[rowStart + column].place(x, y)
                    }
                }
            }
        }
    }
}
