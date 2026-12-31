package com.mybikeservicebook.app.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.data.model.ServiceType
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ServiceHistoryFilter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val shortLabel: String
) {
    EXCEL(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        label = "Excel (.xlsx)",
        shortLabel = "Excel"
    ),
    PDF(
        extension = "pdf",
        mimeType = "application/pdf",
        label = "PDF (.pdf)",
        shortLabel = "PDF"
    )
}

data class ExportResult(
    val file: File,
    val fileName: String,
    val format: ExportFormat,
    val recordCount: Int
)

object ServiceHistoryExporter {
    private const val EXPORTS_DIR = "exports"
    private const val STALE_CACHE_MILLIS = 24L * 60L * 60L * 1000L

    fun buildFileName(
        bike: Bike,
        format: ExportFormat,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val rawTitle = listOf(bike.displayName, bike.registrationNumber)
            .filter { it.isNotBlank() }
            .joinToString("_")
        val sanitized = rawTitle
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "Bike" }
            .take(48)
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date(timestampMillis))
        return "${sanitized}_Service_History_${dateStamp}.${format.extension}"
    }

    fun formatFilterSummary(
        filter: ServiceHistoryFilter,
        exportedCount: Int,
        totalCount: Int
    ): String? {
        if (!filter.isActive) return null
        val parts = mutableListOf<String>()
        filter.serviceType?.takeIf { it.isNotBlank() }?.let {
            parts += "Type: ${ServiceType.fromString(it).label}"
        }
        filter.query.trim().takeIf { it.isNotEmpty() }?.let {
            parts += "Search: \"$it\""
        }
        filter.serviceCenterQuery.trim().takeIf { it.isNotEmpty() }?.let {
            parts += "Center: \"$it\""
        }
        if (filter.fromDateMillis != null || filter.toDateMillis != null) {
            val from = filter.fromDateMillis?.let(Formatters::date) ?: "Start"
            val to = filter.toDateMillis?.let(Formatters::date) ?: "Today"
            parts += "Dates: $from to $to"
        }
        if (filter.minKm != null || filter.maxKm != null) {
            val min = filter.minKm?.let(Formatters::km) ?: "0 km"
            val max = filter.maxKm?.let(Formatters::km) ?: "Any"
            parts += "Odometer: $min – $max"
        }
        val base = "Filtered: $exportedCount of $totalCount records"
        return if (parts.isEmpty()) base else "$base · ${parts.joinToString(" · ")}"
    }

    fun exportToCache(
        context: Context,
        bike: Bike,
        records: List<ServiceRecord>,
        filterLabel: String? = null,
        format: ExportFormat
    ): ExportResult {
        val dir = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }
        pruneOldExports(dir)
        val sortedRecords = sortRecordsNewestFirst(records)
        val fileName = buildFileName(bike, format)
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            writeReport(out, bike, sortedRecords, filterLabel, format)
        }
        return ExportResult(
            file = file,
            fileName = fileName,
            format = format,
            recordCount = sortedRecords.size
        )
    }

    fun writeToUri(
        context: Context,
        destinationUri: Uri,
        bike: Bike,
        records: List<ServiceRecord>,
        filterLabel: String? = null,
        format: ExportFormat
    ): Int {
        val sortedRecords = sortRecordsNewestFirst(records)
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            writeReport(out, bike, sortedRecords, filterLabel, format)
        } ?: throw IllegalStateException("Could not open selected destination for writing")
        return sortedRecords.size
    }

    fun shareExport(context: Context, file: File, format: ExportFormat, bikeName: String) {
        if (!file.exists()) {
            Toast.makeText(context, "Export file not found", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$bikeName – Service History (${format.shortLabel})")
            putExtra(Intent.EXTRA_TEXT, "Service history report for $bikeName exported from SERVICE BOOK.")
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            val chooser = Intent.createChooser(intent, "Share ${format.shortLabel} Report").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app available to share this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun openExport(context: Context, file: File, format: ExportFormat) {
        if (!file.exists()) {
            Toast.makeText(context, "Export file not found", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, format.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            val chooser = Intent.createChooser(intent, "Open ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app found to open ${format.label} files", Toast.LENGTH_SHORT).show()
        }
    }

    private fun writeReport(
        outputStream: OutputStream,
        bike: Bike,
        records: List<ServiceRecord>,
        filterLabel: String?,
        format: ExportFormat
    ) {
        when (format) {
            ExportFormat.EXCEL -> ExcelWriter.write(outputStream, bike, records, filterLabel)
            ExportFormat.PDF -> PdfReportWriter.write(outputStream, bike, records, filterLabel)
        }
    }

    private fun sortRecordsNewestFirst(records: List<ServiceRecord>): List<ServiceRecord> {
        return records.sortedWith(
            compareByDescending<ServiceRecord> { it.serviceDateMillis }
                .thenByDescending { it.kilometerReading }
        )
    }

    private fun pruneOldExports(dir: File) {
        val cutoff = System.currentTimeMillis() - STALE_CACHE_MILLIS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Pure OOXML (.xlsx) Generator — zero external dependencies
    // -------------------------------------------------------------------------
    private object ExcelWriter {
        fun write(
            outputStream: OutputStream,
            bike: Bike,
            records: List<ServiceRecord>,
            filterLabel: String?
        ) {
            val generatedDate = Formatters.date(System.currentTimeMillis())
            ZipOutputStream(outputStream).use { zip ->
                writeEntry(zip, "[Content_Types].xml", contentTypesXml())
                writeEntry(zip, "_rels/.rels", rootRelsXml())
                writeEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml())
                writeEntry(zip, "xl/workbook.xml", workbookXml())
                writeEntry(zip, "xl/styles.xml", stylesXml())
                writeEntry(
                    zip,
                    "xl/worksheets/sheet1.xml",
                    serviceHistorySheetXml(bike, records, filterLabel, generatedDate)
                )
                writeEntry(
                    zip,
                    "xl/worksheets/sheet2.xml",
                    sparePartsSheetXml(bike, records, generatedDate)
                )
            }
        }

        private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        private fun contentTypesXml(): String = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
            </Types>
        """.trimIndent()

        private fun rootRelsXml(): String = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
        """.trimIndent()

        private fun workbookRelsXml(): String = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
                <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
            </Relationships>
        """.trimIndent()

        private fun workbookXml(): String = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                <sheets>
                    <sheet name="Service History" sheetId="1" r:id="rId1"/>
                    <sheet name="Spare Parts" sheetId="2" r:id="rId2"/>
                </sheets>
            </workbook>
        """.trimIndent()

        // Style indices:
        // 0  default
        // 1  banner title (navy bg, white bold 14pt)
        // 2  banner subtitle (navy bg, white 9.5pt)
        // 3  metadata label (soft gray bg, navy bold, border)
        // 4  metadata value (white bg, border, wrap)
        // 5  table header center (navy bg, white bold, border, wrap)
        // 6  table header left (navy bg, white bold, border, wrap)
        // 7  table header right (navy bg, white bold, border, wrap)
        // 8  data text white (wrap)
        // 9  data text zebra (wrap)
        // 10 data center white
        // 11 data center zebra
        // 12 data km/int right white
        // 13 data km/int right zebra
        // 14 data currency white
        // 15 data currency zebra
        // 16 data total bold white
        // 17 data total bold zebra
        // 18 totals label (orange tint bg, navy bold, top thin + bottom double border)
        // 19 totals currency
        // 20 totals int center
        // 21 orange accent bar
        // 22 muted italic note
        // 23 metadata highlight currency
        // 24 metadata highlight int
        // 25 data int center white
        // 26 data int center zebra
        private fun stylesXml(): String = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <numFmts count="2">
                    <numFmt numFmtId="164" formatCode="&quot;₹&quot;#,##0.00"/>
                    <numFmt numFmtId="165" formatCode="#,##0"/>
                </numFmts>
                <fonts count="7">
                    <font><sz val="10"/><color rgb="FF1B1B1D"/><name val="Calibri"/></font>
                    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FF0F1E36"/><name val="Calibri"/></font>
                    <font><i/><sz val="9"/><color rgb="FF44474D"/><name val="Calibri"/></font>
                    <font><b/><sz val="10"/><color rgb="FF1B1B1D"/><name val="Calibri"/></font>
                    <font><sz val="9"/><color rgb="FFD7E3FF"/><name val="Calibri"/></font>
                </fonts>
                <fills count="8">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF0F1E36"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF5F3F5"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFEFEDF0"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFFEDE6"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFF97316"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFD7E3FF"/></patternFill></fill>
                </fills>
                <borders count="4">
                    <border><left/><right/><top/><bottom/><diagonal/></border>
                    <border>
                        <left style="thin"><color rgb="FFC5C6CE"/></left>
                        <right style="thin"><color rgb="FFC5C6CE"/></right>
                        <top style="thin"><color rgb="FFC5C6CE"/></top>
                        <bottom style="thin"><color rgb="FFC5C6CE"/></bottom>
                        <diagonal/>
                    </border>
                    <border>
                        <left style="thin"><color rgb="FFC5C6CE"/></left>
                        <right style="thin"><color rgb="FFC5C6CE"/></right>
                        <top style="thin"><color rgb="FF0F1E36"/></top>
                        <bottom style="double"><color rgb="FF0F1E36"/></bottom>
                        <diagonal/>
                    </border>
                    <border>
                        <left/><right/><top/>
                        <bottom style="thin"><color rgb="FF0F1E36"/></bottom>
                        <diagonal/>
                    </border>
                </borders>
                <cellStyleXfs count="1">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
                </cellStyleXfs>
                <cellXfs count="27">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="6" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="top" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="top" wrapText="1"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="164" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="164" fontId="5" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="164" fontId="5" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="top"/></xf>
                    <xf numFmtId="0" fontId="3" fillId="5" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="164" fontId="3" fillId="5" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="3" fillId="5" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="0" fontId="0" fillId="6" borderId="0" xfId="0" applyFill="1"/>
                    <xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
                    <xf numFmtId="164" fontId="3" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="3" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>
                    <xf numFmtId="165" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>
                </cellXfs>
                <cellStyles count="1">
                    <cellStyle name="Normal" xfId="0" builtinId="0"/>
                </cellStyles>
                <dxfs count="0"/>
                <tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>
            </styleSheet>
        """.trimIndent()

        private fun serviceHistorySheetXml(
            bike: Bike,
            records: List<ServiceRecord>,
            filterLabel: String?,
            generatedDate: String
        ): String {
            val colWidths = listOf(
                5.0,   // A: #
                14.0,  // B: Date
                14.0,  // C: Odometer (km)
                18.0,  // D: Service Type
                24.0,  // E: Service Center
                26.0,  // F: Address
                18.0,  // G: Engine Oil
                30.0,  // H: Repair Description
                32.0,  // I: Spare Parts Summary
                14.0,  // J: Parts Cost
                14.0,  // K: Labour
                13.0,  // L: Other
                15.0,  // M: Total
                10.0,  // N: Bills
                24.0   // O: Notes
            )
            val totalSpent = records.sumOf { it.totalAmount }
            val totalParts = records.sumOf { it.partsCost }
            val totalLabour = records.sumOf { it.labourCharges }
            val totalOther = records.sumOf { it.otherCharges }
            val totalBills = records.sumOf { it.billAttachments.size }

            val merges = mutableListOf<String>()
            val rows = StringBuilder()

            // Row 1: Title banner
            rows.append("""<row r="1" ht="28" customHeight="1">""")
            rows.append(stringCell("A1", "SERVICE BOOK — Service History Report", 1))
            for (c in 2..15) rows.append(emptyCell(colName(c) + "1", 1))
            rows.append("</row>")
            merges += "A1:O1"

            // Row 2: Subtitle
            rows.append("""<row r="2" ht="18" customHeight="1">""")
            rows.append(
                stringCell(
                    "A2",
                    "${bike.displayName}${if (bike.registrationNumber.isNotBlank()) " · ${bike.registrationNumber}" else ""}   |   Generated: $generatedDate",
                    2
                )
            )
            for (c in 2..15) rows.append(emptyCell(colName(c) + "2", 2))
            rows.append("</row>")
            merges += "A2:O2"

            // Row 3: Orange accent strip
            rows.append("""<row r="3" ht="5" customHeight="1">""")
            for (c in 1..15) rows.append(emptyCell(colName(c) + "3", 21))
            rows.append("</row>")
            merges += "A3:O3"

            // Row 4: Blank spacer
            rows.append("""<row r="4" ht="8" customHeight="1"/>""")

            // Row 5: Bike metadata row 1
            rows.append("""<row r="5" ht="20" customHeight="1">""")
            rows.append(stringCell("A5", "Bike", 3))
            rows.append(emptyCell("B5", 3))
            rows.append(stringCell("C5", bike.displayName, 4))
            for (c in 4..5) rows.append(emptyCell(colName(c) + "5", 4))
            rows.append(stringCell("F5", "Registration No.", 3))
            rows.append(stringCell("G5", bike.registrationNumber.ifBlank { "—" }, 4))
            rows.append(emptyCell("H5", 4))
            rows.append(stringCell("I5", "Current Odometer (km)", 3))
            rows.append(numberCell("J5", bike.currentKilometer.toDouble(), 24))
            rows.append(stringCell("K5", "Total Services", 3))
            rows.append(numberCell("L5", records.size.toDouble(), 24))
            rows.append(stringCell("M5", "Total Spent", 3))
            rows.append(numberCell("N5", totalSpent, 23))
            rows.append(emptyCell("O5", 23))
            rows.append("</row>")
            merges += "A5:B5"
            merges += "C5:E5"
            merges += "G5:H5"
            merges += "N5:O5"

            // Row 6: Bike metadata row 2
            rows.append("""<row r="6" ht="20" customHeight="1">""")
            rows.append(stringCell("A6", "Year", 3))
            rows.append(emptyCell("B6", 3))
            rows.append(stringCell("C6", bike.purchaseYear.toString(), 4))
            for (c in 4..5) rows.append(emptyCell(colName(c) + "6", 4))
            rows.append(stringCell("F6", "Engine / Chassis", 3))
            val ids = listOfNotNull(
                bike.engineNumber.takeIf { it.isNotBlank() }?.let { "Eng: $it" },
                bike.chassisNumber.takeIf { it.isNotBlank() }?.let { "Ch: $it" }
            ).joinToString(" · ").ifBlank { "—" }
            rows.append(stringCell("G6", ids, 4))
            rows.append(emptyCell("H6", 4))
            rows.append(stringCell("I6", "Report Scope", 3))
            rows.append(stringCell("J6", filterLabel ?: "All service records", 4))
            for (c in 11..15) rows.append(emptyCell(colName(c) + "6", 4))
            rows.append("</row>")
            merges += "A6:B6"
            merges += "C6:E6"
            merges += "G6:H6"
            merges += "J6:O6"

            // Row 7: Blank spacer
            rows.append("""<row r="7" ht="10" customHeight="1"/>""")

            // Row 8: Table Header
            val headerRowIndex = 8
            val headers = listOf(
                "#" to 5,
                "Date" to 5,
                "Odometer (km)" to 7,
                "Service Type" to 6,
                "Service Center" to 6,
                "Address" to 6,
                "Engine Oil" to 6,
                "Repair / Work Description" to 6,
                "Spare Parts Replaced" to 6,
                "Parts Cost (₹)" to 7,
                "Labour (₹)" to 7,
                "Other (₹)" to 7,
                "Total (₹)" to 7,
                "Bills" to 5,
                "Notes" to 6
            )
            rows.append("""<row r="$headerRowIndex" ht="26" customHeight="1">""")
            headers.forEachIndexed { idx, (label, style) ->
                rows.append(stringCell("${colName(idx + 1)}$headerRowIndex", label, style))
            }
            rows.append("</row>")

            var currentRow = headerRowIndex + 1
            val firstDataRow = currentRow

            if (records.isEmpty()) {
                rows.append("""<row r="$currentRow" ht="24" customHeight="1">""")
                rows.append(stringCell("A$currentRow", "No service records found for this selection.", 22))
                for (c in 2..15) rows.append(emptyCell("${colName(c)}$currentRow", 22))
                rows.append("</row>")
                merges += "A$currentRow:O$currentRow"
            } else {
                records.forEachIndexed { index, record ->
                    val r = currentRow
                    val zebra = index % 2 == 1
                    val textStyle = if (zebra) 9 else 8
                    val centerStyle = if (zebra) 11 else 10
                    val kmStyle = if (zebra) 13 else 12
                    val curStyle = if (zebra) 15 else 14
                    val totalStyle = if (zebra) 17 else 16
                    val intCenterStyle = if (zebra) 26 else 25

                    val oilText = listOf(record.engineOilBrand, record.engineOilGrade)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    val partsSummary = record.spareParts.joinToString("; ") { part ->
                        "${part.name} ×${part.quantity} (${Formatters.currency(part.lineTotal)})"
                    }
                    val maxLines = maxOf(
                        1,
                        estimateLines(record.repairDescription, 28),
                        estimateLines(partsSummary, 30),
                        estimateLines(record.serviceCenterAddress, 24),
                        estimateLines(record.notes, 22)
                    )
                    val rowHeight = (16 + (maxLines - 1) * 13).coerceIn(20, 120)

                    rows.append("""<row r="$r" ht="$rowHeight" customHeight="1">""")
                    rows.append(numberCell("A$r", (index + 1).toDouble(), intCenterStyle))
                    rows.append(stringCell("B$r", Formatters.date(record.serviceDateMillis), centerStyle))
                    rows.append(numberCell("C$r", record.kilometerReading.toDouble(), kmStyle))
                    rows.append(stringCell("D$r", ServiceType.fromString(record.serviceType).label, textStyle))
                    rows.append(stringCell("E$r", record.serviceCenterName.ifBlank { "Service Visit" }, textStyle))
                    rows.append(stringCell("F$r", record.serviceCenterAddress, textStyle))
                    rows.append(stringCell("G$r", oilText, textStyle))
                    rows.append(stringCell("H$r", record.repairDescription, textStyle))
                    rows.append(stringCell("I$r", partsSummary, textStyle))
                    rows.append(numberCell("J$r", record.partsCost, curStyle))
                    rows.append(numberCell("K$r", record.labourCharges, curStyle))
                    rows.append(numberCell("L$r", record.otherCharges, curStyle))

                    val sumParts = record.partsCost + record.labourCharges + record.otherCharges
                    if (abs(sumParts - record.totalAmount) < 0.01) {
                        rows.append(formulaCell("M$r", "SUM(J$r:L$r)", record.totalAmount, totalStyle))
                    } else {
                        rows.append(numberCell("M$r", record.totalAmount, totalStyle))
                    }
                    rows.append(numberCell("N$r", record.billAttachments.size.toDouble(), intCenterStyle))
                    rows.append(stringCell("O$r", record.notes, textStyle))
                    rows.append("</row>")
                    currentRow++
                }

                val lastDataRow = currentRow - 1
                // Totals row
                rows.append("""<row r="$currentRow" ht="24" customHeight="1">""")
                rows.append(stringCell("A$currentRow", "GRAND TOTAL (${records.size} ${if (records.size == 1) "visit" else "visits"})", 18))
                for (c in 2..9) rows.append(emptyCell("${colName(c)}$currentRow", 18))
                rows.append(formulaCell("J$currentRow", "SUM(J$firstDataRow:J$lastDataRow)", totalParts, 19))
                rows.append(formulaCell("K$currentRow", "SUM(K$firstDataRow:K$lastDataRow)", totalLabour, 19))
                rows.append(formulaCell("L$currentRow", "SUM(L$firstDataRow:L$lastDataRow)", totalOther, 19))
                rows.append(formulaCell("M$currentRow", "SUM(M$firstDataRow:M$lastDataRow)", totalSpent, 19))
                rows.append(formulaCell("N$currentRow", "SUM(N$firstDataRow:N$lastDataRow)", totalBills.toDouble(), 20))
                rows.append(emptyCell("O$currentRow", 18))
                rows.append("</row>")
                merges += "A$currentRow:I$currentRow"

                val autoFilter = """<autoFilter ref="A$headerRowIndex:O$lastDataRow"/>"""
                return buildWorksheetXml(
                    colWidths = colWidths,
                    freezeBelowRow = headerRowIndex,
                    sheetData = rows.toString(),
                    merges = merges,
                    autoFilter = autoFilter
                )
            }

            return buildWorksheetXml(
                colWidths = colWidths,
                freezeBelowRow = headerRowIndex,
                sheetData = rows.toString(),
                merges = merges,
                autoFilter = ""
            )
        }

        private fun sparePartsSheetXml(
            bike: Bike,
            records: List<ServiceRecord>,
            generatedDate: String
        ): String {
            val colWidths = listOf(
                5.0,   // A: #
                14.0,  // B: Date
                14.0,  // C: Odometer (km)
                18.0,  // D: Service Type
                24.0,  // E: Service Center
                30.0,  // F: Part Name
                9.0,   // G: Qty
                15.0,  // H: Unit Price
                16.0   // I: Line Total
            )

            data class PartRow(
                val date: Long,
                val km: Long,
                val type: String,
                val center: String,
                val partName: String,
                val qty: Int,
                val unitPrice: Double,
                val lineTotal: Double
            )

            val partRows = records.flatMap { record ->
                record.spareParts.map { part ->
                    PartRow(
                        date = record.serviceDateMillis,
                        km = record.kilometerReading,
                        type = ServiceType.fromString(record.serviceType).label,
                        center = record.serviceCenterName.ifBlank { "Service Visit" },
                        partName = part.name,
                        qty = part.quantity,
                        unitPrice = part.unitPrice,
                        lineTotal = part.lineTotal
                    )
                }
            }

            val merges = mutableListOf<String>()
            val rows = StringBuilder()

            rows.append("""<row r="1" ht="28" customHeight="1">""")
            rows.append(stringCell("A1", "SERVICE BOOK — Spare Parts Replaced", 1))
            for (c in 2..9) rows.append(emptyCell("${colName(c)}1", 1))
            rows.append("</row>")
            merges += "A1:I1"

            rows.append("""<row r="2" ht="18" customHeight="1">""")
            rows.append(stringCell("A2", "${bike.displayName}   |   Generated: $generatedDate", 2))
            for (c in 2..9) rows.append(emptyCell("${colName(c)}2", 2))
            rows.append("</row>")
            merges += "A2:I2"

            rows.append("""<row r="3" ht="5" customHeight="1">""")
            for (c in 1..9) rows.append(emptyCell("${colName(c)}3", 21))
            rows.append("</row>")
            merges += "A3:I3"

            rows.append("""<row r="4" ht="8" customHeight="1"/>""")

            val headerRowIndex = 5
            val headers = listOf(
                "#" to 5,
                "Date" to 5,
                "Odometer (km)" to 7,
                "Service Type" to 6,
                "Service Center" to 6,
                "Spare Part Name" to 6,
                "Qty" to 5,
                "Unit Price (₹)" to 7,
                "Line Total (₹)" to 7
            )
            rows.append("""<row r="$headerRowIndex" ht="24" customHeight="1">""")
            headers.forEachIndexed { idx, (label, style) ->
                rows.append(stringCell("${colName(idx + 1)}$headerRowIndex", label, style))
            }
            rows.append("</row>")

            var currentRow = headerRowIndex + 1
            val firstDataRow = currentRow

            if (partRows.isEmpty()) {
                rows.append("""<row r="$currentRow" ht="24" customHeight="1">""")
                rows.append(stringCell("A$currentRow", "No spare parts recorded in these service visits.", 22))
                for (c in 2..9) rows.append(emptyCell("${colName(c)}$currentRow", 22))
                rows.append("</row>")
                merges += "A$currentRow:I$currentRow"
                return buildWorksheetXml(
                    colWidths = colWidths,
                    freezeBelowRow = headerRowIndex,
                    sheetData = rows.toString(),
                    merges = merges,
                    autoFilter = ""
                )
            }

            partRows.forEachIndexed { index, item ->
                val r = currentRow
                val zebra = index % 2 == 1
                val textStyle = if (zebra) 9 else 8
                val centerStyle = if (zebra) 11 else 10
                val kmStyle = if (zebra) 13 else 12
                val curStyle = if (zebra) 15 else 14
                val totalStyle = if (zebra) 17 else 16
                val intCenterStyle = if (zebra) 26 else 25

                rows.append("""<row r="$r" ht="20" customHeight="1">""")
                rows.append(numberCell("A$r", (index + 1).toDouble(), intCenterStyle))
                rows.append(stringCell("B$r", Formatters.date(item.date), centerStyle))
                rows.append(numberCell("C$r", item.km.toDouble(), kmStyle))
                rows.append(stringCell("D$r", item.type, textStyle))
                rows.append(stringCell("E$r", item.center, textStyle))
                rows.append(stringCell("F$r", item.partName, textStyle))
                rows.append(numberCell("G$r", item.qty.toDouble(), intCenterStyle))
                rows.append(numberCell("H$r", item.unitPrice, curStyle))
                rows.append(formulaCell("I$r", "G$r*H$r", item.lineTotal, totalStyle))
                rows.append("</row>")
                currentRow++
            }

            val lastDataRow = currentRow - 1
            val totalQty = partRows.sumOf { it.qty }
            val totalPartsValue = partRows.sumOf { it.lineTotal }
            rows.append("""<row r="$currentRow" ht="24" customHeight="1">""")
            rows.append(stringCell("A$currentRow", "TOTAL SPARE PARTS (${partRows.size} ${if (partRows.size == 1) "item" else "items"})", 18))
            for (c in 2..6) rows.append(emptyCell("${colName(c)}$currentRow", 18))
            rows.append(formulaCell("G$currentRow", "SUM(G$firstDataRow:G$lastDataRow)", totalQty.toDouble(), 20))
            rows.append(emptyCell("H$currentRow", 18))
            rows.append(formulaCell("I$currentRow", "SUM(I$firstDataRow:I$lastDataRow)", totalPartsValue, 19))
            rows.append("</row>")
            merges += "A$currentRow:F$currentRow"

            return buildWorksheetXml(
                colWidths = colWidths,
                freezeBelowRow = headerRowIndex,
                sheetData = rows.toString(),
                merges = merges,
                autoFilter = """<autoFilter ref="A$headerRowIndex:I$lastDataRow"/>"""
            )
        }

        private fun buildWorksheetXml(
            colWidths: List<Double>,
            freezeBelowRow: Int,
            sheetData: String,
            merges: List<String>,
            autoFilter: String
        ): String = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
            append("""<sheetViews><sheetView workbookViewId="0">""")
            append("""<pane ySplit="$freezeBelowRow" topLeftCell="A${freezeBelowRow + 1}" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="18"/>""")
            append("<cols>")
            colWidths.forEachIndexed { idx, width ->
                append("""<col min="${idx + 1}" max="${idx + 1}" width="${String.format(Locale.US, "%.1f", width)}" customWidth="1"/>""")
            }
            append("</cols>")
            append("<sheetData>")
            append(sheetData)
            append("</sheetData>")
            if (autoFilter.isNotBlank()) append(autoFilter)
            if (merges.isNotEmpty()) {
                append("""<mergeCells count="${merges.size}">""")
                merges.forEach { ref -> append("""<mergeCell ref="$ref"/>""") }
                append("</mergeCells>")
            }
            append("""<pageMargins left="0.4" right="0.4" top="0.5" bottom="0.5" header="0.3" footer="0.3"/>""")
            append("""<pageSetup orientation="landscape" paperSize="9" fitToWidth="1" fitToHeight="0"/>""")
            append("</worksheet>")
        }

        private fun stringCell(ref: String, value: String, style: Int): String {
            val escaped = escapeXml(value)
            return """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">$escaped</t></is></c>"""
        }

        private fun numberCell(ref: String, value: Double, style: Int): String {
            return """<c r="$ref" s="$style"><v>${formatRawNumber(value)}</v></c>"""
        }

        private fun formulaCell(ref: String, formula: String, cachedValue: Double, style: Int): String {
            return """<c r="$ref" s="$style"><f>$formula</f><v>${formatRawNumber(cachedValue)}</v></c>"""
        }

        private fun emptyCell(ref: String, style: Int): String {
            return """<c r="$ref" s="$style"/>"""
        }

        private fun formatRawNumber(value: Double): String {
            return if (value == value.toLong().toDouble()) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", value)
            }
        }

        private fun escapeXml(input: String): String {
            val sb = StringBuilder(input.length + 16)
            for (ch in input) {
                when {
                    ch == '&' -> sb.append("&amp;")
                    ch == '<' -> sb.append("&lt;")
                    ch == '>' -> sb.append("&gt;")
                    ch == '"' -> sb.append("&quot;")
                    ch == '\'' -> sb.append("&apos;")
                    ch.code in 0x00..0x08 || ch.code in 0x0B..0x0C || ch.code in 0x0E..0x1F -> Unit
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun estimateLines(text: String, charsPerLine: Int): Int {
            if (text.isBlank()) return 1
            return text.split('\n').sumOf { line ->
                max(1, (line.length + charsPerLine - 1) / charsPerLine)
            }
        }

        private fun colName(oneBasedIndex: Int): String {
            var n = oneBasedIndex
            val sb = StringBuilder()
            while (n > 0) {
                val rem = (n - 1) % 26
                sb.append(('A'.code + rem).toChar())
                n = (n - 1) / 26
            }
            return sb.reverse().toString()
        }
    }

    // -------------------------------------------------------------------------
    // Native Android PdfDocument Generator (A4 Portrait: 595 x 842 pt)
    // -------------------------------------------------------------------------
    private object PdfReportWriter {
        private const val PAGE_WIDTH = 595
        private const val PAGE_HEIGHT = 842
        private const val MARGIN_X = 28f
        private const val CONTENT_WIDTH = PAGE_WIDTH - 2f * MARGIN_X // 539f
        private const val BODY_TOP_CONTINUATION = 46f
        private const val BODY_BOTTOM = 794f
        private const val FOOTER_LINE_Y = 806f
        private const val FOOTER_TEXT_Y = 822f

        // App palette
        private val COLOR_NAVY = Color.parseColor("#0F1E36")
        private val COLOR_NAVY_DARK = Color.parseColor("#0C1B33")
        private val COLOR_ORANGE = Color.parseColor("#F97316")
        private val COLOR_BURNT_ORANGE = Color.parseColor("#C45600")
        private val COLOR_ORANGE_BG = Color.parseColor("#FFEDE6")
        private val COLOR_BLUE_BG = Color.parseColor("#D7E3FF")
        private val COLOR_TERTIARY = Color.parseColor("#394761")
        private val COLOR_SURFACE = Color.parseColor("#F5F3F5")
        private val COLOR_SURFACE_ALT = Color.parseColor("#EFEDF0")
        private val COLOR_CARD_BG = Color.parseColor("#FBF8FB")
        private val COLOR_BORDER = Color.parseColor("#C5C6CE")
        private val COLOR_TEXT = Color.parseColor("#1B1B1D")
        private val COLOR_MUTED = Color.parseColor("#44474D")
        private val COLOR_WHITE = Color.WHITE

        private fun paintFill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        private fun paintStroke(color: Int, strokeWidth: Float = 0.7f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }

        private fun textPaint(
            size: Float,
            color: Int = COLOR_TEXT,
            bold: Boolean = false,
            italic: Boolean = false,
            align: Paint.Align = Paint.Align.LEFT
        ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = size
            this.color = color
            this.textAlign = align
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            typeface = Typeface.create(Typeface.SANS_SERIF, style)
        }

        fun write(
            outputStream: OutputStream,
            bike: Bike,
            records: List<ServiceRecord>,
            filterLabel: String?
        ) {
            val generatedDate = Formatters.date(System.currentTimeMillis())
            val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
            var currentPageOps = mutableListOf<(Canvas) -> Unit>()
            pages += currentPageOps
            var y = 0f

            fun newPage() {
                currentPageOps = mutableListOf()
                pages += currentPageOps
                val bikeTitle = bike.displayName
                currentPageOps += { canvas ->
                    canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 32f, paintFill(COLOR_NAVY))
                    canvas.drawRect(0f, 30f, PAGE_WIDTH.toFloat(), 32.5f, paintFill(COLOR_ORANGE))
                    canvas.drawText(
                        "SERVICE BOOK  ·  $bikeTitle",
                        MARGIN_X,
                        20f,
                        textPaint(9f, COLOR_WHITE, bold = true)
                    )
                    canvas.drawText(
                        "Service History Report",
                        PAGE_WIDTH - MARGIN_X,
                        20f,
                        textPaint(8.5f, COLOR_BLUE_BG, align = Paint.Align.RIGHT)
                    )
                }
                y = BODY_TOP_CONTINUATION
            }

            fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
                if (y + neededHeight > BODY_BOTTOM) {
                    newPage()
                    onNewPage?.invoke()
                }
            }

            // ---- Page 1 Hero Header ----
            currentPageOps += { canvas ->
                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 74f, paintFill(COLOR_NAVY))
                canvas.drawRect(0f, 70f, PAGE_WIDTH.toFloat(), 74f, paintFill(COLOR_ORANGE))
                canvas.drawText(
                    "SERVICE BOOK",
                    MARGIN_X,
                    33f,
                    textPaint(19f, COLOR_WHITE, bold = true)
                )
                canvas.drawText(
                    "Motorcycle Service History Report",
                    MARGIN_X,
                    51f,
                    textPaint(9.5f, COLOR_BLUE_BG)
                )
                canvas.drawText(
                    "Generated: $generatedDate",
                    PAGE_WIDTH - MARGIN_X,
                    32f,
                    textPaint(8.5f, COLOR_BLUE_BG, align = Paint.Align.RIGHT)
                )
                if (bike.registrationNumber.isNotBlank()) {
                    canvas.drawText(
                        bike.registrationNumber,
                        PAGE_WIDTH - MARGIN_X,
                        51f,
                        textPaint(11f, COLOR_WHITE, bold = true, align = Paint.Align.RIGHT)
                    )
                }
            }
            y = 88f

            // ---- Bike Details Card ----
            val bikeCardHeight = if (bike.engineNumber.isNotBlank() || bike.chassisNumber.isNotBlank()) 64f else 44f
            val bikeCardTop = y
            currentPageOps += { canvas ->
                val rect = RectF(MARGIN_X, bikeCardTop, MARGIN_X + CONTENT_WIDTH, bikeCardTop + bikeCardHeight)
                canvas.drawRoundRect(rect, 8f, 8f, paintFill(COLOR_CARD_BG))
                canvas.drawRoundRect(rect, 8f, 8f, paintStroke(COLOR_BORDER, 0.7f))

                val col1X = MARGIN_X + 12f
                val col2X = MARGIN_X + 200f
                val col3X = MARGIN_X + 370f

                drawMetaPair(canvas, col1X, bikeCardTop + 16f, "MOTORCYCLE", bike.displayName, 178f)
                drawMetaPair(canvas, col2X, bikeCardTop + 16f, "REGISTRATION", bike.registrationNumber.ifBlank { "—" }, 155f)
                drawMetaPair(canvas, col3X, bikeCardTop + 16f, "CURRENT ODOMETER", Formatters.km(bike.currentKilometer), 155f)

                if (bikeCardHeight > 50f) {
                    drawMetaPair(canvas, col1X, bikeCardTop + 42f, "PURCHASE YEAR", bike.purchaseYear.toString(), 178f)
                    drawMetaPair(canvas, col2X, bikeCardTop + 42f, "ENGINE NO.", bike.engineNumber.ifBlank { "—" }, 155f)
                    drawMetaPair(canvas, col3X, bikeCardTop + 42f, "CHASSIS NO.", bike.chassisNumber.ifBlank { "—" }, 155f)
                }
            }
            y += bikeCardHeight + 10f

            // ---- Optional Filter Scope Banner ----
            if (!filterLabel.isNullOrBlank()) {
                val filterLayout = buildStaticLayout(filterLabel, textPaint(8f, COLOR_BURNT_ORANGE, bold = true), CONTENT_WIDTH - 20f)
                val bannerH = max(22f, filterLayout.height + 10f)
                val bannerTop = y
                currentPageOps += { canvas ->
                    val rect = RectF(MARGIN_X, bannerTop, MARGIN_X + CONTENT_WIDTH, bannerTop + bannerH)
                    canvas.drawRoundRect(rect, 6f, 6f, paintFill(COLOR_ORANGE_BG))
                    canvas.save()
                    canvas.translate(MARGIN_X + 10f, bannerTop + 5f)
                    filterLayout.draw(canvas)
                    canvas.restore()
                }
                y += bannerH + 10f
            }

            // ---- Summary KPI Strip ----
            val totalSpent = records.sumOf { it.totalAmount }
            val avgCost = if (records.isNotEmpty()) totalSpent / records.size else 0.0
            val totalParts = records.sumOf { it.partsCost }
            val totalLabour = records.sumOf { it.labourCharges }
            val totalOther = records.sumOf { it.otherCharges }
            val totalBills = records.sumOf { it.billAttachments.size }

            val kpiTop = y
            val kpiGap = 8f
            val kpiWidth = (CONTENT_WIDTH - kpiGap * 3) / 4f
            val kpiHeight = 46f
            currentPageOps += { canvas ->
                val items = listOf(
                    Triple("TOTAL VISITS", records.size.toString(), COLOR_NAVY),
                    Triple("TOTAL SPENT", Formatters.currency(totalSpent), COLOR_BURNT_ORANGE),
                    Triple("AVG PER VISIT", Formatters.currency(avgCost), COLOR_NAVY),
                    Triple("BILLS ATTACHED", totalBills.toString(), COLOR_TERTIARY)
                )
                items.forEachIndexed { idx, (label, value, accentColor) ->
                    val left = MARGIN_X + idx * (kpiWidth + kpiGap)
                    val rect = RectF(left, kpiTop, left + kpiWidth, kpiTop + kpiHeight)
                    canvas.drawRoundRect(rect, 7f, 7f, paintFill(COLOR_SURFACE))
                    canvas.drawRoundRect(rect, 7f, 7f, paintStroke(COLOR_BORDER, 0.5f))
                    canvas.drawText(label, left + 10f, kpiTop + 16f, textPaint(7f, COLOR_MUTED, bold = true))
                    canvas.drawText(value, left + 10f, kpiTop + 36f, textPaint(13f, accentColor, bold = true))
                }
            }
            y += kpiHeight + 10f

            // ---- Cost Breakdown Bar ----
            if (totalSpent > 0.0) {
                val barTop = y
                currentPageOps += { canvas ->
                    canvas.drawText(
                        "COST BREAKDOWN",
                        MARGIN_X,
                        barTop + 9f,
                        textPaint(7.5f, COLOR_MUTED, bold = true)
                    )
                    val barY = barTop + 14f
                    val barH = 10f
                    canvas.drawRoundRect(
                        RectF(MARGIN_X, barY, MARGIN_X + CONTENT_WIDTH, barY + barH),
                        5f, 5f, paintFill(COLOR_SURFACE_ALT)
                    )
                    var cursorX = MARGIN_X
                    val segments = listOf(
                        totalParts to COLOR_NAVY,
                        totalLabour to COLOR_ORANGE,
                        totalOther to COLOR_TERTIARY
                    ).filter { it.first > 0.0 }
                    segments.forEach { (amount, color) ->
                        val segW = (amount / totalSpent).toFloat() * CONTENT_WIDTH
                        canvas.drawRect(cursorX, barY, cursorX + segW, barY + barH, paintFill(color))
                        cursorX += segW
                    }
                    val partsPct = (totalParts / totalSpent * 100).roundToInt()
                    val labourPct = (totalLabour / totalSpent * 100).roundToInt()
                    val otherPct = (totalOther / totalSpent * 100).roundToInt()
                    val legendY = barY + 22f
                    var lx = MARGIN_X
                    lx = drawLegendDot(canvas, lx, legendY, COLOR_NAVY, "Parts: $partsPct% (${Formatters.currency(totalParts)})")
                    lx = drawLegendDot(canvas, lx + 16f, legendY, COLOR_ORANGE, "Labour: $labourPct% (${Formatters.currency(totalLabour)})")
                    if (totalOther > 0.0) {
                        drawLegendDot(canvas, lx + 16f, legendY, COLOR_TERTIARY, "Other: $otherPct% (${Formatters.currency(totalOther)})")
                    }
                }
                y += 44f
            }

            // ---- Empty State ----
            if (records.isEmpty()) {
                val emptyTop = y + 12f
                currentPageOps += { canvas ->
                    val rect = RectF(MARGIN_X, emptyTop, MARGIN_X + CONTENT_WIDTH, emptyTop + 56f)
                    canvas.drawRoundRect(rect, 8f, 8f, paintFill(COLOR_SURFACE))
                    canvas.drawText(
                        "No service records match the selected export criteria.",
                        MARGIN_X + CONTENT_WIDTH / 2f,
                        emptyTop + 32f,
                        textPaint(10f, COLOR_MUTED, align = Paint.Align.CENTER)
                    )
                }
            } else {
                // ---- Section 1: Summary Table ----
                val colWidths = floatArrayOf(66f, 58f, 76f, 137f, 50f, 50f, 44f, 58f) // sum = 539f
                val colAligns = arrayOf(
                    Paint.Align.LEFT, Paint.Align.RIGHT, Paint.Align.LEFT, Paint.Align.LEFT,
                    Paint.Align.RIGHT, Paint.Align.RIGHT, Paint.Align.RIGHT, Paint.Align.RIGHT
                )
                val headers = arrayOf("Date", "Odometer", "Type", "Service Center", "Parts", "Labour", "Other", "Total")

                fun drawSectionTitle(title: String) {
                    val top = y
                    currentPageOps += { canvas ->
                        canvas.drawText(title, MARGIN_X, top + 11f, textPaint(10.5f, COLOR_NAVY, bold = true))
                        canvas.drawLine(MARGIN_X, top + 16f, MARGIN_X + CONTENT_WIDTH, top + 16f, paintStroke(COLOR_ORANGE, 1.4f))
                    }
                    y += 22f
                }

                fun drawSummaryHeader() {
                    val rowTop = y
                    val rowH = 20f
                    currentPageOps += { canvas ->
                        canvas.drawRect(MARGIN_X, rowTop, MARGIN_X + CONTENT_WIDTH, rowTop + rowH, paintFill(COLOR_NAVY))
                        var cx = MARGIN_X
                        headers.forEachIndexed { idx, label ->
                            val w = colWidths[idx]
                            val tx = if (colAligns[idx] == Paint.Align.RIGHT) cx + w - 5f else cx + 5f
                            canvas.drawText(label, tx, rowTop + 13.5f, textPaint(7.8f, COLOR_WHITE, bold = true, align = colAligns[idx]))
                            cx += w
                        }
                    }
                    y += rowH
                }

                ensureSpace(64f)
                drawSectionTitle("Service History Overview")
                drawSummaryHeader()

                records.forEachIndexed { index, record ->
                    val centerName = ellipsizeToWidth(
                        record.serviceCenterName.ifBlank { "Service Visit" },
                        textPaint(7.8f, COLOR_TEXT),
                        colWidths[3] - 10f
                    )
                    val typeLabel = ellipsizeToWidth(
                        ServiceType.fromString(record.serviceType).label,
                        textPaint(7.5f, COLOR_MUTED),
                        colWidths[2] - 10f
                    )
                    val rowH = 19f
                    ensureSpace(rowH, onNewPage = { drawSummaryHeader() })
                    val rowTop = y
                    val bg = if (index % 2 == 1) COLOR_SURFACE else COLOR_WHITE
                    val cells = arrayOf(
                        Formatters.date(record.serviceDateMillis),
                        Formatters.km(record.kilometerReading),
                        typeLabel,
                        centerName,
                        Formatters.currency(record.partsCost),
                        Formatters.currency(record.labourCharges),
                        Formatters.currency(record.otherCharges),
                        Formatters.currency(record.totalAmount)
                    )
                    currentPageOps += { canvas ->
                        canvas.drawRect(MARGIN_X, rowTop, MARGIN_X + CONTENT_WIDTH, rowTop + rowH, paintFill(bg))
                        canvas.drawLine(MARGIN_X, rowTop + rowH, MARGIN_X + CONTENT_WIDTH, rowTop + rowH, paintStroke(COLOR_BORDER, 0.45f))
                        var cx = MARGIN_X
                        cells.forEachIndexed { idx, value ->
                            val w = colWidths[idx]
                            val tx = if (colAligns[idx] == Paint.Align.RIGHT) cx + w - 5f else cx + 5f
                            val isTotal = idx == 7
                            canvas.drawText(
                                value,
                                tx,
                                rowTop + 12.5f,
                                textPaint(
                                    size = 7.8f,
                                    color = if (isTotal) COLOR_NAVY_DARK else COLOR_TEXT,
                                    bold = isTotal,
                                    align = colAligns[idx]
                                )
                            )
                            cx += w
                        }
                    }
                    y += rowH
                }

                // Grand total row
                ensureSpace(24f, onNewPage = { drawSummaryHeader() })
                val totalTop = y
                val totalH = 22f
                currentPageOps += { canvas ->
                    canvas.drawRect(MARGIN_X, totalTop, MARGIN_X + CONTENT_WIDTH, totalTop + totalH, paintFill(COLOR_ORANGE_BG))
                    canvas.drawLine(MARGIN_X, totalTop, MARGIN_X + CONTENT_WIDTH, totalTop, paintStroke(COLOR_NAVY, 0.9f))
                    canvas.drawLine(MARGIN_X, totalTop + totalH, MARGIN_X + CONTENT_WIDTH, totalTop + totalH, paintStroke(COLOR_NAVY, 1.2f))
                    canvas.drawText(
                        "GRAND TOTAL (${records.size} ${if (records.size == 1) "visit" else "visits"})",
                        MARGIN_X + 6f,
                        totalTop + 14.5f,
                        textPaint(8.2f, COLOR_NAVY, bold = true)
                    )
                    var cx = MARGIN_X + colWidths[0] + colWidths[1] + colWidths[2] + colWidths[3]
                    val totals = arrayOf(
                        Formatters.currency(totalParts),
                        Formatters.currency(totalLabour),
                        Formatters.currency(totalOther),
                        Formatters.currency(totalSpent)
                    )
                    totals.forEachIndexed { idx, value ->
                        val w = colWidths[4 + idx]
                        canvas.drawText(
                            value,
                            cx + w - 5f,
                            totalTop + 14.5f,
                            textPaint(8.2f, COLOR_NAVY, bold = true, align = Paint.Align.RIGHT)
                        )
                        cx += w
                    }
                }
                y += totalH + 18f

                // ---- Section 2: Detailed Service Log ----
                ensureSpace(58f)
                drawSectionTitle("Detailed Service Log")

                records.forEachIndexed { index, record ->
                    val innerWidth = CONTENT_WIDTH - 20f
                    val centerLine = buildString {
                        append(record.serviceCenterName.ifBlank { "Service Visit" })
                        if (record.serviceCenterAddress.isNotBlank()) {
                            append("  ·  ")
                            append(record.serviceCenterAddress)
                        }
                    }
                    val centerLayout = buildStaticLayout(centerLine, textPaint(8.5f, COLOR_TEXT, bold = true), innerWidth)

                    val oilText = listOf(record.engineOilBrand, record.engineOilGrade)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    val oilLayout = if (oilText.isNotBlank()) {
                        buildStaticLayout("Engine Oil: $oilText", textPaint(8f, COLOR_MUTED), innerWidth)
                    } else null

                    val descLayout = if (record.repairDescription.isNotBlank()) {
                        buildStaticLayout(record.repairDescription, textPaint(8f, COLOR_TEXT), innerWidth)
                    } else null

                    val notesLayout = if (record.notes.isNotBlank()) {
                        buildStaticLayout("Notes: ${record.notes}", textPaint(7.6f, COLOR_MUTED, italic = true), innerWidth)
                    } else null

                    val partsHeight = if (record.spareParts.isNotEmpty()) {
                        16f + record.spareParts.size * 13.5f + 4f
                    } else 0f

                    var cardH = 22f // header bar
                    cardH += 6f + centerLayout.height
                    oilLayout?.let { cardH += 3f + it.height }
                    descLayout?.let { cardH += 4f + it.height }
                    if (partsHeight > 0f) cardH += 6f + partsHeight
                    notesLayout?.let { cardH += 4f + it.height }
                    cardH += 22f // bottom cost line + padding

                    if (cardH <= BODY_BOTTOM - BODY_TOP_CONTINUATION) {
                        ensureSpace(cardH + 8f)
                    } else {
                        // Very tall card — start cleanly at top of a new page if we're far down
                        if (y > BODY_TOP_CONTINUATION + 120f) newPage()
                    }

                    val cardTop = y
                    val numLabel = "#${index + 1}  ·  ${Formatters.date(record.serviceDateMillis)}  ·  ${Formatters.km(record.kilometerReading)}  ·  ${ServiceType.fromString(record.serviceType).label}"
                    val totalLabel = Formatters.currency(record.totalAmount)
                    val footerLine = "Parts: ${Formatters.currency(record.partsCost)}  ·  Labour: ${Formatters.currency(record.labourCharges)}  ·  Other: ${Formatters.currency(record.otherCharges)}  ·  Bills: ${record.billAttachments.size}"

                    currentPageOps += { canvas ->
                        val rect = RectF(MARGIN_X, cardTop, MARGIN_X + CONTENT_WIDTH, cardTop + cardH)
                        canvas.drawRoundRect(rect, 6f, 6f, paintFill(COLOR_WHITE))
                        canvas.drawRoundRect(rect, 6f, 6f, paintStroke(COLOR_BORDER, 0.7f))

                        // Card header strip
                        val hdrRect = RectF(MARGIN_X, cardTop, MARGIN_X + CONTENT_WIDTH, cardTop + 21f)
                        canvas.drawRoundRect(hdrRect, 6f, 6f, paintFill(COLOR_NAVY))
                        canvas.drawRect(MARGIN_X, cardTop + 14f, MARGIN_X + CONTENT_WIDTH, cardTop + 21f, paintFill(COLOR_NAVY))
                        canvas.drawText(
                            numLabel,
                            MARGIN_X + 10f,
                            cardTop + 14f,
                            textPaint(8.2f, COLOR_WHITE, bold = true)
                        )
                        canvas.drawText(
                            totalLabel,
                            MARGIN_X + CONTENT_WIDTH - 10f,
                            cardTop + 14f,
                            textPaint(8.8f, COLOR_ORANGE, bold = true, align = Paint.Align.RIGHT)
                        )

                        var cy = cardTop + 27f
                        canvas.save()
                        canvas.translate(MARGIN_X + 10f, cy)
                        centerLayout.draw(canvas)
                        canvas.restore()
                        cy += centerLayout.height

                        oilLayout?.let { layout ->
                            cy += 3f
                            canvas.save()
                            canvas.translate(MARGIN_X + 10f, cy)
                            layout.draw(canvas)
                            canvas.restore()
                            cy += layout.height
                        }

                        descLayout?.let { layout ->
                            cy += 4f
                            canvas.save()
                            canvas.translate(MARGIN_X + 10f, cy)
                            layout.draw(canvas)
                            canvas.restore()
                            cy += layout.height
                        }

                        if (record.spareParts.isNotEmpty()) {
                            cy += 6f
                            val pTop = cy
                            val pBoxH = 15f + record.spareParts.size * 13.5f
                            canvas.drawRoundRect(
                                RectF(MARGIN_X + 10f, pTop, MARGIN_X + CONTENT_WIDTH - 10f, pTop + pBoxH),
                                4f, 4f, paintFill(COLOR_SURFACE)
                            )
                            canvas.drawText(
                                "SPARE PARTS REPLACED",
                                MARGIN_X + 16f,
                                pTop + 10.5f,
                                textPaint(6.8f, COLOR_MUTED, bold = true)
                            )
                            canvas.drawText(
                                "QTY × UNIT",
                                MARGIN_X + CONTENT_WIDTH - 96f,
                                pTop + 10.5f,
                                textPaint(6.8f, COLOR_MUTED, bold = true, align = Paint.Align.RIGHT)
                            )
                            canvas.drawText(
                                "AMOUNT",
                                MARGIN_X + CONTENT_WIDTH - 16f,
                                pTop + 10.5f,
                                textPaint(6.8f, COLOR_MUTED, bold = true, align = Paint.Align.RIGHT)
                            )
                            var py = pTop + 24f
                            record.spareParts.forEach { part ->
                                val cleanName = ellipsizeToWidth(
                                    part.name,
                                    textPaint(7.5f, COLOR_TEXT),
                                    innerWidth - 160f
                                )
                                canvas.drawText(cleanName, MARGIN_X + 16f, py, textPaint(7.5f, COLOR_TEXT))
                                canvas.drawText(
                                    "${part.quantity} × ${Formatters.currency(part.unitPrice)}",
                                    MARGIN_X + CONTENT_WIDTH - 96f,
                                    py,
                                    textPaint(7.4f, COLOR_MUTED, align = Paint.Align.RIGHT)
                                )
                                canvas.drawText(
                                    Formatters.currency(part.lineTotal),
                                    MARGIN_X + CONTENT_WIDTH - 16f,
                                    py,
                                    textPaint(7.5f, COLOR_NAVY, bold = true, align = Paint.Align.RIGHT)
                                )
                                py += 13.5f
                            }
                            cy = pTop + pBoxH + 2f
                        }

                        notesLayout?.let { layout ->
                            cy += 4f
                            canvas.save()
                            canvas.translate(MARGIN_X + 10f, cy)
                            layout.draw(canvas)
                            canvas.restore()
                            cy += layout.height
                        }

                        val divY = cardTop + cardH - 17f
                        canvas.drawLine(MARGIN_X + 10f, divY, MARGIN_X + CONTENT_WIDTH - 10f, divY, paintStroke(COLOR_SURFACE_ALT, 0.8f))
                        canvas.drawText(footerLine, MARGIN_X + 10f, cardTop + cardH - 6f, textPaint(7.4f, COLOR_MUTED))
                    }
                    y += cardH + 8f
                }
            }

            // ---- Render all pages with exact Page X of Y footer ----
            val totalPages = pages.size
            val document = PdfDocument()
            try {
                pages.forEachIndexed { pageIndex, ops ->
                    val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                    val page = document.startPage(pageInfo)
                    val canvas = page.canvas
                    ops.forEach { it(canvas) }
                    canvas.drawLine(MARGIN_X, FOOTER_LINE_Y, PAGE_WIDTH - MARGIN_X, FOOTER_LINE_Y, paintStroke(COLOR_BORDER, 0.6f))
                    canvas.drawText(
                        "Generated by SERVICE BOOK  ·  ${bike.displayName}",
                        MARGIN_X,
                        FOOTER_TEXT_Y,
                        textPaint(7.5f, COLOR_MUTED)
                    )
                    canvas.drawText(
                        "Page ${pageIndex + 1} of $totalPages",
                        PAGE_WIDTH - MARGIN_X,
                        FOOTER_TEXT_Y,
                        textPaint(7.5f, COLOR_MUTED, bold = true, align = Paint.Align.RIGHT)
                    )
                    document.finishPage(page)
                }
                document.writeTo(outputStream)
            } finally {
                document.close()
            }
        }

        private fun drawMetaPair(
            canvas: Canvas,
            x: Float,
            y: Float,
            label: String,
            value: String,
            maxWidth: Float
        ) {
            canvas.drawText(label, x, y, textPaint(6.8f, COLOR_MUTED, bold = true))
            val valuePaint = textPaint(9.2f, COLOR_NAVY, bold = true)
            canvas.drawText(ellipsizeToWidth(value, valuePaint, maxWidth), x, y + 13f, valuePaint)
        }

        private fun drawLegendDot(
            canvas: Canvas,
            x: Float,
            baselineY: Float,
            color: Int,
            text: String
        ): Float {
            canvas.drawRoundRect(RectF(x, baselineY - 6.5f, x + 7.5f, baselineY + 1f), 2f, 2f, paintFill(color))
            val paint = textPaint(7.8f, COLOR_TEXT)
            canvas.drawText(text, x + 11f, baselineY, paint)
            return x + 11f + paint.measureText(text)
        }

        private fun buildStaticLayout(text: String, paint: TextPaint, width: Float): StaticLayout {
            val safeWidth = max(16, width.roundToInt())
            return StaticLayout.Builder
                .obtain(text, 0, text.length, paint, safeWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.5f, 1.0f)
                .setIncludePad(false)
                .build()
        }

        private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
            if (paint.measureText(text) <= maxWidth) return text
            val ellipsis = "…"
            var end = text.length
            while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
                end--
            }
            return if (end <= 0) ellipsis else text.substring(0, end).trimEnd() + ellipsis
        }
    }
}
