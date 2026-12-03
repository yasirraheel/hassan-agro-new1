package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.util.UUID

enum class PricingTier(val label: String, val shortLabel: String) {
    RETAIL("Retail", "Ret"),
    WHOLESALER("Wholesaler", "Whls"),
    DISTRIBUTOR("Distributor", "Dist"),
    MRP("MRP", "MRP");

    companion object {
        fun fromName(name: String): PricingTier =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: RETAIL
    }
}

enum class SyncStatus {
    PENDING,
    SYNCED
}

enum class PesticideCategory(val label: String) {
    INSECTICIDE("Insecticide"),
    HERBICIDE("Herbicide"),
    FUNGICIDE("Fungicide"),
    FERTILIZER("Fertilizer"),
    SEED_TREATMENT("Seed Treatment"),
    ADJUVANT("Adjuvant"),
    OTHER("Other");

    companion object {
        fun fromLabel(label: String): PesticideCategory =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) }
                ?: OTHER
    }
}

enum class ExpenseCategory(val label: String) {
    STOCK_PURCHASE("Stock Purchase"),
    SHOP_RENT("Shop Rent"),
    TRANSPORT("Transport"),
    UTILITIES("Utilities"),
    STAFF_SALARY("Staff Salary"),
    PACKAGING("Packaging"),
    MARKETING("Marketing"),
    OTHER("Other");

    companion object {
        fun fromLabel(label: String): ExpenseCategory =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) }
                ?: OTHER
    }
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    BANK("Bank Transfer"),
    MOBILE_WALLET("JazzCash / EasyPaisa"),
    CHEQUE("Cheque");

    companion object {
        fun fromLabel(label: String): PaymentMethod =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) }
                ?: CASH
    }
}

enum class ExpiryStatus(val label: String) {
    EXPIRED("Expired"),
    EXPIRING_SOON("Expiring Soon"),
    WATCH("Expiring ≤ 90d"),
    SAFE("Valid")
}

@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val tagline: String = "Retail & Wholesale Management",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val taxId: String = "",
    val invoicePrefix: String = "BM",
    val themeKey: String = "OCEAN",
    val businessType: String = "GENERAL",
    val currencySymbol: String = "Rs.",
    val trackExpiry: Boolean = false,
    val trackBatch: Boolean = false,
    val batchFieldLabel: String = "Batch / Lot",
    val packSizeLabel: String = "Unit / Size",
    val productCategoriesJson: String = "",
    val expenseCategoriesJson: String = "",
    val paymentMethodsJson: String = "",
    val pricingTierLabelsJson: String = "",
    val taxPresetsJson: String = "",
    val pricingRulesJson: String = "",
    // Dynamic pricing tiers (Round 18): the business's own tier list
    // as a JSON array of {id, name, step}. Empty means "not stored
    // yet" - pricingTiers() then derives the list from the legacy
    // label/step fields above, so pre-Round-18 data resolves exactly
    // as it always did.
    val pricingTiersJson: String = "",
    val defaultTaxRate: Double = 0.0,
    val invoiceFooter: String = "Thank you for your business!",
    val logoFilePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
) {
    fun productCategories(): List<String> = CustomizationJson.decodeList(
        productCategoriesJson,
        BusinessTypePreset.fromKey(businessType).productCategories
    )

    fun expenseCategories(): List<String> = CustomizationJson.decodeList(
        expenseCategoriesJson,
        BusinessTypePreset.fromKey(businessType).expenseCategories
    )

    fun paymentMethods(): List<String> = CustomizationJson.decodeList(
        paymentMethodsJson,
        BusinessTypePreset.fromKey(businessType).paymentMethods
    )

    fun tierLabel(tier: PricingTier): String {
        val map = CustomizationJson.decodeTierLabels(
            pricingTierLabelsJson,
            BusinessTypePreset.fromKey(businessType).pricingTierLabels
        )
        return map[tier.name] ?: tier.label
    }

    /**
     * The business's dynamic pricing tier list (Round 18): the stored
     * list when present, otherwise derived from the legacy tier
     * labels and pricing-rule steps in the historical order (Retail,
     * Wholesaler, Distributor, MRP), so an un-migrated business
     * resolves to exactly the four tiers it has always had, with its
     * own custom names and step percentages.
     */
    fun pricingTiers(): List<PricingTierDef> {
        val stored = CustomizationJson.decodePricingTiers(pricingTiersJson)
        if (stored.isNotEmpty()) return stored
        val rules = pricingRules()
        return PricingTierDef.LEGACY_ORDER.map { id ->
            PricingTierDef(
                id = id,
                name = tierLabel(PricingTier.fromName(id)),
                stepPercent = PricingTierDef.legacyStepOf(rules, id)
            )
        }
    }

    /** Display name for any tier id; unknown ids fall back gracefully. */
    fun tierLabelForId(tierId: String): String {
        val needle = tierId.trim().uppercase()
        pricingTiers().firstOrNull { it.id == needle }?.let { return it.name }
        // A tier deleted after the fact (or a legacy value on an old
        // record): the legacy label, then the raw id.
        return tierLabel(PricingTier.fromName(needle))
    }

    /**
     * The id a stored tier reference resolves to inside this
     * business's list: itself when present, otherwise the FIRST tier
     * (the POS fallback tier).
     */
    fun resolveTierId(tierId: String): String {
        val tiers = pricingTiers()
        val needle = tierId.trim().uppercase()
        return tiers.firstOrNull { it.id == needle }?.id ?: (tiers.firstOrNull()?.id ?: PricingTier.RETAIL.name)
    }

    /** The POS fallback tier: the first tier of the list. */
    fun defaultTierId(): String = pricingTiers().firstOrNull()?.id ?: PricingTier.RETAIL.name

    fun taxPresets(): List<TaxPreset> = CustomizationJson.decodeTaxPresets(taxPresetsJson)

    fun pricingRules(): PricingMarginRules = CustomizationJson.decodePricingRules(pricingRulesJson)

    fun resolvedCurrency(): String = currencySymbol.trim().ifBlank { "Rs." }
}

