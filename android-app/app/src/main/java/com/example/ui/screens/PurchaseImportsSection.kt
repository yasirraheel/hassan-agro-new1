package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BusinessEntity
import com.example.data.local.PurchaseImportEntity
import com.example.data.local.PurchaseImportItemEntity
import com.example.data.local.PurchaseImportItemStatus
import com.example.data.local.PurchaseImportStatus
import com.example.data.local.VendorLedgerMath
import com.example.ui.components.AppConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FormScreenDialog
import com.example.ui.components.PerformedByPill
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFigureMedium
import com.example.util.Formatters

@Composable
fun PurchaseImportsTabContent(
    activeBusiness: BusinessEntity,
    imports: List<PurchaseImportEntity>,
    items: List<PurchaseImportItemEntity>,
    onImportCsvClick: () -> Unit,
    onApproveItem: (String) -> Unit,
    onApproveAll: (String) -> Unit,
    onSaveItem: (String, PurchaseImportItemEntity?) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDeleteImport: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = activeBusiness.resolvedCurrency()

    var selectedImportId by remember { mutableStateOf<String?>(null) }
    var deleteImportTarget by remember { mutableStateOf<PurchaseImportEntity?>(null) }

    val itemsByImport = remember(items) { items.groupBy { it.importId } }

    Column(modifier = modifier.fillMaxSize()) {
        if (imports.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Default.FileUpload,
                    title = "No purchase imports yet",
                    subtitle = "Import a supplier invoice CSV to create a purchase draft. Nothing is added to stock, expenses or vendor balances until you review and approve each line.",
                    actionLabel = "Import CSV",
                    onAction = onImportCsvClick,
                    actionTestTag = "imports_empty_import_btn"
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(imports, key = { it.id }) { purchaseImport ->
                    val importItems = itemsByImport[purchaseImport.id].orEmpty()
                    PurchaseImportCard(
                        purchaseImport = purchaseImport,
                        totalItems = importItems.size,
                        approvedItems = importItems.count {
                            it.status.equals(PurchaseImportItemStatus.APPROVED.name, ignoreCase = true)
                        },
                        pendingItems = importItems.count {
                            it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)
                        },
                        totalValue = importItems.sumOf { it.value },
                        currency = currency,
                        onOpen = { selectedImportId = purchaseImport.id }
                    )
                }
            }
        }
    }

    val selectedImport = remember(selectedImportId, imports) {
        imports.firstOrNull { it.id == selectedImportId }
    }
    if (selectedImport != null) {
        PurchaseImportDetailDialog(
            business = activeBusiness,
            purchaseImport = selectedImport,
            items = itemsByImport[selectedImport.id].orEmpty(),
            onApproveItem = onApproveItem,
            onApproveAll = { onApproveAll(selectedImport.id) },
            onSaveItem = onSaveItem,
            onDeleteItem = onDeleteItem,
            onDeleteImport = { deleteImportTarget = selectedImport },
            onDismiss = { selectedImportId = null }
        )
    }

    deleteImportTarget?.let { target ->
        AppConfirmDeleteDialog(
            title = "Delete Purchase Draft?",
            itemLabel = target.vendorName.ifBlank { target.sourceLabel.ifBlank { "No Vendor" } },
            message = "This will delete this purchase import draft and all of its lines. Products, expenses and vendor transactions already created by approvals will not be changed.",
            confirmText = "Delete",
            onConfirm = {
                onDeleteImport(target.id)
                if (selectedImportId == target.id) selectedImportId = null
            },
            onDismiss = { deleteImportTarget = null }
        )
    }
}

