package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AssignmentReturn
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AuthSession
import com.example.data.local.BusinessEntity
import com.example.data.local.ServerSyncConfig
import com.example.data.local.ThemeAppearanceMode
import com.example.ui.screens.SettingsTabKey
import com.example.viewmodel.SyncUiState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.sp

data class DrawerDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigationDrawerSheet(
    activeBusiness: BusinessEntity,
    businessCount: Int,
    authSession: AuthSession,
    appearanceMode: ThemeAppearanceMode,
    serverConfig: ServerSyncConfig,
    syncState: SyncUiState,
    pendingSyncCount: Int,
    destinations: List<DrawerDestinationItem>,
    currentRoute: String,
    canInventory: Boolean,
    canManageBusinesses: Boolean,
    canManageTeam: Boolean,
    canManageSettings: Boolean,
    pendingReturnCount: Int = 0,
    onAppearanceModeChange: (ThemeAppearanceMode) -> Unit,
    onNavigateRoute: (String) -> Unit,
    onOpenVendors: () -> Unit = {},
    onOpenStockReturns: () -> Unit = {},
    onOpenSettings: (SettingsTabKey) -> Unit,
    onOpenBusinessSwitcher: () -> Unit,
    onScanStockBarcode: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRestrictedStaff = !canManageBusinesses && !canManageTeam && !canManageSettings

    // Mizan drawer sheet: square corners, background color, 300 dp, so
    // the drawer reads as one piece with the top bar.
    ModalDrawerSheet(
        modifier = modifier
            .width(300.dp)
            .fillMaxHeight()
            .testTag("app_navigation_drawer"),
        drawerShape = RectangleShape,
        drawerContainerColor = MaterialTheme.colorScheme.background,
        drawerContentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            // Mizan drawer header: brand tile and app name, then the
            // business name and the signed-in user line.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BusinessLogoAvatar(
                        business = activeBusiness,
                        size = 46.dp,
                        shape = RoundedCornerShape(13.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Business Manager",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeBusiness.tagline.ifBlank { "Inventory \u2022 POS \u2022 Profit & Loss" },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = activeBusiness.name,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${authSession.userName.ifBlank { "Admin" }} \u2022 ${authSession.roleName.ifBlank { "Staff" }}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scrollable Navigation Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                DrawerSectionTitle(stringResource(R.string.drawer_section_workspace))

                destinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    MizanDrawerRow(
                        label = dest.label,
                        selected = selected,
                        onClick = { onNavigateRoute(dest.route) },
                        icon = {
                            Icon(
                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                contentDescription = dest.label,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        modifier = Modifier.testTag("drawer_nav_${dest.route}")
                    )
                }

                if (canInventory) {
                    MizanDrawerRow(
                        label = "Vendors & Accounts",
                        selected = false,
                        onClick = onOpenVendors,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = "Vendors & Accounts",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        modifier = Modifier.testTag("drawer_nav_vendors")
                    )
                    MizanDrawerRow(
                        label = "Stock Returns",
                        selected = false,
                        onClick = onOpenStockReturns,
                        icon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.AssignmentReturn,
                                contentDescription = "Stock Returns",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        badge = if (pendingReturnCount > 0) {
                            {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        text = "$pendingReturnCount",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.testTag("drawer_nav_stock_returns")
                    )
                }

                DrawerSectionTitle(stringResource(R.string.drawer_section_management))

                // Settings & Customization (or My Account & Sync for restricted staff)
                val settingsLabel = if (isRestrictedStaff) {
                    stringResource(R.string.drawer_my_account)
                } else {
                    stringResource(R.string.drawer_settings_customization)
                }
                MizanDrawerRow(
                    label = settingsLabel,
                    selected = false,
                    onClick = { onOpenSettings(SettingsTabKey.BUSINESSES) },
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = settingsLabel,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    modifier = Modifier.testTag("drawer_settings")
                )

                // Team & Roles shortcut (owners / managers only)
                if (canManageTeam) {
                    val teamLabel = stringResource(R.string.drawer_team_roles)
                    MizanDrawerRow(
                        label = teamLabel,
                        selected = false,
                        onClick = { onOpenSettings(SettingsTabKey.TEAM) },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.AdminPanelSettings,
                                contentDescription = teamLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        modifier = Modifier.testTag("drawer_team_roles")
                    )
                }

                // Server Sync settings shortcut (owners / settings managers)
                if (canManageSettings || canManageBusinesses) {
                    val syncSettingsLabel = stringResource(R.string.drawer_server_sync)
                    MizanDrawerRow(
                        label = syncSettingsLabel,
                        selected = false,
                        onClick = { onOpenSettings(SettingsTabKey.SYNC) },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.CloudSync,
                                contentDescription = syncSettingsLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        badge = if (pendingSyncCount > 0) {
                            {
                                DrawerCountBadge(text = "$pendingSyncCount")
                            }
                        } else null,
                        modifier = Modifier.testTag("drawer_server_sync")
                    )
                }

                // Switch / Add Business shortcut
                if (canManageBusinesses || businessCount > 1) {
                    val switchLabel = stringResource(R.string.drawer_switch_business)
                    MizanDrawerRow(
                        label = switchLabel,
                        selected = false,
                        onClick = onOpenBusinessSwitcher,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = switchLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        badge = {
                            DrawerCountBadge(text = "$businessCount")
                        },
                        modifier = Modifier.testTag("drawer_switch_business")
                    )
                }

                // Quick Stock Barcode Scanner
                if (canInventory) {
                    val scanLabel = stringResource(R.string.drawer_scan_barcode)
                    MizanDrawerRow(
                        label = scanLabel,
                        selected = false,
                        onClick = onScanStockBarcode,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = scanLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        modifier = Modifier.testTag("drawer_scan_barcode")
                    )
                }

                // Sync Now action
                val syncNowLabel = stringResource(R.string.drawer_sync_now)
                val syncStatusText = when {
                    syncState.isSyncing -> "Syncing..."
                    !serverConfig.isConfigured -> "Offline"
                    pendingSyncCount > 0 -> "$pendingSyncCount pending"
                    else -> "Synced"
                }
                MizanDrawerRow(
                    label = syncNowLabel,
                    selected = false,
                    onClick = onSyncNow,
                    icon = {
                        if (syncState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    !serverConfig.isConfigured -> Icons.Default.CloudOff
                                    pendingSyncCount > 0 -> Icons.Default.Sync
                                    else -> Icons.Default.CloudDone
                                },
                                contentDescription = syncNowLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    badge = {
                        Text(
                            text = syncStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pendingSyncCount > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    modifier = Modifier.testTag("drawer_sync_now")
                )
            }

            // Quick Appearance Mode Toggle + Pinned Sign Out
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "APPEARANCE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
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
                                Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            modifier = Modifier.testTag("drawer_appearance_${mode.name.lowercase()}")
                        ) {
                            Text(
                                text = if (mode == ThemeAppearanceMode.SYSTEM) "Auto" else mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            // Mizan sign out: plain row under a hairline, error colored.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            val signOutLabel = stringResource(R.string.drawer_sign_out)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = MaterialTheme.colorScheme.tertiaryContainer)
                    ) { onSignOut() }
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 15.dp)
                    .testTag("drawer_sign_out"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = signOutLabel,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = signOutLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DrawerSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 22.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
        maxLines = 1
    )
}

/** One drawer row, Mizan style: soft 12 dp corners, green fill when selected. */
@Composable
private fun MizanDrawerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) scheme.primary else scheme.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = scheme.tertiaryContainer)
            ) { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            badge()
        }
    }
}

@Composable
private fun DrawerCountBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
