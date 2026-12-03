package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AuthSession
import com.example.data.local.BusinessEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomizationJson
import com.example.data.local.ExpenseEntity
import com.example.data.local.ExpiryStatus
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.InvoicePaymentStatus
import com.example.data.local.InvoiceWithItems
import com.example.data.local.MonthlyTotalRow
import com.example.data.local.PaymentMethod
import com.example.data.local.PreferencesStore
import com.example.data.local.PricingTier
import com.example.data.local.ExpenseCategory
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseImportEntity
import com.example.data.local.PurchaseImportItemEntity
import com.example.data.local.ServerSyncConfig
import com.example.data.local.StockReturnEntity
import com.example.data.local.StockReturnSettlementMode
import com.example.data.local.TaxPreset
import com.example.data.local.ThemeAppearanceMode
import com.example.data.local.VendorEntity
import com.example.data.local.VendorPurchaseSettlementMode
import com.example.data.local.VendorTransactionEntity
import com.example.data.remote.CustomServerClientFactory
import com.example.data.remote.TeamPermissionItemDto
import com.example.data.remote.TeamRoleDto
import com.example.data.remote.TeamUserDto
import com.example.data.repository.HassanAgroRepository
import com.example.data.repository.PurchaseImportCsvRow
import com.example.util.CsvExporter
import com.example.util.CsvPurchaseParser
import com.example.util.DashboardPeriod
import com.example.util.Formatters
import com.example.util.InvoicePdfGenerator
import com.example.util.InvoicePdfStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import java.io.File
import java.util.UUID

enum class InventoryFilter(val label: String) {
    ALL("All"),
    EXPIRING_SOON("Expiring ≤ 30d"),
    EXPIRED("Expired"),
    LOW_STOCK("Low Stock")
}

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val otpRequired: Boolean = false,
    val otpFromLogin: Boolean = false,
    val otpEmail: String = "",
    val otpBusinessName: String = "",
    val otpInfoMessage: String? = null
)

data class SyncUiState(
    val isSyncing: Boolean = false,
    val wsConnected: Boolean = false,
    val lastStatusText: String = "Offline Ready",
    val lastError: String? = null
)

data class BillingCartLine(
    val product: ProductEntity,
    val quantity: Int = 1,
    val unitPrice: Double
) {
    val lineTotal: Double get() = quantity * unitPrice
}

data class HeldCart(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val draft: BillingDraftState,
    val heldAtMillis: Long = System.currentTimeMillis()
)