@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["businessId", "phone"])
    ]
)
data class CustomerEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val name: String,
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val pricingTier: String = PricingTier.RETAIL.name,
    val creditLimit: Double = 0.0,
    val openingBalance: Double = 0.0,
    val notes: String = "",
    val performedById: String = "",
    val performedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

@Entity(
    tableName = "products",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["businessId", "barcode"])
    ]
)
data class ProductEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val name: String,
    val brand: String = "",
    val company: String = "",
    val policy: String = "",
    val vendorId: String = "",
    val vendorName: String = "",
    val category: String = "General",
    val packSize: String = "",
    val barcode: String = "",
    val batchNumber: String = "",
    val expiryDateMillis: Long,
    val stockQty: Int = 0,
    val lowStockThreshold: Int = 10,
    val purchasePrice: Double = 0.0,
    val mrpPrice: Double = 0.0,
    val distributorPrice: Double = 0.0,
    val wholesalerPrice: Double = 0.0,
    val retailPrice: Double = 0.0,
    // Dynamic tier prices (Round 18): JSON object {tierId: price}
    // holding this product's price for every tier of its business.
    // The four columns above stay mirrored for the legacy tier ids
    // on every save. Empty means "not stored yet" - tierPricesMap()
    // then serves the legacy columns, so old data resolves exactly.
    val tierPricesJson: String = "",
    // Per-tier Auto / Custom flags (Round 19): JSON object
    // {tierId: true} holding ONLY the tiers whose price the user
    // typed (Custom). A Custom price is served from tierPricesJson
    // forever; an Auto tier's price is never read from storage at
    // all - it is the live calculator suggestion (see
    // resolvedTierPrices). Empty means the flags were never
    // recorded; readers then infer them live with the same rule the
    // backend migration used (a stored price that differs from the
    // live suggestion is Custom).
    val tierPriceCustomJson: String = "",
    val performedById: String = "",
    val performedByName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    // Draft products come from CSV purchase imports: visible in the
    // Products list with a Draft badge, NOT sellable in POS, and their
    // stock only becomes available when the import line is completed
    // (product form save or Imports approval posts the money once).
    val isDraft: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
) {
    fun priceForTier(tier: PricingTier): Double = when (tier) {
        PricingTier.MRP -> mrpPrice
        PricingTier.DISTRIBUTOR -> distributorPrice
        PricingTier.WHOLESALER -> wholesalerPrice
        PricingTier.RETAIL -> retailPrice
    }

    /** The four legacy price columns as a tier-id keyed map. */
    fun legacyTierPricesMap(): Map<String, Double> = mapOf(
        "MRP" to mrpPrice,
        "DISTRIBUTOR" to distributorPrice,
        "WHOLESALER" to wholesalerPrice,
        "RETAIL" to retailPrice
    )

    /**
     * Effective per-tier prices: the stored dynamic map merged over
     * the legacy columns (stored values win; the legacy columns fill
     * any legacy tier the map does not carry).
     */
    fun tierPricesMap(): Map<String, Double> {
        val stored = CustomizationJson.decodeTierPrices(tierPricesJson)
        if (stored.isEmpty()) return legacyTierPricesMap()
        return legacyTierPricesMap() + stored
    }

    /**
     * The price this product sells at for a tier id: its mapped
     * price, falling back to the first tier's mapped price, then to
     * the legacy retail column (the historical default).
     */
    fun priceForTierId(tierId: String, tiers: List<PricingTierDef>): Double {
        val map = tierPricesMap()
        map[tierId.trim().uppercase()]?.let { return it }
        val firstId = tiers.firstOrNull()?.id
        if (firstId != null) {
            map[firstId]?.let { return it }
        }
        return retailPrice
    }

    /** The recorded Custom tier ids, or null when never recorded. */
    fun recordedCustomTierIds(): Set<String>? =
        CustomizationJson.decodeTierPriceCustom(tierPriceCustomJson)

    /**
     * Live calculator suggestions for this product in its business:
     * the product's CURRENT purchase cost run through the business's
     * CURRENT margin rules and CURRENT tier steps. Mirrors
     * PricingTierService::suggestionsFor on the backend.
     */
    fun suggestedTierPrices(business: BusinessEntity): Map<String, Double> {
        val rules = business.pricingRules()
        return calculateSuggestedTierPricesDynamic(
            purchasePrice = purchasePrice,
            taxRatePercent = 0.0,
            taxIncludedInCost = true,
            marginMode = rules.ownerMarginMode,
            marginValue = rules.ownerMarginValue,
            tiers = business.pricingTiers()
        ).prices
    }

    /**
     * Whether this product's price for a tier is Custom (typed by
     * the user, frozen) rather than Auto (calculator-following).
     * Recorded flags win. When the flags were never recorded, the
     * answer is inferred live with the migration's rule: a stored
     * price that is set and differs from the live suggestion by
     * more than one rupee (the whole-rupee rounding tolerance) was
     * typed; anything else followed the calculator.
     */
    fun isTierPriceCustom(tierId: String, business: BusinessEntity): Boolean {
        val needle = tierId.trim().uppercase()
        recordedCustomTierIds()?.let { return needle in it }
        val stored = tierPricesMap()[needle] ?: 0.0
        if (stored <= 0.0) return false
        val suggestion = suggestedTierPrices(business)[needle] ?: 0.0
        return kotlin.math.abs(stored - suggestion) > 1.0
    }

    /**
     * THE effective-price resolver (Round 19), used by every read
     * that displays or sells at a tier price:
     *   - Custom tier: the stored price, exactly as set. It never
     *     moves when steps or margins change.
     *   - Auto tier: the LIVE suggestion from the current cost,
     *     margin and step - so editing a step %, or adding a tier,
     *     reprices every Auto product the next time any screen
     *     loads, with no product edit and no Recalculate press.
     *   - A tier with no suggestion (no cost recorded) falls back
     *     to the stored price, so cost-less products keep the
     *     prices they have always shown.
     * The map covers the business's CURRENT tier list only.
     * Mirrors PricingTierService::resolvedPriceMap on the backend.
     */
    fun resolvedTierPrices(business: BusinessEntity): Map<String, Double> {
        val tiers = business.pricingTiers()
        val stored = tierPricesMap()
        val suggested = suggestedTierPrices(business)
        val recorded = recordedCustomTierIds()
        return tiers.associate { tier ->
            val storedPrice = stored[tier.id] ?: 0.0
            val isCustom = recorded?.let { tier.id in it }
                ?: (storedPrice > 0.0 &&
                    kotlin.math.abs(storedPrice - (suggested[tier.id] ?: 0.0)) > 1.0)
            val suggestion = suggested[tier.id] ?: 0.0
            tier.id to when {
                isCustom && storedPrice > 0.0 -> storedPrice
                suggestion > 0.0 -> suggestion
                else -> storedPrice
            }
        }
    }

    /**
     * The resolved selling price for one tier: the resolver's
     * value, falling back to the first tier's resolved price, then
     * to the legacy retail column - the same fallback shape
     * priceForTierId has always had, now over resolved prices.
     */
    fun resolvedPriceForTierId(tierId: String, business: BusinessEntity): Double {
        val resolved = resolvedTierPrices(business)
        val needle = tierId.trim().uppercase()
        resolved[needle]?.let { return it }
        val firstId = business.pricingTiers().firstOrNull()?.id
        if (firstId != null) {
            resolved[firstId]?.let { return it }
        }
        return retailPrice
    }
}

