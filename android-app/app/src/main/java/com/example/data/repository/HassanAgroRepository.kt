package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.AuthSession
import com.example.data.local.BusinessEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.InvoicePaymentStatus
import com.example.data.local.InvoiceWithItems
import com.example.data.local.MonthlyTotalRow
import com.example.data.local.PreferencesStore
import com.example.data.local.ProductEntity
import com.example.data.local.ServerSyncConfig
import com.example.data.local.StockReturnEntity
import com.example.data.local.StockReturnSettlementMode
import com.example.data.local.StockReturnStatus
import com.example.data.local.SyncStatus
import com.example.data.local.ThemeAppearanceMode
import com.example.data.local.VendorEntity
import com.example.data.local.VendorLedgerMath
import com.example.data.local.VendorPurchaseSettlementMode
import com.example.data.local.VendorTransactionEntity
import com.example.data.local.VendorTransactionType
import com.example.data.remote.CustomServerClientFactory
import com.example.data.remote.LoginRequest
import com.example.data.remote.RegisterRequest
import com.example.data.remote.SaveTeamRoleRequest
import com.example.data.remote.SaveTeamUserRequest
import com.example.data.remote.SyncPushRequest
import com.example.data.remote.TeamOverviewResponse
import com.example.data.remote.ToggleTeamUserRequest
import com.example.data.remote.toDto
import com.example.data.remote.toEntity
import com.example.data.remote.toEntityPair
import com.example.util.AppSecurityVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.io.File
import java.io.FileOutputStream

data class SyncResult(
    val success: Boolean,
    val message: String,
    val pushedCount: Int = 0,
    val pulledCount: Int = 0,
    val unauthorized: Boolean = false
)

data class AuthActionResult(
    val success: Boolean,
    val message: String,
    val otpRequired: Boolean = false,
    val otpEmail: String = "",
    val otpBusinessName: String = ""
)

class HassanAgroRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: PreferencesStore
) {
    private val businessDao = db.businessDao()
    private val customerDao = db.customerDao()
    private val productDao = db.productDao()
    private val invoiceDao = db.invoiceDao()
    private val expenseDao = db.expenseDao()
    private val vendorDao = db.vendorDao()
    private val vendorTransactionDao = db.vendorTransactionDao()
    private val stockReturnDao = db.stockReturnDao()

    val businessesFlow: Flow<List<BusinessEntity>> = businessDao.observeBusinesses()
    val activeBusinessIdFlow: Flow<String> = prefs.activeBusinessIdFlow
    val appearanceModeFlow: Flow<ThemeAppearanceMode> = prefs.appearanceModeFlow
    val brandColorOverridesFlow: Flow<Map<String, String>> = prefs.brandColorOverridesFlow
    val autoIncludeTaxMapFlow: Flow<Map<String, Boolean>> = prefs.autoIncludeTaxMapFlow
    val serverConfigFlow: Flow<ServerSyncConfig> = prefs.serverConfigFlow
    val authSessionFlow: Flow<AuthSession> = prefs.authSessionFlow

    suspend fun setAppearanceMode(mode: ThemeAppearanceMode) {
        prefs.setAppearanceMode(mode)
    }

    suspend fun setBrandColorOverride(slot: String, hex: String?) {
        prefs.setBrandColorOverride(slot, hex)
    }

    suspend fun clearBrandColorOverrides() {
        prefs.clearBrandColorOverrides()
    }

    suspend fun setAutoIncludeTaxForBusiness(businessId: String, enabled: Boolean) {
        prefs.setAutoIncludeTaxForBusiness(businessId, enabled)
    }

    val allProductsFlow: Flow<List<ProductEntity>> = productDao.observeAllActive()
    val allInvoicesFlow: Flow<List<InvoiceWithItems>> = invoiceDao.observeAllActive()
    val allExpensesFlow: Flow<List<ExpenseEntity>> = expenseDao.observeAllActive()

    private val corePendingCountFlow: Flow<Int> = combine(
        businessDao.observePendingCount(),
        customerDao.observePendingCount(),
        productDao.observePendingCount(),
        invoiceDao.observePendingCount(),
        expenseDao.observePendingCount()
    ) { b, c, p, i, e -> b + c + p + i + e }

    val pendingSyncCountFlow: Flow<Int> = combine(
        corePendingCountFlow,
        vendorDao.observePendingCount(),
        vendorTransactionDao.observePendingCount(),
        stockReturnDao.observePendingCount()
    ) { core, v, vt, sr -> core + v + vt + sr }

    fun observeCustomers(businessId: String): Flow<List<CustomerEntity>> =
        customerDao.observeByBusiness(businessId)

    fun observeProducts(businessId: String): Flow<List<ProductEntity>> =
        productDao.observeByBusiness(businessId)

    fun observeInvoices(businessId: String): Flow<List<InvoiceWithItems>> =
        invoiceDao.observeByBusiness(businessId)

    fun observeExpenses(businessId: String): Flow<List<ExpenseEntity>> =
        expenseDao.observeByBusiness(businessId)

    fun observeVendors(businessId: String): Flow<List<VendorEntity>> =
        vendorDao.observeByBusiness(businessId)

    fun observeVendorTransactions(businessId: String): Flow<List<VendorTransactionEntity>> =
        vendorTransactionDao.observeByBusiness(businessId)

    fun observeStockReturns(businessId: String): Flow<List<StockReturnEntity>> =
        stockReturnDao.observeByBusiness(businessId)

    fun observeMonthlySalesTotals(businessId: String, sinceMillis: Long): Flow<List<MonthlyTotalRow>> =
        invoiceDao.observeMonthlySalesTotals(businessId, sinceMillis)

    fun observeMonthlyExpenseTotals(businessId: String, sinceMillis: Long): Flow<List<MonthlyTotalRow>> =
        expenseDao.observeMonthlyExpenseTotals(businessId, sinceMillis)

    fun observeAllMonthlySalesTotals(allowedBusinessIds: Set<String>, sinceMillis: Long): Flow<List<MonthlyTotalRow>> =
        if (allowedBusinessIds.isEmpty()) {
            invoiceDao.observeAllMonthlySalesTotals(sinceMillis)
        } else {
            invoiceDao.observeMonthlySalesTotalsForBusinesses(allowedBusinessIds.toList(), sinceMillis)
        }

    fun observeAllMonthlyExpenseTotals(allowedBusinessIds: Set<String>, sinceMillis: Long): Flow<List<MonthlyTotalRow>> =
        if (allowedBusinessIds.isEmpty()) {
            expenseDao.observeAllMonthlyExpenseTotals(sinceMillis)
        } else {
            expenseDao.observeMonthlyExpenseTotalsForBusinesses(allowedBusinessIds.toList(), sinceMillis)
        }

    suspend fun ensureInitialized() {
        prefs.ensureDeviceId()
    }

    private fun extractErrorMessage(errorBody: String?, fallback: String): String {
        if (errorBody.isNullOrBlank()) return fallback
        return try {
            val json = JSONObject(errorBody)
            json.optString("message").ifBlank { fallback }
        } catch (_: Exception) {
            fallback
        }
    }

    private suspend fun clearLocalCache() {
        db.withTransaction {
            invoiceDao.deleteAllItems()
            invoiceDao.deleteAll()
            expenseDao.deleteAll()
            stockReturnDao.deleteAll()
            vendorTransactionDao.deleteAll()
            vendorDao.deleteAll()
            productDao.deleteAll()
            customerDao.deleteAll()
            businessDao.deleteAll()
        }
    }

    suspend fun login(
        email: String,
        password: String,
        otpCode: String? = null
    ): AuthActionResult =
        withContext(Dispatchers.IO) {
            if (!AppSecurityVault.isConfigured(context)) {
                return@withContext AuthActionResult(false, "Cloud service is unavailable in this app build.")
            }
            try {
                val deviceId = prefs.ensureDeviceId()
                val api = CustomServerClientFactory.createApi(context, "", deviceId)
                val resp = api.login(
                    LoginRequest(
                        email = email.trim(),
                        password = password,
                        deviceId = deviceId,
                        otpCode = otpCode?.trim()?.ifBlank { null }
                    )
                )
                val body = resp.body()
                if (resp.isSuccessful && body != null && body.otpRequired) {
                    return@withContext AuthActionResult(
                        success = true,
                        message = body.message ?: "Your account is not verified yet. Enter the verification code sent to ${email.trim()}.",
                        otpRequired = true,
                        otpEmail = body.email ?: email.trim(),
                        otpBusinessName = body.businessName.orEmpty()
                    )
                }
                if (!resp.isSuccessful || body == null || !body.success || body.token.isNullOrBlank() || body.user == null) {
                    val err = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Invalid email or password")
                    return@withContext AuthActionResult(false, err)
                }

                val previousUserId = prefs.authSessionFlow.first().userId
                if (previousUserId != body.user.id) {
                    clearLocalCache()
                }

                prefs.saveAuthSession(
                    token = body.token,
                    userId = body.user.id,
                    userName = body.user.name,
                    userEmail = body.user.email,
                    roleId = body.user.roleId,
                    roleName = body.user.roleName,
                    permissions = body.user.permissions,
                    allowedBusinessIds = body.user.allowedBusinessIds
                )

                // Immediately pull businesses, products, invoices & expenses from server
                syncWithCustomServer()

                val availableBusinesses = businessDao.observeBusinesses().first()
                    .filter { body.user.allowedBusinessIds.isEmpty() || body.user.allowedBusinessIds.contains(it.id) }
                if (availableBusinesses.isNotEmpty()) {
                    prefs.setActiveBusinessId(availableBusinesses.first().id)
                }

                AuthActionResult(true, body.message ?: "Welcome back, ${body.user.name}!")
            } catch (e: Exception) {
                AuthActionResult(false, AppSecurityVault.sanitizeNetworkError(e.localizedMessage))
            }
        }

    suspend fun register(
        name: String,
        email: String,
        password: String,
        businessName: String,
        businessType: String,
        themeKey: String,
        currencySymbol: String,
        otpCode: String? = null
    ): AuthActionResult = withContext(Dispatchers.IO) {
        if (!AppSecurityVault.isConfigured(context)) {
            return@withContext AuthActionResult(false, "Cloud service is unavailable in this app build.")
        }
        try {
            val deviceId = prefs.ensureDeviceId()
            val api = CustomServerClientFactory.createApi(context, "", deviceId)
            val resp = api.register(
                RegisterRequest(
                    name = name.trim(),
                    email = email.trim(),
                    password = password,
                    businessName = businessName.trim(),
                    businessType = businessType,
                    themeKey = themeKey,
                    currencySymbol = currencySymbol.trim().ifBlank { "Rs." },
                    deviceId = deviceId,
                    otpCode = otpCode?.trim()?.ifBlank { null }
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.otpRequired) {
                return@withContext AuthActionResult(
                    success = true,
                    message = body.message ?: "Verification code sent to ${email.trim()}",
                    otpRequired = true,
                    otpEmail = body.email ?: email.trim(),
                    otpBusinessName = body.businessName ?: businessName.trim()
                )
            }
            if (!resp.isSuccessful || body == null || !body.success || body.token.isNullOrBlank() || body.user == null) {
                val err = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Could not create account")
                return@withContext AuthActionResult(false, err)
            }

            clearLocalCache()

            prefs.saveAuthSession(
                token = body.token,
                userId = body.user.id,
                userName = body.user.name,
                userEmail = body.user.email,
                roleId = body.user.roleId,
                roleName = body.user.roleName,
                permissions = body.user.permissions,
                allowedBusinessIds = body.user.allowedBusinessIds
            )

            syncWithCustomServer()

            val targetBizId = body.businessId ?: body.user.allowedBusinessIds.firstOrNull()
            if (!targetBizId.isNullOrBlank()) {
                prefs.setActiveBusinessId(targetBizId)
            }

            AuthActionResult(true, body.message ?: "Welcome to Business Manager!")
        } catch (e: Exception) {
            AuthActionResult(false, AppSecurityVault.sanitizeNetworkError(e.localizedMessage))
        }
    }

    suspend fun refreshSession(): Boolean = withContext(Dispatchers.IO) {
        val session = prefs.authSessionFlow.first()
        if (!session.isLoggedIn || !AppSecurityVault.isConfigured(context)) return@withContext session.isLoggedIn
        try {
            val deviceId = prefs.ensureDeviceId()
            val api = CustomServerClientFactory.createApi(context, session.authToken, deviceId)
            val resp = api.me()
            if (resp.code() == 401) {
                prefs.clearAuthSession()
                return@withContext false
            }
            val user = resp.body()?.user
            if (resp.isSuccessful && user != null) {
                prefs.updateAuthUser(
                    userId = user.id,
                    userName = user.name,
                    userEmail = user.email,
                    roleId = user.roleId,
                    roleName = user.roleName,
                    permissions = user.permissions,
                    allowedBusinessIds = user.allowedBusinessIds
                )
            }
            true
        } catch (_: Exception) {
            // Keep cached session active while offline
            true
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val session = prefs.authSessionFlow.first()
        if (session.isLoggedIn && AppSecurityVault.isConfigured(context)) {
            try {
                val deviceId = prefs.ensureDeviceId()
                val api = CustomServerClientFactory.createApi(context, session.authToken, deviceId)
                api.logout()
            } catch (_: Exception) {
                // Best effort server logout
            }
        }
        prefs.clearAuthSession()
        clearLocalCache()
    }

    suspend fun setActiveBusiness(businessId: String) {
        prefs.setActiveBusinessId(businessId)
    }

    suspend fun saveBusiness(business: BusinessEntity) {
        val now = System.currentTimeMillis()
        businessDao.upsert(
            business.copy(
                updatedAt = now,
                syncStatus = SyncStatus.PENDING.name
            )
        )
        prefs.addAllowedBusinessIdLocally(business.id)
    }

    suspend fun deleteBusiness(businessId: String): Boolean {
        val activeCount = businessDao.countActiveBusinesses()
        if (activeCount <= 1) return false
        businessDao.softDelete(businessId)
        val remaining = businessDao.observeBusinesses().first()
        remaining.firstOrNull()?.let { prefs.setActiveBusinessId(it.id) }
        return true
    }

    suspend fun softResetBusiness(
        businessId: String,
        confirmText: String,
        reason: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!confirmText.trim().equals("DELETE", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Please type DELETE to confirm soft reset."))
        }
        val business = businessDao.getById(businessId)
            ?: return@withContext Result.failure(IllegalArgumentException("Business not found."))

        val session = prefs.authSessionFlow.first()
        val actorId = session.userId
        val actorName = session.userName.ifBlank { "Owner" }
        var serverResetConfirmed = false
        var serverMessage: String? = null

        if (AppSecurityVault.isConfigured(context) && session.authToken.isNotBlank()) {
            // Best-effort push of any pending local changes first so the server backup snapshot captures everything
            runCatching { syncWithCustomServer() }
            runCatching {
                val deviceId = prefs.ensureDeviceId()
                val api = CustomServerClientFactory.createApi(context, session.authToken, deviceId)
                val response = api.resetBusiness(
                    id = businessId,
                    request = com.example.data.remote.BusinessResetRequest(
                        confirmText = "DELETE",
                        reason = reason.trim()
                    )
                )
                val body = response.body()
                if (response.isSuccessful && body?.ok == true) {
                    serverResetConfirmed = true
                    serverMessage = body.message
                    body.serverTime?.let { prefs.updateLastSyncTimestamp(it) }
                } else if (response.code() == 403) {
                    return@withContext Result.failure(
                        IllegalStateException(body?.message ?: "Only a Business Owner or Admin can reset this business.")
                    )
                }
            }
        }

        val now = System.currentTimeMillis()
        val syncStatus = if (serverResetConfirmed) SyncStatus.SYNCED.name else SyncStatus.PENDING.name
        var localCleared = 0

        db.withTransaction {
            localCleared += productDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += invoiceDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += customerDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += expenseDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += vendorDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += vendorTransactionDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += stockReturnDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
        }

        val finalMsg = when {
            !serverMessage.isNullOrBlank() -> serverMessage!!
            serverResetConfirmed -> "Business '${business.name}' soft-reset complete ($localCleared entries archived). Full backup saved on server."
            else -> "Business '${business.name}' soft-reset locally ($localCleared entries cleared). Changes will sync when online."
        }
        Result.success(finalMsg)
    }

    suspend fun saveBusinessLogoFromUri(businessId: String, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val logosDir = File(context.filesDir, "logos").apply { mkdirs() }
                val targetFile = File(logosDir, "logo_${businessId}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
                val existing = businessDao.getById(businessId) ?: return@withContext null
                saveBusiness(existing.copy(logoFilePath = targetFile.absolutePath))
                targetFile.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun saveProofImageFromUri(prefix: String, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val proofsDir = File(context.filesDir, "proofs").apply { mkdirs() }
                val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "proof" }
                val targetFile = File(proofsDir, "${safePrefix}_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
                targetFile.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun saveCustomer(customer: CustomerEntity, performedById: String, performedByName: String) {
        customerDao.upsert(
            customer.copy(
                performedById = performedById,
                performedByName = performedByName,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING.name
            )
        )
    }

    suspend fun deleteCustomer(customerId: String, performedById: String = "", performedByName: String = "") {
        customerDao.softDelete(
            id = customerId,
            performedById = performedById,
            performedByName = performedByName
        )
    }

    suspend fun findProductByBarcode(businessId: String, barcode: String): ProductEntity? =
        productDao.findByBarcode(businessId, barcode.trim())

    suspend fun getProductById(productId: String): ProductEntity? = productDao.getById(productId)

    suspend fun saveProduct(product: ProductEntity, performedById: String, performedByName: String) {
        productDao.upsert(
            product.copy(
                performedById = performedById,
                performedByName = performedByName,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING.name
            )
        )
    }

    suspend fun restockProduct(
        productId: String,
        addQty: Int,
        newBatchNumber: String,
        newExpiryMillis: Long,
        performedById: String,
        performedByName: String,
        updatedPurchasePrice: Double? = null,
        vendorId: String? = null,
        vendorName: String? = null
    ): ProductEntity? {
        val existing = productDao.getById(productId) ?: return null
        val resolvedVendorId = if (vendorId != null) vendorId else existing.vendorId
        val resolvedVendorName = if (vendorName != null) vendorName else existing.vendorName
        val updated = existing.copy(
            stockQty = existing.stockQty + addQty,
            purchasePrice = updatedPurchasePrice?.takeIf { it > 0.0 } ?: existing.purchasePrice,
            batchNumber = newBatchNumber.ifBlank { existing.batchNumber },
            expiryDateMillis = newExpiryMillis,
            vendorId = resolvedVendorId,
            vendorName = resolvedVendorName,
            performedById = performedById,
            performedByName = performedByName,
            updatedAt = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING.name
        )
        productDao.upsert(updated)
        return updated
    }

    suspend fun deleteProduct(productId: String, performedById: String = "", performedByName: String = "") {
        productDao.softDelete(
            id = productId,
            performedById = performedById,
            performedByName = performedByName
        )
    }

    suspend fun nextInvoiceNumber(business: BusinessEntity): String {
        val nextIndex = invoiceDao.countForBusiness(business.id) + 1
        val prefix = business.invoicePrefix.ifBlank { "BM" }.uppercase()
        return "$prefix-${nextIndex.toString().padStart(4, '0')}"
    }

    suspend fun createInvoiceAndDeductStock(
        invoice: InvoiceEntity,
        items: List<InvoiceItemEntity>,
        performedById: String,
        performedByName: String
    ): InvoiceWithItems {
        val now = System.currentTimeMillis()
        val stampedInvoice = invoice.copy(
            performedById = performedById,
            performedByName = performedByName,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING.name
        )
        db.withTransaction {
            invoiceDao.upsertInvoiceWithItems(stampedInvoice, items)
            items.forEach { item ->
                productDao.adjustStock(item.productId, -item.quantity, now, performedById, performedByName)
            }
        }
        return InvoiceWithItems(stampedInvoice, items)
    }

    suspend fun recordInvoicePayment(
        invoiceId: String,
        additionalAmount: Double,
        performedById: String,
        performedByName: String
    ): InvoiceWithItems? {
        if (additionalAmount <= 0.0) return null
        val existing = invoiceDao.getWithItems(invoiceId) ?: return null
        val inv = existing.invoice
        if (inv.isReturned) return existing
        val newPaid = (inv.amountPaid + additionalAmount).coerceAtMost(inv.grandTotal)
        val newBalance = (inv.grandTotal - newPaid).coerceAtLeast(0.0)
        val newStatus = when {
            newBalance <= 0.01 -> InvoicePaymentStatus.PAID.name
            newPaid > 0.0 -> InvoicePaymentStatus.PARTIAL.name
            else -> InvoicePaymentStatus.CREDIT.name
        }
        val updated = inv.copy(
            amountPaid = newPaid,
            balanceDue = newBalance,
            paymentStatus = newStatus,
            performedById = performedById.ifBlank { inv.performedById },
            performedByName = performedByName.ifBlank { inv.performedByName },
            updatedAt = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING.name
        )
        invoiceDao.upsertInvoice(updated)
        return existing.copy(invoice = updated)
    }

    suspend fun returnInvoiceAndRestock(
        invoiceId: String,
        performedById: String,
        performedByName: String
    ): Boolean {
        val existing = invoiceDao.getWithItems(invoiceId) ?: return false
        if (existing.invoice.isReturned) return false
        val now = System.currentTimeMillis()
        val returnedInvoice = existing.invoice.copy(
            isReturned = true,
            paymentStatus = InvoicePaymentStatus.RETURNED.name,
            balanceDue = 0.0,
            performedById = performedById.ifBlank { existing.invoice.performedById },
            performedByName = performedByName.ifBlank { existing.invoice.performedByName },
            updatedAt = now,
            syncStatus = SyncStatus.PENDING.name
        )
        db.withTransaction {
            invoiceDao.upsertInvoice(returnedInvoice)
            existing.items.forEach { item ->
                productDao.adjustStock(item.productId, item.quantity, now, performedById, performedByName)
            }
        }
        return true
    }

    suspend fun saveExpense(expense: ExpenseEntity, performedById: String, performedByName: String) {
        expenseDao.upsert(
            expense.copy(
                performedById = performedById,
                performedByName = performedByName,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING.name
            )
        )
    }

    suspend fun deleteExpense(expenseId: String, performedById: String = "", performedByName: String = "") {
        expenseDao.softDelete(
            id = expenseId,
            performedById = performedById,
            performedByName = performedByName
        )
    }

    // ---------- Vendor Accounts, Ledger & Supplier Stock Returns ----------

    suspend fun getVendorById(vendorId: String): VendorEntity? = vendorDao.getById(vendorId)

    suspend fun saveVendor(vendor: VendorEntity, performedById: String, performedByName: String) {
        val now = System.currentTimeMillis()
        vendorDao.upsert(
            vendor.copy(
                performedById = performedById,
                performedByName = performedByName,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING.name
            )
        )
    }

    suspend fun deleteVendor(vendorId: String, performedById: String = "", performedByName: String = "") {
        vendorDao.softDelete(
            id = vendorId,
            performedById = performedById,
            performedByName = performedByName
        )
    }

    suspend fun recordVendorPayment(
        businessId: String,
        vendorId: String,
        amount: Double,
        paymentMethod: String,
        notes: String,
        proofImagePath: String?,
        performedById: String,
        performedByName: String,
        transactionDateMillis: Long = System.currentTimeMillis()
    ): VendorTransactionEntity? {
        val cleanAmount = VendorLedgerMath.round2(amount)
        if (cleanAmount <= 0.0) return null
        val vendor = vendorDao.getById(vendorId) ?: return null
        val now = System.currentTimeMillis()
        val tx = VendorTransactionEntity(
            businessId = businessId,
            vendorId = vendor.id,
            vendorName = vendor.name,
            type = VendorTransactionType.VENDOR_PAYMENT.name,
            amount = cleanAmount,
            signedAmount = cleanAmount,
            paymentMethod = paymentMethod.ifBlank { "Cash" },
            referenceId = "",
            referenceLabel = "Payment / Advance",
            notes = notes.trim(),
            proofImagePath = proofImagePath,
            performedById = performedById,
            performedByName = performedByName,
            transactionDateMillis = transactionDateMillis,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING.name
        )
        vendorTransactionDao.upsert(tx)
        return tx
    }

    /**
     * Records a vendor-linked stock purchase without duplicating balance changes:
     * - VENDOR_ACCOUNT: posts -totalCost (consumes advance balance first, remainder becomes payable).
     * - DIRECT_PAYMENT: posts -totalCost (STOCK_PURCHASE) and +totalCost (VENDOR_PAYMENT) for full audit history with 0 net balance change.
     */
    suspend fun recordVendorStockPurchase(
        businessId: String,
        vendorId: String,
        productId: String,
        productName: String,
        quantity: Int,
        unitCost: Double,
        settlementMode: VendorPurchaseSettlementMode,
        paymentMethod: String,
        notes: String,
        proofImagePath: String?,
        performedById: String,
        performedByName: String
    ) {
        if (vendorId.isBlank() || settlementMode == VendorPurchaseSettlementMode.NONE) return
        val totalCost = VendorLedgerMath.round2(quantity.coerceAtLeast(0) * unitCost.coerceAtLeast(0.0))
        if (totalCost <= 0.0) return
        val vendor = vendorDao.getById(vendorId) ?: return
        val now = System.currentTimeMillis()
        val label = "$productName (+$quantity)"

        db.withTransaction {
            vendorTransactionDao.upsert(
                VendorTransactionEntity(
                    businessId = businessId,
                    vendorId = vendor.id,
                    vendorName = vendor.name,
                    type = VendorTransactionType.STOCK_PURCHASE.name,
                    amount = totalCost,
                    signedAmount = -totalCost,
                    paymentMethod = if (settlementMode == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
                        "Vendor Account"
                    } else {
                        paymentMethod.ifBlank { "Cash" }
                    },
                    referenceId = productId,
                    referenceLabel = label,
                    notes = notes.trim(),
                    proofImagePath = if (settlementMode == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) proofImagePath else null,
                    performedById = performedById,
                    performedByName = performedByName,
                    transactionDateMillis = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
            )
            if (settlementMode == VendorPurchaseSettlementMode.DIRECT_PAYMENT) {
                vendorTransactionDao.upsert(
                    VendorTransactionEntity(
                        businessId = businessId,
                        vendorId = vendor.id,
                        vendorName = vendor.name,
                        type = VendorTransactionType.VENDOR_PAYMENT.name,
                        amount = totalCost,
                        signedAmount = totalCost,
                        paymentMethod = paymentMethod.ifBlank { "Cash" },
                        referenceId = productId,
                        referenceLabel = "Direct Payment: $label",
                        notes = notes.trim().ifBlank { "Paid directly on stock purchase" },
                        proofImagePath = proofImagePath,
                        performedById = performedById,
                        performedByName = performedByName,
                        transactionDateMillis = now + 1L,
                        updatedAt = now + 1L,
                        syncStatus = SyncStatus.PENDING.name
                    )
                )
            }
        }
    }

    /**
     * Submits a supplier stock return in PENDING status:
     * - Immediately deducts returned quantity from product stock.
     * - Does NOT modify vendor balance until the company approves and user settles it.
     */
    suspend fun submitStockReturn(
        businessId: String,
        productId: String,
        vendorId: String,
        vendorNameFallback: String,
        quantity: Int,
        unitRate: Double,
        deductionPercent: Double,
        cargoCharges: Double,
        reason: String,
        notes: String,
        proofImagePath: String?,
        performedById: String,
        performedByName: String
    ): Result<StockReturnEntity> {
        if (quantity <= 0) return Result.failure(IllegalArgumentException("Return quantity must be greater than 0"))
        if (unitRate <= 0.0) return Result.failure(IllegalArgumentException("Return unit rate must be greater than 0"))

        return try {
            val created = db.withTransaction {
                val product = productDao.getById(productId)
                    ?: throw IllegalStateException("Product not found")
                if (quantity > product.stockQty) {
                    throw IllegalStateException("Cannot return $quantity units. Only ${product.stockQty} units in stock.")
                }
                val resolvedVendor = if (vendorId.isNotBlank()) vendorDao.getById(vendorId) else null
                val resolvedVendorId = resolvedVendor?.id ?: vendorId.trim()
                val resolvedVendorName = resolvedVendor?.name
                    ?: vendorNameFallback.trim().ifBlank { product.vendorName.ifBlank { product.brand } }

                val calc = VendorLedgerMath.calculateStockReturn(
                    quantity = quantity,
                    unitRate = unitRate,
                    deductionPercent = deductionPercent,
                    cargoCharges = cargoCharges
                )
                val now = System.currentTimeMillis()
                val entity = StockReturnEntity(
                    businessId = businessId,
                    productId = product.id,
                    productName = product.name,
                    vendorId = resolvedVendorId,
                    vendorName = resolvedVendorName,
                    quantity = quantity,
                    unitRate = VendorLedgerMath.round2(unitRate),
                    grossAmount = calc.grossAmount,
                    deductionPercent = calc.deductionPercent,
                    deductionAmount = calc.deductionAmount,
                    cargoCharges = calc.cargoCharges,
                    netRefundAmount = calc.netRefundAmount,
                    status = StockReturnStatus.PENDING.name,
                    settlementMode = StockReturnSettlementMode.NONE.name,
                    reason = reason.trim(),
                    notes = notes.trim(),
                    proofImagePath = proofImagePath,
                    performedById = performedById,
                    performedByName = performedByName,
                    createdAt = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
                productDao.adjustStock(
                    id = product.id,
                    delta = -quantity,
                    timestamp = now,
                    performedById = performedById,
                    performedByName = performedByName
                )
                stockReturnDao.upsert(entity)
                entity
            }
            Result.success(created)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Approves a PENDING stock return exactly once inside a DB transaction:
     * - VENDOR_CREDIT: adds +netRefundAmount to vendor account balance via STOCK_RETURN_CREDIT.
     * - DIRECT_REFUND: logs STOCK_RETURN_REFUND with 0.0 balance delta (cash/bank refund received directly).
     */
    suspend fun approveStockReturn(
        returnId: String,
        settlementMode: StockReturnSettlementMode,
        refundPaymentMethod: String,
        settlementNotes: String,
        settlementProofImagePath: String?,
        approvedById: String,
        approvedByName: String
    ): Result<StockReturnEntity> {
        return try {
            val updated = db.withTransaction {
                val existing = stockReturnDao.getById(returnId)
                    ?: throw IllegalStateException("Stock return record not found")
                if (!existing.status.equals(StockReturnStatus.PENDING.name, ignoreCase = true)) {
                    throw IllegalStateException("This stock return has already been ${existing.status.lowercase()}")
                }
                if (settlementMode == StockReturnSettlementMode.VENDOR_CREDIT && existing.vendorId.isBlank()) {
                    throw IllegalStateException("Link a vendor to credit the vendor account, or choose Refund Received.")
                }

                val now = System.currentTimeMillis()
                val combinedNotes = buildString {
                    if (existing.notes.isNotBlank()) append(existing.notes.trim())
                    if (settlementNotes.isNotBlank()) {
                        if (isNotEmpty()) append(" | ")
                        append("Settlement: ").append(settlementNotes.trim())
                    }
                }
                val resolvedMethod = when (settlementMode) {
                    StockReturnSettlementMode.VENDOR_CREDIT -> "Vendor Account Credit"
                    StockReturnSettlementMode.DIRECT_REFUND -> refundPaymentMethod.ifBlank { "Cash" }
                    StockReturnSettlementMode.NONE -> ""
                }

                val approved = existing.copy(
                    status = StockReturnStatus.APPROVED.name,
                    settlementMode = settlementMode.name,
                    refundPaymentMethod = resolvedMethod,
                    notes = combinedNotes,
                    settlementProofImagePath = settlementProofImagePath ?: existing.settlementProofImagePath,
                    approvedById = approvedById,
                    approvedByName = approvedByName,
                    approvedAt = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
                stockReturnDao.upsert(approved)

                if (existing.vendorId.isNotBlank() && existing.netRefundAmount > 0.0) {
                    val txType = if (settlementMode == StockReturnSettlementMode.VENDOR_CREDIT) {
                        VendorTransactionType.STOCK_RETURN_CREDIT.name
                    } else {
                        VendorTransactionType.STOCK_RETURN_REFUND.name
                    }
                    // Guard against duplicate ledger entry for the same return
                    val alreadyLogged = vendorTransactionDao.findByReferenceAndType(existing.id, txType)
                    if (alreadyLogged == null) {
                        val signedDelta = if (settlementMode == StockReturnSettlementMode.VENDOR_CREDIT) {
                            existing.netRefundAmount
                        } else {
                            0.0
                        }
                        vendorTransactionDao.upsert(
                            VendorTransactionEntity(
                                businessId = existing.businessId,
                                vendorId = existing.vendorId,
                                vendorName = existing.vendorName,
                                type = txType,
                                amount = existing.netRefundAmount,
                                signedAmount = signedDelta,
                                paymentMethod = resolvedMethod,
                                referenceId = existing.id,
                                referenceLabel = "Return: ${existing.productName} (${existing.quantity} units)",
                                notes = settlementNotes.trim().ifBlank { existing.reason.ifBlank { "Approved stock return" } },
                                proofImagePath = settlementProofImagePath ?: existing.proofImagePath,
                                performedById = approvedById,
                                performedByName = approvedByName,
                                transactionDateMillis = now,
                                updatedAt = now,
                                syncStatus = SyncStatus.PENDING.name
                            )
                        )
                    }
                }
                approved
            }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Rejects / cancels a PENDING stock return and restores the returned units back to product stock.
     */
    suspend fun rejectStockReturn(
        returnId: String,
        rejectionReason: String,
        approvedById: String,
        approvedByName: String
    ): Result<StockReturnEntity> {
        return try {
            val updated = db.withTransaction {
                val existing = stockReturnDao.getById(returnId)
                    ?: throw IllegalStateException("Stock return record not found")
                if (!existing.status.equals(StockReturnStatus.PENDING.name, ignoreCase = true)) {
                    throw IllegalStateException("Only pending returns can be rejected")
                }
                val now = System.currentTimeMillis()
                val combinedNotes = buildString {
                    if (existing.notes.isNotBlank()) append(existing.notes.trim())
                    if (rejectionReason.isNotBlank()) {
                        if (isNotEmpty()) append(" | ")
                        append("Rejected: ").append(rejectionReason.trim())
                    }
                }
                val rejected = existing.copy(
                    status = StockReturnStatus.REJECTED.name,
                    settlementMode = StockReturnSettlementMode.NONE.name,
                    notes = combinedNotes,
                    approvedById = approvedById,
                    approvedByName = approvedByName,
                    approvedAt = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
                stockReturnDao.upsert(rejected)
                productDao.adjustStock(
                    id = existing.productId,
                    delta = existing.quantity,
                    timestamp = now,
                    performedById = approvedById,
                    performedByName = approvedByName
                )
                rejected
            }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.setAutoSyncEnabled(enabled)
    }

    suspend fun syncWithCustomServer(): SyncResult = withContext(Dispatchers.IO) {
        val config = prefs.serverConfigFlow.first()
        val session = prefs.authSessionFlow.first()
        if (!AppSecurityVault.isConfigured(context)) {
            return@withContext SyncResult(
                success = false,
                message = "Cloud sync is unavailable in this build. Offline data is safe."
            )
        }
        val activeToken = session.authToken
        val deviceId = prefs.ensureDeviceId()
        try {
            val api = CustomServerClientFactory.createApi(
                context = context,
                apiToken = activeToken,
                deviceId = deviceId
            )

            // 1. Push pending local changes
            val pendingBusinesses = businessDao.getPendingSync()
            val pendingCustomers = customerDao.getPendingSync()
            val pendingProducts = productDao.getPendingSync()
            val pendingInvoices = invoiceDao.getPendingSync()
            val pendingExpenses = expenseDao.getPendingSync()
            val pendingVendors = vendorDao.getPendingSync()
            val pendingVendorTransactions = vendorTransactionDao.getPendingSync()
            val pendingStockReturns = stockReturnDao.getPendingSync()

            val totalToPush = pendingBusinesses.size + pendingCustomers.size + pendingProducts.size +
                pendingInvoices.size + pendingExpenses.size + pendingVendors.size +
                pendingVendorTransactions.size + pendingStockReturns.size

            if (totalToPush > 0) {
                val pushResp = api.pushSync(
                    SyncPushRequest(
                        deviceId = deviceId,
                        businesses = pendingBusinesses.map { it.toDto() },
                        customers = pendingCustomers.map { it.toDto() },
                        products = pendingProducts.map { it.toDto() },
                        invoices = pendingInvoices.map { it.toDto() },
                        expenses = pendingExpenses.map { it.toDto() },
                        vendors = pendingVendors.map { it.toDto() },
                        vendorTransactions = pendingVendorTransactions.map { it.toDto() },
                        stockReturns = pendingStockReturns.map { it.toDto() }
                    )
                )
                if (!pushResp.accepted) {
                    return@withContext SyncResult(
                        success = false,
                        message = pushResp.message ?: "Server rejected sync payload."
                    )
                }
                if (pendingBusinesses.isNotEmpty()) businessDao.markSynced(pendingBusinesses.map { it.id })
                if (pendingCustomers.isNotEmpty()) customerDao.markSynced(pendingCustomers.map { it.id })
                if (pendingProducts.isNotEmpty()) productDao.markSynced(pendingProducts.map { it.id })
                if (pendingInvoices.isNotEmpty()) invoiceDao.markSynced(pendingInvoices.map { it.invoice.id })
                if (pendingExpenses.isNotEmpty()) expenseDao.markSynced(pendingExpenses.map { it.id })
                if (pendingVendors.isNotEmpty()) vendorDao.markSynced(pendingVendors.map { it.id })
                if (pendingVendorTransactions.isNotEmpty()) vendorTransactionDao.markSynced(pendingVendorTransactions.map { it.id })
                if (pendingStockReturns.isNotEmpty()) stockReturnDao.markSynced(pendingStockReturns.map { it.id })
            }

            // 2. Pull remote changes since last sync
            val pullResp = api.pullSync(since = config.lastSyncTimestamp)
            var pulled = 0
            db.withTransaction {
                pullResp.businesses.forEach { dto ->
                    val local = businessDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        businessDao.upsert(dto.toEntity(existingLogoPath = local?.logoFilePath))
                        pulled++
                    }
                }
                pullResp.customers.forEach { dto ->
                    val local = customerDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        customerDao.upsert(dto.toEntity())
                        pulled++
                    }
                }
                pullResp.products.forEach { dto ->
                    val local = productDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        productDao.upsert(dto.toEntity())
                        pulled++
                    }
                }
                pullResp.invoices.forEach { dto ->
                    val local = invoiceDao.getWithItems(dto.id)?.invoice
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        val (inv, items) = dto.toEntityPair()
                        invoiceDao.upsertInvoiceWithItems(inv, items)
                        pulled++
                    }
                }
                pullResp.expenses.forEach { dto ->
                    val local = expenseDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        expenseDao.upsert(dto.toEntity())
                        pulled++
                    }
                }
                pullResp.vendors.forEach { dto ->
                    val local = vendorDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        vendorDao.upsert(dto.toEntity(existingProofPath = local?.openingProofImagePath))
                        pulled++
                    }
                }
                pullResp.vendorTransactions.forEach { dto ->
                    val local = vendorTransactionDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        vendorTransactionDao.upsert(dto.toEntity(existingProofPath = local?.proofImagePath))
                        pulled++
                    }
                }
                pullResp.stockReturns.forEach { dto ->
                    val local = stockReturnDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        stockReturnDao.upsert(
                            dto.toEntity(
                                existingProofPath = local?.proofImagePath,
                                existingSettlementProofPath = local?.settlementProofImagePath
                            )
                        )
                        pulled++
                    }
                }
            }

            // Apply live role/permission/business scope updates pushed from server
            pullResp.user?.let { refreshedUser ->
                prefs.updateAuthUser(
                    userId = refreshedUser.id,
                    userName = refreshedUser.name,
                    userEmail = refreshedUser.email,
                    roleId = refreshedUser.roleId,
                    roleName = refreshedUser.roleName,
                    permissions = refreshedUser.permissions,
                    allowedBusinessIds = refreshedUser.allowedBusinessIds
                )
            }

            prefs.updateLastSyncTimestamp(pullResp.serverTime)
            SyncResult(
                success = true,
                message = "Synced ($totalToPush pushed, $pulled pulled)",
                pushedCount = totalToPush,
                pulledCount = pulled
            )
        } catch (http: HttpException) {
            if (http.code() == 401) {
                prefs.clearAuthSession()
                return@withContext SyncResult(
                    success = false,
                    message = "Session expired. Please sign in again.",
                    unauthorized = true
                )
            }
            val msg = extractErrorMessage(http.response()?.errorBody()?.string(), "HTTP ${http.code()} error")
            SyncResult(success = false, message = "Sync failed: $msg")
        } catch (e: Exception) {
            SyncResult(
                success = false,
                message = "Sync failed (offline data safe): ${AppSecurityVault.sanitizeNetworkError(e.localizedMessage, "Check your internet connection.")}"
            )
        }
    }

    // ---------- Business Owner In-App Team & Custom Roles API ----------

    private suspend fun createAuthedApi() = run {
        val session = prefs.authSessionFlow.first()
        if (!AppSecurityVault.isConfigured(context) || session.authToken.isBlank()) {
            throw IllegalStateException("Please sign in to manage team & roles.")
        }
        val deviceId = prefs.ensureDeviceId()
        CustomServerClientFactory.createApi(context, session.authToken, deviceId)
    }

    suspend fun fetchTeamOverview(businessId: String): Result<TeamOverviewResponse> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val resp = api.getTeamOverview(businessId)
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body)
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Unable to load team (${resp.code()})")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveTeamRole(
        roleId: String?,
        businessId: String,
        name: String,
        description: String,
        permissions: List<String>
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val req = SaveTeamRoleRequest(
                businessId = businessId,
                name = name.trim(),
                description = description.trim(),
                permissions = permissions
            )
            val resp = if (roleId.isNullOrBlank()) api.createTeamRole(req) else api.updateTeamRole(roleId, req)
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body.message ?: "Role saved")
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Failed to save role")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTeamRole(roleId: String, businessId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val resp = api.deleteTeamRole(roleId, businessId)
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body.message ?: "Role deleted")
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Failed to delete role")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveTeamUser(
        userId: String?,
        businessId: String,
        name: String,
        email: String,
        password: String,
        roleId: String,
        customRoleName: String = "",
        customPermissions: List<String>? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val req = SaveTeamUserRequest(
                businessId = businessId,
                name = name.trim(),
                email = email.trim(),
                password = password,
                roleId = roleId,
                customRoleName = customRoleName.trim(),
                customPermissions = customPermissions
            )
            val resp = if (userId.isNullOrBlank()) api.createTeamUser(req) else api.updateTeamUser(userId, req)
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body.message ?: "Team member saved")
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Failed to save team member")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleTeamUser(userId: String, businessId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val resp = api.toggleTeamUser(userId, ToggleTeamUserRequest(businessId))
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body.message ?: "Status updated")
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Failed to toggle user")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTeamUser(userId: String, businessId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val api = createAuthedApi()
            val resp = api.deleteTeamUser(userId, businessId)
            val body = resp.body()
            if (resp.isSuccessful && body != null && body.ok) {
                Result.success(body.message ?: "User removed")
            } else {
                val msg = body?.message ?: extractErrorMessage(resp.errorBody()?.string(), "Failed to remove user")
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