data class BillingDraftState(
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val customerEmail: String = "",
    val saveCustomerToDirectory: Boolean = false,
    // The active pricing tier's stable id (Round 18: tiers are a
    // per-business dynamic list; the legacy ids MRP / DISTRIBUTOR /
    // WHOLESALER / RETAIL are simply the seeded ids). Resolved
    // against the active business's list wherever it is used; the
    // fallback is the list's first tier.
    val pricingTierId: String = PricingTier.RETAIL.name,
    // Tier that was selected before a saved customer was picked (Round 13).
    // Picking a customer auto-switches the tier to the customer's own
    // tier; clearing the customer restores this one. Null while no
    // customer-pick is in effect.
    val tierBeforeCustomerPick: String? = null,
    val cartLines: List<BillingCartLine> = emptyList(),
    val discountText: String = "",
    val taxEnabled: Boolean = false,
    val taxRateText: String = "0",
    val paymentMethod: String = PaymentMethod.CASH.label,
    val isCreditSale: Boolean = false,
    val amountReceivedText: String = "",
    val notes: String = "",
    val proofImagePath: String? = null
) {
    val subtotal: Double get() = cartLines.sumOf { it.lineTotal }
    val discountAmount: Double get() = (discountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, subtotal)
    val taxableBase: Double get() = (subtotal - discountAmount).coerceAtLeast(0.0)
    val taxRatePercent: Double get() = if (taxEnabled) (taxRateText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) else 0.0
    val taxAmount: Double get() = taxableBase * (taxRatePercent / 100.0)
    val grandTotal: Double get() = taxableBase + taxAmount
    val totalItemCount: Int get() = cartLines.sumOf { it.quantity }

    val tenderedAmount: Double
        get() = when {
            amountReceivedText.isBlank() -> 0.0
            else -> (amountReceivedText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        }

    val appliedPaidAmount: Double get() = tenderedAmount.coerceAtMost(grandTotal)
    val changeToReturn: Double get() = (tenderedAmount - grandTotal).coerceAtLeast(0.0)
    val balanceDue: Double get() = (grandTotal - appliedPaidAmount).coerceAtLeast(0.0)

    val computedPaymentStatus: InvoicePaymentStatus
        get() = when {
            balanceDue <= 0.01 -> InvoicePaymentStatus.PAID
            appliedPaidAmount > 0.0 -> InvoicePaymentStatus.PARTIAL
            else -> InvoicePaymentStatus.CREDIT
        }
}

data class GeneratedInvoiceEvent(
    val business: BusinessEntity,
    val invoiceWithItems: InvoiceWithItems,
    val pdfFile: File,
    val style: InvoicePdfStyle = InvoicePdfStyle.THERMAL_COUPON,
    val imageFile: File? = null
)

data class TeamUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val businessId: String = "",
    val businessName: String = "",
    val roles: List<TeamRoleDto> = emptyList(),
    val users: List<TeamUserDto> = emptyList(),
    val permissionsCatalog: List<TeamPermissionItemDto> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val prefs = PreferencesStore(application)
    private val repository = HassanAgroRepository(application, db, prefs)

    private var realtimeSocket: WebSocket? = null
    private var periodicSyncJob: Job? = null

    private val fallbackBusiness = BusinessEntity(
        id = AppDatabase.DEFAULT_BUSINESS_ID,
        name = "My Business",
        tagline = "Retail & Wholesale Management",
        invoicePrefix = "BM",
        themeKey = "OCEAN",
        businessType = "GENERAL",
        defaultTaxRate = 0.0
    )

    // Nullable until DataStore emits the real persisted session (prevents Login screen flash on startup)
    val authSessionLoaded: StateFlow<AuthSession?> = repository.authSessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val authSession: StateFlow<AuthSession> = repository.authSessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuthSession())

    val appearanceMode: StateFlow<ThemeAppearanceMode> = repository.appearanceModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeAppearanceMode.SYSTEM)

    val brandColorOverrides: StateFlow<Map<String, String>> = repository.brandColorOverridesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _dashboardPeriod = MutableStateFlow(DashboardPeriod.THIS_MONTH)
    val dashboardPeriod: StateFlow<DashboardPeriod> = _dashboardPeriod.asStateFlow()

    private val _authUiState = MutableStateFlow(AuthUiState())
    val authUiState: StateFlow<AuthUiState> = _authUiState.asStateFlow()

    private data class PendingRegistration(
        val name: String,
        val email: String,
        val password: String,
        val businessName: String,
        val businessType: String,
        val themeKey: String,
        val currencySymbol: String
    )
    private data class PendingLoginOtp(
        val email: String,
        val password: String,
        val businessName: String
    )
    private var pendingRegistration: PendingRegistration? = null
    private var pendingLoginOtp: PendingLoginOtp? = null

    fun setAppearanceMode(mode: ThemeAppearanceMode) {
        viewModelScope.launch {
            repository.setAppearanceMode(mode)
        }
    }

    fun setBrandColorOverride(slot: String, hex: String?) {
        viewModelScope.launch {
            repository.setBrandColorOverride(slot, hex)
        }
    }

    fun clearBrandColorOverrides() {
        viewModelScope.launch {
            repository.clearBrandColorOverrides()
        }
    }

    fun setDashboardPeriod(period: DashboardPeriod) {
        _dashboardPeriod.value = period
    }

    suspend fun saveProofImage(prefix: String, uri: Uri): String? {
        return repository.saveProofImageFromUri(prefix, uri)
    }

    // Strictly scope visible businesses to the authenticated admin's allowedBusinessIds
    val businesses: StateFlow<List<BusinessEntity>> = combine(
        repository.businessesFlow,
        authSession
    ) { all, session ->
        if (!session.isLoggedIn) emptyList()
        else all.filter { session.canAccessBusiness(it.id) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeBusiness: StateFlow<BusinessEntity> = combine(
        businesses,
        repository.activeBusinessIdFlow
    ) { list, activeId ->
        list.firstOrNull { it.id == activeId } ?: list.firstOrNull() ?: fallbackBusiness
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), fallbackBusiness)

    val autoIncludeTax: StateFlow<Boolean> = combine(
        activeBusiness,
        repository.autoIncludeTaxMapFlow
    ) { biz, map ->
        map[biz.id] ?: (biz.defaultTaxRate > 0.0)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val customers: StateFlow<List<CustomerEntity>> = activeBusiness
        .flatMapLatest { repository.observeCustomers(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = activeBusiness
        .flatMapLatest { repository.observeProducts(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val invoices: StateFlow<List<InvoiceWithItems>> = activeBusiness
        .flatMapLatest { repository.observeInvoices(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vendors: StateFlow<List<VendorEntity>> = activeBusiness
        .flatMapLatest { repository.observeVendors(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vendorTransactions: StateFlow<List<VendorTransactionEntity>> = activeBusiness
        .flatMapLatest { repository.observeVendorTransactions(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockReturns: StateFlow<List<StockReturnEntity>> = activeBusiness
        .flatMapLatest { repository.observeStockReturns(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseImports: StateFlow<List<PurchaseImportEntity>> = activeBusiness
        .flatMapLatest { repository.observePurchaseImports(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchaseImportItems: StateFlow<List<PurchaseImportItemEntity>> = activeBusiness
        .flatMapLatest { repository.observePurchaseImportItems(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<ExpenseEntity>> = activeBusiness
        .flatMapLatest { repository.observeExpenses(it.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProducts: StateFlow<List<ProductEntity>> = combine(
        repository.allProductsFlow,
        authSession
    ) { list, session -> list.filter { session.canAccessBusiness(it.businessId) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allInvoices: StateFlow<List<InvoiceWithItems>> = combine(
        repository.allInvoicesFlow,
        authSession
    ) { list, session -> list.filter { session.canAccessBusiness(it.invoice.businessId) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allExpenses: StateFlow<List<ExpenseEntity>> = combine(
        repository.allExpensesFlow,
        authSession
    ) { list, session -> list.filter { session.canAccessBusiness(it.businessId) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Room SQL-aggregated monthly income & expense series for the Reports growth charts
    private val reportSinceMillis: Long = Formatters.sixMonthsAgoMillis()

    val activeMonthlySalesTotals: StateFlow<List<MonthlyTotalRow>> = activeBusiness
        .flatMapLatest { repository.observeMonthlySalesTotals(it.id, reportSinceMillis) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeMonthlyExpenseTotals: StateFlow<List<MonthlyTotalRow>> = activeBusiness
        .flatMapLatest { repository.observeMonthlyExpenseTotals(it.id, reportSinceMillis) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMonthlySalesTotals: StateFlow<List<MonthlyTotalRow>> = authSession
        .flatMapLatest { session -> repository.observeAllMonthlySalesTotals(session.allowedBusinessIds, reportSinceMillis) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMonthlyExpenseTotals: StateFlow<List<MonthlyTotalRow>> = authSession
        .flatMapLatest { session -> repository.observeAllMonthlyExpenseTotals(session.allowedBusinessIds, reportSinceMillis) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingSyncCount: StateFlow<Int> = repository.pendingSyncCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val serverConfig: StateFlow<ServerSyncConfig> = repository.serverConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ServerSyncConfig())

    private val _syncUiState = MutableStateFlow(SyncUiState())
    val syncUiState: StateFlow<SyncUiState> = _syncUiState.asStateFlow()

    private val _inventoryFilter = MutableStateFlow(InventoryFilter.ALL)
    val inventoryFilter: StateFlow<InventoryFilter> = _inventoryFilter.asStateFlow()

    private val _billingDraft = MutableStateFlow(BillingDraftState())
    val billingDraft: StateFlow<BillingDraftState> = _billingDraft.asStateFlow()

    private val _heldCarts = MutableStateFlow<List<HeldCart>>(emptyList())
    val heldCarts: StateFlow<List<HeldCart>> = _heldCarts.asStateFlow()

    private val _generatedInvoice = MutableStateFlow<GeneratedInvoiceEvent?>(null)
    val generatedInvoice: StateFlow<GeneratedInvoiceEvent?> = _generatedInvoice.asStateFlow()

    private val _teamState = MutableStateFlow(TeamUiState())
    val teamState: StateFlow<TeamUiState> = _teamState.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureInitialized()
            repository.refreshSession()
        }
        viewModelScope.launch {
            combine(activeBusiness, autoIncludeTax) { biz, autoTax -> biz to autoTax }
                .collect { (biz, autoTax) ->
                    val defaultMethod = biz.paymentMethods().firstOrNull() ?: PaymentMethod.CASH.label
                    _billingDraft.update { draft ->
                        if (draft.cartLines.isEmpty()) {
                            draft.copy(
                                taxEnabled = autoTax && biz.defaultTaxRate > 0.0,
                                taxRateText = if (biz.defaultTaxRate > 0.0) Formatters.formatDecimal(biz.defaultTaxRate) else "0",
                                paymentMethod = defaultMethod
                            )
                        } else {
                            draft
                        }
                    }
                    if (!biz.trackExpiry && (_inventoryFilter.value == InventoryFilter.EXPIRED || _inventoryFilter.value == InventoryFilter.EXPIRING_SOON)) {
                        _inventoryFilter.value = InventoryFilter.ALL
                    }
                }
        }
        viewModelScope.launch {
            combine(serverConfig, authSession) { cfg, session -> cfg to session }
                .collect { (cfg, session) ->
                    if (session.isLoggedIn) {
                        reconnectWebSocket(cfg, session.authToken)
                        restartPeriodicSync(cfg)
                    } else {
                        periodicSyncJob?.cancel()
                        periodicSyncJob = null
                        realtimeSocket?.close(1000, "Logged out")
                        realtimeSocket = null
                    }
                }
        }
    }

    // --- Authentication ---
    fun clearAuthError() {
        _authUiState.update { it.copy(errorMessage = null) }
    }

    fun login(email: String, password: String) {
        if (_authUiState.value.isLoading) return
        viewModelScope.launch {
            _authUiState.update { it.copy(isLoading = true, errorMessage = null, otpInfoMessage = null) }
            val result = repository.login(email, password, otpCode = null)
            if (result.success && result.otpRequired) {
                pendingRegistration = null
                pendingLoginOtp = PendingLoginOtp(
                    email = result.otpEmail.ifBlank { email.trim() },
                    password = password,
                    businessName = result.otpBusinessName
                )
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        otpRequired = true,
                        otpFromLogin = true,
                        otpEmail = result.otpEmail.ifBlank { email.trim() },
                        otpBusinessName = result.otpBusinessName,
                        otpInfoMessage = result.message
                    )
                }
                emitMessage(result.message)
            } else {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (result.success) null else result.message,
                        otpRequired = false,
                        otpFromLogin = false
                    )
                }
                if (result.success) {
                    pendingLoginOtp = null
                    pendingRegistration = null
                    emitMessage(result.message)
                }
            }
        }
    }

    fun register(
        name: String,
        email: String,
        password: String,
        businessName: String,
        businessType: String,
        themeKey: String,
        currencySymbol: String
    ) {
        if (_authUiState.value.isLoading) return
        val pending = PendingRegistration(
            name = name,
            email = email,
            password = password,
            businessName = businessName,
            businessType = businessType,
            themeKey = themeKey,
            currencySymbol = currencySymbol
        )
        pendingLoginOtp = null
        pendingRegistration = pending
        viewModelScope.launch {
            _authUiState.update { it.copy(isLoading = true, errorMessage = null, otpInfoMessage = null) }
            val result = repository.register(
                name = name,
                email = email,
                password = password,
                businessName = businessName,
                businessType = businessType,
                themeKey = themeKey,
                currencySymbol = currencySymbol,
                otpCode = null
            )
            if (result.success && result.otpRequired) {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        otpRequired = true,
                        otpFromLogin = false,
                        otpEmail = result.otpEmail.ifBlank { email.trim() },
                        otpBusinessName = result.otpBusinessName.ifBlank { businessName.trim() },
                        otpInfoMessage = result.message
                    )
                }
                emitMessage(result.message)
            } else {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (result.success) null else result.message,
                        otpRequired = false,
                        otpFromLogin = false
                    )
                }
                if (result.success) {
                    pendingRegistration = null
                    emitMessage(result.message)
                }
            }
        }
    }

    fun verifyRegistrationOtp(otpCode: String) {
        val loginPending = pendingLoginOtp
        val regPending = pendingRegistration
        if (loginPending == null && regPending == null) return
        if (_authUiState.value.isLoading) return
        val cleanOtp = otpCode.trim()
        if (cleanOtp.length < 6) {
            _authUiState.update { it.copy(errorMessage = "Please enter the 6-digit verification code.") }
            return
        }
        viewModelScope.launch {
            _authUiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = if (loginPending != null) {
                repository.login(
                    email = loginPending.email,
                    password = loginPending.password,
                    otpCode = cleanOtp
                )
            } else {
                val pending = regPending!!
                repository.register(
                    name = pending.name,
                    email = pending.email,
                    password = pending.password,
                    businessName = pending.businessName,
                    businessType = pending.businessType,
                    themeKey = pending.themeKey,
                    currencySymbol = pending.currencySymbol,
                    otpCode = cleanOtp
                )
            }
            val fullySignedIn = result.success && !result.otpRequired
            _authUiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = if (fullySignedIn) null else result.message,
                    otpRequired = !fullySignedIn
                )
            }
            if (fullySignedIn) {
                pendingLoginOtp = null
                pendingRegistration = null
                emitMessage(result.message)
            }
        }
    }

    fun resendRegistrationOtp() {
        val loginPending = pendingLoginOtp
        val regPending = pendingRegistration
        if (loginPending == null && regPending == null) return
        if (_authUiState.value.isLoading) return
        viewModelScope.launch {
            _authUiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = if (loginPending != null) {
                repository.login(
                    email = loginPending.email,
                    password = loginPending.password,
                    otpCode = null
                )
            } else {
                val pending = regPending!!
                repository.register(
                    name = pending.name,
                    email = pending.email,
                    password = pending.password,
                    businessName = pending.businessName,
                    businessType = pending.businessType,
                    themeKey = pending.themeKey,
                    currencySymbol = pending.currencySymbol,
                    otpCode = null
                )
            }
            // If Admin manually verified the user's email in the meantime, sign them straight in!
            if (result.success && !result.otpRequired) {
                pendingLoginOtp = null
                pendingRegistration = null
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        otpRequired = false,
                        otpFromLogin = false,
                        otpInfoMessage = null
                    )
                }
                emitMessage(result.message)
            } else {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (result.success) null else result.message,
                        otpInfoMessage = if (result.success) result.message else it.otpInfoMessage
                    )
                }
                if (result.success) {
                    emitMessage(result.message)
                }
            }
        }
    }

    fun checkVerifiedAndSignIn() {
        val email = pendingLoginOtp?.email ?: pendingRegistration?.email ?: return
        val password = pendingLoginOtp?.password ?: pendingRegistration?.password ?: return
        if (_authUiState.value.isLoading) return
        viewModelScope.launch {
            _authUiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = repository.login(email, password, otpCode = null)
            if (result.success && !result.otpRequired) {
                pendingLoginOtp = null
                pendingRegistration = null
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        otpRequired = false,
                        otpFromLogin = false,
                        otpInfoMessage = null
                    )
                }
                emitMessage(result.message)
            } else if (result.otpRequired) {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        otpInfoMessage = "Email is still pending verification. Enter your 6-digit code or ask the administrator to verify it."
                    )
                }
            } else {
                _authUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    fun cancelRegistrationOtp() {
        pendingLoginOtp = null
        _authUiState.update {
            it.copy(
                otpRequired = false,
                otpFromLogin = false,
                errorMessage = null,
                otpInfoMessage = null
            )
        }
    }

    fun updateBusinessTaxSettings(
        defaultTaxRate: Double,
        autoInclude: Boolean,
        taxPresets: List<TaxPreset>
    ) {
        viewModelScope.launch {
            val biz = activeBusiness.value
            val cleanRate = defaultTaxRate.coerceAtLeast(0.0)
            val updated = biz.copy(
                defaultTaxRate = cleanRate,
                taxPresetsJson = CustomizationJson.encodeTaxPresets(taxPresets)
            )
            repository.saveBusiness(updated)
            repository.setAutoIncludeTaxForBusiness(biz.id, autoInclude)
            _billingDraft.update { draft ->
                if (draft.cartLines.isEmpty()) {
                    draft.copy(
                        taxEnabled = autoInclude && cleanRate > 0.0,
                        taxRateText = if (cleanRate > 0.0) Formatters.formatDecimal(cleanRate) else "0"
                    )
                } else {
                    draft
                }
            }
            emitMessage("Sales tax settings updated")
            triggerAutoSyncIfEnabled()
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            _billingDraft.value = BillingDraftState()
            _heldCarts.value = emptyList()
            _generatedInvoice.value = null
            _authUiState.value = AuthUiState()
        }
    }

    private fun restartPeriodicSync(cfg: ServerSyncConfig) {
        periodicSyncJob?.cancel()
        periodicSyncJob = null
        if (cfg.autoSyncEnabled && cfg.isConfigured && authSession.value.isLoggedIn) {
            periodicSyncJob = viewModelScope.launch {
                syncNow(silent = true)
                while (isActive) {
                    delay(30_000L)
                    syncNow(silent = true)
                }
            }
        }
    }

    private fun reconnectWebSocket(cfg: ServerSyncConfig, authToken: String) {
        realtimeSocket?.close(1000, "Reconfiguring")
        realtimeSocket = null
        _syncUiState.update { it.copy(wsConnected = false) }
        if (cfg.autoSyncEnabled) {
            realtimeSocket = CustomServerClientFactory.openRealtimeSyncSocket(
                context = getApplication(),
                apiToken = authToken,
                deviceId = cfg.deviceId,
                onSyncSignal = { syncNow(silent = true) },
                onStatusChanged = { connected ->
                    _syncUiState.update { it.copy(wsConnected = connected) }
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        periodicSyncJob?.cancel()
        realtimeSocket?.close(1000, "ViewModel cleared")
    }

    fun emitMessage(message: String) {
        _snackbarMessage.tryEmit(message)
    }

    fun setInventoryFilter(filter: InventoryFilter) {
        _inventoryFilter.value = filter
    }

    // --- Business Management ---
    fun switchBusiness(businessId: String) {
        viewModelScope.launch {
            repository.setActiveBusiness(businessId)
            _billingDraft.value = BillingDraftState()
            val name = businesses.value.firstOrNull { it.id == businessId }?.name ?: "Business"
            emitMessage("Switched to $name")
        }
    }

    fun saveBusiness(business: BusinessEntity, switchToIt: Boolean = false) {
        viewModelScope.launch {
            repository.saveBusiness(business)
            if (switchToIt) {
                repository.setActiveBusiness(business.id)
                _billingDraft.value = BillingDraftState()
            }
            emitMessage("Saved business: ${business.name}")
            triggerAutoSyncIfEnabled()
        }
    }

    fun deleteBusiness(businessId: String) {
        viewModelScope.launch {
            val deleted = repository.deleteBusiness(businessId)
            if (deleted) {
                emitMessage("Business removed")
                triggerAutoSyncIfEnabled()
            } else {
                emitMessage("Cannot delete your only business")
            }
        }
    }

    fun resetBusinessSoft(
        businessId: String,
        confirmText: String,
        reason: String,
        onDone: (Boolean, String) -> Unit
    ) {
        if (!authSession.value.hasPermission(com.example.data.local.AppPermission.MANAGE_BUSINESSES)) {
            val msg = "Only a Business Owner or Admin can reset this business."
            emitMessage(msg)
            onDone(false, msg)
            return
        }
        viewModelScope.launch {
            val res = repository.softResetBusiness(businessId, confirmText, reason)
            res.onSuccess { msg ->
                if (activeBusiness.value.id == businessId) {
                    _billingDraft.value = BillingDraftState()
                    _heldCarts.value = emptyList()
                }
                emitMessage(msg)
                onDone(true, msg)
            }.onFailure { err ->
                val msg = err.message ?: "Could not reset business."
                emitMessage(msg)
                onDone(false, msg)
            }
        }
    }

    fun updateBusinessLogo(businessId: String, uri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.saveBusinessLogoFromUri(businessId, uri)
            if (savedPath != null) {
                emitMessage("Brand logo updated for invoices")
            } else {
                emitMessage("Could not load selected logo image")
            }
        }
    }

    // --- Inventory Management ---
    fun saveProduct(
        product: ProductEntity,
        recordStockPurchaseExpense: Boolean = false,
        purchasePaymentMethod: String = PaymentMethod.CASH.label,
        vendorSettlementMode: VendorPurchaseSettlementMode = VendorPurchaseSettlementMode.NONE,
        purchaseProofPath: String? = null
    ) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val previousProduct = repository.getProductById(product.id)
            val addedQty = if (previousProduct == null) {
                product.stockQty.coerceAtLeast(0)
            } else {
                (product.stockQty - previousProduct.stockQty).coerceAtLeast(0)
            }
            // Fill any missing tier price from the calculator's
            // suggestions for the business's dynamic tier list
            // (Round 18); typed prices are never overwritten, and the
            // legacy columns are re-mirrored from the filled map.
            val tiers = business.pricingTiers()
            val priceMap = product.tierPricesMap()
            val enriched = if (product.purchasePrice > 0.0 &&
                tiers.any { (priceMap[it.id] ?: 0.0) <= 0.0 }
            ) {
                val rules = business.pricingRules()
                val suggested = com.example.data.local.calculateSuggestedTierPricesDynamic(
                    purchasePrice = product.purchasePrice,
                    taxRatePercent = 0.0,
                    taxIncludedInCost = true,
                    marginMode = rules.ownerMarginMode,
                    marginValue = rules.ownerMarginValue,
                    tiers = tiers
                )
                val filled = priceMap.toMutableMap()
                tiers.forEach { tier ->
                    if ((filled[tier.id] ?: 0.0) <= 0.0) {
                        filled[tier.id] = suggested.prices[tier.id] ?: 0.0
                    }
                }
                product.copy(
                    businessId = business.id,
                    tierPricesJson = com.example.data.local.CustomizationJson.encodeTierPrices(filled),
                    distributorPrice = filled["DISTRIBUTOR"] ?: product.distributorPrice,
                    wholesalerPrice = filled["WHOLESALER"] ?: product.wholesalerPrice,
                    retailPrice = filled["RETAIL"] ?: product.retailPrice,
                    mrpPrice = filled["MRP"] ?: product.mrpPrice
                )
            } else {
                product.copy(businessId = business.id)
            }
            repository.saveProduct(
                product = enriched,
                performedById = actor.userId,
                performedByName = actor.userName
            )
            // Completing a DRAFT product (from a CSV purchase import)
            // through this form: the shared import approval path activates
            // the product and posts the Stock Purchase expense + vendor
            // payable exactly once. The manual settlement / expense blocks
            // below belong to manual purchases and must not run for an
            // import completion.
            if (enriched.isDraft) {
                val pendingItem = repository.getPendingImportItemForProduct(enriched.id)
                if (pendingItem != null) {
                    val completion = repository.approvePurchaseImportItem(
                        pendingItem.id,
                        actor.userId,
                        actor.userName
                    )
                    if (completion.isSuccess) {
                        emitMessage("Saved ${enriched.name} - import completed, stock active")
                    } else {
                        emitMessage("Saved ${enriched.name}, but import completion failed: ${completion.exceptionOrNull()?.message ?: "unknown error"}")
                    }
                    triggerAutoSyncIfEnabled()
                    return@launch
                }
            }
            // Completing a MANUAL draft (a product the Add Product form
            // auto-saved as a draft when it was left unsaved; it has no
            // import line, or the import block above would have returned):
            // this save IS the normal product-add save. The draft's stock
            // was never live, so the FULL form quantity counts as newly
            // added stock for the settlement / expense posting below, and
            // the product goes active now.
            val completedProduct = if (enriched.isDraft) {
                val flipped = enriched.copy(isDraft = false)
                repository.saveProduct(
                    product = flipped,
                    performedById = actor.userId,
                    performedByName = actor.userName
                )
                flipped
            } else {
                enriched
            }
            val effectiveAddedQty = if (completedProduct !== enriched) {
                completedProduct.stockQty.coerceAtLeast(0)
            } else {
                addedQty
            }
            val currency = business.resolvedCurrency()
            val totalPurchaseCost = effectiveAddedQty * enriched.purchasePrice
            val effectiveSettlement = if (enriched.vendorId.isNotBlank() && totalPurchaseCost > 0.0) {
                vendorSettlementMode
            } else {
                VendorPurchaseSettlementMode.NONE
            }
            if (effectiveSettlement != VendorPurchaseSettlementMode.NONE) {
                repository.recordVendorStockPurchase(
                    businessId = business.id,
                    vendorId = enriched.vendorId,
                    productId = enriched.id,
                    productName = enriched.name,
                    quantity = effectiveAddedQty,
                    unitCost = enriched.purchasePrice,
                    settlementMode = effectiveSettlement,
                    paymentMethod = purchasePaymentMethod,
                    notes = "$effectiveAddedQty units x ${Formatters.formatPkr(enriched.purchasePrice, currency)}",
                    proofImagePath = purchaseProofPath,
                    performedById = actor.userId,
                    performedByName = actor.userName
                )
            }
            if (recordStockPurchaseExpense && totalPurchaseCost > 0.0) {
                val resolvedExpenseMethod = if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
                    "Vendor Account"
                } else {
                    purchasePaymentMethod.ifBlank { PaymentMethod.CASH.label }
                }
                val stockExpense = ExpenseEntity(
                    businessId = business.id,
                    title = "Stock Purchase: ${enriched.name}",
                    category = ExpenseCategory.STOCK_PURCHASE.label,
                    amount = totalPurchaseCost,
                    paymentMethod = resolvedExpenseMethod,
                    payee = enriched.vendorName.trim(),
                    notes = "$effectiveAddedQty units x ${Formatters.formatPkr(enriched.purchasePrice, currency)}" +
                        if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) " (Settled via Vendor Balance)" else "",
                    proofImagePath = purchaseProofPath,
                    expenseDateMillis = System.currentTimeMillis()
                )
                repository.saveExpense(stockExpense, actor.userId, actor.userName)
                val vendorNote = if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) " & deducted from vendor balance" else ""
                emitMessage("Saved ${enriched.name}, logged ${Formatters.formatPkr(totalPurchaseCost, currency)} purchase$vendorNote")
            } else if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
                emitMessage("Saved ${enriched.name} & deducted ${Formatters.formatPkr(totalPurchaseCost, currency)} from ${enriched.vendorName}")
            } else {
                emitMessage("Saved ${enriched.name}")
            }
            triggerAutoSyncIfEnabled()
        }
    }

    /**
     * Persists an Add/Edit Product form that was left WITHOUT Save as a
     * DRAFT product, so the entered work is not lost: it lands in the
     * Products list with the Draft badge, posts nothing, and is not
     * sellable. Completing it later goes through saveProduct, which
     * treats the save as a normal product add (see the manual-draft
     * completion block there). Plain repository upsert on purpose: no
     * expense and no vendor movement may happen for a draft.
     */
    fun saveManualDraft(product: ProductEntity) {
        viewModelScope.launch {
            val actor = authSession.value
            repository.saveProduct(
                product = product.copy(isDraft = true),
                performedById = actor.userId,
                performedByName = actor.userName
            )
            emitMessage("Kept as a Draft in Products - open it any time to complete it")
            triggerAutoSyncIfEnabled()
        }
    }

    fun restockProduct(
        productId: String,
        addQty: Int,
        newBatchNumber: String,
        newExpiryMillis: Long,
        updatedPurchasePrice: Double? = null,
        recordStockPurchaseExpense: Boolean = false,
        purchasePaymentMethod: String = PaymentMethod.CASH.label,
        vendorId: String? = null,
        vendorName: String? = null,
        vendorSettlementMode: VendorPurchaseSettlementMode = VendorPurchaseSettlementMode.NONE,
        purchaseProofPath: String? = null
    ) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val updated = repository.restockProduct(
                productId = productId,
                addQty = addQty,
                newBatchNumber = newBatchNumber,
                newExpiryMillis = newExpiryMillis,
                performedById = actor.userId,
                performedByName = actor.userName,
                updatedPurchasePrice = updatedPurchasePrice,
                vendorId = vendorId,
                vendorName = vendorName
            )
            val currency = business.resolvedCurrency()
            val unitCost = updatedPurchasePrice?.takeIf { it > 0.0 } ?: updated?.purchasePrice ?: 0.0
            val totalPurchaseCost = addQty.coerceAtLeast(0) * unitCost
            val effectiveVendorId = updated?.vendorId.orEmpty()
            val effectiveSettlement = if (updated != null && effectiveVendorId.isNotBlank() && totalPurchaseCost > 0.0) {
                vendorSettlementMode
            } else {
                VendorPurchaseSettlementMode.NONE
            }
            if (updated != null && effectiveSettlement != VendorPurchaseSettlementMode.NONE) {
                repository.recordVendorStockPurchase(
                    businessId = business.id,
                    vendorId = effectiveVendorId,
                    productId = updated.id,
                    productName = updated.name,
                    quantity = addQty,
                    unitCost = unitCost,
                    settlementMode = effectiveSettlement,
                    paymentMethod = purchasePaymentMethod,
                    notes = "+$addQty units x ${Formatters.formatPkr(unitCost, currency)}",
                    proofImagePath = purchaseProofPath,
                    performedById = actor.userId,
                    performedByName = actor.userName
                )
            }
            if (recordStockPurchaseExpense && updated != null && totalPurchaseCost > 0.0) {
                val resolvedExpenseMethod = if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
                    "Vendor Account"
                } else {
                    purchasePaymentMethod.ifBlank { PaymentMethod.CASH.label }
                }
                val stockExpense = ExpenseEntity(
                    businessId = business.id,
                    title = "Restock: ${updated.name}",
                    category = ExpenseCategory.STOCK_PURCHASE.label,
                    amount = totalPurchaseCost,
                    paymentMethod = resolvedExpenseMethod,
                    payee = updated.vendorName.trim(),
                    notes = "+$addQty units x ${Formatters.formatPkr(unitCost, currency)}" +
                        if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) " (Settled via Vendor Balance)" else "",
                    proofImagePath = purchaseProofPath,
                    expenseDateMillis = System.currentTimeMillis()
                )
                repository.saveExpense(stockExpense, actor.userId, actor.userName)
                val vendorNote = if (effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) " & deducted from vendor balance" else ""
                emitMessage("Restocked +$addQty units, logged ${Formatters.formatPkr(totalPurchaseCost, currency)}$vendorNote")
            } else if (updated != null && effectiveSettlement == VendorPurchaseSettlementMode.VENDOR_ACCOUNT) {
                emitMessage("Restocked +$addQty units & deducted ${Formatters.formatPkr(totalPurchaseCost, currency)} from ${updated.vendorName}")
            } else {
                emitMessage("Added $addQty units to stock")
            }
            triggerAutoSyncIfEnabled()
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            val actor = authSession.value
            repository.deleteProduct(productId, actor.userId, actor.userName)
            emitMessage("Product removed from inventory")
            triggerAutoSyncIfEnabled()
        }
    }

    suspend fun findProductByBarcode(barcode: String): ProductEntity? {
        return repository.findProductByBarcode(activeBusiness.value.id, barcode)
    }

    // --- Vendors, Vendor Account Balances & Supplier Stock Returns ---

    fun saveVendor(vendor: VendorEntity) {
        viewModelScope.launch {
            val bizId = activeBusiness.value.id
            val actor = authSession.value
            repository.saveVendor(
                vendor = vendor.copy(businessId = bizId),
                performedById = actor.userId,
                performedByName = actor.userName
            )
            emitMessage("Saved vendor: ${vendor.name}")
            triggerAutoSyncIfEnabled()
        }
    }

    fun deleteVendor(vendorId: String, deleteProducts: Boolean = false) {
        viewModelScope.launch {
            val actor = authSession.value
            repository.deleteVendor(vendorId, deleteProducts, actor.userId, actor.userName)
            emitMessage(if (deleteProducts) "Vendor & products removed" else "Vendor removed")
            triggerAutoSyncIfEnabled()
        }
    }

    fun recordVendorPayment(
        vendorId: String,
        amount: Double,
        paymentMethod: String,
        notes: String,
        proofImagePath: String?
    ) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val tx = repository.recordVendorPayment(
                businessId = business.id,
                vendorId = vendorId,
                amount = amount,
                paymentMethod = paymentMethod,
                notes = notes,
                proofImagePath = proofImagePath,
                performedById = actor.userId,
                performedByName = actor.userName
            )
            if (tx != null) {
                val currency = business.resolvedCurrency()
                emitMessage("Added ${Formatters.formatPkr(tx.amount, currency)} to ${tx.vendorName} account")
                triggerAutoSyncIfEnabled()
            } else {
                emitMessage("Enter a valid payment amount")
            }
        }
    }

    fun submitStockReturn(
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
    ) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val result = repository.submitStockReturn(
                businessId = business.id,
                productId = productId,
                vendorId = vendorId,
                vendorNameFallback = vendorNameFallback,
                quantity = quantity,
                unitRate = unitRate,
                deductionPercent = deductionPercent,
                cargoCharges = cargoCharges,
                reason = reason,
                notes = notes,
                proofImagePath = proofImagePath,
                performedById = actor.userId,
                performedByName = actor.userName
            )
            result.fold(
                onSuccess = { created ->
                    val currency = business.resolvedCurrency()
                    emitMessage(
                        "Returned ${created.quantity} units of ${created.productName}. Pending approval: ${Formatters.formatPkr(created.netRefundAmount, currency)}"
                    )
                    triggerAutoSyncIfEnabled()
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not submit stock return")
                }
            )
        }
    }

    fun approveStockReturn(
        returnId: String,
        settlementMode: StockReturnSettlementMode,
        refundPaymentMethod: String,
        settlementNotes: String,
        settlementProofImagePath: String?
    ) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val result = repository.approveStockReturn(
                returnId = returnId,
                settlementMode = settlementMode,
                refundPaymentMethod = refundPaymentMethod,
                settlementNotes = settlementNotes,
                settlementProofImagePath = settlementProofImagePath,
                approvedById = actor.userId,
                approvedByName = actor.userName
            )
            result.fold(
                onSuccess = { approved ->
                    val currency = business.resolvedCurrency()
                    val summary = if (settlementMode == StockReturnSettlementMode.VENDOR_CREDIT) {
                        "Approved & credited ${Formatters.formatPkr(approved.netRefundAmount, currency)} to ${approved.vendorName}"
                    } else {
                        "Approved & recorded ${Formatters.formatPkr(approved.netRefundAmount, currency)} refund received"
                    }
                    emitMessage(summary)
                    triggerAutoSyncIfEnabled()
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not approve stock return")
                }
            )
        }
    }

    fun rejectStockReturn(returnId: String, rejectionReason: String) {
        viewModelScope.launch {
            val actor = authSession.value
            val result = repository.rejectStockReturn(
                returnId = returnId,
                rejectionReason = rejectionReason,
                approvedById = actor.userId,
                approvedByName = actor.userName
            )
            result.fold(
                onSuccess = { rejected ->
                    emitMessage("Rejected return & restored ${rejected.quantity} units of ${rejected.productName}")
                    triggerAutoSyncIfEnabled()
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "Could not reject stock return")
                }
            )
        }
    }

    // --- CSV Purchase Imports (Draft / Approve) ---

    /**
     * Reads a picked CSV file (same contentResolver pattern as proof images),
     * parses it and creates one DRAFT purchase import per vendor.
     */
    fun importPurchaseCsv(uri: Uri) {
        viewModelScope.launch {
            val text = repository.readCsvTextFromUri(uri)
            if (text.isNullOrBlank()) {
                emitMessage("Could not read the selected CSV file")
                return@launch
            }
            val rows = CsvPurchaseParser.parse(text)
            if (rows.isEmpty()) {
                emitMessage("No valid product rows found in this CSV file")
                return@launch
            }
            val sourceLabel = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast("%2F")
                ?.ifBlank { "CSV Import" }
                ?: "CSV Import"
            importPurchaseCsvRows(sourceLabel, rows)
        }
    }

    /** Groups parsed CSV rows by vendor name and creates one draft per vendor. */
    fun importPurchaseCsvRows(sourceLabel: String, rows: List<PurchaseImportCsvRow>) {
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val grouped = rows.groupBy { it.vendorName.trim() }
            var draftCount = 0
            var itemCount = 0
            grouped.forEach { (vendorName, vendorRows) ->
                val created = repository.createPurchaseImportDraft(
                    businessId = business.id,
                    vendorName = vendorName,
                    sourceLabel = sourceLabel,
                    rows = vendorRows,
                    performedById = actor.userId,
                    performedByName = actor.userName
                )
                if (created != null) {
                    draftCount++
                    itemCount += vendorRows.count { it.productName.isNotBlank() && it.quantity > 0 }
                }
            }
            if (draftCount > 0) {
                emitMessage("Imported $itemCount item(s) as draft products. They are in the Products list with a Draft badge - open one and save the product form to complete it.")
                triggerAutoSyncIfEnabled()
            } else {
                emitMessage("No valid product rows found in this CSV file")
            }
        }
    }

    // --- Customers Directory & Credit Ledger ---
    fun saveCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            val bizId = activeBusiness.value.id
            val actor = authSession.value
            repository.saveCustomer(
                customer = customer.copy(businessId = bizId),
                performedById = actor.userId,
                performedByName = actor.userName
            )
            emitMessage("Saved customer: ${customer.name}")
            triggerAutoSyncIfEnabled()
        }
    }

    fun deleteCustomer(customerId: String) {
        viewModelScope.launch {
            val actor = authSession.value
            repository.deleteCustomer(customerId, actor.userId, actor.userName)
            emitMessage("Customer removed")
            triggerAutoSyncIfEnabled()
        }
    }

    // --- Billing & Invoicing ---

    /**
     * Round 13: after a picked customer is removed from the sale, restore
     * the pricing tier that was selected before the pick (and reprice the
     * cart back to it). No-op when no customer-pick tier switch is in
     * effect. The cashier's manual tier choice (updateBillingTier) is
     * never locked by any of this.
     */
    private fun BillingDraftState.revertTierAfterCustomerRemoved(): BillingDraftState {
        val revertTo = tierBeforeCustomerPick ?: return this
        val business = activeBusiness.value
        val repriced = cartLines.map { line ->
            line.copy(unitPrice = line.product.resolvedPriceForTierId(revertTo, business))
        }
        return copy(
            pricingTierId = revertTo,
            cartLines = repriced,
            tierBeforeCustomerPick = null
        )
    }

    fun selectBillingCustomer(customer: CustomerEntity?) {
        if (customer == null) {
            _billingDraft.update {
                it.copy(
                    customerId = "",
                    customerName = "",
                    customerPhone = "",
                    customerEmail = "",
                    saveCustomerToDirectory = false
                ).revertTierAfterCustomerRemoved()
            }
            return
        }
        // Auto pricing tier: picking a saved customer switches the POS tier
        // to the customer's registered tier and reprices the cart at once.
        // The tier in effect before the FIRST pick of this sale is kept so
        // clearing the customer can restore it; picking a second customer
        // without clearing does not overwrite that saved tier. The
        // customer's stored tier id resolves against the business's
        // dynamic list (Round 18); a tier that no longer exists falls
        // back to the list's first tier.
        val business = activeBusiness.value
        val preferredTierId = business.resolveTierId(customer.pricingTier)
        _billingDraft.update { draft ->
            val repriced = draft.cartLines.map { line ->
                line.copy(unitPrice = line.product.resolvedPriceForTierId(preferredTierId, business))
            }
            draft.copy(
                customerId = customer.id,
                customerName = customer.name,
                customerPhone = customer.phone,
                customerEmail = customer.email,
                saveCustomerToDirectory = false,
                pricingTierId = preferredTierId,
                cartLines = repriced,
                tierBeforeCustomerPick = if (draft.customerId.isBlank()) {
                    draft.pricingTierId
                } else {
                    draft.tierBeforeCustomerPick
                }
            )
        }
    }

    fun updateBillingSaveCustomer(save: Boolean) {
        _billingDraft.update { it.copy(saveCustomerToDirectory = save) }
    }

    fun updateBillingCustomer(name: String, phone: String, email: String) {
        _billingDraft.update { draft ->
            val keepCustomerId = if (draft.customerId.isNotBlank()) {
                val linked = customers.value.firstOrNull { it.id == draft.customerId }
                if (linked != null && linked.name == name) draft.customerId else ""
            } else {
                ""
            }
            var updated = draft.copy(
                customerId = keepCustomerId,
                customerName = name,
                customerPhone = phone,
                customerEmail = email
            )
            // Typing over the picked customer's name unlinks the customer;
            // that is a removal too, so the pre-pick tier comes back.
            if (draft.customerId.isNotBlank() && keepCustomerId.isBlank()) {
                updated = updated.revertTierAfterCustomerRemoved()
            }
            updated
        }
    }

    fun updateBillingTier(tierId: String) {
        val business = activeBusiness.value
        val resolvedTierId = business.resolveTierId(tierId)
        _billingDraft.update { draft ->
            val repriced = draft.cartLines.map { line ->
                line.copy(unitPrice = line.product.resolvedPriceForTierId(resolvedTierId, business))
            }
            draft.copy(pricingTierId = resolvedTierId, cartLines = repriced)
        }
    }

    fun updateBillingTax(enabled: Boolean, rateText: String) {
        _billingDraft.update { it.copy(taxEnabled = enabled, taxRateText = rateText) }
    }

    fun updateBillingDiscount(discountText: String) {
        _billingDraft.update { it.copy(discountText = discountText) }
    }

    fun updateBillingNotes(notes: String) {
        _billingDraft.update { it.copy(notes = notes) }
    }

    fun updateBillingPayment(method: String, isCredit: Boolean, receivedText: String) {
        _billingDraft.update {
            it.copy(
                paymentMethod = method,
                isCreditSale = isCredit,
                amountReceivedText = receivedText
            )
        }
    }

    fun holdCurrentCart() {
        val current = _billingDraft.value
        if (current.cartLines.isEmpty()) return
        val label = current.customerName.trim().ifBlank { "Customer #${_heldCarts.value.size + 1}" }
        _heldCarts.update { it + HeldCart(label = label, draft = current) }
        clearBillingDraft()
        emitMessage("Cart parked for $label")
    }

    fun resumeHeldCart(heldId: String) {
        val target = _heldCarts.value.firstOrNull { it.id == heldId } ?: return
        _billingDraft.value = target.draft
        _heldCarts.update { list -> list.filterNot { it.id == heldId } }
        emitMessage("Resumed cart: ${target.label}")
    }

    fun discardHeldCart(heldId: String) {
        _heldCarts.update { list -> list.filterNot { it.id == heldId } }
    }

    fun addProductToCart(product: ProductEntity) {
        if (activeBusiness.value.trackExpiry && Formatters.expiryStatus(product.expiryDateMillis) == ExpiryStatus.EXPIRED) {
            emitMessage("Warning: ${product.name} is EXPIRED!")
        }
        _billingDraft.update { draft ->
            val existingIdx = draft.cartLines.indexOfFirst { it.product.id == product.id }
            val updated = draft.cartLines.toMutableList()
            if (existingIdx >= 0) {
                val existing = updated[existingIdx]
                if (existing.quantity < product.stockQty || product.stockQty <= 0) {
                    updated[existingIdx] = existing.copy(quantity = existing.quantity + 1)
                } else {
                    emitMessage("Only ${product.stockQty} units available in stock")
                }
            } else {
                val business = activeBusiness.value
                // Round 19: cart prices are RESOLVED prices - a
                // Custom tier price as stored, an Auto one as the
                // live suggestion for the current steps.
                val unitPrice = product.resolvedPriceForTierId(
                    business.resolveTierId(draft.pricingTierId),
                    business
                )
                updated.add(BillingCartLine(product = product, quantity = 1, unitPrice = unitPrice))
            }
            draft.copy(cartLines = updated)
        }
    }

    fun updateCartLineQuantity(productId: String, newQty: Int) {
        _billingDraft.update { draft ->
            val updated = draft.cartLines.mapNotNull { line ->
                if (line.product.id == productId) {
                    if (newQty <= 0) null else line.copy(quantity = newQty)
                } else {
                    line
                }
            }
            draft.copy(cartLines = updated)
        }
    }

    fun updateCartLineUnitPrice(productId: String, newPrice: Double) {
        _billingDraft.update { draft ->
            val updated = draft.cartLines.map { line ->
                if (line.product.id == productId) line.copy(unitPrice = newPrice.coerceAtLeast(0.0))
                else line
            }
            draft.copy(cartLines = updated)
        }
    }

    fun clearBillingDraft() {
        val biz = activeBusiness.value
        val defaultTax = biz.defaultTaxRate
        val shouldAutoTax = autoIncludeTax.value && defaultTax > 0.0
        val defaultMethod = biz.paymentMethods().firstOrNull() ?: PaymentMethod.CASH.label
        _billingDraft.value = BillingDraftState(
            // A fresh sale starts on the business's first tier - the
            // POS fallback tier (Retail for a seeded list, as before).
            pricingTierId = biz.defaultTierId(),
            taxEnabled = shouldAutoTax,
            taxRateText = if (defaultTax > 0.0) Formatters.formatDecimal(defaultTax) else "0",
            paymentMethod = defaultMethod
        )
    }

    fun attachBillingProofImage(uri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.saveProofImageFromUri("pos_proof", uri)
            if (savedPath != null) {
                _billingDraft.update { it.copy(proofImagePath = savedPath) }
                emitMessage("Payment proof image attached")
            } else {
                emitMessage("Could not attach image")
            }
        }
    }

    fun clearBillingProofImage() {
        _billingDraft.update { it.copy(proofImagePath = null) }
    }

    fun finalizeInvoiceAndGeneratePdf() {
        val draft = _billingDraft.value
        if (draft.cartLines.isEmpty()) {
            emitMessage("Add at least one product to complete a POS sale")
            return
        }
        viewModelScope.launch {
            val business = activeBusiness.value
            val actor = authSession.value
            val cleanName = draft.customerName.trim()
            var resolvedCustomerId = draft.customerId

            // The tier this sale is actually priced at, resolved
            // against the business's dynamic tier list (Round 18).
            val saleTierId = business.resolveTierId(draft.pricingTierId)

            // Auto-save walk-in customer to directory when toggled on
            if (resolvedCustomerId.isBlank() && draft.saveCustomerToDirectory && cleanName.isNotBlank()) {
                val newCustomer = CustomerEntity(
                    businessId = business.id,
                    name = cleanName,
                    phone = draft.customerPhone.trim(),
                    email = draft.customerEmail.trim(),
                    pricingTier = saleTierId
                )
                repository.saveCustomer(newCustomer, actor.userId, actor.userName)
                resolvedCustomerId = newCustomer.id
            }

            val resolvedStatus = draft.computedPaymentStatus
            val resolvedPaymentMethod = when {
                draft.isCreditSale || resolvedStatus == InvoicePaymentStatus.CREDIT -> "Credit (Udhaar)"
                else -> draft.paymentMethod
            }
            val invoiceNumber = repository.nextInvoiceNumber(business)
            val invoiceId = UUID.randomUUID().toString()
            val invoiceEntity = InvoiceEntity(
                id = invoiceId,
                businessId = business.id,
                invoiceNumber = invoiceNumber,
                customerId = resolvedCustomerId,
                customerName = cleanName.ifBlank { "Walk-in Customer" },
                customerPhone = draft.customerPhone.trim(),
                customerEmail = draft.customerEmail.trim(),
                pricingTier = saleTierId,
                subtotal = draft.subtotal,
                discountAmount = draft.discountAmount,
                taxEnabled = draft.taxEnabled,
                taxRatePercent = draft.taxRatePercent,
                taxAmount = draft.taxAmount,
                grandTotal = draft.grandTotal,
                paymentMethod = resolvedPaymentMethod,
                paymentStatus = resolvedStatus.name,
                amountPaid = draft.appliedPaidAmount,
                balanceDue = draft.balanceDue,
                isReturned = false,
                notes = draft.notes.trim(),
                proofImagePath = draft.proofImagePath,
                performedById = actor.userId,
                performedByName = actor.userName
            )
            val items = draft.cartLines.map { line ->
                InvoiceItemEntity(
                    invoiceId = invoiceId,
                    productId = line.product.id,
                    productName = line.product.name,
                    packSize = line.product.packSize,
                    batchNumber = line.product.batchNumber,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    costPrice = line.product.purchasePrice,
                    lineTotal = line.lineTotal
                )
            }
            val saved = repository.createInvoiceAndDeductStock(
                invoice = invoiceEntity,
                items = items,
                performedById = actor.userId,
                performedByName = actor.userName
            )
            val defaultStyle = InvoicePdfStyle.THERMAL_COUPON
            val (pdfFile, imgFile) = withContext(Dispatchers.IO) {
                val pdf = InvoicePdfGenerator.generateInvoicePdf(getApplication(), business, saved, defaultStyle)
                val img = InvoicePdfGenerator.generateThermalReceiptImage(getApplication(), business, saved)
                pdf to img
            }
            clearBillingDraft()
            _generatedInvoice.value = GeneratedInvoiceEvent(business, saved, pdfFile, defaultStyle, imgFile)
            emitMessage("POS Sale $invoiceNumber completed by ${actor.userName.ifBlank { "Admin" }}")
            triggerAutoSyncIfEnabled()
        }
    }

    fun recordInvoicePayment(invoiceId: String, amount: Double) {
        viewModelScope.launch {
            val actor = authSession.value
            val currency = activeBusiness.value.resolvedCurrency()
            val updated = repository.recordInvoicePayment(invoiceId, amount, actor.userId, actor.userName)
            if (updated != null) {
                emitMessage("Collected ${Formatters.formatPkr(amount, currency)} on ${updated.invoice.invoiceNumber}")
                triggerAutoSyncIfEnabled()
            }
        }
    }

    fun returnInvoiceAndRestock(invoiceId: String) {
        viewModelScope.launch {
            val actor = authSession.value
            val ok = repository.returnInvoiceAndRestock(invoiceId, actor.userId, actor.userName)
            if (ok) {
                emitMessage("Sale returned & inventory stock restored")
                triggerAutoSyncIfEnabled()
            }
        }
    }

    fun openExistingInvoicePdf(
        invoiceWithItems: InvoiceWithItems,
        style: InvoicePdfStyle = InvoicePdfStyle.THERMAL_COUPON
    ) {
        viewModelScope.launch {
            val biz = businesses.value.firstOrNull { it.id == invoiceWithItems.invoice.businessId }
                ?: activeBusiness.value
            val (pdfFile, imgFile) = withContext(Dispatchers.IO) {
                val pdf = InvoicePdfGenerator.generateInvoicePdf(getApplication(), biz, invoiceWithItems, style)
                val img = if (style == InvoicePdfStyle.THERMAL_COUPON) {
                    InvoicePdfGenerator.generateThermalReceiptImage(getApplication(), biz, invoiceWithItems)
                } else {
                    null
                }
                pdf to img
            }
            _generatedInvoice.value = GeneratedInvoiceEvent(biz, invoiceWithItems, pdfFile, style, imgFile)
        }
    }

    fun switchGeneratedInvoiceStyle(style: InvoicePdfStyle) {
        val current = _generatedInvoice.value ?: return
        if (current.style == style) return
        viewModelScope.launch {
            val (pdfFile, imgFile) = withContext(Dispatchers.IO) {
                val pdf = InvoicePdfGenerator.generateInvoicePdf(getApplication(), current.business, current.invoiceWithItems, style)
                val img = if (style == InvoicePdfStyle.THERMAL_COUPON) {
                    current.imageFile ?: InvoicePdfGenerator.generateThermalReceiptImage(getApplication(), current.business, current.invoiceWithItems)
                } else {
                    current.imageFile
                }
                pdf to img
            }
            _generatedInvoice.value = current.copy(pdfFile = pdfFile, style = style, imageFile = imgFile)
        }
    }

    fun dismissGeneratedInvoice() {
        _generatedInvoice.value = null
    }

    // --- Business Team & Custom Roles (Business Owner In-App Management) ---
    fun loadTeamOverview() {
        val bizId = activeBusiness.value.id
        if (bizId.isBlank()) return
        viewModelScope.launch {
            _teamState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.fetchTeamOverview(bizId).onSuccess { resp ->
                _teamState.value = TeamUiState(
                    isLoading = false,
                    businessId = resp.businessId,
                    businessName = resp.businessName,
                    roles = resp.roles,
                    users = resp.users,
                    permissionsCatalog = resp.permissionsCatalog
                )
            }.onFailure { err ->
                _teamState.update { it.copy(isLoading = false, errorMessage = err.localizedMessage ?: "Unable to load team") }
            }
        }
    }

    fun saveTeamRole(
        roleId: String?,
        name: String,
        description: String,
        permissions: List<String>,
        onSuccess: () -> Unit = {}
    ) {
        val bizId = activeBusiness.value.id
        viewModelScope.launch {
            _teamState.update { it.copy(isSaving = true, errorMessage = null) }
            repository.saveTeamRole(roleId, bizId, name, description, permissions).onSuccess { msg ->
                _teamState.update { it.copy(isSaving = false) }
                emitMessage(msg)
                onSuccess()
                loadTeamOverview()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not save role"
                _teamState.update { it.copy(isSaving = false, errorMessage = msg) }
                emitMessage(msg)
            }
        }
    }

    fun deleteTeamRole(roleId: String) {
        val bizId = activeBusiness.value.id
        viewModelScope.launch {
            repository.deleteTeamRole(roleId, bizId).onSuccess { msg ->
                emitMessage(msg)
                loadTeamOverview()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Could not delete role")
            }
        }
    }

    fun saveTeamUser(
        userId: String?,
        name: String,
        email: String,
        password: String,
        roleId: String,
        customRoleName: String = "",
        customPermissions: List<String>? = null,
        onSuccess: () -> Unit = {}
    ) {
        val bizId = activeBusiness.value.id
        viewModelScope.launch {
            _teamState.update { it.copy(isSaving = true, errorMessage = null) }
            repository.saveTeamUser(
                userId = userId,
                businessId = bizId,
                name = name,
                email = email,
                password = password,
                roleId = roleId,
                customRoleName = customRoleName,
                customPermissions = customPermissions
            ).onSuccess { msg ->
                _teamState.update { it.copy(isSaving = false) }
                emitMessage(msg)
                onSuccess()
                loadTeamOverview()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not save team member"
                _teamState.update { it.copy(isSaving = false, errorMessage = msg) }
                emitMessage(msg)
            }
        }
    }

    fun toggleTeamUser(userId: String) {
        val bizId = activeBusiness.value.id
        viewModelScope.launch {
            repository.toggleTeamUser(userId, bizId).onSuccess { msg ->
                emitMessage(msg)
                loadTeamOverview()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Failed to update user status")
            }
        }
    }

    fun deleteTeamUser(userId: String) {
        val bizId = activeBusiness.value.id
        viewModelScope.launch {
            repository.deleteTeamUser(userId, bizId).onSuccess { msg ->
                emitMessage(msg)
                loadTeamOverview()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Failed to remove user")
            }
        }
    }

    // --- Expenses ---
    fun saveExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            val bizId = activeBusiness.value.id
            val actor = authSession.value
            repository.saveExpense(
                expense = expense.copy(businessId = bizId),
                performedById = actor.userId,
                performedByName = actor.userName
            )
            emitMessage("Expense saved by ${actor.userName.ifBlank { "Admin" }}")
            triggerAutoSyncIfEnabled()
        }
    }

    fun deleteExpense(expenseId: String) {
        viewModelScope.launch {
            val actor = authSession.value
            repository.deleteExpense(expenseId, actor.userId, actor.userName)
            emitMessage("Expense deleted")
            triggerAutoSyncIfEnabled()
        }
    }

    // --- Reports & Exports ---
    suspend fun generateMonthlyReportPdf(
        year: Int,
        monthZeroBased: Int,
        allBusinessesScope: Boolean
    ): File = withContext(Dispatchers.IO) {
        val (startMs, endMs) = Formatters.monthBoundsMillis(year, monthZeroBased)
        val biz = activeBusiness.value
        val scopeInvoices = (if (allBusinessesScope) allInvoices.value else invoices.value)
            .filter { !it.invoice.isReturned && it.invoice.createdAt in startMs until endMs }
        val scopeExpenses = (if (allBusinessesScope) allExpenses.value else expenses.value)
            .filter { it.expenseDateMillis in startMs until endMs }
        val scopeProducts = if (allBusinessesScope) allProducts.value else products.value

        val pl = com.example.util.ProfitLossCalculator.calculate(
            products = scopeProducts,
            invoices = scopeInvoices,
            expenses = scopeExpenses
        )
        val taxCollected = scopeInvoices.sumOf { it.invoice.taxAmount }
        val expiringCount = scopeProducts.count { Formatters.expiryStatus(it.expiryDateMillis) == ExpiryStatus.EXPIRING_SOON }
        val expiredCount = scopeProducts.count { Formatters.expiryStatus(it.expiryDateMillis) == ExpiryStatus.EXPIRED }

        val scopeTitle = if (allBusinessesScope) "${biz.name} (All Businesses Consolidated)" else biz.name
        InvoicePdfGenerator.generateMonthlyReportPdf(
            context = getApplication(),
            business = biz,
            scopeTitle = scopeTitle,
            monthLabel = Formatters.formatMonthYear(year, monthZeroBased),
            grossSales = pl.totalSales,
            totalExpenses = pl.operatingExpenses,
            netProfit = pl.netProfit,
            taxCollected = taxCollected,
            stockValuation = pl.inventoryCostValuation,
            invoiceCount = scopeInvoices.size,
            expiringCount = expiringCount,
            expiredCount = expiredCount,
            expenses = scopeExpenses,
            costOfGoodsSold = pl.costOfGoodsSold,
            grossProfit = pl.grossProfit,
            stockPurchaseSpend = pl.stockPurchaseSpend,
            inventoryRetailValue = pl.inventoryRetailValuation
        )
    }

    suspend fun exportCsvToCache(
        type: String,
        year: Int,
        monthZeroBased: Int,
        allBusinessesScope: Boolean
    ): Pair<File, String> = withContext(Dispatchers.IO) {
        val (startMs, endMs) = Formatters.monthBoundsMillis(year, monthZeroBased)
        val bizTag = if (allBusinessesScope) "AllBusinesses" else activeBusiness.value.name.replace(Regex("[^A-Za-z0-9]"), "_")
        val monthTag = Formatters.formatMonthYear(year, monthZeroBased).replace(" ", "_")

        val (fileName, csv) = when (type) {
            "inventory" -> {
                val list = if (allBusinessesScope) allProducts.value else products.value
                "${bizTag}_Inventory.csv" to CsvExporter.buildInventoryCsv(list)
            }
            "expenses" -> {
                val list = (if (allBusinessesScope) allExpenses.value else expenses.value)
                    .filter { it.expenseDateMillis in startMs until endMs }
                "${bizTag}_Expenses_${monthTag}.csv" to CsvExporter.buildExpensesCsv(list)
            }
            else -> {
                val list = (if (allBusinessesScope) allInvoices.value else invoices.value)
                    .filter { it.invoice.createdAt in startMs until endMs }
                "${bizTag}_Sales_${monthTag}.csv" to CsvExporter.buildSalesCsv(list)
            }
        }
        val file = CsvExporter.writeCsvToCache(getApplication(), fileName, csv)
        file to csv
    }

    // --- Cloud Sync ---
    fun setAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoSyncEnabled(enabled)
            emitMessage(if (enabled) "Auto-sync enabled" else "Auto-sync paused")
        }
    }

    fun syncNow(silent: Boolean = false) {
        if (_syncUiState.value.isSyncing) return
        viewModelScope.launch {
            _syncUiState.update { it.copy(isSyncing = true, lastError = null) }
            val result = repository.syncWithCustomServer()
            _syncUiState.update {
                it.copy(
                    isSyncing = false,
                    lastStatusText = if (result.success) "Synced" else "Offline Ready",
                    lastError = if (result.success) null else result.message
                )
            }
            if (!silent || result.unauthorized) {
                emitMessage(result.message)
            }
        }
    }

    private fun triggerAutoSyncIfEnabled() {
        val cfg = serverConfig.value
        if (cfg.autoSyncEnabled && cfg.isConfigured && authSession.value.isLoggedIn) {
            syncNow(silent = true)
        }
    }
}
