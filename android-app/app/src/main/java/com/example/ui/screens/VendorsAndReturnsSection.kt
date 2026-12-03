package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AssignmentReturn
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BusinessEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.StockReturnEntity
import com.example.data.local.StockReturnSettlementMode
import com.example.data.local.StockReturnStatus
import com.example.data.local.VendorEntity
import com.example.data.local.VendorLedgerMath
import com.example.data.local.VendorPurchaseSettlementMode
import com.example.data.local.VendorTransactionEntity
import com.example.data.local.VendorTransactionType
import com.example.ui.components.AgriFilterChip
import com.example.ui.components.AppConfirmDeleteDialog
import com.example.ui.components.CompactSearchBar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FormScreenDialog
import com.example.ui.components.PerformedByPill
import com.example.ui.components.ProofImagePickerCard
import com.example.ui.components.ProofImageViewerDialog
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoCodeSmall
import com.example.ui.theme.MonoFigureMedium
import com.example.util.Formatters
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@Composable
fun VendorPickerSelector(
    business: BusinessEntity,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    selectedVendorId: String,
    selectedVendorName: String,
    onSelectVendor: (VendorEntity?) -> Unit,
    onQuickAddVendor: (VendorEntity) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    label: String = "Supplier / Vendor",
    modifier: Modifier = Modifier
) {
    val currency = business.resolvedCurrency()
    val semantic = LocalSemanticColors.current
    var showPickerDialog by remember { mutableStateOf(false) }
    var showCreateVendorDialog by remember { mutableStateOf(false) }

    val selectedVendor = remember(vendors, selectedVendorId) {
        vendors.firstOrNull { it.id == selectedVendorId }
    }
    val selectedBalance = remember(selectedVendor, vendorTransactions) {
        selectedVendor?.let { VendorLedgerMath.computeVendorBalance(it, vendorTransactions) }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { showPickerDialog = true }
            .testTag("vendor_picker_selector"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Storefront,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = selectedVendor?.name
                        ?: selectedVendorName.ifBlank { "No vendor linked (Tap to select)" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selectedVendor != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selectedVendor != null) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selectedBalance != null) {
                    val balText = when {
                        selectedBalance > 0.01 -> "Advance Balance: +${Formatters.formatPkr(selectedBalance, currency)}"
                        selectedBalance < -0.01 -> "Payable Due: ${Formatters.formatPkr(abs(selectedBalance), currency)}"
                        else -> "Account Balance: Settled (${Formatters.formatPkr(0.0, currency)})"
                    }
                    val balColor = when {
                        selectedBalance > 0.01 -> semantic.positiveFg
                        selectedBalance < -0.01 -> semantic.negativeFg
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = balText,
                        style = MaterialTheme.typography.labelSmall,
                        color = balColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selectedVendor != null || selectedVendorName.isNotBlank()) {
                IconButton(
                    onClick = { onSelectVendor(null) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear vendor",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = "Choose vendor",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showPickerDialog) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(vendors, search) {
            vendors.filter { v ->
                search.isBlank() ||
                    v.name.contains(search, ignoreCase = true) ||
                    v.companyName.contains(search, ignoreCase = true) ||
                    v.phone.contains(search, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showPickerDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Select Vendor", style = MaterialTheme.typography.titleMedium)
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = {
                            showPickerDialog = false
                            showCreateVendorDialog = true
                        },
                        modifier = Modifier.testTag("vendor_picker_quick_add_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactSearchBar(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = "Search vendor or company...",
                        testTagName = "vendor_picker_search"
                    )
                    if (filtered.isEmpty()) {
                        Text(
                            text = if (vendors.isEmpty()) "No vendors added yet. Tap '+ New' to create a vendor account."
                            else "No matching vendors found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selectedVendorId.isBlank()) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectVendor(null)
                                            showPickerDialog = false
                                        }
                                ) {
                                    Text(
                                        text = "No Vendor Linked",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                            items(filtered, key = { it.id }) { vendor ->
                                val balance = VendorLedgerMath.computeVendorBalance(vendor, vendorTransactions)
                                val isChosen = vendor.id == selectedVendorId
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isChosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = if (isChosen) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectVendor(vendor)
                                            showPickerDialog = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = vendor.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (vendor.companyName.isNotBlank() || vendor.phone.isNotBlank()) {
                                                Text(
                                                    text = listOf(vendor.companyName, vendor.phone)
                                                        .filter { it.isNotBlank() }
                                                        .joinToString(" | "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        VendorBalanceChip(balance = balance, currency = currency)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(shape = RoundedCornerShape(12.dp), onClick = { showPickerDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showCreateVendorDialog) {
        VendorEditorDialog(
            business = business,
            existing = null,
            onSaveProofImage = onSaveProofImage,
            onSave = { newVendor ->
                onQuickAddVendor(newVendor)
                onSelectVendor(newVendor)
                showCreateVendorDialog = false
            },
            onDismiss = { showCreateVendorDialog = false }
        )
    }
}

@Composable
fun VendorBalanceChip(
    balance: Double,
    currency: String,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticColors.current
    val (bg, fg, label) = when {
        balance > 0.01 -> Triple(
            semantic.positiveBg,
            semantic.positiveFg,
            "Adv +${Formatters.formatCompactPkr(balance, currency)}"
        )
        balance < -0.01 -> Triple(
            semantic.negativeBg,
            semantic.negativeFg,
            "Due -${Formatters.formatCompactPkr(abs(balance), currency)}"
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Settled"
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = label,
            style = MonoCodeSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/**
 * Reusable vendor account settlement box inside Add Product and Quick Restock dialogs.
 * Prevents accounting duplication by clearly showing how the vendor balance updates.
 */
@Composable
fun VendorPurchaseSettlementBox(
    currency: String,
    vendorName: String,
    currentBalance: Double,
    purchaseTotal: Double,
    settlementMode: VendorPurchaseSettlementMode,
    onSettlementModeChange: (VendorPurchaseSettlementMode) -> Unit,
    proofImagePath: String?,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onProofPathChange: (String?) -> Unit
) {
    val semantic = LocalSemanticColors.current
    val scope = rememberCoroutineScope()
    val projectedAfter = if (settlementMode == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
        VendorLedgerMath.round2(currentBalance - purchaseTotal)
    } else {
        currentBalance
    }

    // Flat section on the host sheet itself (no tinted settlement box):
    // a hairline divider separates it from the fields above it.
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Vendor Settlement: $vendorName",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VendorBalanceChip(balance = currentBalance, currency = currency)
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AgriFilterChip(
                    selected = settlementMode == VendorPurchaseSettlementMode.VENDOR_ACCOUNT,
                    onClick = { onSettlementModeChange(VendorPurchaseSettlementMode.VENDOR_ACCOUNT) },
                    label = "Deduct Vendor Balance",
                    modifier = Modifier.testTag("vendor_settle_account_chip")
                )
                AgriFilterChip(
                    selected = settlementMode == VendorPurchaseSettlementMode.DIRECT_PAYMENT,
                    onClick = { onSettlementModeChange(VendorPurchaseSettlementMode.DIRECT_PAYMENT) },
                    label = "Paid Direct (Cash/Bank)",
                    modifier = Modifier.testTag("vendor_settle_direct_chip")
                )
            }

            val summaryText = when (settlementMode) {
                VendorPurchaseSettlementMode.VENDOR_ACCOUNT -> {
                    val afterText = when {
                        projectedAfter > 0.01 -> "Remaining Advance: +${Formatters.formatPkr(projectedAfter, currency)}"
                        projectedAfter < -0.01 -> "Payable Due to Vendor: ${Formatters.formatPkr(abs(projectedAfter), currency)}"
                        else -> "Vendor Account Settled (${Formatters.formatPkr(0.0, currency)})"
                    }
                    "Deducts ${Formatters.formatPkr(purchaseTotal, currency)} from $vendorName balance. $afterText"
                }
                VendorPurchaseSettlementMode.DIRECT_PAYMENT -> {
                    "Logs purchase & immediate payment in $vendorName history. Net vendor balance stays unchanged."
                }
                VendorPurchaseSettlementMode.NONE -> ""
            }
            if (summaryText.isNotBlank()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settlementMode == VendorPurchaseSettlementMode.VENDOR_ACCOUNT && projectedAfter < -0.01) {
                        semantic.warningFg
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            ProofImagePickerCard(
                label = "Purchase / Payment Proof (Optional)",
                imagePath = proofImagePath,
                onPickImageUri = { uri ->
                    scope.launch {
                        onSaveProofImage("purchase_proof", uri)?.let(onProofPathChange)
                    }
                },
                onRemoveImage = { onProofPathChange(null) },
                testTagPrefix = "purchase_proof"
            )
    }
}

@Composable
fun VendorsTabContent(
    activeBusiness: BusinessEntity,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    stockReturns: List<StockReturnEntity>,
    onSaveVendor: (VendorEntity) -> Unit,
    onDeleteVendor: (String, Boolean) -> Unit,
    onRecordVendorPayment: (String, Double, String, String, String?) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    showAddVendorExternal: Boolean,
    onConsumeAddVendorExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = activeBusiness.resolvedCurrency()
    val semantic = LocalSemanticColors.current

    var searchQuery by remember { mutableStateOf("") }
    var editingVendor by remember { mutableStateOf<VendorEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var ledgerVendorId by remember { mutableStateOf<String?>(null) }
    var payVendorTarget by remember { mutableStateOf<VendorEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<VendorEntity?>(null) }

    if (showAddVendorExternal && !showAddDialog) {
        showAddDialog = true
        onConsumeAddVendorExternal()
    }

    val vendorSummaries = remember(vendors, vendorTransactions, stockReturns) {
        vendors.map { v ->
            val bal = VendorLedgerMath.computeVendorBalance(v, vendorTransactions)
            val pendingRet = VendorLedgerMath.computeVendorPendingReturns(v.id, stockReturns)
            val txCount = vendorTransactions.count { !it.isDeleted && it.vendorId == v.id }
            Triple(v, bal, Pair(pendingRet, txCount))
        }
    }

    val totalAdvance = remember(vendorSummaries) {
        vendorSummaries.filter { it.second > 0.0 }.sumOf { it.second }
    }
    val totalPayable = remember(vendorSummaries) {
        vendorSummaries.filter { it.second < 0.0 }.sumOf { abs(it.second) }
    }
    val totalPendingReturns = remember(vendorSummaries) {
        vendorSummaries.sumOf { it.third.first }
    }

    val filteredVendors = remember(vendorSummaries, searchQuery) {
        vendorSummaries.filter { (v, _, _) ->
            searchQuery.isBlank() ||
                v.name.contains(searchQuery, ignoreCase = true) ||
                v.companyName.contains(searchQuery, ignoreCase = true) ||
                v.phone.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // KPI Summary Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VendorKpiTile(
                label = "Advance With Vendors",
                value = Formatters.formatCompactPkr(totalAdvance, currency),
                bg = semantic.positiveBg,
                fg = semantic.positiveFg,
                modifier = Modifier.weight(1f)
            )
            VendorKpiTile(
                label = "Payable Due",
                value = Formatters.formatCompactPkr(totalPayable, currency),
                bg = semantic.negativeBg,
                fg = semantic.negativeFg,
                modifier = Modifier.weight(1f)
            )
            VendorKpiTile(
                label = "Pending Returns",
                value = Formatters.formatCompactPkr(totalPendingReturns, currency),
                bg = semantic.warningBg,
                fg = semantic.warningFg,
                modifier = Modifier.weight(1f)
            )
        }

        CompactSearchBar(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search vendors, companies, phone...",
            testTagName = "vendors_search_input",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Spacer(Modifier.height(4.dp))

        if (filteredVendors.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.Storefront,
                    title = if (vendors.isEmpty()) "No vendor accounts yet" else "No matching vendors",
                    subtitle = if (vendors.isEmpty())
                        "Create vendor accounts to track advance balances, upload payment proofs, deduct stock purchases automatically, and manage supplier return credits."
                    else
                        "Try a different search keyword.",
                    actionLabel = if (vendors.isEmpty()) "Add Vendor" else null,
                    onAction = if (vendors.isEmpty()) { { showAddDialog = true } } else null,
                    actionTestTag = "vendors_empty_add_btn"
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredVendors, key = { it.first.id }) { (vendor, balance, meta) ->
                    val (pendingReturnAmt, txCount) = meta
                    VendorAccountCard(
                        vendor = vendor,
                        balance = balance,
                        pendingReturnAmount = pendingReturnAmt,
                        transactionCount = txCount,
                        currency = currency,
                        onOpenLedger = { ledgerVendorId = vendor.id },
                        onRecordPayment = { payVendorTarget = vendor },
                        onEdit = { editingVendor = vendor },
                        onDelete = { deleteTarget = vendor }
                    )
                }
            }
        }
    }

    if (showAddDialog || editingVendor != null) {
        VendorEditorDialog(
            business = activeBusiness,
            existing = editingVendor,
            onSaveProofImage = onSaveProofImage,
            onSave = { saved ->
                onSaveVendor(saved)
                showAddDialog = false
                editingVendor = null
            },
            onDismiss = {
                showAddDialog = false
                editingVendor = null
            }
        )
    }

    val activeLedgerVendor = remember(ledgerVendorId, vendors) {
        vendors.firstOrNull { it.id == ledgerVendorId }
    }
    if (activeLedgerVendor != null) {
        VendorLedgerDialog(
            business = activeBusiness,
            vendor = activeLedgerVendor,
            transactions = vendorTransactions.filter { it.vendorId == activeLedgerVendor.id },
            stockReturns = stockReturns.filter { it.vendorId == activeLedgerVendor.id },
            onRecordPayment = { amount, method, notes, proof ->
                onRecordVendorPayment(activeLedgerVendor.id, amount, method, notes, proof)
            },
            onSaveProofImage = onSaveProofImage,
            onDismiss = { ledgerVendorId = null }
        )
    }

    payVendorTarget?.let { target ->
        RecordVendorPaymentDialog(
            business = activeBusiness,
            vendor = target,
            currentBalance = VendorLedgerMath.computeVendorBalance(target, vendorTransactions),
            onSaveProofImage = onSaveProofImage,
            onConfirm = { amount, method, notes, proof ->
                onRecordVendorPayment(target.id, amount, method, notes, proof)
                payVendorTarget = null
            },
            onDismiss = { payVendorTarget = null }
        )
    }

    deleteTarget?.let { target ->
        // Delete-scope choice: vendor only (safe default) or vendor + its
        // products. Ledger, invoices and expenses are financial history and
        // are never deleted either way; everything is a soft delete.
        val targetBalance = filteredVendors.firstOrNull { it.first.id == target.id }?.second ?: 0.0
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Vendor?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (targetBalance < -0.01) {
                        Text(
                            "Warning: Payable outstanding to this vendor: ${Formatters.formatCurrency(kotlin.math.abs(targetBalance))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (targetBalance > 0.01) {
                        Text(
                            "Warning: Advance held with this vendor: ${Formatters.formatCurrency(targetBalance)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "Vendor Only: products stay in stock, ledger and history stay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Vendor & Products: its products are archived too. Ledger, invoices and expenses always stay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = { onDeleteVendor(target.id, false); deleteTarget = null },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete Vendor Only") }
                    Button(
                        onClick = { onDeleteVendor(target.id, true); deleteTarget = null },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete Vendor & Products") }
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VendorKpiTile(
    label: String,
    value: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = bg
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MonoFigureMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VendorAccountCard(
    vendor: VendorEntity,
    balance: Double,
    pendingReturnAmount: Double,
    transactionCount: Int,
    currency: String,
    onOpenLedger: () -> Unit,
    onRecordPayment: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    Surface(shadowElevation = 1.5.dp, 
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenLedger)
            .testTag("vendor_card_${vendor.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vendor.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = listOf(vendor.companyName, vendor.phone)
                        .filter { it.isNotBlank() }
                        .joinToString(" | ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                VendorBalanceChip(balance = balance, currency = currency)
            }

            if (pendingReturnAmount > 0.01) {
                Spacer(Modifier.height(8.dp))
                // Flat row on the card itself (no tinted inner strip):
                // state is carried by the warning text color only.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.HourglassTop,
                        contentDescription = null,
                        tint = semantic.warningFg,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Pending Return Approval: ${Formatters.formatPkr(pendingReturnAmount, currency)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.warningFg
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            // Entries line on its own line, actions on their own row below:
            // the old single row squeezed the text and all four buttons into
            // one line and they touched each other. With zero entries the line
            // becomes a small designed empty state, flat on the card itself
            // (muted icon + line, never a box inside the card).
            if (transactionCount == 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "No ledger entries yet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "$transactionCount ledger ${if (transactionCount == 1) "entry" else "entries"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onRecordPayment,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("vendor_add_payment_btn_${vendor.id}")
                ) {
                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add Funds", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onOpenLedger,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("vendor_ledger_btn_${vendor.id}")
                ) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Ledger", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("vendor_edit_btn_${vendor.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("vendor_delete_btn_${vendor.id}")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Delete", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun VendorEditorDialog(
    business: BusinessEntity,
    existing: VendorEntity?,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onSave: (VendorEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var companyName by remember { mutableStateOf(existing?.companyName ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var isOpeningAdvance by remember { mutableStateOf((existing?.openingBalance ?: 0.0) >= 0.0) }
    var openingBalanceText by remember {
        mutableStateOf(
            existing?.openingBalance?.let { if (abs(it) > 0.0) Formatters.formatDecimal(abs(it)) else "" } ?: ""
        )
    }
    var openingProofPath by remember { mutableStateOf(existing?.openingProofImagePath) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    FormScreenDialog(
        title = if (existing == null) "Create Vendor Account" else "Edit Vendor Account",
        subtitle = business.name,
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    if (name.isBlank()) {
                        errorMsg = "Please enter the vendor or supplier name"
                        return@Button
                    }
                    val rawAmt = openingBalanceText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val signedOpening = if (isOpeningAdvance) rawAmt else -rawAmt
                    val entity = (existing ?: VendorEntity(
                        businessId = business.id,
                        name = name.trim()
                    )).copy(
                        businessId = business.id,
                        name = name.trim(),
                        companyName = companyName.trim(),
                        phone = phone.trim(),
                        email = email.trim(),
                        address = address.trim(),
                        openingBalance = VendorLedgerMath.round2(signedOpening),
                        openingProofImagePath = openingProofPath,
                        notes = notes.trim()
                    )
                    onSave(entity)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_vendor_button")
            ) {
                Text(if (existing == null) "Add Vendor" else "Update Vendor")
            }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; errorMsg = null },
            label = { Text("Vendor / Supplier Name *") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vendor_name_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = companyName,
                onValueChange = { companyName = it },
                label = { Text("Company Name") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email (Optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Address / City") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // Flat section on the sheet itself (no tinted group box): a hairline
        // divider and the section title separate it from the fields above.
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
                Text(
                    text = "Opening Account Balance ($currency)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgriFilterChip(
                        selected = isOpeningAdvance,
                        onClick = { isOpeningAdvance = true },
                        label = "Advance With Vendor (+)",
                        modifier = Modifier.testTag("vendor_opening_advance_chip")
                    )
                    AgriFilterChip(
                        selected = !isOpeningAdvance,
                        onClick = { isOpeningAdvance = false },
                        label = "Payable Due (-)",
                        modifier = Modifier.testTag("vendor_opening_payable_chip")
                    )
                }
                OutlinedTextField(
                    value = openingBalanceText,
                    onValueChange = { openingBalanceText = it },
                    label = {
                        Text(
                            if (isOpeningAdvance) "Advance Balance Amount ($currency)"
                            else "Payable Due Amount ($currency)"
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vendor_opening_balance_input")
                )
                ProofImagePickerCard(
                    label = "Proof of Opening Balance / Payment",
                    imagePath = openingProofPath,
                    onPickImageUri = { uri ->
                        scope.launch {
                            onSaveProofImage("vendor_opening", uri)?.let { openingProofPath = it }
                        }
                    },
                    onRemoveImage = { openingProofPath = null },
                    testTagPrefix = "vendor_opening_proof"
                )
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Account Notes") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMsg != null) {
            Text(
                text = errorMsg!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun RecordVendorPaymentDialog(
    business: BusinessEntity,
    vendor: VendorEntity,
    currentBalance: Double,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onConfirm: (Double, String, String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val paymentMethods = remember(business.paymentMethodsJson, business.businessType) {
        business.paymentMethods()
    }
    val scope = rememberCoroutineScope()

    var amountText by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf(paymentMethods.firstOrNull() ?: PaymentMethod.BANK.label) }
    var notes by remember { mutableStateOf("") }
    var proofImagePath by remember { mutableStateOf<String?>(null) }

    val parsedAmount = amountText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val projectedBalance = VendorLedgerMath.round2(currentBalance + parsedAmount)

    FormScreenDialog(
        title = "Add Payment / Advance",
        subtitle = vendor.name,
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    if (parsedAmount > 0.0) {
                        onConfirm(parsedAmount, paymentMethod, notes.trim(), proofImagePath)
                    }
                },
                enabled = parsedAmount > 0.0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_vendor_payment_btn")
            ) {
                Text(
                    if (parsedAmount > 0.0) "Record Payment (${Formatters.formatCompactPkr(parsedAmount, currency)})"
                    else "Record Payment"
                )
            }
        }
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Current Balance", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VendorBalanceChip(balance = currentBalance, currency = currency)
                }
                if (parsedAmount > 0.0) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Balance After Payment", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        VendorBalanceChip(balance = projectedBalance, currency = currency)
                    }
                }
            }
        }

        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text("Amount Paid to Vendor ($currency) *") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vendor_payment_amount_input")
        )

        Text("Payment Method", style = MaterialTheme.typography.labelLarge)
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

        ProofImagePickerCard(
            label = "Proof of Payment (Bank Slip / Receipt)",
            imagePath = proofImagePath,
            onPickImageUri = { uri ->
                scope.launch {
                    onSaveProofImage("vendor_payment", uri)?.let { proofImagePath = it }
                }
            },
            onRemoveImage = { proofImagePath = null },
            testTagPrefix = "vendor_payment_proof"
        )

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Reference / Transaction Notes") },
            placeholder = { Text("e.g., Bank transfer ref, deposit slip #...") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun VendorLedgerDialog(
    business: BusinessEntity,
    vendor: VendorEntity,
    transactions: List<VendorTransactionEntity>,
    stockReturns: List<StockReturnEntity>,
    onRecordPayment: (Double, String, String, String?) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val semantic = LocalSemanticColors.current
    val currentBalance = remember(vendor, transactions) {
        VendorLedgerMath.computeVendorBalance(vendor, transactions)
    }
    val pendingReturnsAmt = remember(vendor.id, stockReturns) {
        VendorLedgerMath.computeVendorPendingReturns(vendor.id, stockReturns)
    }
    var showAddPayment by remember { mutableStateOf(false) }
    var previewProofPair by remember { mutableStateOf<Pair<String, String>?>(null) }

    FormScreenDialog(
        title = vendor.name,
        subtitle = vendor.companyName.ifBlank { "Vendor Account Ledger" },
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = { showAddPayment = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("ledger_add_payment_btn")
            ) {
                Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add Payment")
            }
        }
    ) {
        // Balance Hero Card
        Surface(
            shape = MaterialTheme.shapes.large,
            color = when {
                currentBalance > 0.01 -> semantic.positiveBg
                currentBalance < -0.01 -> semantic.negativeBg
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val fg = when {
                    currentBalance > 0.01 -> semantic.positiveFg
                    currentBalance < -0.01 -> semantic.negativeFg
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = when {
                        currentBalance > 0.01 -> "Available Advance With Vendor"
                        currentBalance < -0.01 -> "Payable Due to Vendor"
                        else -> "Account Balance Settled"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = fg.copy(alpha = 0.85f)
                )
                Text(
                    text = Formatters.formatPkr(abs(currentBalance), currency),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = fg
                )
                if (vendor.phone.isNotBlank() || vendor.address.isNotBlank()) {
                    Text(
                        text = listOf(vendor.phone, vendor.address).filter { it.isNotBlank() }.joinToString(" | "),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg.copy(alpha = 0.8f)
                    )
                }
            }
        }

        if (pendingReturnsAmt > 0.01) {
            // Flat row on the sheet itself (no tinted warning box): the
            // warning state is carried by the text and icon color only.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.HourglassTop, contentDescription = null, tint = semantic.warningFg)
                Column {
                    Text(
                        text = "Pending Stock Return Approval",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = semantic.warningFg
                    )
                    Text(
                        text = "${Formatters.formatPkr(pendingReturnsAmt, currency)} awaiting company confirmation (not yet added to balance)",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.warningFg
                    )
                }
            }
        }

        // Opening Balance Base Entry: plain row on the sheet, no inner box.
        if (abs(vendor.openingBalance) > 0.01 || !vendor.openingProofImagePath.isNullOrBlank()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Opening Balance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = Formatters.formatDate(vendor.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!vendor.openingProofImagePath.isNullOrBlank() && File(vendor.openingProofImagePath).exists()) {
                            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                onClick = { previewProofPair = "Opening Balance Proof" to vendor.openingProofImagePath },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Proof", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(
                            text = (if (vendor.openingBalance >= 0) "+" else "-") + Formatters.formatPkr(abs(vendor.openingBalance), currency),
                            style = MonoFigureMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (vendor.openingBalance >= 0) semantic.positiveFg else semantic.negativeFg
                        )
                    }
                }
            }
        }

        Text(
            text = "Transaction History (${transactions.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        if (transactions.isEmpty()) {
            Text(
                text = "No transactions recorded yet. Add a payment or purchase stock linked to ${vendor.name}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            transactions.forEach { tx ->
                val txType = VendorTransactionType.fromName(tx.type)
                val isPositive = tx.signedAmount > 0.01
                val isNegative = tx.signedAmount < -0.01
                val amountColor = when {
                    isPositive -> semantic.positiveFg
                    isNegative -> semantic.negativeFg
                    else -> MaterialTheme.colorScheme.primary
                }
                val hasProof = !tx.proofImagePath.isNullOrBlank() && File(tx.proofImagePath).exists()

                Surface(shadowElevation = 1.5.dp, 
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = when {
                                        isPositive -> Icons.Default.ArrowUpward
                                        isNegative -> Icons.Default.ArrowDownward
                                        else -> Icons.Default.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = amountColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tx.referenceLabel.ifBlank { txType.label },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = when {
                                    isPositive -> "+${Formatters.formatPkr(tx.amount, currency)}"
                                    isNegative -> "-${Formatters.formatPkr(tx.amount, currency)}"
                                    else -> "${Formatters.formatPkr(tx.amount, currency)} (Direct)"
                                },
                                style = MonoFigureMedium,
                                fontWeight = FontWeight.Bold,
                                color = amountColor
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${txType.label} | ${tx.paymentMethod} | ${Formatters.formatDate(tx.transactionDateMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasProof) {
                                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                    onClick = { previewProofPair = txType.label to tx.proofImagePath!! },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Proof", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (tx.notes.isNotBlank()) {
                            Text(
                                text = tx.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tx.performedByName.isNotBlank()) {
                            PerformedByPill(name = tx.performedByName)
                        }
                    }
                }
            }
        }
    }

    if (showAddPayment) {
        RecordVendorPaymentDialog(
            business = business,
            vendor = vendor,
            currentBalance = currentBalance,
            onSaveProofImage = onSaveProofImage,
            onConfirm = { amount, method, notes, proof ->
                onRecordPayment(amount, method, notes, proof)
                showAddPayment = false
            },
            onDismiss = { showAddPayment = false }
        )
    }

    previewProofPair?.let { (title, path) ->
        ProofImageViewerDialog(
            title = title,
            imagePath = path,
            onDismiss = { previewProofPair = null }
        )
    }
}

// ---------- Supplier Stock Returns Tab & Dialogs ----------

@Composable
fun StockReturnsTabContent(
    activeBusiness: BusinessEntity,
    products: List<ProductEntity>,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    stockReturns: List<StockReturnEntity>,
    onSubmitStockReturn: (String, String, String, Int, Double, Double, Double, String, String, String?) -> Unit,
    onApproveStockReturn: (String, StockReturnSettlementMode, String, String, String?) -> Unit,
    onRejectStockReturn: (String, String) -> Unit,
    onSaveVendor: (VendorEntity) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    showAddReturnExternal: Boolean,
    onConsumeAddReturnExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = activeBusiness.resolvedCurrency()
    val semantic = LocalSemanticColors.current

    var statusFilter by remember { mutableStateOf<StockReturnStatus?>(null) }
    var showCreateReturn by remember { mutableStateOf(false) }
    var approveTarget by remember { mutableStateOf<StockReturnEntity?>(null) }
    var rejectTarget by remember { mutableStateOf<StockReturnEntity?>(null) }
    var previewProofPair by remember { mutableStateOf<Pair<String, String>?>(null) }

    if (showAddReturnExternal && !showCreateReturn) {
        showCreateReturn = true
        onConsumeAddReturnExternal()
    }

    val pendingList = remember(stockReturns) {
        stockReturns.filter { it.status.equals(StockReturnStatus.PENDING.name, ignoreCase = true) }
    }
    val approvedList = remember(stockReturns) {
        stockReturns.filter { it.status.equals(StockReturnStatus.APPROVED.name, ignoreCase = true) }
    }
    val pendingTotal = remember(pendingList) { pendingList.sumOf { it.netRefundAmount } }
    val pendingUnits = remember(pendingList) { pendingList.sumOf { it.quantity } }
    val approvedTotal = remember(approvedList) { approvedList.sumOf { it.netRefundAmount } }

    val filteredReturns = remember(stockReturns, statusFilter) {
        if (statusFilter == null) stockReturns
        else stockReturns.filter { it.status.equals(statusFilter!!.name, ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Owner Visibility KPI Summary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VendorKpiTile(
                label = "Pending Approval ($pendingUnits qty)",
                value = Formatters.formatCompactPkr(pendingTotal, currency),
                bg = semantic.warningBg,
                fg = semantic.warningFg,
                modifier = Modifier.weight(1f)
            )
            VendorKpiTile(
                label = "Approved Refunds (${approvedList.size})",
                value = Formatters.formatCompactPkr(approvedTotal, currency),
                bg = semantic.positiveBg,
                fg = semantic.positiveFg,
                modifier = Modifier.weight(1f)
            )
        }

        // Status Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AgriFilterChip(
                selected = statusFilter == null,
                onClick = { statusFilter = null },
                label = "All (${stockReturns.size})"
            )
            AgriFilterChip(
                selected = statusFilter == StockReturnStatus.PENDING,
                onClick = { statusFilter = StockReturnStatus.PENDING },
                label = "Pending (${pendingList.size})"
            )
            AgriFilterChip(
                selected = statusFilter == StockReturnStatus.APPROVED,
                onClick = { statusFilter = StockReturnStatus.APPROVED },
                label = "Approved (${approvedList.size})"
            )
            AgriFilterChip(
                selected = statusFilter == StockReturnStatus.REJECTED,
                onClick = { statusFilter = StockReturnStatus.REJECTED },
                label = "Rejected"
            )
        }

        Spacer(Modifier.height(4.dp))

        if (filteredReturns.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Filled.AssignmentReturn,
                    title = if (stockReturns.isEmpty()) "No supplier stock returns yet" else "No matching returns",
                    subtitle = if (stockReturns.isEmpty())
                        "Return unsold stock to your supplier/company with rate, deduction %, and cargo charges. Track pending company approvals and credit your vendor balance once approved."
                    else
                        "Switch status filters to view other stock returns.",
                    actionLabel = if (stockReturns.isEmpty() && products.any { it.stockQty > 0 }) "Create Stock Return" else null,
                    onAction = if (stockReturns.isEmpty() && products.any { it.stockQty > 0 }) { { showCreateReturn = true } } else null,
                    actionTestTag = "returns_empty_add_btn"
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredReturns, key = { it.id }) { item ->
                    StockReturnCard(
                        item = item,
                        currency = currency,
                        onApprove = { approveTarget = item },
                        onReject = { rejectTarget = item },
                        onPreviewProof = { title, path -> previewProofPair = title to path }
                    )
                }
            }
        }
    }

    if (showCreateReturn) {
        StockReturnEditorDialog(
            business = activeBusiness,
            products = products,
            preselectedProduct = null,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            onQuickAddVendor = onSaveVendor,
            onSaveProofImage = onSaveProofImage,
            onSubmit = { prodId, vendId, vendFallback, qty, rate, pct, cargo, reason, notes, proof ->
                onSubmitStockReturn(prodId, vendId, vendFallback, qty, rate, pct, cargo, reason, notes, proof)
                showCreateReturn = false
            },
            onDismiss = { showCreateReturn = false }
        )
    }

    approveTarget?.let { target ->
        ApproveStockReturnDialog(
            business = activeBusiness,
            stockReturn = target,
            onSaveProofImage = onSaveProofImage,
            onConfirm = { mode, method, notes, proof ->
                onApproveStockReturn(target.id, mode, method, notes, proof)
                approveTarget = null
            },
            onDismiss = { approveTarget = null }
        )
    }

    rejectTarget?.let { target ->
        RejectStockReturnDialog(
            stockReturn = target,
            onConfirm = { reason ->
                onRejectStockReturn(target.id, reason)
                rejectTarget = null
            },
            onDismiss = { rejectTarget = null }
        )
    }

    previewProofPair?.let { (title, path) ->
        ProofImageViewerDialog(
            title = title,
            imagePath = path,
            onDismiss = { previewProofPair = null }
        )
    }
}

@Composable
private fun StockReturnCard(
    item: StockReturnEntity,
    currency: String,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onPreviewProof: (String, String) -> Unit
) {
    val semantic = LocalSemanticColors.current
    val status = StockReturnStatus.fromName(item.status)
    val settlement = StockReturnSettlementMode.fromName(item.settlementMode)

    val (badgeBg, badgeFg) = when (status) {
        StockReturnStatus.PENDING -> semantic.warningBg to semantic.warningFg
        StockReturnStatus.APPROVED -> semantic.positiveBg to semantic.positiveFg
        StockReturnStatus.REJECTED -> semantic.negativeBg to semantic.negativeFg
    }

    Surface(shadowElevation = 1.5.dp, 
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stock_return_card_${item.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.productName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(item.vendorName.ifBlank { "General Supplier" })
                            append(" | ")
                            append(Formatters.formatDate(item.createdAt))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Return breakdown: flat rows on the card itself, no tinted
            // inner strip (box-in-box is not used anywhere in the app).
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${item.quantity} units x ${Formatters.formatPkr(item.unitRate, currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = Formatters.formatPkr(item.grossAmount, currency),
                            style = MonoCodeSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (item.deductionPercent > 0.0 || item.deductionAmount > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Company Deduction (${Formatters.formatDecimal(item.deductionPercent)}%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.negativeFg
                            )
                            Text(
                                text = "-${Formatters.formatPkr(item.deductionAmount, currency)}",
                                style = MonoCodeSmall,
                                color = semantic.negativeFg
                            )
                        }
                    }
                    if (item.cargoCharges > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Cargo / Freight Charges",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.negativeFg
                            )
                            Text(
                                text = "-${Formatters.formatPkr(item.cargoCharges, currency)}",
                                style = MonoCodeSmall,
                                color = semantic.negativeFg
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = when (status) {
                                StockReturnStatus.PENDING -> "Pending Refund / Credit"
                                StockReturnStatus.APPROVED -> settlement.label
                                StockReturnStatus.REJECTED -> "Cancelled (Stock Restored)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg
                        )
                        Text(
                            text = Formatters.formatPkr(item.netRefundAmount, currency),
                            style = MonoFigureMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeFg
                        )
                    }
            }

            if (item.reason.isNotBlank() || item.notes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = listOf(item.reason, item.notes).filter { it.isNotBlank() }.joinToString(" | "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                    if (item.performedByName.isNotBlank()) {
                        PerformedByPill(name = "By ${item.performedByName}")
                    }
                    if (item.approvedByName.isNotBlank() && status != StockReturnStatus.PENDING) {
                        Text(
                            text = "${if (status == StockReturnStatus.APPROVED) "Approved" else "Rejected"} by ${item.approvedByName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!item.proofImagePath.isNullOrBlank() && File(item.proofImagePath).exists()) {
                        OutlinedButton(shape = RoundedCornerShape(12.dp), 
                            onClick = { onPreviewProof("Dispatch / Return Proof", item.proofImagePath) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Dispatch", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (!item.settlementProofImagePath.isNullOrBlank() && File(item.settlementProofImagePath).exists()) {
                        OutlinedButton(shape = RoundedCornerShape(12.dp), 
                            onClick = { onPreviewProof("Settlement Proof", item.settlementProofImagePath) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Receipt", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (status == StockReturnStatus.PENDING) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(shape = RoundedCornerShape(12.dp), 
                        onClick = onReject,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("reject_return_btn_${item.id}")
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reject", maxLines = 1)
                    }
                    Button(shape = RoundedCornerShape(12.dp), 
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1.6f)
                            .height(42.dp)
                            .testTag("approve_return_btn_${item.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Approve & Settle", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun StockReturnEditorDialog(
    business: BusinessEntity,
    products: List<ProductEntity>,
    preselectedProduct: ProductEntity?,
    vendors: List<VendorEntity>,
    vendorTransactions: List<VendorTransactionEntity>,
    onQuickAddVendor: (VendorEntity) -> Unit,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onSubmit: (
        productId: String,
        vendorId: String,
        vendorNameFallback: String,
        quantity: Int,
        unitRate: Double,
        deductionPercent: Double,
        cargoCharges: Double,
        reason: String,
        notes: String,
        proofImagePath: String?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val semantic = LocalSemanticColors.current
    val scope = rememberCoroutineScope()

    val returnableProducts = remember(products) { products.filter { it.stockQty > 0 } }
    var selectedProduct by remember {
        mutableStateOf(preselectedProduct ?: returnableProducts.firstOrNull())
    }
    var showProductChooser by remember { mutableStateOf(false) }

    var selectedVendorId by remember(selectedProduct?.id) {
        mutableStateOf(selectedProduct?.vendorId.orEmpty())
    }
    var selectedVendorName by remember(selectedProduct?.id) {
        mutableStateOf(selectedProduct?.vendorName.orEmpty().ifBlank { selectedProduct?.brand.orEmpty() })
    }
    var qtyText by remember(selectedProduct?.id) { mutableStateOf("") }
    var unitRateText by remember(selectedProduct?.id) {
        mutableStateOf(selectedProduct?.purchasePrice?.takeIf { it > 0.0 }?.let { Formatters.formatDecimal(it) } ?: "")
    }
    var deductionPctText by remember { mutableStateOf("0") }
    var cargoChargesText by remember { mutableStateOf("0") }
    var reason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var proofImagePath by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedQty = qtyText.toIntOrNull() ?: 0
    val parsedRate = unitRateText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val parsedPct = deductionPctText.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
    val parsedCargo = cargoChargesText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    val calc = remember(parsedQty, parsedRate, parsedPct, parsedCargo) {
        VendorLedgerMath.calculateStockReturn(parsedQty, parsedRate, parsedPct, parsedCargo)
    }

    FormScreenDialog(
        title = "Return Stock to Supplier",
        subtitle = business.name,
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    val prod = selectedProduct
                    if (prod == null) {
                        errorMsg = "Please select a product to return"
                        return@Button
                    }
                    if (parsedQty <= 0) {
                        errorMsg = "Enter a valid return quantity"
                        return@Button
                    }
                    if (parsedQty > prod.stockQty) {
                        errorMsg = "Only ${prod.stockQty} units currently in stock"
                        return@Button
                    }
                    if (parsedRate <= 0.0) {
                        errorMsg = "Enter the return unit rate"
                        return@Button
                    }
                    onSubmit(
                        prod.id,
                        selectedVendorId,
                        selectedVendorName,
                        parsedQty,
                        parsedRate,
                        parsedPct,
                        parsedCargo,
                        reason,
                        notes,
                        proofImagePath
                    )
                },
                enabled = selectedProduct != null && parsedQty > 0 && parsedRate > 0.0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_stock_return_btn")
            ) {
                Text(
                    if (calc.netRefundAmount > 0.0)
                        "Submit Return (Pending ${Formatters.formatCompactPkr(calc.netRefundAmount, currency)})"
                    else
                        "Submit Return"
                )
            }
        }
    ) {
        // Product Selector
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = preselectedProduct == null) { showProductChooser = true },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Product to Return *", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = selectedProduct?.name ?: "Select a product in stock",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    selectedProduct?.let { prod ->
                        Text(
                            text = "Available Stock: ${prod.stockQty} | Purchase Rate: ${Formatters.formatPkr(prod.purchasePrice, currency)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (preselectedProduct == null) {
                    Icon(Icons.Default.ExpandMore, contentDescription = "Pick product")
                }
            }
        }

        VendorPickerSelector(
            business = business,
            vendors = vendors,
            vendorTransactions = vendorTransactions,
            selectedVendorId = selectedVendorId,
            selectedVendorName = selectedVendorName,
            onSelectVendor = { vendor ->
                selectedVendorId = vendor?.id.orEmpty()
                selectedVendorName = vendor?.name.orEmpty()
            },
            onQuickAddVendor = onQuickAddVendor,
            onSaveProofImage = onSaveProofImage,
            label = "Returning To Vendor / Company"
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = qtyText,
                onValueChange = { qtyText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                label = { Text("Return Qty *") },
                supportingText = {
                    selectedProduct?.let { Text("Max: ${it.stockQty}") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("return_qty_input")
            )
            OutlinedTextField(
                value = unitRateText,
                onValueChange = { unitRateText = it; errorMsg = null },
                label = { Text("Return Rate ($currency) *") },
                supportingText = { Text("Per unit") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("return_rate_input")
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = deductionPctText,
                onValueChange = { deductionPctText = it },
                label = { Text("Company Cut (%)") },
                supportingText = { Text("Optional deduction %") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("return_deduction_pct_input")
            )
            OutlinedTextField(
                value = cargoChargesText,
                onValueChange = { cargoChargesText = it },
                label = { Text("Cargo Charges ($currency)") },
                supportingText = { Text("Freight / transport") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("return_cargo_input")
            )
        }

        // Live Itemized Return Breakdown: flat rows on the sheet itself
        // (no tinted breakdown box), separated by hairline dividers.
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, tint = semantic.warningFg, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Return Value Breakdown",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.warningFg
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Gross Value ($parsedQty x ${Formatters.formatPkr(parsedRate, currency)})", style = MaterialTheme.typography.bodySmall)
                    Text(Formatters.formatPkr(calc.grossAmount, currency), style = MonoCodeSmall, fontWeight = FontWeight.SemiBold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Deduction (${Formatters.formatDecimal(calc.deductionPercent)}%)", style = MaterialTheme.typography.bodySmall, color = semantic.negativeFg)
                    Text("-${Formatters.formatPkr(calc.deductionAmount, currency)}", style = MonoCodeSmall, color = semantic.negativeFg)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Cargo / Freight Charges", style = MaterialTheme.typography.bodySmall, color = semantic.negativeFg)
                    Text("-${Formatters.formatPkr(calc.cargoCharges, currency)}", style = MonoCodeSmall, color = semantic.negativeFg)
                }
                HorizontalDivider(color = semantic.warningFg.copy(alpha = 0.25f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Net Pending Refund", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(Formatters.formatPkr(calc.netRefundAmount, currency), style = MonoFigureMedium, fontWeight = FontWeight.ExtraBold, color = semantic.warningFg)
                }
                Text(
                    text = "Units are deducted from stock now and marked Pending Approval. Vendor balance updates only after company approval.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            label = { Text("Return Reason") },
            placeholder = { Text("e.g., Unsold season stock, near expiry, damaged...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Cargo / Bilty / Dispatch Notes") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        ProofImagePickerCard(
            label = "Dispatch / Bilty / Gatepass Proof (Optional)",
            imagePath = proofImagePath,
            onPickImageUri = { uri ->
                scope.launch {
                    onSaveProofImage("return_dispatch", uri)?.let { proofImagePath = it }
                }
            },
            onRemoveImage = { proofImagePath = null },
            testTagPrefix = "return_dispatch_proof"
        )

        if (errorMsg != null) {
            Text(text = errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (showProductChooser) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(returnableProducts, search) {
            returnableProducts.filter {
                search.isBlank() || it.name.contains(search, ignoreCase = true) || it.brand.contains(search, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showProductChooser = false },
            title = { Text("Choose Product to Return") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactSearchBar(value = search, onValueChange = { search = it }, placeholder = "Search stock...", testTagName = "return_product_search")
                    LazyColumn(modifier = Modifier.height(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filtered, key = { it.id }) { prod ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedProduct = prod
                                        showProductChooser = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(prod.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            prod.vendorName.ifBlank { prod.brand },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text("Stock: ${prod.stockQty}", style = MonoCodeSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(shape = RoundedCornerShape(12.dp), onClick = { showProductChooser = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun ApproveStockReturnDialog(
    business: BusinessEntity,
    stockReturn: StockReturnEntity,
    onSaveProofImage: suspend (String, Uri) -> String?,
    onConfirm: (StockReturnSettlementMode, String, String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()
    val paymentMethods = remember(business.paymentMethodsJson, business.businessType) {
        business.paymentMethods()
    }
    val hasVendor = stockReturn.vendorId.isNotBlank()
    val scope = rememberCoroutineScope()

    var mode by remember {
        mutableStateOf(if (hasVendor) StockReturnSettlementMode.VENDOR_CREDIT else StockReturnSettlementMode.DIRECT_REFUND)
    }
    var refundMethod by remember { mutableStateOf(paymentMethods.firstOrNull() ?: PaymentMethod.BANK.label) }
    var notes by remember { mutableStateOf("") }
    var settlementProofPath by remember { mutableStateOf<String?>(null) }

    FormScreenDialog(
        title = "Approve & Settle Return",
        subtitle = "${stockReturn.productName} (${stockReturn.quantity} units)",
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = { onConfirm(mode, refundMethod, notes.trim(), settlementProofPath) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("confirm_approve_return_btn")
            ) {
                Text("Confirm Approval")
            }
        }
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Net Approved Refund / Credit", style = MaterialTheme.typography.labelSmall)
                Text(
                    text = Formatters.formatPkr(stockReturn.netRefundAmount, currency),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Vendor: ${stockReturn.vendorName.ifBlank { "Unlinked Supplier" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text("How did the company settle this return?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasVendor) {
                AgriFilterChip(
                    selected = mode == StockReturnSettlementMode.VENDOR_CREDIT,
                    onClick = { mode = StockReturnSettlementMode.VENDOR_CREDIT },
                    label = "Credit Vendor Balance",
                    modifier = Modifier.testTag("approve_mode_vendor_credit")
                )
            }
            AgriFilterChip(
                selected = mode == StockReturnSettlementMode.DIRECT_REFUND,
                onClick = { mode = StockReturnSettlementMode.DIRECT_REFUND },
                label = "Refund Received (Cash/Bank)",
                modifier = Modifier.testTag("approve_mode_direct_refund")
            )
        }

        Text(
            text = if (mode == StockReturnSettlementMode.VENDOR_CREDIT) {
                "Adds +${Formatters.formatPkr(stockReturn.netRefundAmount, currency)} to ${stockReturn.vendorName}'s account balance so it can be used on your next stock purchase."
            } else {
                "Marks return settled via direct cash/bank refund. Vendor account balance will not be double-credited."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (mode == StockReturnSettlementMode.DIRECT_REFUND) {
            Text("Refund Received Via", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                paymentMethods.forEach { method ->
                    AgriFilterChip(
                        selected = refundMethod == method,
                        onClick = { refundMethod = method },
                        label = method
                    )
                }
            }
        }

        ProofImagePickerCard(
            label = "Approval / Credit Note / Refund Proof",
            imagePath = settlementProofPath,
            onPickImageUri = { uri ->
                scope.launch {
                    onSaveProofImage("return_settlement", uri)?.let { settlementProofPath = it }
                }
            },
            onRemoveImage = { settlementProofPath = null },
            testTagPrefix = "return_settlement_proof"
        )

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Credit Note # / Approval Notes") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RejectStockReturnDialog(
    stockReturn: StockReturnEntity,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reject Stock Return?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Rejecting this return will immediately restore ${stockReturn.quantity} units back into ${stockReturn.productName} stock.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = { onConfirm(reason.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_reject_return_btn")
            ) {
                Text("Reject & Restock")
            }
        },
        dismissButton = {
            TextButton(shape = RoundedCornerShape(12.dp), onClick = onDismiss) { Text("Cancel") }
        }
    )
}