enum class InvoicePaymentStatus(val label: String) {
    PAID("Paid"),
    PARTIAL("Partial"),
    CREDIT("Credit"),
    RETURNED("Returned");

    companion object {
        fun fromName(name: String): InvoicePaymentStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PAID
    }
}

@Entity(
    tableName = "invoices",
    indices = [Index(value = ["businessId"]), Index(value = ["createdAt"])]
)
data class InvoiceEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val invoiceNumber: String,
    val customerId: String = "",
    val customerName: String,
    val customerPhone: String = "",
    val customerEmail: String = "",
    val pricingTier: String = PricingTier.RETAIL.name,
    val subtotal: Double,
    val discountAmount: Double = 0.0,
    val taxEnabled: Boolean = false,
    val taxRatePercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val grandTotal: Double,
    val paymentMethod: String = PaymentMethod.CASH.label,
    val paymentStatus: String = InvoicePaymentStatus.PAID.name,
    val amountPaid: Double = grandTotal,
    val balanceDue: Double = 0.0,
    // Customer dues snapshot (Round 13), frozen at sale creation time:
    // previousDues = the saved customer's outstanding balance immediately
    // before this sale; totalDues = previousDues + this invoice's unpaid
    // amount. Null for walk-in sales (no saved customer linked) and for
    // invoices created before this feature - null means no dues lines
    // are printed on the invoice document.
    val previousDues: Double? = null,
    val totalDues: Double? = null,
    val isReturned: Boolean = false,
    val notes: String = "",
    val proofImagePath: String? = null,
    val performedById: String = "",
    val performedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