@Composable
private fun PurchaseImportStatusChip(statusName: String) {
    val semantic = LocalSemanticColors.current
    val status = PurchaseImportStatus.fromName(statusName)
    val (bg, fg) = when (status) {
        PurchaseImportStatus.DRAFT -> semantic.warningBg to semantic.warningFg
        PurchaseImportStatus.PARTIAL -> semantic.warningBg to semantic.warningFg
        PurchaseImportStatus.COMPLETED -> semantic.positiveBg to semantic.positiveFg
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun PurchaseImportCard(
    purchaseImport: PurchaseImportEntity,
    totalItems: Int,
    approvedItems: Int,
    pendingItems: Int,
    totalValue: Double,
    currency: String,
    onOpen: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val hasPending = pendingItems > 0
    Surface(
        shadowElevation = 1.5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("purchase_import_card_${purchaseImport.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (hasPending) semantic.warningFg.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = purchaseImport.vendorName.ifBlank { "No Vendor" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf(
                            purchaseImport.sourceLabel,
                            Formatters.formatDate(purchaseImport.createdAt)
                        ).filter { it.isNotBlank() }.joinToString(" | "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                PurchaseImportStatusChip(statusName = purchaseImport.status)
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$approvedItems/$totalItems approved" +
                        if (hasPending) " | $pendingItems pending" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasPending) semantic.warningFg else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = Formatters.formatPkr(totalValue, currency),
                    style = MonoFigureMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (purchaseImport.performedByName.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                PerformedByPill(name = purchaseImport.performedByName)
            }
        }
    }
}

@Composable
private fun PurchaseImportDetailDialog(
    business: BusinessEntity,
    purchaseImport: PurchaseImportEntity,
    items: List<PurchaseImportItemEntity>,
    onApproveItem: (String) -> Unit,
    onApproveAll: () -> Unit,
    onSaveItem: (String, PurchaseImportItemEntity?) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDeleteImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()

    var showAddItem by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PurchaseImportItemEntity?>(null) }
    var deleteItemTarget by remember { mutableStateOf<PurchaseImportItemEntity?>(null) }

    val pendingItems = remember(items) {
        items.filter { it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true) }
    }
    val approvedCount = items.size - pendingItems.size
    val totalValue = remember(items) { items.sumOf { it.value } }

    FormScreenDialog(
        title = purchaseImport.vendorName.ifBlank { "No Vendor" },
        subtitle = purchaseImport.sourceLabel.ifBlank { "CSV Purchase Import" },
        onDismiss = onDismiss,
        bottomBar = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = onApproveAll,
                enabled = pendingItems.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("purchase_import_approve_all_btn")
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (pendingItems.isNotEmpty()) "Approve All (${pendingItems.size} pending)" else "All Items Approved",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$approvedCount/${items.size} approved | Total ${Formatters.formatPkr(totalValue, currency)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Approving a line adds stock, logs a Stock Purchase expense and posts the value to the vendor account.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            PurchaseImportStatusChip(statusName = purchaseImport.status)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                shape = RoundedCornerShape(12.dp),
                onClick = { showAddItem = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(36.dp)
                    .testTag("purchase_import_add_item_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Item", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                shape = RoundedCornerShape(12.dp),
                onClick = onDeleteImport,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(36.dp)
                    .testTag("purchase_import_delete_btn")
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Delete Draft", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }

        if (items.isEmpty()) {
            Text(
                text = "No lines in this draft yet. Tap Add Item to add a purchase line manually.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                PurchaseImportItemRow(
                    item = item,
                    currency = currency,
                    onApprove = { onApproveItem(item.id) },
                    onEdit = { editingItem = item },
                    onDelete = { deleteItemTarget = item }
                )
            }
        }

        if (purchaseImport.performedByName.isNotBlank()) {
            PerformedByPill(name = purchaseImport.performedByName)
        }
        Spacer(Modifier.height(4.dp))
    }

    if (showAddItem || editingItem != null) {
        PurchaseImportItemEditorDialog(
            business = business,
            importId = purchaseImport.id,
            existing = editingItem,
            onSave = { saved ->
                onSaveItem(purchaseImport.id, saved)
                showAddItem = false
                editingItem = null
            },
            onDismiss = {
                showAddItem = false
                editingItem = null
            }
        )
    }

    deleteItemTarget?.let { target ->
        AppConfirmDeleteDialog(
            title = "Delete Item?",
            itemLabel = target.productName,
            message = "This will remove this pending line from the draft. Approved lines cannot be deleted.",
            confirmText = "Delete",
            onConfirm = { onDeleteItem(target.id) },
            onDismiss = { deleteItemTarget = null }
        )
    }
}

@Composable
private fun PurchaseImportItemRow(
    item: PurchaseImportItemEntity,
    currency: String,
    onApprove: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val isApproved = item.status.equals(PurchaseImportItemStatus.APPROVED.name, ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        append(item.productName)
                        if (item.packSize.isNotBlank()) append(" (${item.packSize})")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val brandCompany = listOf(item.brand, item.company)
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
                val batchLine = if (item.batchNumber.isNotBlank()) "Batch: ${item.batchNumber}" else ""
                val subLine = listOf(brandCompany, batchLine).filter { it.isNotBlank() }.joinToString(" | ")
                if (subLine.isNotBlank()) {
                    Text(
                        text = subLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${item.quantity} x ${Formatters.formatPkr(item.costPerUnit, currency)} = ${Formatters.formatPkr(item.value, currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.policy.isNotBlank()) {
                    Text(
                        text = "Policy: ${item.policy}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isApproved && item.approvedByName.isNotBlank()) {
                    Text(
                        text = "Approved by ${item.approvedByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.positiveFg
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isApproved) semantic.positiveBg else semantic.warningBg
            ) {
                Text(
                    text = if (isApproved) PurchaseImportItemStatus.APPROVED.label else PurchaseImportItemStatus.PENDING.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isApproved) semantic.positiveFg else semantic.warningFg,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (!isApproved) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    shape = RoundedCornerShape(12.dp),
                    onClick = onApprove,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("purchase_import_approve_btn_${item.id}")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Approve", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(
                    shape = RoundedCornerShape(12.dp),
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("purchase_import_edit_btn_${item.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(
                    shape = RoundedCornerShape(12.dp),
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("purchase_import_delete_btn_${item.id}")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun PurchaseImportItemEditorDialog(
    business: BusinessEntity,
    importId: String,
    existing: PurchaseImportItemEntity?,
    onSave: (PurchaseImportItemEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val currency = business.resolvedCurrency()

    var productName by remember(existing?.id, importId) { mutableStateOf(existing?.productName ?: "") }
    var packSize by remember(existing?.id, importId) { mutableStateOf(existing?.packSize ?: "") }
    var brand by remember(existing?.id, importId) { mutableStateOf(existing?.brand ?: "") }
    var company by remember(existing?.id, importId) { mutableStateOf(existing?.company ?: "") }
    var batchNumber by remember(existing?.id, importId) { mutableStateOf(existing?.batchNumber ?: "") }
    var quantityText by remember(existing?.id, importId) {
        mutableStateOf(existing?.quantity?.takeIf { it > 0 }?.toString() ?: "")
    }
    var valueText by remember(existing?.id, importId) {
        mutableStateOf(existing?.value?.takeIf { it > 0.0 }?.let { Formatters.formatDecimal(it) } ?: "")
    }
    var policy by remember(existing?.id, importId) { mutableStateOf(existing?.policy ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val quantity = quantityText.toIntOrNull() ?: 0
    val value = valueText.toDoubleOrNull() ?: 0.0
    val costPerUnit = if (quantity > 0) VendorLedgerMath.round2(value / quantity) else 0.0

    FormScreenDialog(
        title = if (existing == null) "Add Purchase Item" else "Edit Purchase Item",
        subtitle = business.name,
        onDismiss = onDismiss,
        bottomBar = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    if (productName.isBlank()) {
                        validationError = "Please enter the product name"
                        return@Button
                    }
                    if (quantity <= 0) {
                        validationError = "Quantity must be greater than 0"
                        return@Button
                    }
                    val entity = (existing ?: PurchaseImportItemEntity(
                        importId = importId,
                        businessId = business.id,
                        productName = productName.trim()
                    )).copy(
                        importId = importId,
                        businessId = business.id,
                        productName = productName.trim(),
                        packSize = packSize.trim(),
                        brand = brand.trim(),
                        company = company.trim(),
                        batchNumber = batchNumber.trim(),
                        quantity = quantity,
                        value = VendorLedgerMath.round2(value),
                        costPerUnit = costPerUnit,
                        policy = policy.trim()
                    )
                    onSave(entity)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_purchase_import_item_button")
            ) {
                Text(if (existing == null) "Add Item" else "Update Item", maxLines = 1, softWrap = false)
            }
        }
    ) {
        OutlinedTextField(
            value = productName,
            onValueChange = { productName = it; validationError = null },
            label = { Text("Product Name *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("purchase_item_name_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = packSize,
                onValueChange = { packSize = it },
                label = { Text(business.packSizeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = batchNumber,
                onValueChange = { batchNumber = it },
                label = { Text(business.batchFieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = brand,
                onValueChange = { brand = it },
                label = { Text("Brand", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = company,
                onValueChange = { company = it },
                label = { Text("Company", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = quantityText,
                onValueChange = { quantityText = it.filter { ch -> ch.isDigit() }; validationError = null },
                label = { Text("Quantity *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("purchase_item_qty_input")
            )
            OutlinedTextField(
                value = valueText,
                onValueChange = { valueText = it },
                label = { Text("Value ($currency)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("purchase_item_value_input")
            )
        }
        Text(
            text = if (quantity > 0) {
                "Cost per unit: ${Formatters.formatPkr(costPerUnit, currency)} (${Formatters.formatPkr(value, currency)} / $quantity)"
            } else {
                "Cost per unit is calculated as Value / Quantity"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = policy,
            onValueChange = { policy = it },
            label = { Text("Policy", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingText = {
                Text("Internal only - never printed on customer invoices", maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        if (validationError != null) {
            Text(
                text = validationError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
