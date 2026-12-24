package com.financio.core.backup

/**
 * Spreadsheet programs run a cell that starts with `=`, `+`, `-`, `@`, a tab or a carriage return as a
 * formula. Names and descriptions in a bank file are typed by whoever paid you, so exported text fields
 * get an apostrophe in front (Excel and Sheets then show the text itself and hide the apostrophe).
 */
object CsvSafety {
    private val TRIGGERS = setOf('=', '+', '-', '@', '\t', '\r')

    fun neutralize(value: String): String = if (value.isNotEmpty() && value[0] in TRIGGERS) "'$value" else value
}
