package bot.lazymatrix

import uniffi.grid_engine.GridGeometry
import uniffi.grid_engine.GridWindow
import uniffi.grid_engine.SizeOverride

internal data class PixelPosition(val x: Long, val y: Long)

internal class NativeGeometry(
    val rowCount: Long,
    val columnCount: Long,
    rowHeight: Int,
    columnWidth: Int,
    rowOverrides: Map<Long, Int>,
    columnOverrides: Map<Long, Int>
) {
    private val native = GridGeometry(
        rowCount = rowCount,
        columnCount = columnCount,
        rowHeight = rowHeight.toLong(),
        columnWidth = columnWidth.toLong(),
        rowSizes = rowOverrides.map { (index, height) -> SizeOverride(index, height.toLong()) },
        columnSizes = columnOverrides.map { (index, width) -> SizeOverride(index, width.toLong()) }
    )

    fun window(
        origin: PixelPosition,
        width: Int,
        height: Int,
        padding: Int = 0,
        axes: GridAxes = GridAxes.XY,
        slack: Long = 0
    ): GridWindow = native.viewport(
        origin.x, origin.y, width.toLong(), height.toLong(), padding.toLong(),
        axes.horizontal, axes.vertical, slack
    )

    fun originOf(row: Long, column: Long): PixelPosition? =
        native.cellOrigin(row, column)?.let { PixelPosition(it.x, it.y) }

    fun dispose() = native.destroy()
}
