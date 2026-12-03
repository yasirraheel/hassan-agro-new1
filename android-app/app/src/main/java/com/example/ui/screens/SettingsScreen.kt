package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppPermission
import com.example.data.local.AuthSession
import com.example.data.local.BusinessEntity
import com.example.data.local.BusinessTypePreset
import com.example.data.local.CustomizationJson
import com.example.data.local.PricingMarginRules
import com.example.data.local.PricingTier
import com.example.data.local.PricingTierDef
import com.example.data.local.ServerSyncConfig
import com.example.data.local.TaxPreset
import com.example.data.local.ThemeAppearanceMode
import com.example.ui.components.AgriFilterChip
import com.example.ui.components.AppConfirmDeleteDialog
import com.example.ui.components.BusinessLogoAvatar
import com.example.ui.components.EditableTagListEditor
import com.example.ui.components.FormScreenDialog
import com.example.ui.components.ThemeColorSwatchPicker
import com.example.ui.theme.AppThemeOption
import com.example.ui.theme.BrandColorSlots
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.readableOnColor
import com.example.ui.theme.toHexString
import com.example.ui.theme.MonoCodeSmall
import com.example.util.Formatters
import com.example.viewmodel.SyncUiState
import com.example.viewmodel.TeamUiState

enum class SettingsTabKey(val label: String) {
    BUSINESSES("Business"),
    TEAM("Team & Roles"),
    SYNC("Sync")
}