@Entity(
    tableName = "invoice_items",
    indices = [Index(value = ["invoiceId"])]
)
data class InvoiceItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val invoiceId: String,
    val productId: String,
    val productName: String,
    val packSize: String = "",
    val batchNumber: String = "",
    val quantity: Int,
    val unitPrice: Double,
    val costPrice: Double = 0.0,
    val lineTotal: Double
)

data class InvoiceWithItems(
    @Embedded val invoice: InvoiceEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "invoiceId"
    )
    val items: List<InvoiceItemEntity>
)

@Entity(
    tableName = "expenses",
    indices = [Index(value = ["businessId"]), Index(value = ["expenseDateMillis"])]
)
data class ExpenseEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val title: String,
    val category: String = ExpenseCategory.OTHER.label,
    val amount: Double,
    val paymentMethod: String = PaymentMethod.CASH.label,
    val payee: String = "",
    val notes: String = "",
    val proofImagePath: String? = null,
    val performedById: String = "",
    val performedByName: String = "",
    val expenseDateMillis: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

enum class VendorTransactionType(val label: String) {
    VENDOR_PAYMENT("Payment to Vendor"),
    STOCK_PURCHASE("Stock Purchase"),
    STOCK_RETURN_CREDIT("Return Credited"),
    STOCK_RETURN_REFUND("Return Refunded"),
    ADJUSTMENT("Balance Adjustment");

    companion object {
        fun fromName(name: String): VendorTransactionType =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: VENDOR_PAYMENT
    }
}

enum class VendorPurchaseSettlementMode(val label: String) {
    NONE("No Vendor Account"),
    VENDOR_ACCOUNT("Deduct From Vendor Balance"),
    DIRECT_PAYMENT("Direct Cash / Bank Payment");

    companion object {
        fun fromName(name: String): VendorPurchaseSettlementMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: VENDOR_ACCOUNT
    }
}

enum class StockReturnStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    companion object {
        fun fromName(name: String): StockReturnStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PENDING
    }
}

enum class StockReturnSettlementMode(val label: String) {
    NONE("Awaiting Settlement"),
    VENDOR_CREDIT("Credited to Vendor Account"),
    DIRECT_REFUND("Refund Received");

    companion object {
        fun fromName(name: String): StockReturnSettlementMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NONE
    }
}

@Entity(
    tableName = "vendors",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["businessId", "name"])
    ]
)
data class VendorEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val name: String,
    val companyName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    /** Positive (+) = Advance / Credit with vendor; Negative (-) = Payable / Due to vendor. */
    val openingBalance: Double = 0.0,
    val openingProofImagePath: String? = null,
    val notes: String = "",
    val performedById: String = "",
    val performedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

@Entity(
    tableName = "vendor_transactions",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["vendorId"]),
        Index(value = ["transactionDateMillis"])
    ]
)
data class VendorTransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val vendorId: String,
    val vendorName: String = "",
    val type: String = VendorTransactionType.VENDOR_PAYMENT.name,
    val amount: Double = 0.0,
    /** +amount increases our balance with vendor; -amount decreases our balance; 0.0 for direct refund history. */
    val signedAmount: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.label,
    val referenceId: String = "",
    val referenceLabel: String = "",
    val notes: String = "",
    val proofImagePath: String? = null,
    val performedById: String = "",
    val performedByName: String = "",
    val transactionDateMillis: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

