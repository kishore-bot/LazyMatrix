package bot.lazymatrix

import androidx.compose.ui.unit.IntSize

/** A snapshot of the cells intersecting one pane's viewport. All indices are zero-based. */
data class GridLayoutInfo(
    val viewportSize: IntSize,
    val visibleRows: LongRange,
    val visibleColumns: LongRange,
    val rowCount: Long,
    val columnCount: Long
)

/** The padded range prepared for a pane, including the visible cells. */
data class GridPrefetchRange(val rows: LongRange, val columns: LongRange)