data class BusinessResetSummaryCounts(
    val products: Int = 0,
    val invoices: Int = 0,
    val customers: Int = 0,
    val expenses: Int = 0,
    val vendors: Int = 0,
    val vendorTransactions: Int = 0,
    val stockReturns: Int = 0
) {
    val total: Int
        get() = products + invoices + customers + expenses + vendors + vendorTransactions + stockReturns
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    authSession: AuthSession,
    businesses: List<BusinessEntity>,
    activeBusiness: BusinessEntity,
    activeBusinessResetCounts: BusinessResetSummaryCounts = BusinessResetSummaryCounts(),
    autoIncludeTax: Boolean,
    appearanceMode: ThemeAppearanceMode,
    serverConfig: ServerSyncConfig,
    syncState: SyncUiState,
    teamState: TeamUiState,
    pendingSyncCount: Int,
    canManageBusinesses: Boolean,
    canManageTeam: Boolean,
    canManageSettings: Boolean,
    onAppearanceModeChange: (ThemeAppearanceMode) -> Unit,
    brandColorOverrides: Map<String, String> = emptyMap(),
    onBrandColorChange: (String, String?) -> Unit = { _, _ -> },
    onResetBrandColors: () -> Unit = {},
    onSwitchBusiness: (String) -> Unit,
    onSaveBusiness: (BusinessEntity, Boolean) -> Unit,
    onUpdateTaxSettings: (Double, Boolean, List<TaxPreset>) -> Unit,
    onDeleteBusiness: (String) -> Unit,
    onResetBusiness: (String, String, String, (Boolean, String) -> Unit) -> Unit = { _, _, _, cb -> cb(false, "Unavailable") },
    onUpdateBusinessLogo: (String, Uri) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onLoadTeam: () -> Unit,
    onSaveTeamRole: (String?, String, String, List<String>, () -> Unit) -> Unit,
    onDeleteTeamRole: (String) -> Unit,
    onSaveTeamUser: (String?, String, String, String, String, String, List<String>?, () -> Unit) -> Unit,
    onToggleTeamUser: (String) -> Unit,
    onDeleteTeamUser: (String) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    initialTab: SettingsTabKey = SettingsTabKey.BUSINESSES,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val semantic = LocalSemanticColors.current
    // Strict simplification for non-owner staff / moderators / salesmen
    val isRestrictedStaff = !canManageBusinesses && !canManageTeam && !canManageSettings

    val availableTabs = remember(canManageBusinesses, canManageTeam, canManageSettings) {
        buildList {
            add(SettingsTabKey.BUSINESSES)
            if (canManageTeam) add(SettingsTabKey.TEAM)
            if (canManageSettings || canManageBusinesses) add(SettingsTabKey.SYNC)
        }
    }

    var selectedTab by remember(availableTabs, initialTab) {
        mutableStateOf(if (availableTabs.contains(initialTab)) initialTab else availableTabs.first())
    }
    var editingBusiness by remember { mutableStateOf<BusinessEntity?>(null) }
    var showAddBusinessSheet by remember { mutableStateOf(false) }
    var deleteTargetBusiness by remember { mutableStateOf<BusinessEntity?>(null) }
    var resetTargetBusiness by remember { mutableStateOf<BusinessEntity?>(null) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateBusinessLogo(activeBusiness.id, uri)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isRestrictedStaff) "My Account & Sync" else "Settings & Customization",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!isRestrictedStaff && availableTabs.size > 1) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    availableTabs.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            shape = SegmentedButtonDefaults.itemShape(idx, availableTabs.size),
                            modifier = Modifier.testTag("settings_tab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = when (tab) {
                                    SettingsTabKey.BUSINESSES -> "Business (${businesses.size})"
                                    SettingsTabKey.TEAM -> "Team & Roles"
                                    SettingsTabKey.SYNC -> "Sync"
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (isRestrictedStaff || selectedTab == SettingsTabKey.BUSINESSES) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Signed-In Admin Account & RBAC Card
                    item {
                        Surface(shadowElevation = 1.5.dp, 
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AdminPanelSettings,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = authSession.userName.ifBlank { "Signed-In Admin" },
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = authSession.userEmail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = authSession.roleName.ifBlank { "Admin" },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                val grantedLabels = remember(authSession.permissions) {
                                    AppPermission.entries
                                        .filter { authSession.permissions.contains(it.key) }
                                        .map { it.label }
                                }
                                if (grantedLabels.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        grantedLabels.forEach { permLabel ->
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                            ) {
                                                Text(
                                                    text = permLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                    onClick = onSignOut,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("sign_out_button")
                                ) {
                                    Text("Sign Out", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    // Appearance (Dark / Light / System) Card (available to all roles)
                    item {
                        Surface(shadowElevation = 1.5.dp, 
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (semantic.isDark) Icons.Default.DarkMode else Icons.Default.LightMode,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("App Appearance", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "High-contrast Dark & Light themes for every business color preset",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    ThemeAppearanceMode.entries.forEachIndexed { idx, mode ->
                                        val icon = when (mode) {
                                            ThemeAppearanceMode.SYSTEM -> Icons.Default.BrightnessAuto
                                            ThemeAppearanceMode.LIGHT -> Icons.Default.LightMode
                                            ThemeAppearanceMode.DARK -> Icons.Default.DarkMode
                                        }
                                        SegmentedButton(
                                            selected = appearanceMode == mode,
                                            onClick = { onAppearanceModeChange(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(idx, ThemeAppearanceMode.entries.size),
                                            icon = {
                                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                            },
                                            modifier = Modifier.testTag("settings_appearance_${mode.name.lowercase()}")
                                        ) {
                                            Text(mode.label, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Brand Colors Card: runtime overrides for the theme's
                    // main color slots, Mizan style. Nothing is hardcoded:
                    // a pick here rebuilds the whole theme, and Reset
                    // returns to the active theme preset's own colors.
                    item {
                        val effectiveTheme = AppThemeOption.fromKey(activeBusiness.themeKey)
                            .withBrandOverrides(brandColorOverrides)
                        Surface(shadowElevation = 1.5.dp, 
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Palette,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Brand Colors", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Tap a color to re-skin the whole app at once. Tap the selected color again to undo it.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (brandColorOverrides.isNotEmpty()) {
                                        TextButton(shape = RoundedCornerShape(12.dp), 
                                            onClick = onResetBrandColors,
                                            modifier = Modifier.testTag("settings_brand_reset")
                                        ) {
                                            Text("Reset", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                BrandColorSlots.forEach { slot ->
                                    val currentColor = effectiveTheme.brandSlotColor(slot.key, semantic.isDark)
                                    val currentHex = currentColor.toHexString()
                                    val hasOverride = brandColorOverrides.containsKey(slot.key)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = slot.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "#$currentHex${if (hasOverride) " • Custom" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            slot.swatches.forEach { hex ->
                                                val swatchColor = parseHexColor(hex) ?: return@forEach
                                                val isCurrent = hex.equals(currentHex, ignoreCase = true)
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(swatchColor)
                                                        .border(
                                                            width = if (isCurrent) 2.5.dp else 1.dp,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.onSurface
                                                            else MaterialTheme.colorScheme.outlineVariant,
                                                            shape = CircleShape
                                                        )
                                                        .clickable {
                                                            if (isCurrent && hasOverride) {
                                                                onBrandColorChange(slot.key, null)
                                                            } else if (!isCurrent) {
                                                                onBrandColorChange(slot.key, hex)
                                                            }
                                                        }
                                                        .testTag("settings_brand_${slot.key}_$hex"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (isCurrent) {
                                                        Icon(
                                                            imageVector = Icons.Default.CheckCircle,
                                                            contentDescription = "Current ${slot.label} color",
                                                            tint = swatchColor.readableOnColor(),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Business Profile & Customization Card
                    item {
                        val activeTheme = AppThemeOption.fromKey(activeBusiness.themeKey)
                        val activePreset = BusinessTypePreset.fromKey(activeBusiness.businessType)
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BusinessLogoAvatar(business = activeBusiness, size = 56.dp)
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "ACTIVE BUSINESS",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = activeBusiness.name,
                                            style = MaterialTheme.typography.titleLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${activePreset.label} • ${activeTheme.label} • ${activeBusiness.resolvedCurrency()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (canManageBusinesses) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                            onClick = {
                                                logoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("upload_brand_logo_button")
                                        ) {
                                            Text("Logo", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                        Button(shape = RoundedCornerShape(12.dp), 
                                            onClick = { editingBusiness = activeBusiness },
                                            modifier = Modifier
                                                .weight(1.4f)
                                                .height(48.dp)
                                                .testTag("edit_active_business_button")
                                        ) {
                                            Text("Customize Business", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quick-Access Default Profit Margin & 4-Tier Auto-Pricing Settings Card
                    if (canManageBusinesses || canManageSettings) {
                        item {
                            QuickPricingMarginSettingsCard(
                                business = activeBusiness,
                                onSaveRules = { updatedRules, updatedTiers ->
                                    val updated = activeBusiness.copy(
                                        pricingRulesJson = CustomizationJson.encodePricingRules(updatedRules),
                                        pricingTiersJson = CustomizationJson.encodePricingTiers(updatedTiers),
                                        pricingTierLabelsJson = CustomizationJson.encodeTierLabels(
                                            updatedTiers.filter { PricingTierDef.isLegacyId(it.id) }
                                                .associate { it.id to it.name }
                                        )
                                    )
                                    onSaveBusiness(updated, false)
                                }
                            )
                        }
                        item {
                            QuickSalesTaxSettingsCard(
                                business = activeBusiness,
                                autoIncludeTax = autoIncludeTax,
                                onSaveTaxSettings = onUpdateTaxSettings
                            )
                        }
                    }

                    // Simple 1-tap Sync button for restricted staff (no server config tinkering)
                    if (isRestrictedStaff) {
                        item {
                            Surface(shadowElevation = 1.5.dp, 
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Cloud Sync", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = if (pendingSyncCount > 0)
                                            "$pendingSyncCount pending changes waiting to sync."
                                        else if (serverConfig.lastSyncTimestamp > 0L)
                                            "Last synced: ${Formatters.formatDateTime(serverConfig.lastSyncTimestamp)}"
                                        else
                                            "All entries are automatically synced with your business server.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(shape = RoundedCornerShape(12.dp), 
                                        onClick = onSyncNow,
                                        enabled = !syncState.isSyncing,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("staff_sync_now_button")
                                    ) {
                                        if (syncState.isSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(if (syncState.isSyncing) "Syncing..." else "Sync Now", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    if (canManageBusinesses || businesses.size > 1) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Accessible Businesses", style = MaterialTheme.typography.titleMedium)
                                if (canManageBusinesses) {
                                    Button(shape = RoundedCornerShape(12.dp), 
                                        onClick = { showAddBusinessSheet = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("add_new_business_button")
                                    ) {
                                        Text("Add Business", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }

                        items(businesses, key = { it.id }) { biz ->
                            val isSelected = biz.id == activeBusiness.id
                            val bizTheme = AppThemeOption.fromKey(biz.themeKey)
                            val accentColor = if (semantic.isDark) bizTheme.darkPrimaryColor else bizTheme.primaryColor
                            // Flat row on the settings list itself (no per-business
                            // card box): name and pencil sit directly on the page,
                            // rows are separated by a hairline divider and the
                            // active business is marked by the check icon only.
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSwitchBusiness(biz.id) }
                                        .padding(vertical = 10.dp)
                                        .testTag("settings_business_card_${biz.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BusinessLogoAvatar(business = biz, size = 40.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            biz.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${bizTheme.label} • ${biz.invoicePrefix} • ${biz.resolvedCurrency()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Active",
                                            tint = accentColor
                                        )
                                    }
                                    if (canManageBusinesses) {
                                        IconButton(onClick = { editingBusiness = biz }) {
                                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.cd_edit_item))
                                        }
                                        if (businesses.size > 1) {
                                            IconButton(onClick = { deleteTargetBusiness = biz }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.cd_delete_item),
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }

                    // Danger Zone: Full Business Soft Reset (for Business Owners / Admins only)
                    if (canManageBusinesses) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_business_reset_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = "Reset Business Data (Soft Reset)",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Text(
                                        text = "Clear all business data of '${activeBusiness.name}': products, invoices, customers, expenses, vendors, ledger entries, and returns. Your setup stays untouched: pricing tiers, tax presets, theme, categories, payment methods and margins remain exactly as they are. A full backup snapshot is saved on the server so an Admin can restore the business anytime.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                        onClick = { resetTargetBusiness = activeBusiness },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("open_reset_business_dialog_button")
                                    ) {
                                        Text(
                                            text = "Soft Reset '${activeBusiness.name}'",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedTab == SettingsTabKey.TEAM && canManageTeam) {
                TeamManagementSection(
                    activeBusiness = activeBusiness,
                    authSession = authSession,
                    teamState = teamState,
                    onLoadTeam = onLoadTeam,
                    onSaveRole = onSaveTeamRole,
                    onDeleteRole = onDeleteTeamRole,
                    onSaveUser = onSaveTeamUser,
                    onToggleUser = onToggleTeamUser,
                    onDeleteUser = onDeleteTeamUser
                )
            } else {
                CloudSyncTab(
                    serverConfig = serverConfig,
                    syncState = syncState,
                    pendingSyncCount = pendingSyncCount,
                    onToggleAutoSync = onToggleAutoSync,
                    onSyncNow = onSyncNow
                )
            }
        }
    }

    if (showAddBusinessSheet || editingBusiness != null) {
        BusinessProfileEditorSheet(
            existing = editingBusiness,
            onSave = { biz, switchToIt ->
                onSaveBusiness(biz, switchToIt)
                showAddBusinessSheet = false
                editingBusiness = null
            },
            onDismiss = {
                showAddBusinessSheet = false
                editingBusiness = null
            }
        )
    }

    deleteTargetBusiness?.let { target ->
        AppConfirmDeleteDialog(
            title = "Delete Business?",
            itemLabel = target.name,
            message = "Delete this business profile from your workspace? All its stock, invoices, and expenses will be removed.",
            confirmText = "Delete",
            onConfirm = { onDeleteBusiness(target.id) },
            onDismiss = { deleteTargetBusiness = null }
        )
    }

    resetTargetBusiness?.let { target ->
        BusinessSoftResetCautionDialog(
            business = target,
            counts = if (target.id == activeBusiness.id) activeBusinessResetCounts else BusinessResetSummaryCounts(),
            onConfirmReset = { confirmText, reason, onFinished ->
                onResetBusiness(target.id, confirmText, reason) { ok, _ ->
                    onFinished()
                    if (ok) {
                        resetTargetBusiness = null
                    }
                }
            },
            onDismiss = { resetTargetBusiness = null }
        )
    }
}

@Composable
private fun BusinessSoftResetCautionDialog(
    business: BusinessEntity,
    counts: BusinessResetSummaryCounts,
    onConfirmReset: (confirmText: String, reason: String, onFinished: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var acknowledged by remember { mutableStateOf(false) }
    var confirmInput by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var isResetting by remember { mutableStateOf(false) }
    val canConfirm = acknowledged && confirmInput.trim().equals("DELETE", ignoreCase = true) && !isResetting

    FormScreenDialog(
        title = "Soft Reset Business",
        onDismiss = { if (!isResetting) onDismiss() },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                    onClick = onDismiss,
                    enabled = !isResetting,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        isResetting = true
                        onConfirmReset(confirmInput.trim(), reason.trim()) {
                            isResetting = false
                        }
                    },
                    enabled = canConfirm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("reset_business_confirm_button")
                ) {
                    if (isResetting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Resetting...")
                    } else {
                        Text("Soft Reset Now")
                    }
                }
            }
        }
    ) {
        // NOTE: no verticalScroll here. FormScreenDialog already hosts its content in a
        // vertically scrolling Column; a second nested scrollable was measured with
        // infinite height constraints inside the dialog and crashed the app.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "CAUTION: Resetting ${business.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = "This will DELETE all business data of '${business.name}': products and stock, invoices and sales, customers, expenses, vendors with their ledgers and balances, stock returns and purchase import records.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Your setup will NOT change: pricing tiers and their percentages, tax presets, theme and brand colors, product and expense categories, payment methods, default margin settings, business profile and owner login all stay exactly as they are.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Safe Soft-Reset Backup: A complete restore snapshot is saved on the server so an Admin can recover the entire business later if needed.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Live Counts Summary
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Entries to be Soft-Cleared (${counts.total} total)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Products: ${counts.products}", style = MaterialTheme.typography.bodySmall)
                        Text("Invoices: ${counts.invoices}", style = MaterialTheme.typography.bodySmall)
                        Text("Customers: ${counts.customers}", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Expenses: ${counts.expenses}", style = MaterialTheme.typography.bodySmall)
                        Text("Vendors: ${counts.vendors}", style = MaterialTheme.typography.bodySmall)
                        Text("Ledger/Returns: ${counts.vendorTransactions + counts.stockReturns}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text("Reason for Reset (Optional)") },
                placeholder = { Text("e.g. Clearing test data / New fiscal year") },
                singleLine = true,
                enabled = !isResetting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_business_reason_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isResetting) { acknowledged = !acknowledged }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = acknowledged,
                    onCheckedChange = { if (!isResetting) acknowledged = it },
                    modifier = Modifier.testTag("reset_business_ack_checkbox")
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "I understand all operational entries for '${business.name}' will be soft-cleared.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            OutlinedTextField(
                value = confirmInput,
                onValueChange = { confirmInput = it },
                label = { Text("Type DELETE to confirm *") },
                placeholder = { Text("DELETE") },
                singleLine = true,
                enabled = !isResetting,
                isError = confirmInput.isNotBlank() && !confirmInput.trim().equals("DELETE", ignoreCase = true),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_business_confirm_input")
            )
        }
    }
}

@Composable
private fun CloudSyncTab(
    serverConfig: ServerSyncConfig,
    syncState: SyncUiState,
    pendingSyncCount: Int,
    onToggleAutoSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(shadowElevation = 1.5.dp, 
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Cloud Sync & Backup Status", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Device ID: ${serverConfig.deviceId.ifBlank { "Initializing..." }}",
                    style = MonoCodeSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Pending local changes: $pendingSyncCount • Status: ${syncState.lastStatusText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (serverConfig.lastSyncTimestamp > 0L)
                        "Last synced: ${Formatters.formatDateTime(serverConfig.lastSyncTimestamp)}"
                    else
                        "Your account stays synced across devices automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (syncState.lastError != null) {
                    Text(
                        text = syncState.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Surface(shadowElevation = 1.5.dp, 
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Sync Preferences", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Sync Changes", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Automatically keep stock, bills, expenses, and settings updated in the background",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = serverConfig.autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync,
                        modifier = Modifier.testTag("toggle_auto_sync")
                    )
                }

                Button(
                    onClick = onSyncNow,
                    enabled = !syncState.isSyncing,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sync_now_settings_button")
                ) {
                    if (syncState.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (syncState.isSyncing) "Syncing..." else "Sync All Businesses Now",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/**
 * One editable row of the dynamic pricing-tier editor (Round 18).
 * The id is the tier's stable identity: renaming only changes the
 * label, so product prices and customer links survive a rename.
 */
class TierEditorRow(val id: String, name: String, stepText: String) {
    var name by mutableStateOf(name)
    var stepText by mutableStateOf(stepText)
}

fun tierRowsFrom(tiers: List<PricingTierDef>): SnapshotStateList<TierEditorRow> =
    mutableStateListOf<TierEditorRow>().apply {
        tiers.forEach { tier ->
            add(TierEditorRow(tier.id, tier.name, Formatters.formatDecimal(tier.stepPercent)))
        }
    }

fun List<TierEditorRow>.toTierDefs(): List<PricingTierDef> =
    map { row ->
        PricingTierDef(
            id = row.id,
            name = row.name.trim().ifBlank { "Tier" },
            stepPercent = row.stepText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        )
    }

/**
 * The shared dynamic pricing-tier editor used by both Customize
 * Business surfaces (Round 18): name + step % per row, Up / Down to
 * reorder, Delete (refused when only one tier remains), and an
 * Add Tier button. All buttons are text-only, per the app-wide rule.
 */
@Composable
fun PricingTiersEditor(rows: SnapshotStateList<TierEditorRow>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEachIndexed { index, row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = row.name,
                    onValueChange = { row.name = it },
                    label = { Text("Tier ${index + 1} Name", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("tier_name_input_${row.id.lowercase()}")
                )
                OutlinedTextField(
                    value = row.stepText,
                    onValueChange = { row.stepText = it },
                    label = { Text("Step %", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .width(92.dp)
                        .height(56.dp)
                        .testTag("tier_step_input_${row.id.lowercase()}")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (index > 0) {
                            val item = rows.removeAt(index)
                            rows.add(index - 1, item)
                        }
                    },
                    enabled = index > 0,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Up", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (index < rows.lastIndex) {
                            val item = rows.removeAt(index)
                            rows.add(index + 1, item)
                        }
                    },
                    enabled = index < rows.lastIndex,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("Down", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = { if (rows.size > 1) rows.removeAt(index) },
                    enabled = rows.size > 1,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
        OutlinedButton(shape = RoundedCornerShape(12.dp),
            onClick = {
                rows.add(TierEditorRow(PricingTierDef.newId(), "New Tier", "0"))
            },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier
                .height(36.dp)
                .testTag("add_tier_button")
        ) {
            Text("Add Tier", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Full-screen, non-dismissible Business Customization Studio:
 * - Industry presets (pre-filled, 100% editable)
 * - 6 Material 3 Color Schemes (live theme per business)
 * - Inventory Tracking toggles (Expiry & Batch/Serial + custom field labels)
 * - Fully editable Product Categories, Expense Categories, Payment Methods & 4-Tier Price Labels
 */
@Composable
fun BusinessProfileEditorSheet(
    existing: BusinessEntity?,
    onSave: (BusinessEntity, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val initialPreset = remember(existing) {
        BusinessTypePreset.fromKey(existing?.businessType)
    }

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var businessType by remember { mutableStateOf(existing?.businessType ?: BusinessTypePreset.GENERAL.key) }
    var themeKey by remember { mutableStateOf(existing?.themeKey ?: initialPreset.defaultThemeKey) }
    var tagline by remember { mutableStateOf(existing?.tagline ?: initialPreset.tagline) }
    var currencySymbol by remember { mutableStateOf(existing?.currencySymbol ?: "Rs.") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var taxId by remember { mutableStateOf(existing?.taxId ?: "") }
    var prefix by remember { mutableStateOf(existing?.invoicePrefix ?: "BM") }
    var defaultTax by remember { mutableStateOf(existing?.defaultTaxRate?.toString() ?: "0") }
    var footer by remember { mutableStateOf(existing?.invoiceFooter ?: "Thank you for your business!") }

    var trackExpiry by remember { mutableStateOf(existing?.trackExpiry ?: initialPreset.trackExpiry) }
    var trackBatch by remember { mutableStateOf(existing?.trackBatch ?: initialPreset.trackBatch) }
    var batchFieldLabel by remember { mutableStateOf(existing?.batchFieldLabel ?: initialPreset.batchFieldLabel) }
    var packSizeLabel by remember { mutableStateOf(existing?.packSizeLabel ?: initialPreset.packSizeLabel) }

    var productCategories by remember {
        mutableStateOf(existing?.productCategories() ?: initialPreset.productCategories)
    }
    var expenseCategories by remember {
        mutableStateOf(existing?.expenseCategories() ?: initialPreset.expenseCategories)
    }
    var paymentMethods by remember {
        mutableStateOf(existing?.paymentMethods() ?: initialPreset.paymentMethods)
    }

    // Dynamic pricing tiers (Round 18): the business's tier list -
    // add, rename, reorder, delete - edited as rows. An existing
    // business seeds from its resolved list (its current names and
    // step percentages); a new business seeds from the preset's
    // labels with the default steps.
    val tierRows = remember(existing) {
        val seed = existing?.pricingTiers() ?: PricingTierDef.LEGACY_ORDER.map { id ->
            PricingTierDef(
                id = id,
                name = initialPreset.pricingTierLabels[id] ?: id,
                stepPercent = PricingTierDef.legacyStepOf(PricingMarginRules(), id)
            )
        }
        tierRowsFrom(seed)
    }

    var taxPresets by remember {
        mutableStateOf(existing?.taxPresets() ?: TaxPreset.DEFAULT_LIST)
    }
    var newTaxName by remember { mutableStateOf("") }
    var newTaxRate by remember { mutableStateOf("") }

    val initialRules = remember(existing) { existing?.pricingRules() ?: PricingMarginRules() }
    var defaultMarginMode by remember { mutableStateOf(initialRules.ownerMarginMode) }
    var defaultOwnerMargin by remember { mutableStateOf(Formatters.formatDecimal(initialRules.ownerMarginValue)) }

    var pendingPresetApply by remember { mutableStateOf<BusinessTypePreset?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun applyPresetDefaults(preset: BusinessTypePreset) {
        businessType = preset.key
        themeKey = preset.defaultThemeKey
        tagline = preset.tagline
        trackExpiry = preset.trackExpiry
        trackBatch = preset.trackBatch
        batchFieldLabel = preset.batchFieldLabel
        packSizeLabel = preset.packSizeLabel
        productCategories = preset.productCategories
        expenseCategories = preset.expenseCategories
        paymentMethods = preset.paymentMethods
        tierRows.clear()
        tierRows.addAll(
            PricingTierDef.LEGACY_ORDER.map { id ->
                TierEditorRow(
                    id = id,
                    name = preset.pricingTierLabels[id] ?: id,
                    stepText = Formatters.formatDecimal(PricingTierDef.legacyStepOf(PricingMarginRules(), id))
                )
            }
        )
        pendingPresetApply = null
    }

    FormScreenDialog(
        title = if (existing == null) "Create & Customize Business" else "Customize Business",
        subtitle = "Theme, categories, filters, pricing tiers & branding",
        onDismiss = onDismiss,
        bottomBar = {
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = {
                    if (name.isBlank()) {
                        errorMsg = "Business name is required"
                        return@Button
                    }
                    val derivedPrefix = prefix.trim().ifBlank {
                        name.trim().split(" ")
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .joinToString("")
                            .take(3)
                            .ifBlank { "BM" }
                    }
                    val tiers = tierRows.toTierDefs()
                    // Legacy mirrors: labels and step fields for the
                    // seeded ids still in the list, so older readers
                    // never contradict the dynamic list.
                    val tierMap = tiers.filter { PricingTierDef.isLegacyId(it.id) }
                        .associate { it.id to it.name }
                    val rules = PricingMarginRules(
                        ownerMarginMode = defaultMarginMode,
                        ownerMarginValue = defaultOwnerMargin.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 5.0,
                        distributorStep = tiers.firstOrNull { it.id == "DISTRIBUTOR" }?.stepPercent ?: 0.0,
                        wholesalerStep = tiers.firstOrNull { it.id == "WHOLESALER" }?.stepPercent ?: 5.0,
                        retailStep = tiers.firstOrNull { it.id == "RETAIL" }?.stepPercent ?: 12.0,
                        mrpStep = tiers.firstOrNull { it.id == "MRP" }?.stepPercent ?: 20.0
                    )
                    val entity = (existing ?: BusinessEntity(name = name.trim())).copy(
                        name = name.trim(),
                        tagline = tagline.trim(),
                        phone = phone.trim(),
                        email = email.trim(),
                        address = address.trim(),
                        taxId = taxId.trim(),
                        invoicePrefix = derivedPrefix,
                        themeKey = themeKey,
                        businessType = businessType,
                        currencySymbol = currencySymbol.trim().ifBlank { "Rs." },
                        trackExpiry = trackExpiry,
                        trackBatch = trackBatch,
                        batchFieldLabel = batchFieldLabel.trim().ifBlank { "Batch / Lot" },
                        packSizeLabel = packSizeLabel.trim().ifBlank { "Unit / Size" },
                        productCategoriesJson = CustomizationJson.encodeList(productCategories),
                        expenseCategoriesJson = CustomizationJson.encodeList(expenseCategories),
                        paymentMethodsJson = CustomizationJson.encodeList(paymentMethods),
                        pricingTierLabelsJson = CustomizationJson.encodeTierLabels(tierMap),
                        pricingTiersJson = CustomizationJson.encodePricingTiers(tiers),
                        taxPresetsJson = CustomizationJson.encodeTaxPresets(taxPresets),
                        pricingRulesJson = CustomizationJson.encodePricingRules(rules),
                        defaultTaxRate = defaultTax.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        invoiceFooter = footer.trim()
                    )
                    onSave(entity, existing == null)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_business_button")
            ) {
                Text(
                    if (existing == null) "Create & Switch Business" else "Save Customizations",
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    ) {
        // Section 1: Business Type Preset
        Text(
            text = "Business Industry Preset",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Pre-fills categories, payment methods & tracking fields. Everything below stays 100% editable.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BusinessTypePreset.entries.forEach { preset ->
                AgriFilterChip(
                    selected = businessType.equals(preset.key, ignoreCase = true),
                    onClick = {
                        if (existing == null) {
                            applyPresetDefaults(preset)
                        } else {
                            businessType = preset.key
                            pendingPresetApply = preset
                        }
                    },
                    label = preset.label,
                    modifier = Modifier.testTag("preset_chip_${preset.key.lowercase()}")
                )
            }
        }

        if (pendingPresetApply != null) {
            // Flat action row on the sheet itself, no tinted banner box.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Replace lists & toggles with ${pendingPresetApply!!.label} defaults?",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(shape = RoundedCornerShape(12.dp), onClick = { applyPresetDefaults(pendingPresetApply!!) }) {
                    Text("Apply")
                }
            }
        }

        // Section 2: Per-Business App Color Theme
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "App Color Scheme for This Business",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        ThemeColorSwatchPicker(
            selectedThemeKey = themeKey,
            onSelect = { themeKey = it }
        )

        // Section 3: Identity & Branding
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Business Profile & Invoice Branding",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; errorMsg = null },
            label = { Text("Business Name *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text("e.g. City Pharmacy, Tech Hub, Hassan Agro", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("business_name_input")
        )
        OutlinedTextField(
            value = tagline,
            onValueChange = { tagline = it },
            label = { Text("Tagline / Subtitle", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = currencySymbol,
                onValueChange = { currencySymbol = it.take(8) },
                label = { Text("Currency", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text("Rs. / $ / AED") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("business_currency_input")
            )
            OutlinedTextField(
                value = prefix,
                onValueChange = { prefix = it.take(6).uppercase() },
                label = { Text("Invoice Prefix", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = defaultTax,
                onValueChange = { defaultTax = it },
                label = { Text("Tax (%)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone / WhatsApp", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Shop / Warehouse Address", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxId,
            onValueChange = { taxId = it },
            label = { Text("Tax / Registration ID (optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = footer,
            onValueChange = { footer = it },
            label = { Text("Invoice Footer Note", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.fillMaxWidth()
        )

        // Section 4: Inventory Fields & Filter Controls
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Stock Fields & Filters",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        // Flat section: the toggle rows sit directly on the sheet, no
        // tinted group box (no box-in-box anywhere in the app).
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Track Expiry Dates", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Shows expiry pickers, alerts & Expiring/Expired filters",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = trackExpiry,
                        onCheckedChange = { trackExpiry = it },
                        modifier = Modifier.testTag("toggle_track_expiry")
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Track Batch / Serial Numbers", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Adds Batch, Lot, or IMEI/Serial tracking on stock & bills",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = trackBatch,
                        onCheckedChange = { trackBatch = it },
                        modifier = Modifier.testTag("toggle_track_batch")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = packSizeLabel,
                        onValueChange = { packSizeLabel = it },
                        label = { Text("Unit / Pack Label", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("e.g. Size, Weight, Model") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (trackBatch) {
                        OutlinedTextField(
                            value = batchFieldLabel,
                            onValueChange = { batchFieldLabel = it },
                            label = { Text("Batch Field Label", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            placeholder = { Text("e.g. Serial / IMEI") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
        }

        // Section 5: Fully Editable Categories & Payment Methods
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Custom Categories & Payment Methods",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        EditableTagListEditor(
            title = "Product Categories",
            placeholder = "Add product category...",
            items = productCategories,
            onItemsChange = { productCategories = it },
            testTagPrefix = "custom_product_categories"
        )
        EditableTagListEditor(
            title = "Expense Categories",
            placeholder = "Add expense category...",
            items = expenseCategories,
            onItemsChange = { expenseCategories = it },
            testTagPrefix = "custom_expense_categories"
        )
        EditableTagListEditor(
            title = "Payment Methods",
            placeholder = "Add payment method...",
            items = paymentMethods,
            onItemsChange = { paymentMethods = it },
            testTagPrefix = "custom_payment_methods"
        )

        // Section 6: Pricing Tiers (dynamic list, Round 18)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Pricing Tiers",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Add as many tiers as you need, rename them freely, and set each tier's step %. The first tier is the default POS tier. Deleting a tier moves its customers to the first tier and removes that tier's prices from products.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PricingTiersEditor(rows = tierRows)

        // Section 7: Saved Tax Presets (used in Stock Pricing Calculator & POS Checkout)
        var editingTaxIndex by remember { mutableIntStateOf(-1) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Saved Tax Presets",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Tap any saved tax preset below to edit it in-place, or add a new rate for Stock & POS.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            taxPresets.forEachIndexed { idx, preset ->
                val isEditing = editingTaxIndex == idx
                // Flat row on the sheet itself (no tinted row box): the
                // editing state shows as a border only.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (isEditing) Modifier.border(1.2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                            else Modifier
                        )
                        .clickable {
                            editingTaxIndex = idx
                            newTaxName = preset.name
                            newTaxRate = Formatters.formatDecimal(preset.rate)
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "${preset.name}: ${Formatters.formatDecimal(preset.rate)}%",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (isEditing) {
                                Text(
                                    text = "(Editing)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (taxPresets.size > 1) {
                            IconButton(
                                onClick = {
                                    taxPresets = taxPresets.filterIndexed { i, _ -> i != idx }
                                    if (editingTaxIndex == idx) {
                                        editingTaxIndex = -1
                                        newTaxName = ""
                                        newTaxRate = ""
                                    } else if (editingTaxIndex > idx) {
                                        editingTaxIndex -= 1
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove tax preset", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newTaxName,
                    onValueChange = { newTaxName = it },
                    label = { Text(if (editingTaxIndex >= 0) "Edit Tax Name" else "Tax Name", maxLines = 1) },
                    placeholder = { Text("e.g. GST") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = newTaxRate,
                    onValueChange = { newTaxRate = it },
                    label = { Text("Rate %", maxLines = 1) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.8f)
                )
                Button(
                    onClick = {
                        val rate = newTaxRate.toDoubleOrNull()
                        val cleanName = newTaxName.trim()
                        if (cleanName.isNotBlank() && rate != null && rate >= 0.0) {
                            if (editingTaxIndex in taxPresets.indices) {
                                taxPresets = taxPresets.toMutableList().apply {
                                    this[editingTaxIndex] = TaxPreset(cleanName, rate)
                                }
                                editingTaxIndex = -1
                            } else {
                                taxPresets = taxPresets + TaxPreset(cleanName, rate)
                            }
                            newTaxName = ""
                            newTaxRate = ""
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.height(50.dp)
                ) {
                    Text(if (editingTaxIndex >= 0) "Update" else "Add", maxLines = 1, softWrap = false)
                }
            }
            if (editingTaxIndex >= 0) {
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        editingTaxIndex = -1
                        newTaxName = ""
                        newTaxRate = ""
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Cancel edit", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Section 8: Default Owner Profit Margin & Tier Auto-Pricing Rules
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Default Profit Margin & Tier Auto-Pricing",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Pre-fills owner profit & suggested tier selling prices whenever you add new products. Each tier's step % is set in the Pricing Tiers list above.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pills and the Owner Margin field share one explicit height
            // (56.dp, the standard field height) so the whole row lines up
            // exactly - the chips' natural height is much shorter than a
            // labelled text field.
            AgriFilterChip(
                selected = defaultMarginMode == "PERCENT",
                onClick = { defaultMarginMode = "PERCENT" },
                label = "Percent %",
                modifier = Modifier.height(56.dp)
            )
            AgriFilterChip(
                selected = defaultMarginMode == "FLAT",
                onClick = { defaultMarginMode = "FLAT" },
                label = "Flat $currencySymbol",
                modifier = Modifier.height(56.dp)
            )
            OutlinedTextField(
                value = defaultOwnerMargin,
                onValueChange = { defaultOwnerMargin = it },
                label = { Text(if (defaultMarginMode == "FLAT") "Owner Profit" else "Owner Margin %", maxLines = 1) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f).height(56.dp)
            )
        }
        if (errorMsg != null) {
            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun QuickPricingMarginSettingsCard(
    business: BusinessEntity,
    onSaveRules: (PricingMarginRules, List<PricingTierDef>) -> Unit
) {
    val savedRules = remember(business.id, business.pricingRulesJson) { business.pricingRules() }
    val currency = business.resolvedCurrency()
    var expanded by remember(business.id) { mutableStateOf(false) }

    var marginMode by remember(business.id, business.pricingRulesJson) { mutableStateOf(savedRules.ownerMarginMode) }
    var ownerMargin by remember(business.id, business.pricingRulesJson) {
        mutableStateOf(Formatters.formatDecimal(savedRules.ownerMarginValue))
    }
    // The business's dynamic pricing tiers (Round 18), edited with
    // the same shared editor as the full Customize Business sheet.
    val tierRows = remember(business.id, business.pricingTiersJson) {
        tierRowsFrom(business.pricingTiers())
    }

    val previewTiers = tierRows.toTierDefs()
    val previewRules = PricingMarginRules(
        ownerMarginMode = marginMode,
        ownerMarginValue = ownerMargin.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
        distributorStep = previewTiers.firstOrNull { it.id == "DISTRIBUTOR" }?.stepPercent ?: 0.0,
        wholesalerStep = previewTiers.firstOrNull { it.id == "WHOLESALER" }?.stepPercent ?: 0.0,
        retailStep = previewTiers.firstOrNull { it.id == "RETAIL" }?.stepPercent ?: 0.0,
        mrpStep = previewTiers.firstOrNull { it.id == "MRP" }?.stepPercent ?: 0.0
    )

    Surface(shadowElevation = 1.5.dp, 
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("settings_pricing_margin_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Product Profit Margin & Auto-Pricing",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("Base: ${Formatters.formatDecimal(savedRules.ownerMarginValue)}${if (savedRules.ownerMarginMode == "FLAT") " $currency" else "%"}")
                                business.pricingTiers().forEach { tier ->
                                    append(" • ${tier.name} +${Formatters.formatDecimal(tier.stepPercent)}%")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = if (expanded) "Hide" else "Edit",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Applied automatically whenever you enter a Purchase Cost while creating products.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgriFilterChip(
                            selected = marginMode == "PERCENT",
                            onClick = { marginMode = "PERCENT" },
                            label = "Margin %"
                        )
                        AgriFilterChip(
                            selected = marginMode == "FLAT",
                            onClick = { marginMode = "FLAT" },
                            label = "Flat $currency"
                        )
                        OutlinedTextField(
                            value = ownerMargin,
                            onValueChange = { ownerMargin = it },
                            label = {
                                Text(
                                    if (marginMode == "FLAT") "Base Profit ($currency)" else "Profit Margin (%)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_quick_margin_input")
                        )
                    }
                    Text(
                        text = "Pricing Tiers",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Add, rename, reorder or delete tiers. The first tier is the default POS tier. Deleting a tier moves its customers to the first tier and removes that tier's prices from products.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PricingTiersEditor(rows = tierRows)

                    val sample = com.example.data.local.calculateSuggestedTierPricesDynamic(
                        purchasePrice = 1000.0,
                        taxRatePercent = 0.0,
                        taxIncludedInCost = true,
                        marginMode = previewRules.ownerMarginMode,
                        marginValue = previewRules.ownerMarginValue,
                        tiers = previewTiers
                    )
                    // Preview line: flat text on the card itself, no tinted
                    // inner box (no box-in-box anywhere in the app).
                    Text(
                        text = buildString {
                            append("Preview on Cost 1,000 → ")
                            append(
                                previewTiers.joinToString(" • ") { tier ->
                                    "${tier.name}: ${Formatters.formatWhole(sample.prices[tier.id] ?: 0.0)}"
                                }
                            )
                        },
                        style = MonoCodeSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(shape = RoundedCornerShape(12.dp),
                        onClick = {
                            onSaveRules(previewRules, previewTiers)
                            expanded = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_save_pricing_rules_btn")
                    ) {
                        Text("Save Profit Margin Defaults", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSalesTaxSettingsCard(
    business: BusinessEntity,
    autoIncludeTax: Boolean,
    onSaveTaxSettings: (Double, Boolean, List<TaxPreset>) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var defaultRateText by remember(business.id, business.defaultTaxRate) {
        mutableStateOf(Formatters.formatDecimal(business.defaultTaxRate))
    }
    var autoInclude by remember(business.id, autoIncludeTax) {
        mutableStateOf(autoIncludeTax)
    }
    var presets by remember(business.id, business.taxPresetsJson) {
        mutableStateOf(business.taxPresets())
    }
    var presetName by remember { mutableStateOf("") }
    var presetRate by remember { mutableStateOf("") }
    var editingPresetIdx by remember { mutableIntStateOf(-1) }

    val statusSummary = buildString {
        append("Default: ${Formatters.formatDecimal(business.defaultTaxRate)}%")
        append(" • ")
        append(if (autoIncludeTax) "Auto-included at Checkout" else "Optional at Checkout")
        append(" • ${presets.size} presets")
    }

    Surface(shadowElevation = 1.5.dp, 
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("settings_sales_tax_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Receipt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Sales Tax & GST Checkout Rules",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = if (expanded) "Hide" else "Edit",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Include Tax at Checkout", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "When ON, new POS bills automatically apply your default sales tax rate.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = autoInclude,
                            onCheckedChange = { autoInclude = it },
                            modifier = Modifier.testTag("settings_auto_include_tax_switch")
                        )
                    }

                    OutlinedTextField(
                        value = defaultRateText,
                        onValueChange = { defaultRateText = it },
                        label = { Text("Default Sales Tax / GST (%)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("e.g. 18") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_default_tax_rate_input")
                    )

                    Text(
                        text = "Tax Presets (tap any preset to edit)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEachIndexed { idx, preset ->
                            val isEditing = editingPresetIdx == idx
                            // Flat row on the card itself (no tinted row box):
                            // the editing state shows as a border only.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (isEditing) Modifier.border(1.2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                        else Modifier
                                    )
                                    .clickable {
                                        editingPresetIdx = idx
                                        presetName = preset.name
                                        presetRate = Formatters.formatDecimal(preset.rate)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                    Text(
                                        text = "${preset.name}: ${Formatters.formatDecimal(preset.rate)}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(shape = RoundedCornerShape(12.dp), 
                                            onClick = {
                                                defaultRateText = Formatters.formatDecimal(preset.rate)
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text("Use as Default", style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (presets.size > 1) {
                                            IconButton(
                                                onClick = {
                                                    presets = presets.filterIndexed { i, _ -> i != idx }
                                                    if (editingPresetIdx == idx) {
                                                        editingPresetIdx = -1
                                                        presetName = ""
                                                        presetRate = ""
                                                    } else if (editingPresetIdx > idx) {
                                                        editingPresetIdx -= 1
                                                    }
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Remove preset",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = presetName,
                                onValueChange = { presetName = it },
                                label = { Text(if (editingPresetIdx >= 0) "Edit Name" else "Tax Name", maxLines = 1) },
                                placeholder = { Text("e.g. GST") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.3f)
                            )
                            OutlinedTextField(
                                value = presetRate,
                                onValueChange = { presetRate = it },
                                label = { Text("Rate %", maxLines = 1) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(0.8f)
                            )
                            Button(
                                onClick = {
                                    val r = presetRate.toDoubleOrNull()
                                    val clean = presetName.trim()
                                    if (clean.isNotBlank() && r != null && r >= 0.0) {
                                        if (editingPresetIdx in presets.indices) {
                                            presets = presets.toMutableList().apply {
                                                this[editingPresetIdx] = TaxPreset(clean, r)
                                            }
                                            editingPresetIdx = -1
                                        } else {
                                            presets = presets + TaxPreset(clean, r)
                                        }
                                        presetName = ""
                                        presetRate = ""
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.height(50.dp)
                            ) {
                                Text(if (editingPresetIdx >= 0) "Update" else "Add", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val parsedRate = defaultRateText.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                            onSaveTaxSettings(parsedRate, autoInclude, presets)
                            expanded = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_save_tax_settings_btn")
                    ) {
                        Text("Save Sales Tax Settings", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}


