package com.example.data.local

import org.json.JSONArray
import org.json.JSONObject

/**
 * Granular RBAC permissions matching Laravel config/sync.php verbatim.
 */
enum class AppPermission(val key: String, val label: String) {
    VIEW_DASHBOARD("view_dashboard", "Dashboard & KPIs"),
    MANAGE_INVENTORY("manage_inventory", "Manage Inventory"),
    USE_POS("use_pos", "POS Billing"),
    COLLECT_CREDIT("collect_credit", "Collect Credit"),
    RETURN_SALES("return_sales", "Return Sales"),
    MANAGE_EXPENSES("manage_expenses", "Manage Expenses"),
    VIEW_REPORTS("view_reports", "View Reports"),
    EXPORT_DATA("export_data", "Export PDF / CSV"),
    MANAGE_BUSINESSES("manage_businesses", "Manage Businesses"),
    MANAGE_SETTINGS("manage_settings", "Manage Settings"),
    MANAGE_TEAM("manage_team", "Manage Team & Custom Roles"),
    MANAGE_ROLES("manage_roles", "Manage Roles (Admin)");

    companion object {
        val ALL_KEYS: Set<String> = entries.map { it.key }.toSet()
    }
}

/**
 * Industry presets that pre-fill categories, payment methods, tracking toggles & theme
 * when creating a new business, all 100% editable afterwards.
 */
