package com.example.data.export

import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates standards-compliant Microsoft Word (.docx) and Excel (.xlsx) OOXML files
 * natively using ZipOutputStream (zero heavy third-party POI bloat).
 * Private notes are structurally impossible to include because input is ReportSummary.
 */
object OoxmlReportExporter {

    fun writeDocx(summary: ReportSummary, output: OutputStream) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val pct = String.format(Locale.US, "%.1f%%", summary.overallAcceptancePercent)
        val aPct = String.format(Locale.US, "%.1f%%", summary.partnerAAcceptancePercent)
        val bPct = String.format(Locale.US, "%.1f%%", summary.partnerBAcceptancePercent)

        val bodyBuilder = StringBuilder()
        bodyBuilder.append(wordParagraph("UMBONI — ${summary.period.label} Relationship Report", bold = true, size = 36))
        bodyBuilder.append(wordParagraph("Period: ${summary.startDateIso} to ${summary.endDateIso}", bold = false, size = 22))
        bodyBuilder.append(wordParagraph("Privacy notice: Private personal notes are excluded from all shared reports.", bold = false, size = 20))
        bodyBuilder.append(wordParagraph(" ", bold = false, size = 16))
        bodyBuilder.append(wordParagraph("Summary Statistics (Unique Records — No Double Counting)", bold = true, size = 26))
        bodyBuilder.append(wordParagraph("Total unique advances: ${summary.totalUniqueAdvances}"))
        bodyBuilder.append(wordParagraph("Initiated by ${esc(summary.partnerAName)}: ${summary.initiatedByA} | Received: ${summary.receivedByA}"))
        bodyBuilder.append(wordParagraph("Initiated by ${esc(summary.partnerBName)}: ${summary.initiatedByB} | Received: ${summary.receivedByB}"))
        bodyBuilder.append(wordParagraph("Accepted: ${summary.totalAccepted} | Declined: ${summary.totalDeclined} | Pending: ${summary.totalPending} | Withdrawn: ${summary.totalWithdrawn}"))
        bodyBuilder.append(wordParagraph("Days without advances: ${summary.daysWithoutAdvances} | Not-interested days: ${summary.notInterestedDays}"))
        bodyBuilder.append(wordParagraph("Overall acceptance rate: $pct (${esc(summary.partnerAName)} responded: $aPct, ${esc(summary.partnerBName)} responded: $bPct)"))
        bodyBuilder.append(wordParagraph(" ", bold = false, size = 16))
        bodyBuilder.append(wordParagraph("Transaction History", bold = true, size = 26))

        if (summary.rows.isEmpty()) {
            bodyBuilder.append(wordParagraph("No advance transactions recorded in this period."))
        } else {
            for (row in summary.rows) {
                val notePart = if (row.sharedNote.isNotBlank()) " | Note: ${esc(row.sharedNote)}" else ""
                val explPart = if (row.responseExplanation.isNotBlank()) " | Response: ${esc(row.responseExplanation)}" else ""
                bodyBuilder.append(
                    wordParagraph(
                        "${row.dateIso} — ${esc(row.initiatorName)} → ${esc(row.receiverName)} [${esc(row.status)}]$notePart$explPart (ID: ${esc(row.recordId.take(12))})",
                        size = 20
                    )
                )
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyBuilder
    <w:sectPr/>
  </w:body>
</w:document>"""

        ZipOutputStream(output).use { zip ->
            addEntry(zip, "[Content_Types].xml", contentTypes)
            addEntry(zip, "_rels/.rels", rels)
            addEntry(zip, "word/document.xml", documentXml)
        }
    }

    fun writeXlsx(summary: ReportSummary, output: OutputStream) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="UMBONI Report" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""

        val rowsXml = StringBuilder()
        var r = 1
        fun addRow(cells: List<Any>) {
            rowsXml.append("""<row r="$r">""")
            cells.forEachIndexed { idx, value ->
                val ref = "${colLetter(idx)}$r"
                when (value) {
                    is Int, is Long, is Double -> rowsXml.append("""<c r="$ref"><v>$value</v></c>""")
                    else -> rowsXml.append("""<c r="$ref" t="inlineStr"><is><t>${esc(value.toString())}</t></is></c>""")
                }
            }
            rowsXml.append("</row>")
            r++
        }

        addRow(listOf("UMBONI ${summary.period.label} Report", "${summary.startDateIso} to ${summary.endDateIso}"))
        addRow(listOf("Metric", "Value"))
        addRow(listOf("Total Unique Advances", summary.totalUniqueAdvances))
        addRow(listOf("Initiated by ${summary.partnerAName}", summary.initiatedByA))
        addRow(listOf("Initiated by ${summary.partnerBName}", summary.initiatedByB))
        addRow(listOf("Received by ${summary.partnerAName}", summary.receivedByA))
        addRow(listOf("Received by ${summary.partnerBName}", summary.receivedByB))
        addRow(listOf("Accepted", summary.totalAccepted))
        addRow(listOf("Declined", summary.totalDeclined))
        addRow(listOf("Pending", summary.totalPending))
        addRow(listOf("Withdrawn", summary.totalWithdrawn))
        addRow(listOf("Days Without Advances", summary.daysWithoutAdvances))
        addRow(listOf("Not-Interested Days", summary.notInterestedDays))
        addRow(listOf("Overall Acceptance %", String.format(Locale.US, "%.1f", summary.overallAcceptancePercent)))
        addRow(listOf("Note", "Private personal notes are excluded from shared reports."))
        r++
        addRow(listOf("Record ID", "Date", "Initiator", "Receiver", "Status", "Shared Note", "Response Explanation"))
        summary.rows.forEach { row ->
            addRow(listOf(row.recordId, row.dateIso, row.initiatorName, row.receiverName, row.status, row.sharedNote, row.responseExplanation))
        }

        val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    $rowsXml
  </sheetData>
</worksheet>"""

        ZipOutputStream(output).use { zip ->
            addEntry(zip, "[Content_Types].xml", contentTypes)
            addEntry(zip, "_rels/.rels", rootRels)
            addEntry(zip, "xl/workbook.xml", workbook)
            addEntry(zip, "xl/_rels/workbook.xml.rels", wbRels)
            addEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
        }
    }

    private fun wordParagraph(text: String, bold: Boolean = false, size: Int = 22): String {
        val bTag = if (bold) "<w:b/>" else ""
        return """<w:p><w:r><w:rPr>$bTag<w:sz w:val="$size"/></w:rPr><w:t xml:space="preserve">${esc(text)}</w:t></w:r></w:p>"""
    }

    private fun addEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun colLetter(index: Int): String = ('A' + index).toString()

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
