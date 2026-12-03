package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.AuthSession
import com.example.data.local.BusinessEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.ExpenseCategory
import com.example.data.local.ExpenseEntity
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.InvoicePaymentStatus
import com.example.data.local.InvoiceWithItems
import com.example.data.local.MonthlyTotalRow
import com.example.data.local.PreferencesStore
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseImportEntity
import com.example.data.local.PurchaseImportItemEntity
import com.example.data.local.PurchaseImportItemStatus
import com.example.data.local.PurchaseImportStatus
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
import com.example.ui.screens.computeCustomerStats
import com.example.util.AppSecurityVault
import com.example.util.SyncErrorMessages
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

data class PurchaseImportCsvRow(
    val productName: String = "",
    val packSize: String = "",
    val brand: String = "",
    val company: String = "",
    val batchNumber: String = "",
    val quantity: Int = 0,
    val value: Double = 0.0,
    val policy: String = "",
    val vendorName: String = ""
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
    private val purchaseImportDao = db.purchaseImportDao()
    private val purchaseImportItemDao = db.purchaseImportItemDao()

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

    private val vendorPendingCountFlow: Flow<Int> = combine(
        vendorDao.observePendingCount(),
        vendorTransactionDao.observePendingCount(),
        stockReturnDao.observePendingCount(),
        purchaseImportDao.observePendingCount(),
        purchaseImportItemDao.observePendingCount()
    ) { v, vt, sr, pi, pii -> v + vt + sr + pi + pii }

    val pendingSyncCountFlow: Flow<Int> = combine(
        corePendingCountFlow,
        vendorPendingCountFlow
    ) { core, vendorSide -> core + vendorSide }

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

    fun observePurchaseImports(businessId: String): Flow<List<PurchaseImportEntity>> =
        purchaseImportDao.observeByBusiness(businessId)

    fun observePurchaseImportItems(businessId: String): Flow<List<PurchaseImportItemEntity>> =
        purchaseImportItemDao.observeByBusiness(businessId)

    suspend fun getPurchaseImportItemById(itemId: String): PurchaseImportItemEntity? =
        purchaseImportItemDao.getById(itemId)

    /**
     * Reads a picked CSV file as text, decoding by byte order mark: UTF-16LE
     * and UTF-16BE files (a common Excel export) are converted, a UTF-8 BOM
     * is skipped, and anything else is read as UTF-8.
     */
    suspend fun readCsvTextFromUri(uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    when {
                        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                            String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
                        else -> String(bytes, Charsets.UTF_8)
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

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
            purchaseImportItemDao.deleteAll()
            purchaseImportDao.deleteAll()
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
                AuthActionResult(false, SyncErrorMessages.forThrowable(e))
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
            AuthActionResult(false, SyncErrorMessages.forThrowable(e))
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
        // Dynamic tier deletion side effects (Round 18, decided rule -
        // identical in the panel): when a save drops tiers from the
        // business's list, customers on a dropped tier move to the
        // first remaining tier and the dropped tiers' prices are
        // removed from every product, in the same transaction as the
        // business save itself.
        val existing = businessDao.getById(business.id)
        db.withTransaction {
            businessDao.upsert(
                business.copy(
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
            )
            if (existing != null) {
                applyTierDeletions(existing, business, now)
            }
        }
        prefs.addAllowedBusinessIdLocally(business.id)
    }

    /**
     * Applies the Round 18 tier-deletion rule after a business save:
     * customers assigned to a removed tier are reassigned to the
     * first remaining tier, and removed tiers' prices are stripped
     * from every product of the business (price map entry removed;
     * a removed legacy tier's legacy price column zeroed).
     */
    private suspend fun applyTierDeletions(
        existing: BusinessEntity,
        updated: BusinessEntity,
        now: Long
    ) {
        val newTiers = updated.pricingTiers()
        if (newTiers.isEmpty()) return
        val newIds = newTiers.map { it.id }.toSet()
        val removedIds = existing.pricingTiers().map { it.id }.filter { it !in newIds }
        if (removedIds.isEmpty()) return
        val fallbackTierId = newTiers.first().id

        customerDao.observeByBusiness(updated.id).first()
            .filter { it.pricingTier.trim().uppercase() in removedIds }
            .forEach { customer ->
                customerDao.upsert(
                    customer.copy(
                        pricingTier = fallbackTierId,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    )
                )
            }

        productDao.getActiveByBusiness(updated.id).forEach { product ->
            val map = product.tierPricesMap()
            val hasRemovedPrice = removedIds.any { it in map }
            val legacyTouched = removedIds.any { id ->
                when (id) {
                    "MRP" -> product.mrpPrice != 0.0
                    "DISTRIBUTOR" -> product.distributorPrice != 0.0
                    "WHOLESALER" -> product.wholesalerPrice != 0.0
                    "RETAIL" -> product.retailPrice != 0.0
                    else -> false
                }
            }
            if (!hasRemovedPrice && !legacyTouched) return@forEach
            // Round 19: a deleted tier's Custom flag goes with its
            // price (only when flags were recorded; an unrecorded
            // product keeps inferring live for the surviving tiers).
            val recordedCustom = product.recordedCustomTierIds()
            var stripped = product.copy(
                tierPricesJson = com.example.data.local.CustomizationJson.encodeTierPrices(
                    map.filterKeys { it !in removedIds }
                ),
                tierPriceCustomJson = if (recordedCustom != null) {
                    com.example.data.local.CustomizationJson.encodeTierPriceCustom(
                        recordedCustom.filter { it !in removedIds }.toSet()
                    )
                } else {
                    product.tierPriceCustomJson
                },
                updatedAt = now,
                syncStatus = SyncStatus.PENDING.name
            )
            if ("MRP" in removedIds) stripped = stripped.copy(mrpPrice = 0.0)
            if ("DISTRIBUTOR" in removedIds) stripped = stripped.copy(distributorPrice = 0.0)
            if ("WHOLESALER" in removedIds) stripped = stripped.copy(wholesalerPrice = 0.0)
            if ("RETAIL" in removedIds) stripped = stripped.copy(retailPrice = 0.0)
            productDao.upsert(stripped)
        }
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
        var preSyncSucceeded = false

        if (AppSecurityVault.isConfigured(context) && session.authToken.isNotBlank()) {
            // Best-effort push of any pending local changes first so the server backup snapshot captures everything
            preSyncSucceeded = runCatching { syncWithCustomServer() }.getOrNull()?.success == true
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
        // SYNCED is only honest when the server reset ran AND the pre-reset
        // push actually landed. If that push failed, some records may exist
        // only on this phone; marking their deletes SYNCED would strand them
        // (never delivered, and missing from the server restore snapshot),
        // so they stay PENDING and the next sync delivers them.
        val syncStatus = if (serverResetConfirmed && preSyncSucceeded) SyncStatus.SYNCED.name else SyncStatus.PENDING.name
        var localCleared = 0

        db.withTransaction {
            localCleared += productDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += invoiceDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += customerDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += expenseDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += vendorDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += vendorTransactionDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += stockReturnDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += purchaseImportDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
            localCleared += purchaseImportItemDao.softDeleteByBusiness(businessId, now, actorId, actorName, syncStatus)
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
                // Prices are whole rupees: what the product form shows is
                // what gets saved, no hidden paisas in any price field.
                purchasePrice = kotlin.math.round(product.purchasePrice),
                mrpPrice = kotlin.math.round(product.mrpPrice),
                distributorPrice = kotlin.math.round(product.distributorPrice),
                wholesalerPrice = kotlin.math.round(product.wholesalerPrice),
                retailPrice = kotlin.math.round(product.retailPrice),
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
        val existing = productDao.getById(productId)
        productDao.softDelete(
            id = productId,
            performedById = performedById,
            performedByName = performedByName
        )
        // Deleting a DRAFT product from the Products list also voids its
        // pending import line(s). A pending line never posted anything, so
        // no stock, expense or balance changes follow from this.
        if (existing != null && existing.isDraft) {
            val linkedItems = purchaseImportItemDao.getActiveByBusiness(existing.businessId)
                .filter {
                    it.productId == productId &&
                        it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)
                }
            linkedItems.forEach { linked ->
                purchaseImportItemDao.softDelete(
                    id = linked.id,
                    performedById = performedById,
                    performedByName = performedByName
                )
                recomputePurchaseImportStatus(linked.importId)
            }
        }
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
        // Customer dues snapshot (Round 13): for a sale linked to a saved
        // customer, freeze the account standing onto the invoice BEFORE the
        // new invoice is inserted, so the existing-invoice list below is
        // exactly "immediately before this sale". The figure comes from
        // computeCustomerStats - the very computation the Customers tab
        // card shows (opening balance + balance_due of the customer's
        // earlier non-returned invoices) - never a parallel formula.
        // Walk-in sales (no customer linked, or the record is gone) keep
        // null snapshots and print no dues lines.
        var previousDues: Double? = invoice.previousDues
        var totalDues: Double? = invoice.totalDues
        if (invoice.customerId.isNotBlank() && previousDues == null) {
            val customer = customerDao.getById(invoice.customerId)
            if (customer != null && !customer.isDeleted && customer.businessId == invoice.businessId) {
                val existingInvoices = invoiceDao.observeByBusiness(invoice.businessId).first()
                val duesBefore = computeCustomerStats(customer, existingInvoices).second
                previousDues = duesBefore
                totalDues = duesBefore + invoice.balanceDue
            }
        }
        val stampedInvoice = invoice.copy(
            previousDues = previousDues,
            totalDues = totalDues,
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

    /**
     * Vendor delete with the scope chosen in the delete dialog.
     * deleteProducts = false (default, safe): only the vendor is
     * soft-deleted; its products stay in inventory (they keep the recorded
     * vendor name as history) and the ledger stays untouched.
     * deleteProducts = true: the vendor's linked products are soft-deleted
     * too. Vendor transactions, expenses and invoices are financial history
     * and are never deleted either way. Everything is a soft delete with
     * actor tracking, marked PENDING for sync.
     */
    suspend fun deleteVendor(
        vendorId: String,
        deleteProducts: Boolean = false,
        performedById: String = "",
        performedByName: String = ""
    ) {
        vendorDao.softDelete(
            id = vendorId,
            performedById = performedById,
            performedByName = performedByName
        )
        if (deleteProducts) {
            productDao.softDeleteByVendor(
                vendorId = vendorId,
                performedById = performedById,
                performedByName = performedByName
            )
        }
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
                    ?: vendorNameFallback.trim().ifBlank { product.vendorName }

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

    // ---------- CSV Purchase Imports (Draft / Approve) ----------

    /**
     * Recomputes a purchase import's status from its live (non-deleted) items:
     * all APPROVED -> COMPLETED, some APPROVED -> PARTIAL, none -> DRAFT.
     * Only writes the import row when the status actually changes.
     */
    private suspend fun recomputePurchaseImportStatus(importId: String) {
        val purchaseImport = purchaseImportDao.getById(importId) ?: return
        if (purchaseImport.isDeleted) return
        val items = purchaseImportItemDao.getByImport(importId)
        val approvedCount = items.count {
            it.status.equals(PurchaseImportItemStatus.APPROVED.name, ignoreCase = true)
        }
        val newStatus = when {
            items.isNotEmpty() && approvedCount == items.size -> PurchaseImportStatus.COMPLETED.name
            approvedCount > 0 -> PurchaseImportStatus.PARTIAL.name
            else -> PurchaseImportStatus.DRAFT.name
        }
        if (!newStatus.equals(purchaseImport.status, ignoreCase = true)) {
            purchaseImportDao.upsert(
                purchaseImport.copy(
                    status = newStatus,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = SyncStatus.PENDING.name
                )
            )
        }
    }

    /**
     * Creates a DRAFT purchase import plus one PENDING item per valid CSV row.
     * Resolves the vendor by case-insensitive name match inside the business;
     * creates the vendor (opening balance 0) when the name is non-blank and unknown.
     * Rows with a blank product name or quantity <= 0 are skipped.
     */
    /**
     * Draft products (mirror of the backend PurchaseImportService): every
     * pending import line materializes as a DRAFT product in the Products
     * list carrying the CSV values, unless an ACTIVE product already
     * matches (name + pack size + batch), in which case approval restocks
     * that product and no draft is created. A draft is not sellable; its
     * stock figure already carries the line quantity, and completion
     * (approvePurchaseImportItem) only flips it active while posting the
     * expense + vendor payable exactly once.
     */
    /**
     * Default expiry for products born from a CSV import: the CSV has no
     * expiry column, and a stored 0 rendered as a 1970 "expired" date.
     * Imported drafts expire exactly one year after the import moment
     * (same calendar day, next year), matching the backend
     * PurchaseImportService rule.
     */
    private fun importDefaultExpiryMillis(fromMillis: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = fromMillis
        cal.add(java.util.Calendar.YEAR, 1)
        return cal.timeInMillis
    }

    private suspend fun materializeDraftProductForItem(
        item: PurchaseImportItemEntity,
        vendorId: String,
        vendorName: String,
        performedById: String,
        performedByName: String,
        now: Long
    ): PurchaseImportItemEntity {
        // A draft product is created for EVERY line, including one that
        // matches an existing ACTIVE product: the Products list is the
        // only place a line is reviewed and completed (there is no
        // Imports management screen). On completion such a draft merges
        // into the matched product instead of activating as a duplicate
        // (see approvePurchaseImportItem).
        val draft = ProductEntity(
            businessId = item.businessId,
            name = item.productName,
            brand = "",
            company = "",
            policy = item.policy,
            vendorId = vendorId,
            vendorName = vendorName,
            category = "General",
            packSize = item.packSize,
            batchNumber = item.batchNumber,
            expiryDateMillis = importDefaultExpiryMillis(now),
            stockQty = item.quantity,
            lowStockThreshold = 10,
            purchasePrice = item.costPerUnit,
            mrpPrice = 0.0,
            distributorPrice = 0.0,
            wholesalerPrice = 0.0,
            retailPrice = 0.0,
            performedById = performedById,
            performedByName = performedByName,
            updatedAt = now,
            isDraft = true,
            syncStatus = SyncStatus.PENDING.name
        )
        productDao.upsert(draft)
        val linked = item.copy(
            productId = draft.id,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING.name
        )
        purchaseImportItemDao.upsert(linked)
        return linked
    }

    /** Soft-deletes an item's draft product when the item itself is removed. */
    private suspend fun voidDraftProductForItem(
        item: PurchaseImportItemEntity,
        performedById: String,
        performedByName: String
    ) {
        if (item.productId.isBlank()) return
        val product = productDao.getById(item.productId) ?: return
        if (product.isDeleted || !product.isDraft) return
        val otherPending = purchaseImportItemDao.getActiveByBusiness(item.businessId).any {
            it.id != item.id && it.productId == item.productId &&
                it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)
        }
        if (otherPending) return
        productDao.softDelete(
            id = product.id,
            performedById = performedById,
            performedByName = performedByName
        )
    }

    /** The pending import line linked to a draft product, if any. */
    suspend fun getPendingImportItemForProduct(productId: String): PurchaseImportItemEntity? {
        if (productId.isBlank()) return null
        val product = productDao.getById(productId) ?: return null
        return purchaseImportItemDao.getActiveByBusiness(product.businessId).firstOrNull {
            it.productId == productId &&
                it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)
        }
    }

    suspend fun createPurchaseImportDraft(
        businessId: String,
        vendorName: String,
        sourceLabel: String,
        rows: List<PurchaseImportCsvRow>,
        performedById: String,
        performedByName: String
    ): PurchaseImportEntity? {
        val validRows = rows.filter { it.productName.isNotBlank() && it.quantity > 0 }
        if (validRows.isEmpty()) return null
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val cleanVendorName = vendorName.trim()
            val resolvedVendor = if (cleanVendorName.isNotBlank()) {
                vendorDao.getActiveByBusiness(businessId)
                    .firstOrNull { it.name.equals(cleanVendorName, ignoreCase = true) }
                    ?: VendorEntity(
                        businessId = businessId,
                        name = cleanVendorName,
                        openingBalance = 0.0,
                        notes = "Auto-created from CSV purchase import",
                        performedById = performedById,
                        performedByName = performedByName,
                        createdAt = now,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    ).also { vendorDao.upsert(it) }
            } else {
                null
            }

            val purchaseImport = PurchaseImportEntity(
                businessId = businessId,
                vendorId = resolvedVendor?.id.orEmpty(),
                vendorName = resolvedVendor?.name ?: cleanVendorName,
                sourceLabel = sourceLabel.trim(),
                status = PurchaseImportStatus.DRAFT.name,
                performedById = performedById,
                performedByName = performedByName,
                createdAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING.name
            )
            purchaseImportDao.upsert(purchaseImport)

            validRows.forEachIndexed { index, row ->
                val costPerUnit = if (row.quantity > 0) {
                    VendorLedgerMath.round2(row.value / row.quantity)
                } else {
                    0.0
                }
                val itemEntity = PurchaseImportItemEntity(
                    importId = purchaseImport.id,
                    businessId = businessId,
                    productName = row.productName.trim(),
                    packSize = row.packSize.trim(),
                    brand = "",
                    company = "",
                    batchNumber = row.batchNumber.trim(),
                    quantity = row.quantity,
                    value = VendorLedgerMath.round2(row.value),
                    costPerUnit = costPerUnit,
                    policy = row.policy.trim(),
                    status = PurchaseImportItemStatus.PENDING.name,
                    performedById = performedById,
                    performedByName = performedByName,
                    createdAt = now + index,
                    updatedAt = now + index,
                    syncStatus = SyncStatus.PENDING.name
                )
                purchaseImportItemDao.upsert(itemEntity)
                // The line also appears in the Products list as a draft.
                materializeDraftProductForItem(
                    item = itemEntity,
                    vendorId = purchaseImport.vendorId,
                    vendorName = purchaseImport.vendorName,
                    performedById = performedById,
                    performedByName = performedByName,
                    now = now + index
                )
            }
            purchaseImport
        }
    }

    /**
     * Approves one PENDING purchase import item exactly once inside a DB transaction
     * (mirrors approveStockReturn):
     * - Finds the matching product (same business, name + pack size + batch) and adds
     *   stock, or creates the product when there is no match.
     * - Logs a "Stock Purchase" expense settled via the vendor balance.
     * - Posts a STOCK_PURCHASE vendor transaction (-value) guarded against duplicates
     *   by referenceId == itemId + type, so the vendor payable grows by the item value.
     * - Marks the item APPROVED and recomputes the parent import status.
     */
    suspend fun approvePurchaseImportItem(
        itemId: String,
        performedById: String,
        performedByName: String
    ): Result<PurchaseImportItemEntity> {
        return try {
            val approvedItem = db.withTransaction {
                val item = purchaseImportItemDao.getById(itemId)
                    ?: throw IllegalStateException("Purchase import item not found")
                if (item.isDeleted) {
                    throw IllegalStateException("This purchase import item has been deleted")
                }
                if (!item.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)) {
                    throw IllegalStateException("This purchase import item has already been approved")
                }
                val purchaseImport = purchaseImportDao.getById(item.importId)
                    ?: throw IllegalStateException("Purchase import draft not found")
                val now = System.currentTimeMillis()
                val vendorId = purchaseImport.vendorId
                val vendorName = purchaseImport.vendorName

                // 1. Product resolution. A line linked to a DRAFT product
                // completes through THAT draft: its stock figure already
                // carries the line quantity (or the admin's edit from the
                // product form), so stock is NOT added again. This is the
                // single posting path, reached by saving the draft in the
                // Add/Edit Product form, and it can never double-post (the
                // PENDING check above and the vendor-transaction reference
                // guard below).
                val linkedDraft = item.productId.takeIf { it.isNotBlank() }
                    ?.let { productDao.getById(it) }
                    ?.takeIf { !it.isDeleted && it.isDraft }
                // Match an ACTIVE product on name + pack size + batch
                // inside the business (drafts are excluded). With a linked
                // draft, a match means the draft MERGES into the matched
                // product (restock by the draft's stock figure, draft row
                // removed) instead of activating as a duplicate; without a
                // linked draft (older lines), a match is restocked by the
                // line quantity, as before.
                val matchingProduct = productDao.getActiveByBusiness(item.businessId)
                    .firstOrNull { product ->
                        !product.isDraft &&
                            product.name == item.productName.trim() &&
                            product.packSize == item.packSize.trim() &&
                            product.batchNumber == item.batchNumber.trim()
                    }
                val resolvedProduct = if (linkedDraft != null && matchingProduct != null) {
                    productDao.upsert(
                        linkedDraft.copy(
                            isDeleted = true,
                            performedById = performedById,
                            performedByName = performedByName,
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING.name
                        )
                    )
                    matchingProduct.copy(
                        stockQty = matchingProduct.stockQty + linkedDraft.stockQty,
                        purchasePrice = if (linkedDraft.purchasePrice > 0.0) linkedDraft.purchasePrice else matchingProduct.purchasePrice,
                        vendorId = if (vendorId.isNotBlank()) vendorId else matchingProduct.vendorId,
                        vendorName = if (vendorId.isNotBlank()) vendorName else matchingProduct.vendorName,
                        policy = if (matchingProduct.policy.isBlank()) item.policy.trim() else matchingProduct.policy,
                        performedById = performedById,
                        performedByName = performedByName,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    )
                } else if (linkedDraft != null) {
                    linkedDraft.copy(
                        isDraft = false,
                        performedById = performedById,
                        performedByName = performedByName,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    )
                } else if (matchingProduct != null) {
                    matchingProduct.copy(
                        stockQty = matchingProduct.stockQty + item.quantity,
                        purchasePrice = if (item.costPerUnit > 0.0) item.costPerUnit else matchingProduct.purchasePrice,
                        vendorId = if (vendorId.isNotBlank()) vendorId else matchingProduct.vendorId,
                        vendorName = if (vendorId.isNotBlank()) vendorName else matchingProduct.vendorName,
                        policy = if (matchingProduct.policy.isBlank()) item.policy.trim() else matchingProduct.policy,
                        performedById = performedById,
                        performedByName = performedByName,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    )
                } else {
                    ProductEntity(
                        businessId = item.businessId,
                        name = item.productName.trim(),
                        brand = "",
                        company = "",
                        policy = item.policy.trim(),
                        vendorId = vendorId,
                        vendorName = vendorName,
                        category = "General",
                        packSize = item.packSize.trim(),
                        batchNumber = item.batchNumber.trim(),
                        expiryDateMillis = importDefaultExpiryMillis(item.createdAt),
                        stockQty = item.quantity,
                        lowStockThreshold = 10,
                        purchasePrice = item.costPerUnit,
                        mrpPrice = 0.0,
                        distributorPrice = 0.0,
                        wholesalerPrice = 0.0,
                        retailPrice = 0.0,
                        performedById = performedById,
                        performedByName = performedByName,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING.name
                    )
                }
                productDao.upsert(resolvedProduct)

                // 2. Expense settled via the vendor balance
                val expense = ExpenseEntity(
                    businessId = item.businessId,
                    title = "Stock Purchase: ${item.productName.trim()}",
                    category = ExpenseCategory.STOCK_PURCHASE.label,
                    amount = item.value,
                    paymentMethod = "Vendor Account",
                    payee = vendorName,
                    notes = "${item.quantity} units x ${item.costPerUnit} (Settled via Vendor Balance) · CSV Import",
                    performedById = performedById,
                    performedByName = performedByName,
                    expenseDateMillis = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
                expenseDao.upsert(expense)

                // 3. Vendor ledger entry (duplicate-guarded, mirrors approveStockReturn)
                var vendorTransactionId = ""
                if (vendorId.isNotBlank() && item.value > 0.0) {
                    val alreadyLogged = vendorTransactionDao.findByReferenceAndType(
                        item.id,
                        VendorTransactionType.STOCK_PURCHASE.name
                    )
                    if (alreadyLogged == null) {
                        val tx = VendorTransactionEntity(
                            businessId = item.businessId,
                            vendorId = vendorId,
                            vendorName = vendorName,
                            type = VendorTransactionType.STOCK_PURCHASE.name,
                            amount = item.value,
                            signedAmount = -item.value,
                            paymentMethod = "Vendor Account",
                            referenceId = item.id,
                            referenceLabel = "${item.productName.trim()} (+${item.quantity})",
                            notes = "Approved CSV purchase import line",
                            performedById = performedById,
                            performedByName = performedByName,
                            transactionDateMillis = now,
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING.name
                        )
                        vendorTransactionDao.upsert(tx)
                        vendorTransactionId = tx.id
                    } else {
                        vendorTransactionId = alreadyLogged.id
                    }
                }

                // 4. Mark the item APPROVED
                val approved = item.copy(
                    status = PurchaseImportItemStatus.APPROVED.name,
                    productId = resolvedProduct.id,
                    expenseId = expense.id,
                    vendorTransactionId = vendorTransactionId,
                    approvedById = performedById,
                    approvedByName = performedByName,
                    approvedAtMillis = now,
                    updatedAt = now,
                    syncStatus = SyncStatus.PENDING.name
                )
                purchaseImportItemDao.upsert(approved)
                approved
            }
            recomputePurchaseImportStatus(approvedItem.importId)
            Result.success(approvedItem)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Approves every PENDING item of an import, in createdAt order. */
    suspend fun approveAllPurchaseImportItems(
        importId: String,
        performedById: String,
        performedByName: String
    ): Result<Int> {
        return try {
            val pendingItems = purchaseImportItemDao.getByImport(importId)
                .filter { it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true) }
                .sortedBy { it.createdAt }
            var approvedCount = 0
            for (item in pendingItems) {
                val result = approvePurchaseImportItem(item.id, performedById, performedByName)
                if (result.isSuccess) approvedCount++
            }
            Result.success(approvedCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Adds a new PENDING item to an import draft and recomputes the import status. */
    suspend fun addPurchaseImportItem(
        item: PurchaseImportItemEntity,
        performedById: String,
        performedByName: String
    ): Result<PurchaseImportItemEntity> {
        return try {
            val purchaseImport = purchaseImportDao.getById(item.importId)
                ?: return Result.failure(IllegalStateException("Purchase import draft not found"))
            if (purchaseImport.isDeleted) {
                return Result.failure(IllegalStateException("This purchase import draft has been deleted"))
            }
            if (item.productName.isBlank()) {
                return Result.failure(IllegalArgumentException("Please enter the product name"))
            }
            if (item.quantity <= 0) {
                return Result.failure(IllegalArgumentException("Quantity must be greater than 0"))
            }
            val now = System.currentTimeMillis()
            val costPerUnit = if (item.quantity > 0) {
                VendorLedgerMath.round2(item.value / item.quantity)
            } else {
                0.0
            }
            val created = item.copy(
                businessId = purchaseImport.businessId,
                productName = item.productName.trim(),
                packSize = item.packSize.trim(),
                brand = "",
                company = "",
                batchNumber = item.batchNumber.trim(),
                value = VendorLedgerMath.round2(item.value),
                costPerUnit = costPerUnit,
                policy = item.policy.trim(),
                status = PurchaseImportItemStatus.PENDING.name,
                productId = "",
                expenseId = "",
                vendorTransactionId = "",
                approvedById = "",
                approvedByName = "",
                approvedAtMillis = 0L,
                performedById = performedById,
                performedByName = performedByName,
                createdAt = now,
                updatedAt = now,
                isDeleted = false,
                syncStatus = SyncStatus.PENDING.name
            )
            purchaseImportItemDao.upsert(created)
            // A manually added line gets its draft product too.
            val linked = materializeDraftProductForItem(
                item = created,
                vendorId = purchaseImport.vendorId,
                vendorName = purchaseImport.vendorName,
                performedById = performedById,
                performedByName = performedByName,
                now = now
            )
            recomputePurchaseImportStatus(item.importId)
            Result.success(linked)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Edits a PENDING item only; cost per unit is recomputed from quantity/value. */
    suspend fun updatePurchaseImportItem(
        item: PurchaseImportItemEntity,
        performedById: String,
        performedByName: String
    ): Result<PurchaseImportItemEntity> {
        return try {
            val existing = purchaseImportItemDao.getById(item.id)
                ?: return Result.failure(IllegalStateException("Purchase import item not found"))
            if (existing.isDeleted) {
                return Result.failure(IllegalStateException("This purchase import item has been deleted"))
            }
            if (!existing.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)) {
                return Result.failure(IllegalStateException("Only pending items can be edited"))
            }
            if (item.productName.isBlank()) {
                return Result.failure(IllegalArgumentException("Please enter the product name"))
            }
            if (item.quantity <= 0) {
                return Result.failure(IllegalArgumentException("Quantity must be greater than 0"))
            }
            val costPerUnit = if (item.quantity > 0) {
                VendorLedgerMath.round2(item.value / item.quantity)
            } else {
                0.0
            }
            val updated = existing.copy(
                productName = item.productName.trim(),
                packSize = item.packSize.trim(),
                brand = existing.brand,
                company = existing.company,
                batchNumber = item.batchNumber.trim(),
                quantity = item.quantity,
                value = VendorLedgerMath.round2(item.value),
                costPerUnit = costPerUnit,
                policy = item.policy.trim(),
                performedById = performedById,
                performedByName = performedByName,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING.name
            )
            purchaseImportItemDao.upsert(updated)
            // Keep the linked draft product in step with the edited line.
            if (existing.productId.isNotBlank()) {
                val linkedProduct = productDao.getById(existing.productId)
                if (linkedProduct != null && !linkedProduct.isDeleted && linkedProduct.isDraft) {
                    productDao.upsert(
                        linkedProduct.copy(
                            name = updated.productName,
                            packSize = updated.packSize,
                            policy = updated.policy,
                            batchNumber = updated.batchNumber,
                            stockQty = updated.quantity,
                            purchasePrice = updated.costPerUnit,
                            performedById = performedById,
                            performedByName = performedByName,
                            updatedAt = System.currentTimeMillis(),
                            syncStatus = SyncStatus.PENDING.name
                        )
                    )
                }
            }
            recomputePurchaseImportStatus(existing.importId)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Soft-deletes a PENDING item only, then recomputes the import status. */
    suspend fun deletePurchaseImportItem(
        itemId: String,
        performedById: String = "",
        performedByName: String = ""
    ): Result<Unit> {
        return try {
            val existing = purchaseImportItemDao.getById(itemId)
                ?: return Result.failure(IllegalStateException("Purchase import item not found"))
            if (!existing.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true)) {
                return Result.failure(IllegalStateException("Only pending items can be deleted"))
            }
            purchaseImportItemDao.softDelete(
                id = itemId,
                performedById = performedById,
                performedByName = performedByName
            )
            // Removing the line also removes its draft product; a pending
            // line never posted anything.
            voidDraftProductForItem(existing, performedById, performedByName)
            recomputePurchaseImportStatus(existing.importId)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Soft-deletes an import draft and all of its items.
     * Never touches products, expenses or vendor transactions created by approvals.
     */
    suspend fun deletePurchaseImport(
        importId: String,
        performedById: String = "",
        performedByName: String = ""
    ) {
        val now = System.currentTimeMillis()
        val pendingItems = purchaseImportItemDao.getByImport(importId)
            .filter { it.status.equals(PurchaseImportItemStatus.PENDING.name, ignoreCase = true) }
        db.withTransaction {
            purchaseImportItemDao.getByImport(importId).forEach { item ->
                purchaseImportItemDao.softDelete(
                    id = item.id,
                    timestamp = now,
                    performedById = performedById,
                    performedByName = performedByName
                )
            }
            purchaseImportDao.softDelete(
                id = importId,
                timestamp = now,
                performedById = performedById,
                performedByName = performedByName
            )
        }
        // The pending lines' draft products go with the draft.
        pendingItems.forEach { voidDraftProductForItem(it, performedById, performedByName) }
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
            val pendingPurchaseImports = purchaseImportDao.getPendingSync()
            val pendingPurchaseImportItems = purchaseImportItemDao.getPendingSync()

            val totalToPush = pendingBusinesses.size + pendingCustomers.size + pendingProducts.size +
                pendingInvoices.size + pendingExpenses.size + pendingVendors.size +
                pendingVendorTransactions.size + pendingStockReturns.size +
                pendingPurchaseImports.size + pendingPurchaseImportItems.size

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
                        stockReturns = pendingStockReturns.map { it.toDto() },
                        purchaseImports = pendingPurchaseImports.map { it.toDto() },
                        purchaseImportItems = pendingPurchaseImportItems.map { it.toDto() }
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
                if (pendingPurchaseImports.isNotEmpty()) purchaseImportDao.markSynced(pendingPurchaseImports.map { it.id })
                if (pendingPurchaseImportItems.isNotEmpty()) purchaseImportItemDao.markSynced(pendingPurchaseImportItems.map { it.id })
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
                pullResp.purchaseImports.forEach { dto ->
                    val local = purchaseImportDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        purchaseImportDao.upsert(dto.toEntity())
                        pulled++
                    }
                }
                pullResp.purchaseImportItems.forEach { dto ->
                    val local = purchaseImportItemDao.getById(dto.id)
                    if (local == null || dto.updatedAt >= local.updatedAt) {
                        purchaseImportItemDao.upsert(dto.toEntity())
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
            val serverMsg = extractErrorMessage(http.response()?.errorBody()?.string(), "")
            SyncResult(
                success = false,
                message = "Sync failed (offline data safe): ${SyncErrorMessages.forHttp(http, serverMsg)}"
            )
        } catch (e: Exception) {
            SyncResult(
                success = false,
                message = "Sync failed (offline data safe): ${SyncErrorMessages.forThrowable(e)}"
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
