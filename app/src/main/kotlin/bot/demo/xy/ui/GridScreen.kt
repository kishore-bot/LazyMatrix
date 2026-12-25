package bot.demo.xy.ui

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import bot.lazymatrix.LazyMatrixX
import bot.lazymatrix.LazyMatrixXY
import bot.lazymatrix.LazyMatrixY
import bot.lazymatrix.rememberGridScrollState
import bot.demo.xy.domain.CellAddress
import kotlinx.coroutines.flow.first

@Composable
fun GridScreen(
    state: GridUiState,
    onSelect: (CellAddress) -> Unit,
    onResize: (CellAddress, Dp, Dp) -> Unit,
    onJump: (CellAddress) -> Unit,
    onJumpComplete: (JumpRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val grid = rememberGridScrollState(
        rowCount = state.sheet.rowCount,
        columnCount = state.sheet.columnCount,
        rowHeight = defaultRowHeight,
        columnWidth = defaultColumnWidth,
        rowHeightOverrides = state.rowHeights,
        columnWidthOverrides = state.columnWidths
    )
    var padding by remember { mutableStateOf(0.dp) }
    ReportDrawnWhen { grid.isReady }
    LaunchedEffect(Unit) {
        snapshotFlow { grid.isReady }.first { it }
        // Give the viewport a frame before preparing offscreen cells.
        withFrameNanos { }
        withFrameNanos { }
        padding = 80.dp
    }
    LaunchedEffect(grid, state.jump, grid.isReady) {
        if (grid.isReady) state.jump?.let {
            grid.scrollToCell(it.cell.row, it.cell.column)
            onJumpComplete(it)
        }
    }
    val colors = MaterialTheme.colorScheme

    Column(modifier.fillMaxSize().background(colors.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Inventory.csv",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1
            )
            TextButton(onClick = { onJump(CellAddress(0, 0)) }) { Text("Home") }
            TextButton(onClick = { onJump(state.sheet.lastCell) }) { Text("End") }
        }
        Text(
            state.selected?.let {
                "${it.column.spreadsheetColumn()}${it.row + 1}  ·  Hold and drag a bottom corner to resize"
            } ?: "Select a cell to resize its row or column",
            Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(12.dp),
            style = MaterialTheme.typography.bodySmall
        )
        Row(Modifier.fillMaxWidth().height(defaultRowHeight)) {
            SheetCell("#", colors.surfaceVariant, Modifier.width(rowNumberWidth).fillMaxHeight())
            LazyMatrixX(grid, Modifier.weight(1f).fillMaxHeight(), prefetchPadding = padding) { _, column ->
                SheetCell(column.spreadsheetColumn(), colors.surfaceVariant)
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            LazyMatrixY(grid, Modifier.width(rowNumberWidth).fillMaxHeight(), prefetchPadding = padding) { row, _ ->
                SheetCell("${row + 1}", colors.surfaceVariant)
            }
            LazyMatrixXY(grid, Modifier.weight(1f).fillMaxHeight(), prefetchPadding = padding) { row, column ->
                val cell = CellAddress(row, column)
                val fill = when {
                    cell == state.selected -> colors.primaryContainer
                    row % 2L == 0L -> colors.surface
                    else -> colors.surfaceContainerLow
                }
                SheetCell(
                    inventoryValue(row, column), fill, Modifier.clickable { onSelect(cell) },
                    emphasize = row == 0L,
                    onResize = if (cell == state.selected) { width, height -> onResize(cell, width, height) } else null
                )
            }
        }
    }
}

@Composable
private fun SheetCell(
    label: String,
    fill: Color,
    modifier: Modifier = Modifier,
    emphasize: Boolean = false,
    onResize: ((Dp, Dp) -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxSize().background(fill)
            .border(if (onResize != null) 2.dp else 0.5.dp, if (onResize != null) colors.primary else colors.outlineVariant)
    ) {
        if (label.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.TopStart).fillMaxWidth().height(defaultRowHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    label, Modifier.padding(horizontal = 10.dp),
                    style = if (emphasize) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onResize != null) {
            ResizeHandle(Modifier.align(AbsoluteAlignment.BottomLeft), left = true, onResize)
            ResizeHandle(Modifier.align(AbsoluteAlignment.BottomRight), left = false, onResize)
        }
    }
}

@Composable
private fun ResizeHandle(modifier: Modifier, left: Boolean, onResize: (Dp, Dp) -> Unit) {
    val resize by rememberUpdatedState(onResize)
    Box(
        modifier.size(28.dp).semantics {
            contentDescription = if (left) "Bottom-left resize handle" else "Bottom-right resize handle"
        }.pointerInput(left) {
            var movement = Offset.Zero
            detectDragGesturesAfterLongPress(
                onDragStart = { movement = Offset.Zero },
                onDragEnd = {
                    val width = if (left) -movement.x else movement.x
                    if (movement != Offset.Zero) resize(width.toDp(), movement.y.toDp())
                },
                onDrag = { _, amount -> movement += amount }
            )
        },
        contentAlignment = if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight
    ) {
        Box(Modifier.padding(4.dp).size(9.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}

private fun Long.spreadsheetColumn(): String = buildString {
    var index = this@spreadsheetColumn + 1
    while (index > 0) {
        index--
        append('A' + (index % 26).toInt())
        index /= 26
    }
    reverse()
}

private fun inventoryValue(row: Long, column: Long): String = when (column) {
    0L -> if (row == 0L) "SKU" else "SKU-$row"
    1L -> if (row == 0L) "Item" else "Part $row"
    2L -> if (row == 0L) "Warehouse" else "Zone ${row % 8 + 1}"
    3L -> if (row == 0L) "In stock" else (row * 17 % 250).toString()
    4L -> if (row == 0L) "Status" else if (row % 7 == 0L) "Reorder" else "Available"
    else -> if (row == 0L) "Field ${column + 1}" else ""
}
