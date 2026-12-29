package dev.shisui.ledger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Exercise the actual Android PDF writer and renderer. Only writes to the test's temporary directory. */
internal fun verifyReportExport(context: Context, temp: File) {
    // The writer emits FontFile2. Check the packaged fonts, not just their extensions.
    listOf(R.font.noto_ui_regular, R.font.noto_ui_bold).forEach { id ->
        DataInputStream(context.resources.openRawResource(id)).use {
            check(it.readInt() == 0x00010000) { "PDF labels require TrueType outlines" }
        }
    }
    val date = LocalDate.of(2026, 11, 1)
    val book = Ledger(List(43) { index ->
        val day = date.plusDays(index % 28L)
        val kind = when (index) {
            0 -> Kind.IN
            1 -> Kind.REFUND
            else -> Kind.OUT
        }
        Entry(id = UUID(2L, index.toLong()).toString(), at = day.stamp(), kind = kind,
            amount = if (index == 1) 99999L else 300L + index,
            category = if (kind == Kind.IN) "工资" else spendCategories[index % spendCategories.size],
            who = "纸船书店", source = if (index % 2 == 0) WECHAT else ALIPAY)
    })
    val report = MoneyReport(ReportSpec(2, date, date.plusDays(29)), book)
    check(report.rows.size == 43 && report.totals.expense < 0)
    val export = ReportPdf(context, report)
    val file = File(temp, "sample.pdf")
    val bitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
    val footer = IntArray(595 * 32)
    fun render(details: Boolean): IntArray {
        file.outputStream().use { export.write(it, details) }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(descriptor).use { pdf ->
            val expected = 1 + report.appendices(details).size + if (details) 3 else 0
            check(pdf.pageCount == expected)
            repeat(expected) { index ->
                pdf.openPage(index).use { page ->
                    check(page.width == bitmap.width && page.height == bitmap.height)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // Text immediately after the logo and content below the running header.
                    fun containsInk(left: Int, top: Int, right: Int, bottom: Int): Boolean =
                        (top until bottom).any { y ->
                            (left until right).any { x -> Color.red(bitmap.getPixel(x, y)) < 160 }
                        }
                    check(containsInk(68, 26, 160, 55) && containsInk(36, 65, 260, 120)) {
                        "Missing heading on PDF page ${index + 1}"
                    }
                    if (index == 0) bitmap.getPixels(footer, 0, 595, 0, 800, 595, 32)
                }
            }
        }
        return footer.copyOf()
    }
    try {
        val first = render(false)
        val detailed = render(true)
        check(!first.contentEquals(detailed)) { "Detail page count is missing from footer" }
        check(first.contentEquals(render(false))) { "Page numbers must restart with each export" }
    } finally {
        bitmap.recycle()
    }
}
