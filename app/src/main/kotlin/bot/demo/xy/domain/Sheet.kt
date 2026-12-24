package bot.demo.xy.domain

data class CellAddress(val row: Long, val column: Long) {
    fun label() = "R${row + 1} · C${column + 1}"
}

data class Sheet(val rowCount: Long, val columnCount: Long) {
    val lastCell get() = CellAddress(rowCount - 1, columnCount - 1)

    fun contains(cell: CellAddress): Boolean =
        cell.row in 0 until rowCount && cell.column in 0 until columnCount
}

class SelectCell {
    operator fun invoke(sheet: Sheet, address: CellAddress): CellAddress? =
        address.takeIf(sheet::contains)
}

class JumpToCell {
    operator fun invoke(sheet: Sheet, address: CellAddress): CellAddress =
        CellAddress(
            address.row.coerceIn(0, sheet.rowCount - 1),
            address.column.coerceIn(0, sheet.columnCount - 1)
        )
}
