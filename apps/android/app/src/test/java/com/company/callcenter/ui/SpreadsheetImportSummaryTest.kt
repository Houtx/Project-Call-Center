package com.company.callcenter.ui

import com.company.callcenter.data.offline.OfflineSpreadsheetRowRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpreadsheetImportSummaryTest {
    @Test
    fun `dense single sheet reports total rows and header-adjusted expected count`() {
        val withHeader = computeSpreadsheetImportSummary(
            sheetRowCount = 1280,
            sheetLastRowNumber = 1280,
            sheetColumnCount = 4,
            workbookTotalRowCount = 1280,
            sheetCount = 1,
            skipHeader = true,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.ALL,
            selectedRange = OfflineSpreadsheetRowRange(),
        )
        assertEquals("表格总行数", withHeader.totalRowsLabel)
        assertEquals("1,280 行", withHeader.totalRowsValue)
        assertEquals("共 4 列", withHeader.totalRowsCaption)
        assertEquals("预计导入", withHeader.importScopeLabel)
        assertEquals("1,279 行", withHeader.importScopeValue)
        assertEquals("已跳过首行标题", withHeader.importScopeCaption)
        assertFalse(withHeader.isRangeInvalid)

        val withoutHeader = computeSpreadsheetImportSummary(
            sheetRowCount = 500,
            sheetLastRowNumber = 500,
            sheetColumnCount = 2,
            workbookTotalRowCount = 500,
            sheetCount = 1,
            skipHeader = false,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.ALL,
            selectedRange = OfflineSpreadsheetRowRange(),
        )
        assertEquals("500 行", withoutHeader.importScopeValue)
        assertEquals("含全部数据行", withoutHeader.importScopeCaption)
    }

    @Test
    fun `multi sheet workbook shows both current sheet and workbook totals`() {
        val summary = computeSpreadsheetImportSummary(
            sheetRowCount = 1200,
            sheetLastRowNumber = 1200,
            sheetColumnCount = 3,
            workbookTotalRowCount = 1500,
            sheetCount = 2,
            skipHeader = true,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.ALL,
            selectedRange = OfflineSpreadsheetRowRange(),
        )
        assertEquals("当前表总行数", summary.totalRowsLabel)
        assertEquals("1,200 行", summary.totalRowsValue)
        assertEquals("全文件共 1,500 行", summary.totalRowsCaption)
        assertEquals("1,199 行", summary.importScopeValue)
    }

    @Test
    fun `custom range accounts for header skip only when first row is inside range`() {
        val includesHeader = computeSpreadsheetImportSummary(
            sheetRowCount = 1000,
            sheetLastRowNumber = 1000,
            sheetColumnCount = 3,
            workbookTotalRowCount = 1000,
            sheetCount = 1,
            skipHeader = true,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.CUSTOM,
            selectedRange = OfflineSpreadsheetRowRange(1, 100),
        )
        assertEquals("99 行", includesHeader.importScopeValue)
        assertEquals("第 1–100 行（跳过首行）", includesHeader.importScopeCaption)

        val excludesHeader = computeSpreadsheetImportSummary(
            sheetRowCount = 1000,
            sheetLastRowNumber = 1000,
            sheetColumnCount = 3,
            workbookTotalRowCount = 1000,
            sheetCount = 1,
            skipHeader = true,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.CUSTOM,
            selectedRange = OfflineSpreadsheetRowRange(10, 100),
        )
        assertEquals("91 行", excludesHeader.importScopeValue)
        assertEquals("第 10–100 行", excludesHeader.importScopeCaption)
    }

    @Test
    fun `sparse sheet and invalid custom range report honest bounds`() {
        val sparse = computeSpreadsheetImportSummary(
            sheetRowCount = 50,
            sheetLastRowNumber = 200,
            sheetColumnCount = 2,
            workbookTotalRowCount = 50,
            sheetCount = 1,
            skipHeader = false,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.CUSTOM,
            selectedRange = OfflineSpreadsheetRowRange(10, 100),
        )
        assertEquals("50 行", sparse.totalRowsValue)
        assertEquals("最大行号 #200", sparse.totalRowsCaption)
        assertEquals("10–100 行", sparse.importScopeValue)
        assertEquals("最多 91 行", sparse.importScopeCaption)
        assertFalse(sparse.isRangeInvalid)

        val invalid = computeSpreadsheetImportSummary(
            sheetRowCount = 50,
            sheetLastRowNumber = 50,
            sheetColumnCount = 2,
            workbookTotalRowCount = 50,
            sheetCount = 1,
            skipHeader = false,
            firstPhysicalRow = 1,
            rangeMode = OfflineImportRangeMode.CUSTOM,
            selectedRange = null,
        )
        assertEquals("范围无效", invalid.importScopeValue)
        assertTrue(invalid.isRangeInvalid)
    }
}