enum class BusinessTypePreset(
    val key: String,
    val label: String,
    val tagline: String,
    val defaultThemeKey: String,
    val trackExpiry: Boolean,
    val trackBatch: Boolean,
    val batchFieldLabel: String,
    val packSizeLabel: String,
    val productCategories: List<String>,
    val expenseCategories: List<String>,
    val paymentMethods: List<String>,
    val pricingTierLabels: Map<String, String>
) {
    GENERAL(
        key = "GENERAL",
        label = "General Retail / Store",
        tagline = "Retail & Wholesale Management",
        defaultThemeKey = "OCEAN",
        trackExpiry = false,
        trackBatch = false,
        batchFieldLabel = "Batch / Lot",
        packSizeLabel = "Unit / Size",
        productCategories = listOf("General", "Fast Moving", "Accessories", "Packaged Goods", "Supplies", "Other"),
        expenseCategories = listOf("Stock Purchase", "Shop Rent", "Staff Salary", "Utilities", "Transport", "Marketing", "Maintenance", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Cheque"),
        pricingTierLabels = mapOf("MRP" to "MRP", "DISTRIBUTOR" to "Distributor", "WHOLESALER" to "Wholesaler", "RETAIL" to "Retail")
    ),
    PESTICIDES(
        key = "PESTICIDES",
        label = "Agri & Pesticides",
        tagline = "Crop Protection & Agri Inputs",
        defaultThemeKey = "EMERALD",
        trackExpiry = true,
        trackBatch = true,
        batchFieldLabel = "Batch No.",
        packSizeLabel = "Pack Size",
        productCategories = listOf("Insecticide", "Herbicide", "Fungicide", "Fertilizer", "Seed Treatment", "Adjuvant", "Other"),
        expenseCategories = listOf("Stock Purchase", "Shop Rent", "Transport", "Utilities", "Staff Salary", "Packaging", "Marketing", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Cheque"),
        pricingTierLabels = mapOf("MRP" to "MRP", "DISTRIBUTOR" to "Distributor", "WHOLESALER" to "Wholesaler", "RETAIL" to "Retail")
    ),
    PHARMACY(
        key = "PHARMACY",
        label = "Pharmacy & Medical",
        tagline = "Healthcare & Medicines",
        defaultThemeKey = "TEAL",
        trackExpiry = true,
        trackBatch = true,
        batchFieldLabel = "Batch / Lot",
        packSizeLabel = "Strip / Bottle",
        productCategories = listOf("Tablets", "Syrups", "Injections", "Capsules", "Surgical", "OTC & Care", "Other"),
        expenseCategories = listOf("Medicine Purchase", "Shop Rent", "Pharmacist Salary", "Cold Storage / Utilities", "Delivery", "License & Compliance", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Card"),
        pricingTierLabels = mapOf("MRP" to "MRP", "DISTRIBUTOR" to "Distributor", "WHOLESALER" to "Wholesaler", "RETAIL" to "Retail")
    ),
    ELECTRONICS(
        key = "ELECTRONICS",
        label = "Electronics & Mobile",
        tagline = "Devices, Parts & Accessories",
        defaultThemeKey = "INDIGO",
        trackExpiry = false,
        trackBatch = true,
        batchFieldLabel = "Serial / IMEI",
        packSizeLabel = "Model / Spec",
        productCategories = listOf("Smartphones", "Accessories", "Chargers & Cables", "Audio", "Laptops", "Spare Parts", "Other"),
        expenseCategories = listOf("Inventory Purchase", "Shop Rent", "Staff Salary", "Utilities", "Repairs & Tools", "Marketing", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Card"),
        pricingTierLabels = mapOf("MRP" to "List Price", "DISTRIBUTOR" to "Dealer", "WHOLESALER" to "Bulk", "RETAIL" to "Retail")
    ),
    GROCERY(
        key = "GROCERY",
        label = "Grocery & Super Mart",
        tagline = "Fresh & Daily Essentials",
        defaultThemeKey = "CRIMSON",
        trackExpiry = true,
        trackBatch = false,
        batchFieldLabel = "Lot No.",
        packSizeLabel = "Weight / Pack",
        productCategories = listOf("Staples & Grains", "Beverages", "Dairy", "Snacks", "Household", "Personal Care", "Other"),
        expenseCategories = listOf("Stock Purchase", "Shop Rent", "Staff Salary", "Electricity", "Transport", "Packaging", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Card"),
        pricingTierLabels = mapOf("MRP" to "MRP", "DISTRIBUTOR" to "Distributor", "WHOLESALER" to "Wholesaler", "RETAIL" to "Retail")
    ),
    HARDWARE(
        key = "HARDWARE",
        label = "Hardware & Building",
        tagline = "Tools, Paint & Construction",
        defaultThemeKey = "AMBER",
        trackExpiry = false,
        trackBatch = false,
        batchFieldLabel = "Lot / Shade",
        packSizeLabel = "Size / Gauge",
        productCategories = listOf("Power Tools", "Hand Tools", "Paints", "Plumbing", "Electrical", "Fasteners", "Other"),
        expenseCategories = listOf("Stock Purchase", "Godown Rent", "Freight & Loading", "Staff Salary", "Utilities", "Other"),
        paymentMethods = listOf("Cash", "Bank Transfer", "JazzCash / EasyPaisa", "Cheque"),
        pricingTierLabels = mapOf("MRP" to "MRP", "DISTRIBUTOR" to "Contractor", "WHOLESALER" to "Wholesaler", "RETAIL" to "Retail")
    );

    companion object {
        fun fromKey(key: String?): BusinessTypePreset =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: GENERAL
    }
}

object CustomizationJson {
    fun encodeList(items: List<String>): String {
        val arr = JSONArray()
        items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeList(json: String?, fallback: List<String>): List<String> {
        if (json.isNullOrBlank()) return fallback
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) result.add(item)
            }
            if (result.isEmpty()) fallback else result
        } catch (_: Exception) {
            fallback
        }
    }

    fun encodeTierLabels(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun decodeTierLabels(json: String?, fallback: Map<String, String>): Map<String, String> {
        if (json.isNullOrBlank()) return fallback
        return try {
            val obj = JSONObject(json)
            val out = fallback.toMutableMap()
            obj.keys().forEach { key ->
                val v = obj.optString(key).trim()
                if (v.isNotEmpty()) out[key] = v
            }
            out
        } catch (_: Exception) {
            fallback
        }
    }

    fun encodeTaxPresets(items: List<TaxPreset>): String {
        val arr = JSONArray()
        items.filter { it.name.isNotBlank() }.forEach { preset ->
            arr.put(
                JSONObject().apply {
                    put("name", preset.name.trim())
                    put("rate", preset.rate.coerceIn(0.0, 100.0))
                }
            )
        }
        return arr.toString()
    }

    fun decodeTaxPresets(json: String?): List<TaxPreset> {
        if (json.isNullOrBlank()) return TaxPreset.DEFAULT_LIST
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<TaxPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val rate = obj.optDouble("rate", 0.0).coerceIn(0.0, 100.0)
                if (name.isNotEmpty()) list.add(TaxPreset(name, rate))
            }
            if (list.isEmpty()) TaxPreset.DEFAULT_LIST else list
        } catch (_: Exception) {
            TaxPreset.DEFAULT_LIST
        }
    }

    fun encodePricingTiers(tiers: List<PricingTierDef>): String {
        val arr = JSONArray()
        tiers.forEach { tier ->
            arr.put(
                JSONObject().apply {
                    put("id", tier.id)
                    put("name", tier.name)
                    put("step", tier.stepPercent)
                }
            )
        }
        return arr.toString()
    }

    /**
     * Decodes a stored dynamic tier list. Returns an empty list when
     * the stored value is blank or invalid - callers then derive the
     * list from the legacy label/step fields (see
     * [BusinessEntity.pricingTiers]).
     */
    fun decodePricingTiers(json: String?): List<PricingTierDef> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<PricingTierDef>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim().uppercase()
                if (id.isEmpty() || !seen.add(id)) continue
                val name = obj.optString("name").trim()
                result.add(
                    PricingTierDef(
                        id = id,
                        name = if (name.isNotEmpty()) name else id,
                        stepPercent = obj.optDouble("step", 0.0).coerceAtLeast(0.0)
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeTierPrices(prices: Map<String, Double>): String {
        val obj = JSONObject()
        prices.forEach { (id, price) -> obj.put(id, price) }
        return obj.toString()
    }

    fun decodeTierPrices(json: String?): Map<String, Double> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val out = mutableMapOf<String, Double>()
            obj.keys().forEach { key ->
                out[key.uppercase()] = obj.optDouble(key, 0.0)
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Encodes a product's per-tier Custom flags (Round 19) as a JSON
     * object holding ONLY the Custom tier ids ({id: true}). An empty
     * set encodes as "{}", which still means "flags recorded, every
     * tier is Auto" - distinct from a blank string, which means the
     * flags were never recorded.
     */
    fun encodeTierPriceCustom(customTierIds: Set<String>): String {
        val obj = JSONObject()
        customTierIds.forEach { id -> obj.put(id.uppercase(), true) }
        return obj.toString()
    }

    /**
     * Decodes recorded Custom flags. Returns null when the stored
     * value is blank or invalid (flags never recorded - readers then
     * infer them live, see [ProductEntity.isTierPriceCustom]);
     * otherwise the set of Custom tier ids, possibly empty. Both the
     * object form ({id: true}) and a plain list of ids are accepted.
     */
    fun decodeTierPriceCustom(json: String?): Set<String>? {
        if (json.isNullOrBlank()) return null
        return try {
            val trimmed = json.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val out = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim().uppercase()
                    if (id.isNotEmpty()) out.add(id)
                }
                out
            } else {
                val obj = JSONObject(trimmed)
                val out = mutableSetOf<String>()
                obj.keys().forEach { key ->
                    if (obj.optBoolean(key, false)) out.add(key.uppercase())
                }
                out
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encodePricingRules(rules: PricingMarginRules): String {
        return JSONObject().apply {
            put("ownerMarginMode", rules.ownerMarginMode)
            put("ownerMarginValue", rules.ownerMarginValue)
            put("distributorStep", rules.distributorStep)
            put("wholesalerStep", rules.wholesalerStep)
            put("retailStep", rules.retailStep)
            put("mrpStep", rules.mrpStep)
        }.toString()
    }

    fun decodePricingRules(json: String?): PricingMarginRules {
        if (json.isNullOrBlank()) return PricingMarginRules()
        return try {
            val obj = JSONObject(json)
            PricingMarginRules(
                ownerMarginMode = obj.optString("ownerMarginMode", "PERCENT").ifBlank { "PERCENT" },
                ownerMarginValue = obj.optDouble("ownerMarginValue", 5.0).coerceAtLeast(0.0),
                distributorStep = obj.optDouble("distributorStep", 0.0).coerceAtLeast(0.0),
                wholesalerStep = obj.optDouble("wholesalerStep", 5.0).coerceAtLeast(0.0),
                retailStep = obj.optDouble("retailStep", 12.0).coerceAtLeast(0.0),
                mrpStep = obj.optDouble("mrpStep", 20.0).coerceAtLeast(0.0)
            )
        } catch (_: Exception) {
            PricingMarginRules()
        }
    }
}

data class TaxPreset(
    val name: String,
    val rate: Double
) {
    val displayLabel: String
        get() = if (rate == 0.0) name else "$name (${if (rate % 1.0 == 0.0) rate.toInt() else rate}%)"

    companion object {
        val DEFAULT_LIST = listOf(
            TaxPreset("No Tax", 0.0),
            TaxPreset("GST", 18.0),
            TaxPreset("Sales Tax", 17.0),
            TaxPreset("WHT", 5.0)
        )
    }
}

data class PricingMarginRules(
    val ownerMarginMode: String = "PERCENT", // "PERCENT" or "FLAT"
    val ownerMarginValue: Double = 5.0,
    val distributorStep: Double = 0.0, // Extra % above owner's minimum floor price
    val wholesalerStep: Double = 5.0,
    val retailStep: Double = 12.0,
    val mrpStep: Double = 20.0
)

/**
 * One pricing tier of a business's DYNAMIC tier list (Round 18).
 *
 * [id] is the stable identity stored on customers and invoices and
 * used as the key of a product's per-tier price map. The four
 * historical tiers keep their legacy ids (MRP / DISTRIBUTOR /
 * WHOLESALER / RETAIL); user-created tiers get generated ids, so a
 * rename only ever changes [name]. [stepPercent] is the tier's
 * markup over the cost + owner-margin floor - the semantics the old
 * fixed step fields always had. List order is the display order
 * everywhere, and the FIRST tier is the POS fallback when no
 * customer is picked.
 */
data class PricingTierDef(
    val id: String,
    val name: String,
    val stepPercent: Double
) {
    companion object {
        /** Historical tier order: the order the app has always listed them. */
        val LEGACY_ORDER: List<String> = listOf("RETAIL", "WHOLESALER", "DISTRIBUTOR", "MRP")

        val LEGACY_IDS: Set<String> = LEGACY_ORDER.toSet()

        fun isLegacyId(id: String): Boolean = id.uppercase() in LEGACY_IDS

        fun newId(): String {
            val raw = java.util.UUID.randomUUID().toString().replace("-", "").take(10)
            return "T" + raw.uppercase()
        }

        /** The rules field that historically carried a legacy tier's step. */
        fun legacyStepOf(rules: PricingMarginRules, tierId: String): Double = when (tierId.uppercase()) {
            "DISTRIBUTOR" -> rules.distributorStep
            "WHOLESALER" -> rules.wholesalerStep
            "RETAIL" -> rules.retailStep
            "MRP" -> rules.mrpStep
            else -> 0.0
        }
    }
}

data class SuggestedTierPrices(
    val landedCost: Double,
    val baseFloorPrice: Double,
    val distributorPrice: Double,
    val wholesalerPrice: Double,
    val retailPrice: Double,
    val mrpPrice: Double
)

private fun landedCostAndFloor(
    purchasePrice: Double,
    taxRatePercent: Double,
    taxIncludedInCost: Boolean,
    marginMode: String,
    marginValue: Double
): Pair<Double, Double> {
    val cleanCost = purchasePrice.coerceAtLeast(0.0)
    val taxRate = taxRatePercent.coerceIn(0.0, 100.0)
    val landed = if (taxIncludedInCost || taxRate <= 0.0) cleanCost else cleanCost * (1.0 + taxRate / 100.0)
    val baseFloor = if (marginMode.equals("FLAT", ignoreCase = true)) {
        landed + marginValue.coerceAtLeast(0.0)
    } else {
        landed * (1.0 + marginValue.coerceAtLeast(0.0) / 100.0)
    }
    return landed to baseFloor
}

fun calculateSuggestedTierPrices(
    purchasePrice: Double,
    taxRatePercent: Double,
    taxIncludedInCost: Boolean,
    marginMode: String,
    marginValue: Double,
    rules: PricingMarginRules
): SuggestedTierPrices {
    val dynamic = calculateSuggestedTierPricesDynamic(
        purchasePrice = purchasePrice,
        taxRatePercent = taxRatePercent,
        taxIncludedInCost = taxIncludedInCost,
        marginMode = marginMode,
        marginValue = marginValue,
        tiers = PricingTierDef.LEGACY_ORDER.map { id ->
            PricingTierDef(id, id, PricingTierDef.legacyStepOf(rules, id))
        }
    )
    return SuggestedTierPrices(
        landedCost = dynamic.landedCost,
        baseFloorPrice = dynamic.baseFloorPrice,
        distributorPrice = dynamic.prices["DISTRIBUTOR"] ?: 0.0,
        wholesalerPrice = dynamic.prices["WHOLESALER"] ?: 0.0,
        retailPrice = dynamic.prices["RETAIL"] ?: 0.0,
        mrpPrice = dynamic.prices["MRP"] ?: 0.0
    )
}

data class DynamicSuggestedPrices(
    val landedCost: Double,
    val baseFloorPrice: Double,
    val prices: Map<String, Double>
)

/**
 * Suggested selling prices for a business's dynamic tier list:
 * every tier's suggestion is the cost + owner-margin floor marked up
 * by that tier's own step percent - the exact semantics the old
 * fixed four-tier calculator always had, generalized to any number
 * of tiers. Whole rupees only: suggested prices never carry paisas
 * (the panel's calculator rounds the same way).
 */
fun calculateSuggestedTierPricesDynamic(
    purchasePrice: Double,
    taxRatePercent: Double,
    taxIncludedInCost: Boolean,
    marginMode: String,
    marginValue: Double,
    tiers: List<PricingTierDef>
): DynamicSuggestedPrices {
    val (landed, baseFloor) = landedCostAndFloor(
        purchasePrice, taxRatePercent, taxIncludedInCost, marginMode, marginValue
    )
    fun roundWhole(v: Double): Double = kotlin.math.round(v)
    val prices = tiers.associate { tier ->
        tier.id to roundWhole(baseFloor * (1.0 + tier.stepPercent.coerceAtLeast(0.0) / 100.0))
    }
    return DynamicSuggestedPrices(
        landedCost = roundWhole(landed),
        baseFloorPrice = roundWhole(baseFloor),
        prices = prices
    )
}

/**
 * The product form's price resolution, generalized from the old
 * fixed chain: each tier takes its typed value first, then the
 * calculator suggestion, then the PREVIOUS tier's resolved price in
 * list order; the last tier resolves first and the first tier falls
 * back to it. With the seeded order this reproduces the historical
 * chain exactly (MRP typed/suggested, Retail falls back to MRP,
 * Wholesaler to Retail, Distributor to Wholesaler). Mirrors
 * PricingTierService::resolveFormPrices on the backend.
 */
fun resolveTierFormPrices(
    typed: Map<String, Double>,
    suggested: Map<String, Double>,
    tiers: List<PricingTierDef>
): Map<String, Double> {
    if (tiers.isEmpty()) return emptyMap()
    val ids = tiers.map { it.id }
    val resolved = mutableMapOf<String, Double>()
    fun valueFor(id: String): Double {
        val typedValue = typed[id] ?: 0.0
        if (typedValue > 0.0) return typedValue
        return suggested[id] ?: 0.0
    }
    val lastId = ids.last()
    resolved[lastId] = valueFor(lastId)
    var previousId = lastId
    for (id in ids) {
        if (id == lastId) continue
        var value = valueFor(id)
        if (value <= 0.0) value = resolved[previousId] ?: 0.0
        resolved[id] = value
        previousId = id
    }
    return ids.associateWith { id -> kotlin.math.round(resolved[id] ?: 0.0) }
}

