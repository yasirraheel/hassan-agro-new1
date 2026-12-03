package com.example.util

import com.example.data.repository.PurchaseImportCsvRow

/**
 * Minimal CSV parser for supplier purchase invoices (Four Brothers style):
 * handles quoted fields, commas and escaped quotes ("") inside quotes, and CRLF/LF rows.
 * Headers are matched case-insensitively: "Product Name", "Pack Size", "Brand",
 * "Company", "Batch", "Quantity", "Value", "Policy", "Vendor".
 */
object CsvPurchaseParser {

    fun parse(csvText: String): List<PurchaseImportCsvRow> {
        val records = parseRecords(csvText.removePrefix("\uFEFF"))
        if (records.size < 2) return emptyList()

        val headers = records.first().map { normalizeHeader(it) }
        fun columnIndex(vararg names: String): Int =
            names.firstNotNullOfOrNull { name ->
                headers.indexOf(name).takeIf { it >= 0 }
            } ?: -1

        val productIdx = columnIndex("product name", "product", "item name", "item")
        if (productIdx < 0) return emptyList()
        val packSizeIdx = columnIndex("pack size", "packsize", "size", "unit / size")
        val brandIdx = columnIndex("brand")
        val companyIdx = columnIndex("company")
        val batchIdx = columnIndex("batch", "batch number", "batch / lot", "lot")
        val quantityIdx = columnIndex("quantity", "qty")
        val valueIdx = columnIndex("value", "amount", "total value", "total")
        val policyIdx = columnIndex("policy")
        val vendorIdx = columnIndex("vendor", "supplier", "vendor name", "supplier name")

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

    private fun normalizeHeader(raw: String): String =
        raw.trim().trim('"').lowercase().replace(Regex("\\s+"), " ")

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
    private fun parseRecords(text: String): List<List<String>> {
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
                c == ',' -> endField()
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
