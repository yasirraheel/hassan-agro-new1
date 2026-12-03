package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BusinessEntity
import com.example.data.local.ExpiryStatus
import com.example.data.local.PaymentMethod
import com.example.data.local.PricingTier
import com.example.data.local.ProductEntity
import com.example.data.local.StockReturnEntity
import com.example.data.local.StockReturnSettlementMode
import com.example.data.local.StockReturnStatus
import com.example.data.local.VendorEntity
import com.example.data.local.VendorLedgerMath
import com.example.data.local.VendorPurchaseSettlementMode
import com.example.data.local.VendorTransactionEntity
import com.example.data.local.calculateSuggestedTierPrices
import com.example.ui.components.AgriFilterChip
import com.example.ui.components.AppConfirmDeleteDialog
import com.example.ui.components.AppDatePickerDialog
import com.example.ui.components.CompactSearchBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.FormScreenDialog
import com.example.ui.components.PerformedByPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoCodeSmall
import com.example.ui.theme.MonoFigureMedium
import com.example.util.Formatters
import com.example.viewmodel.InventoryFilter
import java.util.concurrent.TimeUnit

enum class InventorySubTab(val label: String) {
    PRODUCTS("Products"),
    VENDORS("Vendors"),
    RETURNS("Returns")
}

@Composable
fun InventoryScreen(
    activeBusiness: BusinessEntity,
    products: List<ProductEntity>,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    stockReturns: List<StockReturnEntity>,
    activeFilter: InventoryFilter,
    onFilterChange: (InventoryFilter) -> Unit,
    onRequestScan: () -> Unit,
    pendingNewProductBarcode: String?,
    pendingRestockProduct: ProductEntity?,
    onClearScanPrompts: () -> Unit,
    onSaveProduct: (ProductEntity, Boolean, String, VendorPurchaseSettlementMode, String?) -> Unit,
    onSaveManualDraft: (ProductEntity) -> Unit = {},
    onRestockProduct: (String, Int, String, Long, Double?, Boolean, String, String?, String?, VendorPurchaseSettlementMode, String?) -> Unit,
    onDeleteProduct: (String) -> Unit,
    onSaveVendor: (VendorEntity) -> Unit,
    onDeleteVendor: (String, Boolean) -> Unit,
    onRecordVendorPayment: (String, Double, String, String, String?) -> Unit,
    onSubmitStockReturn: (String, String, String, Int, Double, Double, Double, String, String, String?) -> Unit,
    onApproveStockReturn: (String, StockReturnSettlementMode, String, String, String?) -> Unit,
    onRejectStockReturn: (String, String) -> Unit,
    onImportCsvFile: (Uri) -> Unit = {},
    onSaveProofImage: suspend (String, Uri) -> String?,
    requestedSubTab: InventorySubTab? = null,
    onConsumeRequestedSubTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeSubTab by remember { mutableStateOf(requestedSubTab ?: InventorySubTab.PRODUCTS) }
    androidx.compose.runtime.LaunchedEffect(requestedSubTab) {
        if (requestedSubTab != null) {
            activeSubTab = requestedSubTab
            onConsumeRequestedSubTab()
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showAddProductSheet by remember { mutableStateOf(false) }
    var quickRestockTarget by remember { mutableStateOf<ProductEntity?>(null) }
    var returnTargetProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var deleteTargetProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var triggerAddVendor by remember { mutableStateOf(false) }
    var triggerAddReturn by remember { mutableStateOf(false) }

    val pendingReturnCount = remember(stockReturns) {
        stockReturns.count { it.status.equals(StockReturnStatus.PENDING.name, ignoreCase = true) }
    }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportCsvFile(uri)
        }
    }
    val launchCsvPicker = {
        csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*"))
    }

    val customCategories = remember(activeBusiness.productCategoriesJson, activeBusiness.businessType) {
        activeBusiness.productCategories()
    }
    val visibleFilters = remember(activeBusiness.trackExpiry) {
        if (activeBusiness.trackExpiry) InventoryFilter.entries
        else listOf(InventoryFilter.ALL, InventoryFilter.LOW_STOCK)
    }

    val filteredProducts = remember(products, searchQuery, activeFilter, selectedCategory) {
        products.filter { p ->
            val matchesQuery = searchQuery.isBlank() ||
                p.name.contains(searchQuery, ignoreCase = true) ||
                p.brand.contains(searchQuery, ignoreCase = true) ||
                p.vendorName.contains(searchQuery, ignoreCase = true) ||
                p.barcode.contains(searchQuery, ignoreCase = true) ||
                p.batchNumber.contains(searchQuery, ignoreCase = true) ||
                p.category.contains(searchQuery, ignoreCase = true)
            val status = Formatters.expiryStatus(p.expiryDateMillis)
            val matchesFilter = when (activeFilter) {
                InventoryFilter.ALL -> true
                InventoryFilter.EXPIRING_SOON -> status == ExpiryStatus.EXPIRING_SOON
                InventoryFilter.EXPIRED -> status == ExpiryStatus.EXPIRED
                InventoryFilter.LOW_STOCK -> p.stockQty <= p.lowStockThreshold
            }
            val matchesCategory = selectedCategory == null || p.category.equals(selectedCategory, ignoreCase = true)
            matchesQuery && matchesFilter && matchesCategory
        }
    }

    val semantic = LocalSemanticColors.current

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            // Top Sub-Tab Switcher: Products | Vendors | Returns.
            // Every pill must read as a pill in BOTH states: selected is the
            // filled primary pill; unselected pills sit on the solid surface
            // color with a defined border (the old translucent surfaceVariant
            // fill was nearly invisible on the page background and the pills
            // read as floating text). Labels are the plain tab names so all
            // three fit fully without truncation; pending work on Returns is
            // signalled by the warning fill + border, and the counts
            // themselves are visible inside that tab. (There is no Imports
            // tab: CSV import is an upload action only, and the drafts it
            // creates are managed in the Products list.)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InventorySubTab.entries.forEach { tab ->
                    val selected = activeSubTab == tab
                    val hasPending = (tab == InventorySubTab.RETURNS && pendingReturnCount > 0)
                    val label = when (tab) {
                        InventorySubTab.PRODUCTS -> "Products"
                        InventorySubTab.VENDORS -> "Vendors"
                        InventorySubTab.RETURNS -> "Returns"
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { activeSubTab = tab }
                            .testTag("inventory_subtab_${tab.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            selected -> MaterialTheme.colorScheme.primary
                            hasPending -> semantic.warningBg
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                hasPending -> semantic.warningFg.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.outline
                            }
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                color = when {
                                    selected -> MaterialTheme.colorScheme.onPrimary
                                    hasPending -> semantic.warningFg
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            when (activeSubTab) {
                InventorySubTab.PRODUCTS -> {
                    // Compact Search + Matched Scan Button Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactSearchBar(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search product, vendor, SKU...",
                            testTagName = "inventory_search_input",
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onRequestScan,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("inventory_scan_button")
                        ) {
                            Text("Scan", maxLines = 1, softWrap = false)
                        }
                        // CSV purchase import shares the search row (it used
                        // to take a whole row of its own, pushing the product
                        // list down). Upload only: the file picker opens
                        // directly and the drafts appear in this list with a
                        // Draft badge.
                        OutlinedButton(
                            onClick = launchCsvPicker,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("inventory_import_csv_button")
                        ) {
                            Text("Import CSV", maxLines = 1, softWrap = false)
                        }
                    }

                    // Status Filter Chips (Expiry chips shown only when enabled for this business)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        visibleFilters.forEach { filter ->
                            AgriFilterChip(
                                selected = activeFilter == filter,
                                onClick = { onFilterChange(filter) },
                                label = filter.label,
                                modifier = Modifier.testTag("inventory_filter_${filter.name.lowercase()}")
                            )
                        }
                    }

                    // Custom Per-Business Category Filter Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AgriFilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = "All Categories"
                        )
                        customCategories.forEach { cat ->
                            AgriFilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                label = cat
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    if (filteredProducts.isEmpty()) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            EmptyStateCard(
                                icon = Icons.Default.Inventory2,
                                title = if (products.isEmpty()) "No inventory stock yet" else "No matching products",
                                subtitle = if (products.isEmpty())
                                    "Scan any product barcode or tap Add Product to manage inventory, stock alerts, and multi-tier pricing for ${activeBusiness.name}."
                                else
                                    "Try clearing your search or switching category/stock filter chips.",
                                actionLabel = if (products.isEmpty()) "Add Product" else null,
                                onAction = if (products.isEmpty()) { { showAddProductSheet = true } } else null,
                                actionTestTag = "inventory_empty_add_button"
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filteredProducts, key = { it.id }) { product ->
                                ProductStockCard(
                                    business = activeBusiness,
                                    product = product,
                                    onEdit = { editingProduct = product },
                                    onRestock = { quickRestockTarget = product },
                                    onReturnStock = { returnTargetProduct = product },
                                    onDelete = { deleteTargetProduct = product }
                                )
                            }
                        }
                    }
                }

                InventorySubTab.VENDORS -> {
                    VendorsTabContent(
                        activeBusiness = activeBusiness,
                        vendors = vendors,
                        vendorTransactions = vendorTransactions,
                        stockReturns = stockReturns,
                        onSaveVendor = onSaveVendor,
                        onDeleteVendor = onDeleteVendor,
                        onRecordVendorPayment = onRecordVendorPayment,
                        onSaveProofImage = onSaveProofImage,
                        showAddVendorExternal = triggerAddVendor,
                        onConsumeAddVendorExternal = { triggerAddVendor = false }
                    )
                }

                InventorySubTab.RETURNS -> {
                    StockReturnsTabContent(
                        activeBusiness = activeBusiness,
                        products = products,
                        vendors = vendors,
                        vendorTransactions = vendorTransactions,
                        stockReturns = stockReturns,
                        onSubmitStockReturn = onSubmitStockReturn,
                        onApproveStockReturn = onApproveStockReturn,
                        onRejectStockReturn = onRejectStockReturn,
                        onSaveVendor = onSaveVendor,
                        onSaveProofImage = onSaveProofImage,
                        showAddReturnExternal = triggerAddReturn,
                        onConsumeAddReturnExternal = { triggerAddReturn = false }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = {
                when (activeSubTab) {
                    InventorySubTab.PRODUCTS -> showAddProductSheet = true
                    InventorySubTab.VENDORS -> triggerAddVendor = true
                    InventorySubTab.RETURNS -> triggerAddReturn = true
                }
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("inventory_add_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add_item))
        }
    }

    if (showAddProductSheet || editingProduct != null || pendingNewProductBarcode != null) {
        ProductEditorDialog(
            business = activeBusiness,
            existing = editingProduct,
            prefilledBarcode = pendingNewProductBarcode,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            onQuickAddVendor = onSaveVendor,
            onSaveProofImage = onSaveProofImage,
            onSave = { saved, recordStockPurchase, paymentMethod, settlementMode, proofPath ->
                onSaveProduct(saved, recordStockPurchase, paymentMethod, settlementMode, proofPath)
                showAddProductSheet = false
                editingProduct = null
                onClearScanPrompts()
            },
            onAbandonDraft = onSaveManualDraft,
            onDismiss = {
                showAddProductSheet = false
                editingProduct = null
                onClearScanPrompts()
            }
        )
    }

    val restockItem = quickRestockTarget ?: pendingRestockProduct
    if (restockItem != null) {
        QuickRestockDialog(
            business = activeBusiness,
            product = restockItem,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            onQuickAddVendor = onSaveVendor,
            onSaveProofImage = onSaveProofImage,
            onConfirm = { qty, batch, expiry, unitCost, recordExpense, payMethod, vendId, vendName, settlementMode, proofPath ->
                onRestockProduct(
                    restockItem.id,
                    qty,
                    batch,
                    expiry,
                    unitCost,
                    recordExpense,
                    payMethod,
                    vendId,
                    vendName,
                    settlementMode,
                    proofPath
                )
                quickRestockTarget = null
                onClearScanPrompts()
            },
            onDismiss = {
                quickRestockTarget = null
                onClearScanPrompts()
            }
        )
    }

    returnTargetProduct?.let { target ->
        StockReturnEditorDialog(
            business = activeBusiness,
            products = products,
            preselectedProduct = target,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            onQuickAddVendor = onSaveVendor,
            onSaveProofImage = onSaveProofImage,
            onSubmit = { prodId, vendId, vendFallback, qty, rate, pct, cargo, reason, notes, proof ->
                onSubmitStockReturn(prodId, vendId, vendFallback, qty, rate, pct, cargo, reason, notes, proof)
                returnTargetProduct = null
                activeSubTab = InventorySubTab.RETURNS
            },
            onDismiss = { returnTargetProduct = null }
        )
    }

    deleteTargetProduct?.let { target ->
        AppConfirmDeleteDialog(
            title = "Delete Product?",
            itemLabel = target.name,
            message = "This will remove the product (${target.stockQty} units in stock) from ${activeBusiness.name}'s inventory. Past invoices will remain intact.",
            confirmText = "Delete",
            onConfirm = { onDeleteProduct(target.id) },
            onDismiss = { deleteTargetProduct = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductStockCard(
    business: BusinessEntity,
    product: ProductEntity,
    onEdit: () -> Unit,
    onRestock: () -> Unit,
    onReturnStock: () -> Unit,
    onDelete: () -> Unit
) {
    val isLowStock = product.stockQty <= product.lowStockThreshold
    val currency = business.resolvedCurrency()

    Surface(shadowElevation = 1.5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_card_${product.id}")
            .clickable(onClick = onEdit),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isLowStock) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(product.name)
                            if (product.packSize.isNotBlank()) append(" (${product.packSize})")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf(product.company.ifBlank { product.brand }, product.category, product.vendorName.takeIf { it.isNotBlank() }?.let { "Vendor: $it" } ?: "")
                            .filter { it.isNotBlank() }
                            .joinToString(" | "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (product.isDraft) {
                    // Imported, not yet completed: visible in the list with
                    // its stock figure, but not sellable until completed.
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LocalSemanticColors.current.warningBg,
                        border = BorderStroke(1.dp, LocalSemanticColors.current.warningFg.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "DRAFT",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = LocalSemanticColors.current.warningFg,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (business.trackExpiry) {
                    Spacer(Modifier.width(8.dp))
                    ExpiryBadge(expiryMillis = product.expiryDateMillis)
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (business.trackBatch && product.batchNumber.isNotBlank()) {
                        Text(
                            text = "${business.batchFieldLabel}: ${product.batchNumber}",
                            style = MonoCodeSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (product.barcode.isNotBlank()) {
                        Text(
                            text = "SKU: ${product.barcode}",
                            style = MonoCodeSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (product.performedByName.isNotBlank()) {
                        PerformedByPill(name = product.performedByName)
                    }
                }
                val semantic = LocalSemanticColors.current
                Text(
                    text = if (isLowStock) "Stock: ${product.stockQty} (Low)" else "Stock: ${product.stockQty}",
                    style = MonoFigureMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isLowStock) semantic.negativeFg else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            // 4-Tier Pricing Strip using this business's custom tier labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TierPricePill(business.tierLabel(PricingTier.MRP), product.mrpPrice, currency, Modifier.weight(1f))
                TierPricePill(business.tierLabel(PricingTier.DISTRIBUTOR), product.distributorPrice, currency, Modifier.weight(1f))
                TierPricePill(business.tierLabel(PricingTier.WHOLESALER), product.wholesalerPrice, currency, Modifier.weight(1f))
                TierPricePill(business.tierLabel(PricingTier.RETAIL), product.retailPrice, currency, Modifier.weight(1f))
            }

            Spacer(Modifier.height(8.dp))
            // One single row for all four actions (compact card-action
            // standard, app-wide: 6.dp gaps between buttons, 8.dp
            // horizontal content padding per side, text-only labels).
            // With the icons gone and the padding tightened, the four
            // labels fit one row even at 360.dp wide; the old FlowRow
            // wrapped Delete alone onto a second line, dangling at the
            // card's bottom-right under the + FAB.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (product.stockQty > 0) {
                    OutlinedButton(shape = RoundedCornerShape(12.dp),
                        onClick = onReturnStock,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("product_return_btn_${product.id}")
                    ) {
                        Text("Return", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onRestock,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Restock", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("product_edit_btn_${product.id}")
                ) {
                    Text("Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("product_delete_btn_${product.id}")
                ) {
                    Text("Delete", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun TierPricePill(label: String, price: Double, currency: String, modifier: Modifier = Modifier) {
    // Flat by design: no inner Surface/background inside the product card.
    // The four tier prices read as one plain strip on the card itself.
    Column(
        modifier = modifier.padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = Formatters.formatPkr(price, currency).removePrefix("$currency "),
            style = MonoCodeSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProductEditorDialog(
    business: BusinessEntity,
    existing: ProductEntity?,
    prefilledBarcode: String?,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    onQuickAddVendor: (VendorEntity) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onSave: (ProductEntity, Boolean, String, VendorPurchaseSettlementMode, String?) -> Unit,
    onAbandonDraft: (ProductEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultExpiry = remember { System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365) }
    val categories = remember(business.productCategoriesJson, business.businessType) {
        business.productCategories()
    }
    val paymentMethods = remember(business.paymentMethodsJson, business.businessType) {
        business.paymentMethods()
    }
    val pricingRules = remember(business.pricingRulesJson) { business.pricingRules() }
    val currency = business.resolvedCurrency()
    val semantic = LocalSemanticColors.current

    var name by remember { mutableStateOf(existing?.name ?: "") }
    // Brand and Company are ONE field (Company): the editor opens with
    // the stored Company, falling back to a legacy stored Brand so old
    // products keep showing their text. Brand itself is no longer an
    // input anywhere; its stored value is preserved on save.
    var company by remember {
        mutableStateOf(existing?.company?.takeIf { it.isNotBlank() } ?: existing?.brand ?: "")
    }
    var policy by remember { mutableStateOf(existing?.policy ?: "") }
    var selectedVendorId by remember { mutableStateOf(existing?.vendorId ?: "") }
    var selectedVendorName by remember { mutableStateOf(existing?.vendorName ?: "") }
    var vendorSettlementMode by remember {
        mutableStateOf(
            if (!existing?.vendorId.isNullOrBlank()) VendorPurchaseSettlementMode.VENDOR_ACCOUNT
            else VendorPurchaseSettlementMode.NONE
        )
    }
    var purchaseProofPath by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(existing?.category ?: categories.firstOrNull() ?: "General") }
    var packSize by remember { mutableStateOf(existing?.packSize ?: "") }
    var barcode by remember { mutableStateOf(existing?.barcode ?: prefilledBarcode ?: "") }
    var batchNumber by remember { mutableStateOf(existing?.batchNumber ?: "") }
    var expiryMillis by remember { mutableLongStateOf(existing?.expiryDateMillis ?: defaultExpiry) }
    var stockQty by remember { mutableStateOf(existing?.stockQty?.toString() ?: "0") }
    var lowStock by remember { mutableStateOf(existing?.lowStockThreshold?.toString() ?: "10") }
    var purchasePrice by remember { mutableStateOf(existing?.purchasePrice?.takeIf { it > 0 }?.toString() ?: "") }
    var recordStockPurchaseExpense by remember(existing?.id) { mutableStateOf(existing == null) }
    var purchasePaymentMethod by remember { mutableStateOf(paymentMethods.firstOrNull() ?: PaymentMethod.CASH.label) }
    var mrpPrice by remember { mutableStateOf(existing?.mrpPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var distPrice by remember { mutableStateOf(existing?.distributorPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var whlsPrice by remember { mutableStateOf(existing?.wholesalerPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var retailPrice by remember { mutableStateOf(existing?.retailPrice?.takeIf { it > 0 }?.toString() ?: "") }

    // Smart Pricing Calculator state (Settings Profit Margin -> Auto-populated 4 tiers).
    // Tax is NOT part of price building: it is applied exactly once, at POS
    // checkout, from Tax Settings. See computeLiveSuggestion().
    var marginMode by remember(existing?.id, business.id, business.pricingRulesJson) {
        mutableStateOf(pricingRules.ownerMarginMode)
    }
    var ownerMarginText by remember(existing?.id, business.id, business.pricingRulesJson) {
        mutableStateOf(Formatters.formatDecimal(pricingRules.ownerMarginValue))
    }
    var manualMrp by remember(existing?.id) { mutableStateOf(existing != null && existing.mrpPrice > 0.0) }
    var manualDist by remember(existing?.id) { mutableStateOf(existing != null && existing.distributorPrice > 0.0) }
    var manualWhls by remember(existing?.id) { mutableStateOf(existing != null && existing.wholesalerPrice > 0.0) }
    var manualRetail by remember(existing?.id) { mutableStateOf(existing != null && existing.retailPrice > 0.0) }

    var showDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun computeLiveSuggestion(): com.example.data.local.SuggestedTierPrices {
        val rawCost = purchasePrice.toDoubleOrNull() ?: 0.0
        val marginVal = ownerMarginText.toDoubleOrNull() ?: 0.0
        return calculateSuggestedTierPrices(
            purchasePrice = rawCost,
            // Always zero: the sales tax is charged once at checkout from
            // Tax Settings, never grossed into the product's tier prices.
            // (Every other call site - Settings preview, AppViewModel,
            // admin panel - already builds prices with zero tax.)
            taxRatePercent = 0.0,
            taxIncludedInCost = true,
            marginMode = marginMode,
            marginValue = marginVal,
            rules = pricingRules
        )
    }

    fun applyAutoSuggestions(forceAll: Boolean = false) {
        val suggested = computeLiveSuggestion()
        if (suggested.landedCost <= 0.0) {
            if (forceAll || !manualMrp) mrpPrice = ""
            if (forceAll || !manualDist) distPrice = ""
            if (forceAll || !manualWhls) whlsPrice = ""
            if (forceAll || !manualRetail) retailPrice = ""
            return
        }
        if (forceAll || !manualMrp) {
            mrpPrice = Formatters.formatDecimal(suggested.mrpPrice)
            if (forceAll) manualMrp = false
        }
        if (forceAll || !manualDist) {
            distPrice = Formatters.formatDecimal(suggested.distributorPrice)
            if (forceAll) manualDist = false
        }
        if (forceAll || !manualWhls) {
            whlsPrice = Formatters.formatDecimal(suggested.wholesalerPrice)
            if (forceAll) manualWhls = false
        }
        if (forceAll || !manualRetail) {
            retailPrice = Formatters.formatDecimal(suggested.retailPrice)
            if (forceAll) manualRetail = false
        }
    }

    // Automatically keep non-overridden 4-tier fields synced with Purchase Cost & Settings Profit Margin
    LaunchedEffect(purchasePrice, marginMode, ownerMarginText, pricingRules) {
        applyAutoSuggestions(forceAll = false)
    }

    // Unsaved-work rule: leaving this form without Save must not lose
    // what was typed. A NEW product with anything meaningful entered, or
    // an existing DRAFT being edited, is persisted back as a draft (same
    // is_draft flag and Draft badge as import drafts, no posting, not
    // sellable). An untouched new form creates nothing, and leaving an
    // ACTIVE product's edit changes nothing. Every exit path (close
    // button, system back) funnels through FormScreenDialog's onDismiss,
    // so this one wrapper covers them all.
    val buildAbandonedDraft: () -> ProductEntity? = {
        val editingDraft = existing?.isDraft == true
        if (existing != null && !editingDraft) {
            null
        } else {
            val meaningful = name.isNotBlank() || purchasePrice.isNotBlank() ||
                company.isNotBlank() || packSize.isNotBlank() ||
                batchNumber.isNotBlank() || barcode.isNotBlank() ||
                policy.isNotBlank() || selectedVendorId.isNotBlank() ||
                (stockQty.toIntOrNull() ?: 0) > 0
            if (existing == null && !meaningful) {
                null
            } else {
                (existing ?: ProductEntity(
                    businessId = business.id,
                    name = name.trim(),
                    expiryDateMillis = expiryMillis
                )).copy(
                    businessId = business.id,
                    name = name.trim().ifBlank { existing?.name ?: "Untitled product" },
                    brand = existing?.brand ?: "",
                    company = company.trim(),
                    policy = policy.trim(),
                    vendorId = selectedVendorId,
                    vendorName = selectedVendorName,
                    category = category,
                    packSize = packSize.trim(),
                    barcode = barcode.trim(),
                    batchNumber = batchNumber.trim(),
                    expiryDateMillis = expiryMillis,
                    stockQty = stockQty.toIntOrNull() ?: 0,
                    lowStockThreshold = lowStock.toIntOrNull() ?: 10,
                    purchasePrice = purchasePrice.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                    mrpPrice = mrpPrice.toDoubleOrNull() ?: 0.0,
                    distributorPrice = distPrice.toDoubleOrNull() ?: 0.0,
                    wholesalerPrice = whlsPrice.toDoubleOrNull() ?: 0.0,
                    retailPrice = retailPrice.toDoubleOrNull() ?: 0.0,
                    isDraft = true
                )
            }
        }
    }
    val handleDismiss: () -> Unit = {
        buildAbandonedDraft()?.let(onAbandonDraft)
        onDismiss()
    }

    FormScreenDialog(
        title = if (existing == null) "Add Product" else "Edit Product",
        subtitle = business.name,
        onDismiss = handleDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    if (name.isBlank()) {
                        validationError = "Please enter the product name"
                        return@Button
                    }
                    val cost = purchasePrice.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val suggested = computeLiveSuggestion()
                    val mrp = mrpPrice.toDoubleOrNull()?.takeIf { it > 0.0 }
                        ?: suggested.mrpPrice.takeIf { cost > 0.0 }
                        ?: 0.0
                    val retail = retailPrice.toDoubleOrNull()?.takeIf { it > 0.0 }
                        ?: suggested.retailPrice.takeIf { cost > 0.0 }
                        ?: mrp
                    val whls = whlsPrice.toDoubleOrNull()?.takeIf { it > 0.0 }
                        ?: suggested.wholesalerPrice.takeIf { cost > 0.0 }
                        ?: retail
                    val dist = distPrice.toDoubleOrNull()?.takeIf { it > 0.0 }
                        ?: suggested.distributorPrice.takeIf { cost > 0.0 }
                        ?: whls
                    val entity = (existing ?: ProductEntity(
                        businessId = business.id,
                        name = name.trim(),
                        expiryDateMillis = expiryMillis
                    )).copy(
                        businessId = business.id,
                        name = name.trim(),
                        brand = existing?.brand ?: "",
                        company = company.trim(),
                        policy = policy.trim(),
                        vendorId = selectedVendorId,
                        vendorName = selectedVendorName,
                        category = category,
                        packSize = packSize.trim(),
                        barcode = barcode.trim(),
                        batchNumber = batchNumber.trim(),
                        expiryDateMillis = expiryMillis,
                        stockQty = stockQty.toIntOrNull() ?: 0,
                        lowStockThreshold = lowStock.toIntOrNull() ?: 10,
                        purchasePrice = cost,
                        mrpPrice = mrp,
                        distributorPrice = dist,
                        wholesalerPrice = whls,
                        retailPrice = retail
                    )
                    val resolvedSettlement = if (selectedVendorId.isNotBlank()) vendorSettlementMode
                    else VendorPurchaseSettlementMode.NONE
                    onSave(entity, recordStockPurchaseExpense, purchasePaymentMethod, resolvedSettlement, purchaseProofPath)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_product_button")
            ) {
                Text(
                    text = if (existing == null) "Save Product" else "Update Product",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = { Text("Product Name *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text("Enter item name", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("product_name_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = company,
                onValueChange = { company = it },
                label = { Text("Company", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("product_company_input")
            )
            OutlinedTextField(
                value = packSize,
                onValueChange = { packSize = it },
                label = { Text(business.packSizeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = policy,
            onValueChange = { policy = it },
            label = { Text("Policy", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingText = {
                Text(
                    "Internal only - never printed on customer invoices",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            // Single-line like every other field in this form: the policy
            // is a one-line value, and minLines made its box render far
            // taller than the neighbouring fields.
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("product_policy_input")
        )

        VendorPickerSelector(
            business = business,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            selectedVendorId = selectedVendorId,
            selectedVendorName = selectedVendorName,
            onSelectVendor = { vendor ->
                selectedVendorId = vendor?.id.orEmpty()
                selectedVendorName = vendor?.name.orEmpty()
                vendorSettlementMode = if (vendor != null) {
                    VendorPurchaseSettlementMode.VENDOR_ACCOUNT
                } else {
                    VendorPurchaseSettlementMode.NONE
                }
            },
            onQuickAddVendor = onQuickAddVendor,
            onSaveProofImage = onSaveProofImage,
            label = "Supplier / Vendor Account (Optional)"
        )

        Text("Category", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                AgriFilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = cat
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = barcode,
                onValueChange = { barcode = it },
                label = { Text("Barcode / SKU", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (business.trackBatch) {
                OutlinedTextField(
                    value = batchNumber,
                    onValueChange = { batchNumber = it },
                    label = { Text(business.batchFieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (business.trackExpiry) {
            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                onClick = { showDatePicker = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("product_expiry_date_button")
            ) {
                Text(
                    text = "Expiry Date: ${Formatters.formatDate(expiryMillis)}",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = stockQty,
                onValueChange = { stockQty = it.filter { ch -> ch.isDigit() } },
                label = { Text("Stock Qty", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = lowStock,
                onValueChange = { lowStock = it.filter { ch -> ch.isDigit() } },
                label = { Text("Low Stock Alert", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = purchasePrice,
            onValueChange = {
                purchasePrice = it
                applyAutoSuggestions(forceAll = false)
            },
            label = { Text("Purchase / Cost Price per Unit ($currency)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("product_purchase_price_input")
        )

        // Live Stock Purchase Capital Summary & Auto-Log to Stock Purchase Expense
        val enteredQty = stockQty.toIntOrNull() ?: 0
        val addedQty = if (existing == null) enteredQty else (enteredQty - existing.stockQty).coerceAtLeast(0)
        val unitPurchaseCost = purchasePrice.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val totalAddedCost = addedQty * unitPurchaseCost
        if (addedQty > 0 && unitPurchaseCost > 0.0) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Total Stock Purchase Cost",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$addedQty units × ${Formatters.formatPkr(unitPurchaseCost, currency)} • Adds to Stock Asset Value",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = Formatters.formatPkr(totalAddedCost, currency),
                            style = MonoFigureMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recordStockPurchaseExpense = !recordStockPurchaseExpense },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = recordStockPurchaseExpense,
                            onCheckedChange = { recordStockPurchaseExpense = it },
                            modifier = Modifier.testTag("record_stock_purchase_checkbox")
                        )
                        Text(
                            text = "Log as 'Stock Purchase' ledger spend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (recordStockPurchaseExpense && (selectedVendorId.isBlank() || vendorSettlementMode != VendorPurchaseSettlementMode.VENDOR_ACCOUNT)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            paymentMethods.forEach { method ->
                                AgriFilterChip(
                                    selected = purchasePaymentMethod == method,
                                    onClick = { purchasePaymentMethod = method },
                                    label = method
                                )
                            }
                        }
                    }
                }
            }

            val linkedVendor = remember(vendors, selectedVendorId) {
                vendors.firstOrNull { it.id == selectedVendorId }
            }
            if (linkedVendor != null) {
                val vendorBal = remember(linkedVendor, vendorTransactions) {
                    VendorLedgerMath.computeVendorBalance(linkedVendor, vendorTransactions)
                }
                VendorPurchaseSettlementBox(
                    currency = currency,
                    vendorName = linkedVendor.name,
                    currentBalance = vendorBal,
                    purchaseTotal = totalAddedCost,
                    settlementMode = if (vendorSettlementMode == VendorPurchaseSettlementMode.NONE) {
                        VendorPurchaseSettlementMode.VENDOR_ACCOUNT
                    } else vendorSettlementMode,
                    onSettlementModeChange = { vendorSettlementMode = it },
                    proofImagePath = purchaseProofPath,
                    onSaveProofImage = onSaveProofImage,
                    onProofPathChange = { purchaseProofPath = it }
                )
            }
        }

        // Smart Cost & Margin Calculator (no tax: tax applies once, at checkout).
        // Flat section on the sheet itself (no tinted calculator box):
        // hairline dividers above and below separate it from the form fields.
        val liveSuggestion = computeLiveSuggestion()
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Smart Cost & Margin Calculator",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { applyAutoSuggestions(forceAll = true) },
                        enabled = (purchasePrice.toDoubleOrNull() ?: 0.0) > 0.0,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(30.dp)
                            .testTag("recalculate_tiers_button")
                    ) {
                        Text("Recalculate", style = MaterialTheme.typography.labelSmall)
                    }
                }

                // No tax controls here on purpose: tax is applied exactly
                // once, at POS checkout, from Tax Settings (default rate /
                // presets / auto-include). Baking the same tax into the
                // product prices at stock-add charged it twice.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AgriFilterChip(
                        selected = marginMode == "PERCENT",
                        onClick = {
                            marginMode = "PERCENT"
                            applyAutoSuggestions(forceAll = false)
                        },
                        label = "Profit %"
                    )
                    AgriFilterChip(
                        selected = marginMode == "FLAT",
                        onClick = {
                            marginMode = "FLAT"
                            applyAutoSuggestions(forceAll = false)
                        },
                        label = "Flat $currency"
                    )
                    OutlinedTextField(
                        value = ownerMarginText,
                        onValueChange = {
                            ownerMarginText = it
                            applyAutoSuggestions(forceAll = false)
                        },
                        // No floating label on this one field: it sits in a
                        // row with the Profit % / Flat pills, and a full
                        // labelled field towered over them. The placeholder
                        // carries the same words, the box is capped at pill
                        // height, and the helper sentence under the row
                        // still explains the margin.
                        placeholder = {
                            Text(
                                if (marginMode == "FLAT") "Min Profit ($currency)" else "Min Margin (%)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("owner_margin_input")
                    )
                }

                if (liveSuggestion.landedCost > 0.0) {
                    // Flat summary lines on the dialog itself, no tinted
                    // inner strip (no box-in-box anywhere in the app).
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Landed Cost: ${Formatters.formatPkr(liveSuggestion.landedCost, currency)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.positiveFg,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Base Floor: ${Formatters.formatPkr(liveSuggestion.baseFloorPrice, currency)}",
                                style = MonoCodeSmall,
                                color = semantic.positiveFg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Settings Steps: ${business.tierLabel(PricingTier.DISTRIBUTOR)} +${Formatters.formatDecimal(pricingRules.distributorStep)}% • ${business.tierLabel(PricingTier.WHOLESALER)} +${Formatters.formatDecimal(pricingRules.wholesalerStep)}% • ${business.tierLabel(PricingTier.RETAIL)} +${Formatters.formatDecimal(pricingRules.retailStep)}% • ${business.tierLabel(PricingTier.MRP)} +${Formatters.formatDecimal(pricingRules.mrpStep)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.positiveFg.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = "Enter Purchase Cost to auto-fill all 4 tiers using your Settings margin (${Formatters.formatDecimal(pricingRules.ownerMarginValue)}${if (pricingRules.ownerMarginMode == "FLAT") " $currency" else "%"}).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
            text = "Selling Prices ($currency) (Auto-filled & Editable)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = mrpPrice,
                onValueChange = {
                    mrpPrice = it
                    manualMrp = it.isNotBlank()
                },
                label = { Text(business.tierLabel(PricingTier.MRP), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    Text(
                        if (manualMrp) "Custom" else "Auto (+${Formatters.formatDecimal(pricingRules.mrpStep)}%)",
                        maxLines = 1
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("price_mrp_input")
            )
            OutlinedTextField(
                value = distPrice,
                onValueChange = {
                    distPrice = it
                    manualDist = it.isNotBlank()
                },
                label = { Text(business.tierLabel(PricingTier.DISTRIBUTOR), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    Text(
                        if (manualDist) "Custom" else "Auto (+${Formatters.formatDecimal(pricingRules.distributorStep)}%)",
                        maxLines = 1
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("price_distributor_input")
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = whlsPrice,
                onValueChange = {
                    whlsPrice = it
                    manualWhls = it.isNotBlank()
                },
                label = { Text(business.tierLabel(PricingTier.WHOLESALER), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    Text(
                        if (manualWhls) "Custom" else "Auto (+${Formatters.formatDecimal(pricingRules.wholesalerStep)}%)",
                        maxLines = 1
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("price_wholesaler_input")
            )
            OutlinedTextField(
                value = retailPrice,
                onValueChange = {
                    retailPrice = it
                    manualRetail = it.isNotBlank()
                },
                label = { Text(business.tierLabel(PricingTier.RETAIL), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = {
                    Text(
                        if (manualRetail) "Custom" else "Auto (+${Formatters.formatDecimal(pricingRules.retailStep)}%)",
                        maxLines = 1
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("price_retail_input")
            )
        }

        if (validationError != null) {
            Text(
                text = validationError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = expiryMillis,
            onDateSelected = { expiryMillis = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
private fun QuickRestockDialog(
    business: BusinessEntity,
    product: ProductEntity,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    onQuickAddVendor: (VendorEntity) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onConfirm: (Int, String, Long, Double?, Boolean, String, String?, String?, VendorPurchaseSettlementMode, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val paymentMethods = remember(business.paymentMethodsJson, business.businessType) {
        business.paymentMethods()
    }
    var addQty by remember { mutableStateOf("10") }
    var unitCostText by remember {
        mutableStateOf(product.purchasePrice.takeIf { it > 0.0 }?.toString() ?: "")
    }
    var selectedVendorId by remember { mutableStateOf(product.vendorId) }
    var selectedVendorName by remember { mutableStateOf(product.vendorName) }
    var vendorSettlementMode by remember {
        mutableStateOf(
            if (product.vendorId.isNotBlank()) VendorPurchaseSettlementMode.VENDOR_ACCOUNT
            else VendorPurchaseSettlementMode.NONE
        )
    }
    var purchaseProofPath by remember { mutableStateOf<String?>(null) }
    var recordExpense by remember { mutableStateOf(true) }
    var paymentMethod by remember { mutableStateOf(paymentMethods.firstOrNull() ?: PaymentMethod.CASH.label) }
    var batch by remember { mutableStateOf(product.batchNumber) }
    var expiryMillis by remember { mutableLongStateOf(product.expiryDateMillis) }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsedQty = addQty.toIntOrNull() ?: 0
    val parsedUnitCost = unitCostText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: product.purchasePrice
    val totalRestockCost = parsedQty * parsedUnitCost

    FormScreenDialog(
        title = "Quick Stock-In",
        subtitle = "${product.name} | Current stock: ${product.stockQty}",
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    if (parsedQty > 0) {
                        val resolvedSettlement = if (selectedVendorId.isNotBlank()) {
                            if (vendorSettlementMode == VendorPurchaseSettlementMode.NONE) {
                                VendorPurchaseSettlementMode.VENDOR_ACCOUNT
                            } else vendorSettlementMode
                        } else {
                            VendorPurchaseSettlementMode.NONE
                        }
                        onConfirm(
                            parsedQty,
                            batch.trim(),
                            expiryMillis,
                            unitCostText.toDoubleOrNull()?.takeIf { it > 0.0 },
                            recordExpense,
                            paymentMethod,
                            selectedVendorId,
                            selectedVendorName,
                            resolvedSettlement,
                            purchaseProofPath
                        )
                    }
                },
                enabled = parsedQty > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_restock_button")
            ) {
                Text(
                    text = if (totalRestockCost > 0.0) "Add Stock (${Formatters.formatCompactPkr(totalRestockCost, currency)})" else "Add Stock",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    ) {
        VendorPickerSelector(
            business = business,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            selectedVendorId = selectedVendorId,
            selectedVendorName = selectedVendorName,
            onSelectVendor = { vendor ->
                selectedVendorId = vendor?.id.orEmpty()
                selectedVendorName = vendor?.name.orEmpty()
                vendorSettlementMode = if (vendor != null) {
                    VendorPurchaseSettlementMode.VENDOR_ACCOUNT
                } else {
                    VendorPurchaseSettlementMode.NONE
                }
            },
            onQuickAddVendor = onQuickAddVendor,
            onSaveProofImage = onSaveProofImage,
            label = "Purchasing From Vendor"
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = addQty,
                onValueChange = { addQty = it.filter { c -> c.isDigit() } },
                label = { Text("Qty to Add *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("restock_qty_input")
            )
            OutlinedTextField(
                value = unitCostText,
                onValueChange = { unitCostText = it },
                label = { Text("Unit Cost ($currency)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("restock_unit_cost_input")
            )
        }

        if (totalRestockCost > 0.0) {
            val linkedVendor = remember(vendors, selectedVendorId) {
                vendors.firstOrNull { it.id == selectedVendorId }
            }
            if (linkedVendor != null) {
                val vendorBal = remember(linkedVendor, vendorTransactions) {
                    VendorLedgerMath.computeVendorBalance(linkedVendor, vendorTransactions)
                }
                VendorPurchaseSettlementBox(
                    currency = currency,
                    vendorName = linkedVendor.name,
                    currentBalance = vendorBal,
                    purchaseTotal = totalRestockCost,
                    settlementMode = if (vendorSettlementMode == VendorPurchaseSettlementMode.NONE) {
                        VendorPurchaseSettlementMode.VENDOR_ACCOUNT
                    } else vendorSettlementMode,
                    onSettlementModeChange = { vendorSettlementMode = it },
                    proofImagePath = purchaseProofPath,
                    onSaveProofImage = onSaveProofImage,
                    onProofPathChange = { purchaseProofPath = it }
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Total Purchase Cost ($parsedQty x ${Formatters.formatPkr(parsedUnitCost, currency)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = Formatters.formatPkr(totalRestockCost, currency),
                            style = MonoFigureMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { recordExpense = !recordExpense },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = recordExpense,
                            onCheckedChange = { recordExpense = it },
                            modifier = Modifier.testTag("restock_record_expense_checkbox")
                        )
                        Text(
                            text = "Record as 'Stock Purchase' ledger spend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (recordExpense && (selectedVendorId.isBlank() || vendorSettlementMode != VendorPurchaseSettlementMode.VENDOR_ACCOUNT)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            paymentMethods.forEach { method ->
                                AgriFilterChip(
                                    selected = paymentMethod == method,
                                    onClick = { paymentMethod = method },
                                    label = method
                                )
                            }
                        }
                    }
                }
            }
        }

        if (business.trackBatch) {
            OutlinedTextField(
                value = batch,
                onValueChange = { batch = it },
                label = { Text(business.batchFieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (business.trackExpiry) {
            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                onClick = { showDatePicker = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = "Expiry: ${Formatters.formatDate(expiryMillis)}",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = expiryMillis,
            onDateSelected = { expiryMillis = it },
            onDismiss = { showDatePicker = false }
        )
    }
}
