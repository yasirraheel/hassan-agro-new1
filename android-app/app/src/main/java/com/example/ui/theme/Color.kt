package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Mizan palette: the same locked brand colors as the Mizan app
// (green #04E762, gold #F5B700, blue #00A1E4, magenta #DC0073, lime #89FC00)
// with their allowed supporting shades. These constants are only fallbacks
// for the few call sites that import them directly; the live theme colors
// come from AppThemeOption in Theme.kt and can be overridden at runtime
// from Settings > Brand Colors, so nothing in the UI is stuck with a
// hardcoded color.
val AgriLeafPrimary = Color(0xFF038C3F)
val AgriLeafOnPrimary = Color(0xFFFFFFFF)
val AgriSproutContainer = Color(0xFFDFF7E8)
val AgriSproutOnContainer = Color(0xFF053523)

val HarvestAmberSecondary = Color(0xFFF5B700)
val HarvestAmberOnSecondary = Color(0xFF053523)
val PaleWheatContainer = Color(0xFFFDEFC3)
val PaleWheatOnContainer = Color(0xFF3A2A00)

val SlateTealTertiary = Color(0xFF00A1E4)
val SlateTealOnTertiary = Color(0xFFFFFFFF)
val SoftMistContainer = Color(0xFFD9F1FD)
val SoftMistOnContainer = Color(0xFF063A52)

val CrimsonError = Color(0xFFDC0073)
val CrimsonOnError = Color(0xFFFFFFFF)
val CrimsonErrorContainer = Color(0xFFFBDCEC)
val CrimsonOnErrorContainer = Color(0xFF5C0A30)

val BotanicalIvoryBackground = Color(0xFFF2FDF4)
val PureCardSurface = Color(0xFFFDFFFD)
val SoftLedgerSurfaceVariant = Color(0xFFEAFBF0)
val DeepForestInk = Color(0xFF053523)
val MutedFoliageInk = Color(0xFF47624F)
val HairlineBorder = Color(0xFFF7D774)
val SubtleOutline = Color(0xFF6FA287)

// Semantic business indicators
val HeroGradientStart = Color(0xFF053523)
val HeroGradientEnd = Color(0xFF038C3F)
val SafeStockGreen = Color(0xFF038C3F)
val SafeStockBg = Color(0xFFDFF7E8)
val ExpiringSoonAmber = Color(0xFF8A6100)
val ExpiringSoonBg = Color(0xFFFDEFC3)
val ExpiredCrimson = Color(0xFFB4005F)
val ExpiredBg = Color(0xFFFBDCEC)
val WhatsAppGreen = Color(0xFF1F8A4C)

// Printed-receipt paper look: a receipt preview is paper in both themes,
// so these stay fixed neutrals, named here instead of inline literals.
val ReceiptPaperBg = Color(0xFFFFFDF8)
val ReceiptInk = Color(0xFF1A1C1E)
val ReceiptMutedInk = Color(0xFF55595E)
val ReceiptBorder = Color(0xFFD5D7DB)

// Camera viewfinder backdrop while the preview warms up.
val ScannerBackdrop = Color(0xFF0D141F)
