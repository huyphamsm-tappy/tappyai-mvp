package com.tappyai.core.designsystem.component

/**
 * How a Markdown table is drawn (iOS design, 28/11): two columns keep the grid; three or more become one
 * stacked card per body row, because a wide table makes the reader swipe sideways on a phone.
 * Pure Kotlin so the decision and the "Column: value" lines are unit-tested.
 */
object MarkdownTableLayout {
    /** A body row as a card: the first cell is the bold title, the rest are `label: value` lines. */
    data class RowCard(val title: String, val fields: List<Field>)

    data class Field(val label: String, val value: String)

    /**
     * One card per row from four columns; two or three columns are ONE fitted card ([fitsCard]) - iOS 4a70506 (07/12), mockup v206.
     * (Before, three columns already became a card per row.)
     */
    fun usesCards(columnCount: Int): Boolean = columnCount >= 4

    /** Two or three columns: one card, the columns sharing the width, nothing to swipe. */
    fun fitsCard(columnCount: Int): Boolean = columnCount in 2..3

    /** A cell with nothing to read: blank, or only dashes ("-", "–", "—", "--"). */
    fun isEmptyCell(cell: String): Boolean {
        val t = cell.trim()
        return t.isEmpty() || t.all { it == '-' || it == '–' || it == '—' || it == '‒' || it == '―' }
    }

    /**
     * One card per body row. Missing cells count as empty; empty cells are dropped; when the header
     * names a column that cell's label is the header text, otherwise the field has no label.
     */
    fun cards(header: List<String>, rows: List<List<String>>): List<RowCard> {
        return rows.map { row ->
            val title = row.getOrNull(0).orEmpty().trim()
            val fields = (1 until header.size).mapNotNull { c ->
                val value = row.getOrNull(c).orEmpty().trim()
                if (isEmptyCell(value)) null else Field(label = header[c].trim(), value = value)
            }
            RowCard(title = title, fields = fields)
        }
    }
}
