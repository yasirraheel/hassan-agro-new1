package com.example.util

import com.example.data.repository.PurchaseImportCsvRow

/**
 * CSV parser for supplier purchase invoices (Four Brothers style): handles
 * quoted fields, escaped quotes ("") inside quotes, and CRLF/LF rows.
 *
 * Like the admin panel parser, it is forgiving about how spreadsheet tools
 * save CSVs: a UTF-8 BOM is stripped, the delimiter (comma, semicolon or
 * tab) is auto-detected from the header line (Excel in many locales exports
 * semicolon files), and headers are matched on their squashed form, so
 * "Product Name", "ProductName", "Qty." and "Qty (pcs)" all match.
 * UTF-16 files are decoded to text by the repository reader before parsing.
 */
object CsvPurchaseParser {

    private val KNOWN_HEADERS = setOf(
        "productname", "product", "itemname", "item",
        "packsize", "pack", "size", "unitpacksize", "unitsize",
        "brand", "company",
        "batch", "batchnumber", "batchno", "batchlot", "lot",
        "quantity", "qty",
        "value", "amount", "totalvalue", "total",
        "policy",
        "vendor", "vendorname", "supplier", "suppliername"
    )

    fun parse(csvText: String): List<PurchaseImportCsvRow> {
        val text = csvText.removePrefix("\uFEFF")
        val delimiter = detectDelimiter(text)
        val records = parseRecords(text, delimiter)
        if (records.size < 2) return emptyList()

        val headers = records.first().map { normalizeHeader(it) }
        fun columnIndex(vararg names: String): Int =
            names.firstNotNullOfOrNull { name ->
                headers.indexOf(name).takeIf { it >= 0 }
            } ?: -1

        val productIdx = columnIndex("productname", "product", "itemname", "item")
        if (productIdx < 0) return emptyList()
        val packSizeIdx = columnIndex("packsize", "pack", "size", "unitpacksize", "unitsize")
        val brandIdx = columnIndex("brand")
        val companyIdx = columnIndex("company")
        val batchIdx = columnIndex("batch", "batchnumber", "batchno", "batchlot", "lot")
        val quantityIdx = columnIndex("quantity", "qty")
        val valueIdx = columnIndex("value", "amount", "totalvalue", "total")
        val policyIdx = columnIndex("policy")
        val vendorIdx = columnIndex("vendor", "vendorname", "supplier", "suppliername")

        fun cell(record: List<String>, index: Int): String =
            if (index in record.indices) record[index].trim() else ""

        return records.drop(1).mapNotNull { record ->
            if (record.all { it.isBlank() }) return@mapNotNull null
            val productName = cell(record, productIdx)
            val quantity = parseQuantity(cell(record, quantityIdx))
            if (productName.isBlank() || quantity <= 0) return@mapNotNull null
            PurchaseImportCsvRow(
                productName = productName,
                packSize = cell(record, packSizeIdx),
                brand = cell(record, brandIdx),
                company = cell(record, companyIdx),
                batchNumber = cell(record, batchIdx),
                quantity = quantity,
                value = parseAmount(cell(record, valueIdx)),
                policy = cell(record, policyIdx),
                vendorName = cell(record, vendorIdx)
            )
        }
    }

    /**
     * Picks the delimiter that splits the header line into the most known
     * columns (field count breaks ties). Comma wins exact ties.
     */
    private fun detectDelimiter(text: String): Char {
        val headerLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        var best = ','
        var bestScore = -1
        for (candidate in listOf(',', ';', '\t')) {
            val fields = parseRecords(headerLine, candidate).firstOrNull() ?: emptyList()
            val matched = fields.count { normalizeHeader(it) in KNOWN_HEADERS }
            val score = matched * 100 + fields.size
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }

    /**
     * Squashes a header cell for matching: lowercases it, drops parenthetical
     * notes such as "(pcs)", then removes every remaining non-alphanumeric
     * character, so spaces, underscores and trailing punctuation cannot
     * break the match ("Qty." -> "qty", "Product_Name" -> "productname").
     */
    private fun normalizeHeader(raw: String): String =
        raw.trim().trim('"').lowercase()
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("[^a-z0-9]+"), "")

    private fun parseQuantity(raw: String): Int {
        val cleaned = raw.replace(",", "").trim()
        if (cleaned.isBlank()) return 0
        return cleaned.toIntOrNull()
            ?: cleaned.toDoubleOrNull()?.toInt()
            ?: 0
    }

    private fun parseAmount(raw: String): Double {
        val cleaned = raw.replace(",", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .trim()
        if (cleaned.isBlank()) return 0.0
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    /** Splits CSV text into records of fields, honouring quoted fields. */
    private fun parseRecords(text: String, delimiter: Char): List<List<String>> {
        val records = mutableListOf<List<String>>()
        var record = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        fun endField() {
            record.add(field.toString())
            field.setLength(0)
        }

        fun endRecord() {
            endField()
            records.add(record)
            record = mutableListOf()
        }

        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == delimiter -> endField()
                c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    endRecord()
                }
                c == '\n' -> endRecord()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || record.isNotEmpty()) {
            endRecord()
        }
        return records
    }
}