@Entity(
    tableName = "stock_returns",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["vendorId"]),
        Index(value = ["productId"]),
        Index(value = ["status"])
    ]
)
data class StockReturnEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val productId: String,
    val productName: String,
    val vendorId: String = "",
    val vendorName: String = "",
    val quantity: Int = 0,
    val unitRate: Double = 0.0,
    val grossAmount: Double = 0.0,
    val deductionPercent: Double = 0.0,
    val deductionAmount: Double = 0.0,
    val cargoCharges: Double = 0.0,
    val netRefundAmount: Double = 0.0,
    val status: String = StockReturnStatus.PENDING.name,
    val settlementMode: String = StockReturnSettlementMode.NONE.name,
    val refundPaymentMethod: String = "",
    val reason: String = "",
    val notes: String = "",
    val proofImagePath: String? = null,
    val settlementProofImagePath: String? = null,
    val performedById: String = "",
    val performedByName: String = "",
    val approvedById: String = "",
    val approvedByName: String = "",
    val approvedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

enum class PurchaseImportStatus(val label: String) {
    DRAFT("Draft"),
    PARTIAL("Partially Approved"),
    COMPLETED("Completed");

    companion object {
        fun fromName(name: String): PurchaseImportStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DRAFT
    }
}

enum class PurchaseImportItemStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved");

    companion object {
        fun fromName(name: String): PurchaseImportItemStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PENDING
    }
}

@Entity(
    tableName = "purchase_imports",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["vendorId"]),
        Index(value = ["status"])
    ]
)
data class PurchaseImportEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val businessId: String,
    val vendorId: String = "",
    val vendorName: String = "",
    val sourceLabel: String = "",
    val status: String = PurchaseImportStatus.DRAFT.name,
    val notes: String = "",
    val performedById: String = "",
    val performedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

@Entity(
    tableName = "purchase_import_items",
    indices = [
        Index(value = ["importId"]),
        Index(value = ["businessId"]),
        Index(value = ["status"])
    ]
)
data class PurchaseImportItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val importId: String,
    val businessId: String,
    val productName: String,
    val packSize: String = "",
    val brand: String = "",
    val company: String = "",
    val batchNumber: String = "",
    val quantity: Int = 0,
    val value: Double = 0.0,
    val costPerUnit: Double = 0.0,
    val policy: String = "",
    val status: String = PurchaseImportItemStatus.PENDING.name,
    val productId: String = "",
    val expenseId: String = "",
    val vendorTransactionId: String = "",
    val approvedById: String = "",
    val approvedByName: String = "",
    val approvedAtMillis: Long = 0L,
    val performedById: String = "",
    val performedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val syncStatus: String = SyncStatus.PENDING.name
)

data class StockReturnCalculation(
    val grossAmount: Double,
    val deductionPercent: Double,
    val deductionAmount: Double,
    val cargoCharges: Double,
    val netRefundAmount: Double
)

object VendorLedgerMath {
    fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

    fun calculateStockReturn(
        quantity: Int,
        unitRate: Double,
        deductionPercent: Double,
        cargoCharges: Double
    ): StockReturnCalculation {
        val safeQty = quantity.coerceAtLeast(0)
        val safeRate = unitRate.coerceAtLeast(0.0)
        val gross = round2(safeQty * safeRate)
        val safePct = deductionPercent.coerceIn(0.0, 100.0)
        val deduction = round2(gross * (safePct / 100.0))
        val safeCargo = cargoCharges.coerceAtLeast(0.0)
        val net = round2((gross - deduction - safeCargo).coerceAtLeast(0.0))
        return StockReturnCalculation(
            grossAmount = gross,
            deductionPercent = safePct,
            deductionAmount = deduction,
            cargoCharges = safeCargo,
            netRefundAmount = net
        )
    }

    fun computeVendorBalance(
        vendor: VendorEntity,
        transactions: List<VendorTransactionEntity>
    ): Double {
        val txSum = transactions
            .filter { !it.isDeleted && it.vendorId == vendor.id }
            .sumOf { it.signedAmount }
        return round2(vendor.openingBalance + txSum)
    }

    fun computeVendorPendingReturns(
        vendorId: String,
        returns: List<StockReturnEntity>
    ): Double {
        val sum = returns
            .filter {
                !it.isDeleted &&
                    it.vendorId == vendorId &&
                    it.status.equals(StockReturnStatus.PENDING.name, ignoreCase = true)
            }
            .sumOf { it.netRefundAmount }
        return round2(sum)
    }
}

