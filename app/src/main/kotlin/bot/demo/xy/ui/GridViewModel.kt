package bot.demo.xy.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import bot.demo.xy.domain.CellAddress
import bot.demo.xy.domain.JumpToCell
import bot.demo.xy.domain.SelectCell
import bot.demo.xy.domain.Sheet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class JumpRequest(val cell: CellAddress, val sequence: Long)

internal val defaultRowHeight = 42.dp
internal val defaultColumnWidth = 124.dp
internal val rowNumberWidth = 80.dp

data class GridUiState(
    val sheet: Sheet = Sheet(rowCount = 10_000_000, columnCount = 1_000),
    val selected: CellAddress? = null,
    val jump: JumpRequest? = null,
    val rowHeights: Map<Long, Dp> = emptyMap(),
    val columnWidths: Map<Long, Dp> = emptyMap()
)

class GridViewModel : ViewModel() {
    private val selectCell = SelectCell()
    private val jumpToCell = JumpToCell()
    private val mutableState = MutableStateFlow(GridUiState())
    val state = mutableState.asStateFlow()

    fun select(cell: CellAddress) {
        mutableState.update { state -> state.copy(selected = selectCell(state.sheet, cell)) }
    }

    fun resize(cell: CellAddress, widthChange: Dp, heightChange: Dp) {
        mutableState.update { state ->
            if (!state.sheet.contains(cell)) return@update state
            val width = ((state.columnWidths[cell.column] ?: defaultColumnWidth) + widthChange)
                .coerceIn(64.dp, 640.dp)
            val height = ((state.rowHeights[cell.row] ?: defaultRowHeight) + heightChange)
                .coerceIn(defaultRowHeight, 320.dp)
            state.copy(
                columnWidths = if (width == defaultColumnWidth) state.columnWidths - cell.column
                else state.columnWidths + (cell.column to width),
                rowHeights = if (height == defaultRowHeight) state.rowHeights - cell.row
                else state.rowHeights + (cell.row to height)
            )
        }
    }

    fun completeJump(request: JumpRequest) {
        mutableState.update { state ->
            if (state.jump == request) state.copy(jump = null) else state
        }
    }

    fun jump(cell: CellAddress) {
        mutableState.update { state ->
            state.copy(jump = JumpRequest(jumpToCell(state.sheet, cell), (state.jump?.sequence ?: 0) + 1))
        }
    }
}
