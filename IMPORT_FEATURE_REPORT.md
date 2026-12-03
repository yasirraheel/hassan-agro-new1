# Hassan Agro Business Manager: CSV Purchase Imports + Three Fixes

Date: 2026-12-03. Pushed to github.com/yasirraheel/hassan-agro-new1, branch main, commit d54091160463d4a9857c83148b78d1f3ac6bbfdc (26 files, one snapshot commit). Production (ledger.hassanagro.com) was NOT touched. No data was imported anywhere; the system was built only, and verified against an isolated local database.

## 1. CSV purchase import with draft/approve flow (panel + Android app)

### How it works
1. Upload a CSV (columns: Product Name, Pack Size, Brand, Company, Batch, Quantity, Value, Policy, Vendor) in the admin panel (new "Purchase Imports" section) or in the app (Inventory screen, new IMPORTS tab, file picker).
2. The import creates a DRAFT only: one draft per vendor in the file (vendor matched by name, case-insensitive, per business, or auto-created with opening balance 0). While a draft exists: no expenses, no vendor balance change, no stock, no products.
3. In the draft (both panel and app) the admin can: edit any pending line (name, pack size, brand, company, batch, quantity, value, policy), add a line manually, delete a single line, delete the whole draft (confirm dialog; touches nothing else), approve one line, or approve all.
4. On each line approval, in one transaction: the product is created (sale tier prices 0) or, if a product with the same business + name + pack size + batch exists, its stock increases; an expense is created (title "Stock Purchase: {name}", category Stock Purchase, amount = line value, payment method "Vendor Account"); and the vendor payable increases by the line value through a STOCK_PURCHASE vendor transaction (signed_amount = -value, following the existing balance convention balance = opening_balance + SUM(signed_amount), so the payable shows as a negative balance due to the vendor). A duplicate guard on the vendor transaction reference (the import item id) makes re-approval impossible without double posting.
5. Draft status: DRAFT, then PARTIAL while some lines remain, COMPLETED when all lines are approved. Approved lines are locked (no edit or delete).
6. Cost per unit = Value / Quantity, stored as the product purchase cost. There is no sale price in the import. Pack size is stored in its own field and shown with the product name. Brand and Company are product fields. Policy is stored on the product (new products.policy column) for internal use only and was verified to never render in the web invoice view or in the app invoice PDF, billing screen or checkout sheet.

### Backend files
- database/migrations/2026_01_11_000000_create_purchase_imports_and_product_company_policy.php (new): products.company, products.policy; tables purchase_imports and purchase_import_items. All guarded by hasTable/hasColumn. The service also self-heals via ensureTablesExist(), mirroring VendorLedgerService.
- app/Services/PurchaseImportService.php (new): draft creation grouped by vendor, line add/update/delete (pending only), draft delete, approve item / approve all, status refresh, audit records.
- app/Http/Controllers/AdminController.php: imports list/upload/detail, line CRUD, approve endpoints, CSV parser (case-insensitive headers, aliases, strips commas and "Rs." from numbers); products form now persists company and policy.
- app/Http/Controllers/SyncController.php: push/pull for purchase_imports and purchase_import_items; products carry company/policy both ways.
- app/Services/BusinessResetService.php: reset now also clears the two new tables.
- routes/web.php: admin.imports routes.
- resources/views/admin/imports.blade.php (new), import_show.blade.php (new): upload card, status filter, draft list, draft detail with vendor balance, per-line Approve/Edit/Delete, add/edit line modal with live cost per unit, existing Mizan classes only.
- resources/views/admin/layout.blade.php: "Purchase Imports" sidebar link.
- resources/views/admin/products.blade.php: Company field, Policy field (labelled internal only), shown in the product meta line.

### Android files
- ui/screens/PurchaseImportsSection.kt (new): flat draft cards, draft detail, line editor with computed cost per unit, approve per item / approve all, delete line / delete draft with confirm.
- util/CsvPurchaseParser.kt (new): quote-aware CSV parser, same headers and aliases as the backend.
- data/local/Entities.kt: ProductEntity gains company/policy; new PurchaseImportEntity and PurchaseImportItemEntity with status enums.
- data/local/Daos.kt: PurchaseImportDao and PurchaseImportItemDao (same patterns as StockReturnDao).
- data/local/AppDatabase.kt: version 6 to 7, MIGRATION_6_7.
- data/remote/SyncModels.kt: ProductDto gains company/policy; PurchaseImportDto and PurchaseImportItemDto matching the backend field names exactly (including approvedAtMillis).
- data/repository/HassanAgroRepository.kt: draft creation from CSV rows (vendor resolve/auto-create), approve item mirroring the stock return approval transaction, approve all, line add/update/delete, draft delete, sync push/pull.
- viewmodel/AppViewModel.kt: import and draft actions with actor tracking and auto-sync.
- ui/screens/InventoryScreen.kt: IMPORTS sub-tab with pending count, CSV picker FAB, Company and Policy fields in the product editor (policy helper text states it never prints on customer invoices).
- ui/HassanAgroApp.kt: wires the new flows and callbacks into InventoryScreen.

## 2. Vendor delete in the Android app: already existed, no code needed

The app already has full vendor delete: VendorsAndReturnsSection.kt shows a Delete icon on the vendor card opening AppConfirmDeleteDialog, wired through HassanAgroApp.kt to AppViewModel.deleteVendor, the repository soft delete with actor tracking, and sync (the backend records the DELETE audit). Nothing was changed. If the delete option is not visible, the installed APK predates that feature; a rebuild from the current code will show it.

## 3. Settings & Customization navigation bug: root cause and fix

Investigation findings (all read from the code, not guessed):
- The bottom bar mapping is data-driven from AllTopLevelDestinations and is correct; the NavHost destinations are correct (EXPENSES composes ExpensesScreen, REPORTS composes ReportsScreen; no copy-paste error); there is a single MainActivity, no deep links, and no guard or redirect to Settings anywhere (every openSettings call site is an explicit click handler). ReportsScreen contains no navigation or Settings reference at all.
- The one structural defect: Settings is the only destination pushed with a bare navigate(SETTINGS) { launchSingleTop = true } (openSettings), while every bottom-bar switch uses navigateTopLevel with popUpTo(startDestination) { saveState = true } + launchSingleTop + restoreState = true (Navigation Compose 2.8.9). With the foreign Settings entry sitting on top of the stack, that save/restore recipe never finishes the Settings entry: the tap is swallowed and the saved Settings state keeps being restored. That is exactly the reported behaviour: tapping Reports lands back on Settings & Customization, the previous screen never dies, and Expenses happened to work once.

Fix (ui/HassanAgroApp.kt, navigateTopLevel): when the current route is SETTINGS, popBackStack() first, which finishes Settings and discards it without saving state, then run the standard top-level recipe on a clean stack, the same configuration that already works between all other main screens.

Also in ui/screens/SettingsScreen.kt: the back arrow at the top of Settings & Customization is removed (header IconButton and its ArrowBack import deleted; title padding aligned to 16.dp). The system back gesture/button still works via the existing BackHandler.

## 4. Double tax bug: root cause, single rule, worked example

The two tax paths found in the code:
- Path A (stock add, app): the product editor's "Smart Cost, Tax & Margin Calculator" offered a "Purchase Tax Preset" chip row fed by the Tax Settings presets, plus "Tax Excluded (+X%)" / "Already Included" chips. calculateSuggestedTierPrices (data/local/BusinessCustomization.kt) computes landed cost = cost x (1 + tax%) when tax is marked not included, and builds all four tier prices on the inflated landed cost. Those prices are saved on the product. Products store no tax rate themselves.
- Path B (POS): BillingDraftState (AppViewModel) computes taxAmount = (subtotal - discount) x taxRatePercent and grandTotal = taxableBase + taxAmount. The draft auto-enables tax from Tax Settings. Because the subtotal is built from tier prices that may already contain the same tax from Path A, the tax was charged twice, compounded.

Intended design, from the code itself: the Tax Settings card labels the presets "Auto-included at Checkout / Optional at Checkout", so the presets are a checkout feature. Every other price-building call site already used zero tax: the Settings pricing preview, AppViewModel.saveProduct, and the admin panel's tier computation. The CSV import approval also applies no tax.

Single rule implemented: tax is applied exactly once, at POS/invoice time, driven by Tax Settings. Stock-add price building never includes a tax layer. Changes are all in ui/screens/InventoryScreen.kt: the Purchase Tax Preset chip row and the Tax Excluded/Included chip row are removed, the calculator is retitled "Smart Cost & Margin Calculator", and the suggestion call now always passes taxRatePercent = 0.0 with taxIncludedInCost = true (with an explanatory comment). calculateSuggestedTierPrices itself is unchanged. Historical invoices and purchases are untouched; the fix is calculation-forward only.

Worked example (code defaults: owner margin 5 percent, retail step 12 percent, tax 18 percent), product cost 1,000:
- Old: stock add with Tax Excluded at 18 percent gave landed cost 1,180, floor 1,239, retail price 1,387.68. POS then added 18 percent of 1,387.68 = 249.78, so the customer paid 1,637.46. Tax was charged twice, and 211.68 of the shelf price itself was tax-driven.
- New: stock add gives landed cost 1,000, floor 1,050, retail price 1,176.00. POS tax 18 percent = 211.68, grand total 1,387.68. The tax of 211.68 is applied exactly once.

## 5. App-wide de-nesting (no box inside a box)

Every screen and shared component was audited for Card-in-Card, tinted inner strips, and state layers that add an inner background or border. State is now shown by border color, badge or text color only.

Flattened:
- ui/screens/BillingScreen.kt, PosProductTile (the reported POS case): the in-cart translucent fill (primaryContainer at 35 percent over the surface) plus shadow, which rendered as a square inner rectangle inside the card, is gone. The tile is one flat opaque card; in-cart shows as a 1.5.dp primary border plus the existing count badge; the "48 left" stock pill is now plain bold colored text.
- ui/screens/InventoryScreen.kt: PRODUCTS tab cards (inner tier pill surfaces and stock pill flattened during the import work); the product editor landed-cost tinted strip is now flat text lines.
- ui/screens/VendorsAndReturnsSection.kt: VendorAccountCard pending-return tinted strip is now a flat icon and text row; StockReturnCard return-breakdown tinted strip is now flat rows on the card.
- ui/screens/PosCheckoutSheet.kt: the three payment status banners (Change to Return, Remaining Credit, Paid in Full) are now flat colored text rows.
- ui/screens/CustomersTabContent.kt: CustomerDirectoryCard Udhaar Due / Clear tinted mini box is now flat colored text.
- ui/components/CommonComponents.kt: EditableTagListEditor tinted container is now a plain column (the tag chips inside are small controls and stay).
- ui/screens/SettingsScreen.kt: pricing rules preview strip, preset-apply banner, Stock Fields & Filters group box, and both tax preset row lists (rows are flat now; the editing state is a border only).
- ui/screens/PurchaseImportsSection.kt (new): designed flat from the start, divider-separated rows in one card.

Left as-is, deliberately, with reasons: small one-line badges and pills (status badges, count badges, expiry badge, performed-by pill, sync badge, role and permission chips) because Asif's rule allows state by badge; icon tiles and avatars (quick action icon tile, logo avatars); the 4.dp KPI accent ribbon inside dashboard and reports KPI cards (a thin bar, not a container); selectable list rows that are direct children of bottom sheets and dialogs (business switcher rows, vendor picker rows, customer picker rows, held cart rows); chart areas (weekly bar chart canvas, legend dots) and the receipt paper preview, which are structural, not visual boxes.

## Verification performed
- Backend, isolated local copy (production untouched): composer install with the workspace PHP 8.3.13, SQLite database, all migrations ran including the new one. A verification script using the real AdminController CSV parser and the real PurchaseImportService ran 44 checks against the real sample CSV (four-brothers-invoice-2026-11-28.csv): all 44 passed. Draft created (1 draft, 8 items, DRAFT), zero expenses, zero vendor transactions, zero products while draft; Safner cost per unit 855; approving Safner created the product (stock 24 at 855, policy and pack size stored), exactly 1 expense of 20,520 and 1 vendor transaction signed -20,520, balance -20,520, draft PARTIAL; re-approval refused with no duplicates; manual line add and edit worked (cost per unit recomputed); deleting a pending line touched no expenses; approve-all completed the draft (COMPLETED, total expenses 219,180, balance -219,180, 8 products); re-importing Safner restocked the same product (24 + 24 = 48, no duplicate); deleting a fresh draft changed no expenses or balance and created no product.
- Admin panel in a real browser (Playwright/Chromium): login, imports list and draft detail render in the Mizan shell, sidebar shows Purchase Imports, no horizontal overflow at 1366 px or 390 px.
- PHP syntax: php -l passes on all 6 changed PHP files.
- Android: static audit only (no Android SDK on this machine, so nothing was compiled). DTO field names checked against the backend sync contract field by field; policy confirmed absent from all invoice rendering code; brace balance checked on every edited Kotlin file; the navigation fix and the removed Settings back arrow confirmed in place; no leftover references to the removed tax state.

## What Asif must do
1. Pull the repo (commit d5409116) on the server and locally.
2. Run php artisan migrate on the server (the new migration adds the tables and columns; the import service also self-creates the tables on first use as a safety net, same pattern as the vendor ledger).
3. Deploy the backend as usual, then rebuild the Android app in Android Studio and install the new APK (this also brings the already-existing vendor delete button if the current installed APK predates it).
4. Test the flow with the sample CSV in import-samples/ before using real supplier files.

---

## Round 2 (2026-12-03): parser hardening, Import CSV shortcuts, custom file picker

Pushed after Asif's first live upload failed with "No valid rows found... 1 row(s) skipped": his file's structure was misread by the comma-only parser. Production was not touched; all verification ran on the isolated local copy.

### CSV parser hardening (panel + app)
- Delimiter auto-detection: the header line is scored against comma, semicolon and tab (known-column matches first, field count breaks ties), and the whole file is parsed with the winner. Semicolon files exported by Excel in many locales no longer collapse into one field per line.
- A UTF-8 BOM is stripped before header matching, and UTF-16 files (FF FE = LE, FE FF = BE byte order marks) are converted to UTF-8 before parsing.
- Header matching now uses a squashed form: parenthetical notes are dropped and every non-alphanumeric character is removed, so "Product_Name", "Qty.", "Qty (pcs)" and "Value (Rs.)" all match. The known-column set also gained Item Name, Lot and Total aliases.
- Better errors: when no product column can be recognized, the panel returns "The column headers in this CSV were not recognized..." listing the expected headers, instead of the misleading "No valid rows found" message. Skipped-row counts remain exact (rows with an empty product name or a quantity of zero).
- Android parity: CsvPurchaseParser got the same delimiter detection and squashed header matching, and the repository CSV reader now decodes by byte order mark (UTF-16LE/BE converted, UTF-8 BOM skipped) instead of always assuming UTF-8.

### Import CSV shortcuts
- Admin panel: the Inventory & Stock (Products) toolbar now has an "Import CSV" button between Export CSV and + Add Product, linking to the Purchase Imports page (route admin.imports), using the existing btn class only.
- Android: the Inventory Products tab has an "Import CSV" OutlinedButton (UploadFile icon, testTag inventory_import_csv_button) under the search/Scan row; tapping it switches to the Imports tab.

### Custom file picker (admin panel)
- The shared layout now enhances native file inputs exactly like the custom dropdowns and calendar: the real input stays in its form, hidden (.fp-native), with its name, accept filter, required flag and the form's multipart encoding unchanged, so it submits exactly as before. A Mizan styled "Choose File" button (input border, radius and focus ring from the palette) plus a name label are shown instead; the label reads "No file chosen" or the selected file's name (or "N files selected").
- This covers the Purchase Imports upload form and, by the same global pattern, the four vendor proof uploads.
- The shared required-control plumbing (submit and invalid handlers, bmRevealControl) now includes .fp-native/.fp-wrap/.fp-btn: submitting with no file chosen scrolls to the picker, focuses it and opens the file chooser instead of failing silently. Form resets re-sync the label. Without JavaScript the input is never hidden, so the form still works natively.

### Verification (round 2)
- Parser test (isolated local backend, real controller parser + real PurchaseImportService): 24 of 24 checks passed. The comma, semicolon, tab, UTF-8 BOM, UTF-16LE, UTF-16BE and header-variant versions of the Four Brothers sample all parse into the identical 8 rows; the unknown-headers file is flagged headers_recognized=false; a missing file returns ok=false; the semicolon file end-to-end creates 1 draft with 8 items and 0 skipped, and approve-all posts expenses totalling exactly Rs. 282,180 with 8 products created; a mixed file with one quantity-zero row reports exactly 1 skipped.
- Browser test (Playwright/Chromium against the locally served panel): 22 of 22 checks passed. Products page Import CSV button present, links to and navigates to Purchase Imports; on the imports page the native file input is hidden, the custom button and "No file chosen" label render; an empty submit opens the file chooser through the picker and stays on the page; setting the semicolon CSV shows its file name in the picker and a real upload creates the 8-line draft; the unknown-headers upload shows the new headers error and not the old message; no horizontal overflow on either page at 1366 px or 390 px.
- php -l passes on AdminController.php and both edited Blade views. Android changes are static audit only (no Android SDK on this machine): brace balance verified on all three edited Kotlin files, the icons-extended dependency (already in the build) provides UploadFile, and the button sits inside the Products tab branch wired to the existing IMPORTS tab state.

### What Asif must do (round 2)
1. Pull and deploy the backend as usual (no new migration this round).
2. Rebuild the Android app in Android Studio for the Import CSV button and parser fixes.
3. Re-upload the CSV that failed; if it still fails, send the exact file so its structure can be inspected.

## Round 3 (2026-12-03): short button labels, auth screens trimmed, crest on auth screens

Labels-only pass across the app and the admin panel, at Asif's request: buttons carried long, wordy text (his example: the POS checkout button "Complete Sale & Generate Receipt"). No behavior, navigation or layout structure changed anywhere; the app Settings screens were left completely untouched because Asif had just confirmed them good. Production was not touched.

### Auth (app LoginScreen + panel login page)
- App sign-in subheading: "Sign in with your Admin or Staff account to access your business." -> "Sign in with your Admin or Staff account."
- App create subheading: "Create your business workspace with your own theme colors & categories." -> "Create your business workspace."
- App main button: "Sign In to Business Manager" -> "Sign In"
- App main button: "Create Business & Sign In" -> "Create Business"
- OTP button: "Verify & Sign In" -> "Verify"; "Verify & Activate Business" -> "Verify"
- OTP link button: "Verified manually by Admin? Sign In Now" -> "Sign In Now"
- Panel login button: "Sign In to Admin Panel" -> "Sign In"
- Panel login subheading: "Sign in to manage businesses, themes, custom categories, roles, staff accounts, inventory, and sales." -> "Sign in to manage businesses, inventory and sales."
- Kept as branding: the "Business Manager" app heading and the panel's "Business Manager Admin" heading (the product name, not a label).

### Auth crest (separate from labels)
- The generic briefcase icon (Icons.Default.BusinessCenter in a colored box) at the top of the app sign-in / create-business screens is replaced by the app's own crest artwork, the same drawable the splash screen uses (R.drawable.img_hassan_agro_crest_1795112944140), shown at 72dp, centered at the top, clipped to a circle with the same thin outline border the splash uses. Both auth screens share this one header, so both get the crest. The now-unused BusinessCenter import was removed.

### App labels, before -> after
POS / Checkout (PosCheckoutSheet, AppDialogsAndMedia):
- "Complete Sale & Generate Receipt" -> "Complete Sale"
- "Send Image on WhatsApp" / "Send PDF on WhatsApp" -> "Send on WhatsApp" (the icon still shows image vs PDF)
- "Switch back to Walk-in Customer" -> "Switch to Walk-in"
- "Tap to attach bank transfer slip, receipt, or reference photo" -> "Tap to attach proof photo"

Billing (BillingScreen):
- "Open Stock & Add Products" (empty-state action) -> "Add Products"
- "Open POS Counter" (empty-state action) -> "Open POS"

Dashboard (DashboardScreen):
- "View Payment Proof Photo" -> "View Proof"
- "Scan First Product" (empty-state action) -> "Scan Product"
- "Manage Vendors >" -> "Manage Vendors"

Customers (CustomersTabContent):
- "Add First Customer" (empty-state action) -> "Add Customer"

Inventory / Products editor (InventoryScreen):
- "Save to Inventory" -> "Save Product"
- Delete-product dialog confirm: "Delete Product" -> "Delete" (the dialog title already says "Delete Product?" and names the product)

Vendors & Returns (VendorsAndReturnsSection):
- "Create Vendor Account" (submit button) -> "Add Vendor"
- "Add Vendor Account" (empty-state action) -> "Add Vendor"
- "Add Payment / Top-Up With Proof" -> "Add Payment"
- "Submit Stock Return" -> "Submit Return"
- "Confirm Approval (Rs ...)" -> "Confirm Approval" (the exact refund amount stays printed large inside the same dialog)
- Delete-vendor dialog confirm: "Delete Vendor" -> "Delete" (dialog title: "Delete Vendor?")

Expenses (ExpensesScreen):
- Delete-expense dialog confirm: "Delete Expense" -> "Delete" (dialog title: "Delete Expense?")

Purchase Imports (PurchaseImportsSection):
- Delete-draft dialog confirm: "Delete Draft" -> "Delete" (dialog title: "Delete Purchase Draft?")
- Delete-item dialog confirm: "Delete Item" -> "Delete" (dialog title: "Delete Item?")

Reports (ReportsScreen):
- "Share Monthly Financial Report (PDF)" -> "Share Report PDF"

Team (TeamManagementSection):
- "Create Member Login" -> "Create Login"

### Panel labels, before -> after
- Imports: "Upload & Create Draft" -> "Upload CSV"
- Vendors: "+ Create Vendor Account" -> "+ Add Vendor" (the body text that points at the button was updated to match; modal titles unchanged)
- Vendors: "Submit Return (Pending Approval)" -> "Submit Return"
- Vendors: "Return Stock to Supplier" (toolbar button) -> "Return Stock" (the modal title keeps the full wording)
- Businesses: "Customize / Edit" -> "Edit"
- Businesses: "Restore Full Business" -> "Restore Business" (the confirm dialog's button text was updated to match; its title "Restore Full Business Backup" kept)
- Settings (Mobile App Security): "Add Package & Generate Key" -> "Add Package"

### Deliberately kept long, with reasons
- App restock confirm "Add Stock (Rs ...)": the amount on the confirm button is the financial check before posting; the dialog is a stock purchase.
- App and panel "Approve All (N pending)": the pending count is live information, not wording; the count is the point of the button.
- POS return confirm "Return & Restock": a financial reversal; the confirm names both effects (sale reversed and stock restored).
- Panel import page "Delete Draft" button: a standalone destructive button with no dialog title above it, so it names its object; the in-dialog confirms were shortened to "Delete".
- Panel settings save buttons ("Save Security Mode", "Save Cert Lock", "Save Admin Credentials", "Save SMTP & OTP Settings"): several different settings cards share one long page, so each save button must name its own card; a bare "Save" would be ambiguous.
- Dialog and screen titles generally (for example "Create Vendor Account", "Collect Credit Payment", "Export Monthly Report & Data"): titles are not button labels and were left alone in this pass.

### Verification (round 3)
- Grep audit: none of the old long labels remain in app or panel code; the only remaining matches are dialog titles intentionally kept ("Create Vendor Account" dialog title, "Restore Full Business Backup" confirm title).
- Brace balance verified on all 12 edited Kotlin files. php -l passes on all 5 edited Blade views.
- Panel login page rendered in Playwright/Chromium at 1366px and 390px: button reads "Sign In", subheading shortened, no horizontal overflow. The other edited panel pages only had text shortened (never lengthened), so they cannot gain overflow from this round; the full panel could not be served locally in this round (no vendor/ install on this machine).
- Android is static audit only (no Android SDK on this machine); Asif's Android Studio build is the runtime check.

### What Asif must do (round 3)
1. Pull and deploy the backend as usual (no new migration this round).
2. Rebuild the Android app in Android Studio to see the short labels and the crest on the sign-in screens.

## Round 4: Reset Business crash fix (infinite-height scrollable)

### The crash
Rebuilding the app and running Settings -> Soft Reset Business crashed instantly with:
"IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints" inside a Dialog.

### Root cause (one culprit)
`BusinessSoftResetCautionDialog` in SettingsScreen.kt is hosted by `FormScreenDialog`, which is a full-screen Dialog whose Scaffold content is ALREADY a `Column(Modifier.verticalScroll(...))` (CommonComponents.kt). The reset dialog's own content added a SECOND `Column(Modifier.verticalScroll(...))` inside it. A nested vertical scrollable is measured with infinite max height by its scrolling parent, which Compose forbids, so the dialog crashed the moment it opened. This matches the stack trace exactly: Dialog -> Scaffold -> scroll Column -> inner scrollable measured with infinity.

### The fix
SettingsScreen.kt, `BusinessSoftResetCautionDialog`: removed `.verticalScroll(rememberScrollState())` from the inner content Column. Nothing else changed: the Column keeps its `fillMaxWidth`, `padding(16.dp)` and `spacedBy(12.dp)`, and scrolling is now handled solely by the FormScreenDialog host, so the dialog looks and behaves exactly as before, it just no longer crashes.

### App-wide audit for the same pattern (all clear)
Every `verticalScroll`, `LazyColumn` and `LazyVerticalGrid` in the app was mapped to its enclosing composable and host:
- Remaining verticalScroll sites (6): the FormScreenDialog host itself (the one intended dialog scroll), the navigation drawer column, the InvoiceShareDialog text column, CloudSyncTab, the dashboard sale-detail dialog column, and the login form column. None of them contains a lazy list or another scrollable.
- Every lazy list is either at a bounded screen/tab root (Dashboard, Reports, Expenses, Inventory products/vendors/returns/imports tabs, Billing invoices, Customers, Team section), given `Modifier.weight(1f)` (POS product grid), or given an explicit bounded height inside dialogs/pickers: vendor picker 260.dp, stock-return product picker 250.dp, POS customer picker heightIn max 360.dp. None sits inside a verticalScroll parent or inside another lazy list's item.
- No `wrapContentSize(unbounded = true)` or custom infinite-constraint layout exists anywhere in the app source.
- Recently changed code checked specifically: InventoryScreen (Import CSV button row is a plain Row; IMPORTS tab list is a bounded tab-root LazyColumn), PurchaseImportsSection (detail dialog uses FormScreenDialog with plain Column content and a forEach, no nested scrollable), and all Round 1 to 3 edited screens.

### Verification (round 4)
- Static audit only (no Android SDK on this machine): full-source grep of scrollable containers after the fix shows no verticalScroll parent with a LazyColumn/LazyVerticalGrid descendant, and no remaining nested verticalScroll inside any FormScreenDialog content.
- Brace and parenthesis balance on the edited SettingsScreen.kt: balanced.
- Asif's Android Studio rebuild is the runtime check: open Settings -> Soft Reset Business for Hassan Agro; the caution dialog should open and scroll normally.

### What Asif must do (round 4)
See the consolidated list at the end of this report (the round grew after this section was written: it now includes backend changes and one new migration).

## Round 4 (continued): de-nesting re-audit

Asif found the Settings business name row still rendered as a box inside a box, so the whole app was re-audited for the same pattern (a tappable/editable row, header or group box rendered as a nested card inside another card). A script scan for Surface/Card inside Surface/Card plus manual review found the following genuine instances, all flattened. Badges, chips and pills, avatar and icon tiles, selector fields, chart and receipt elements are single-purpose controls, not rows inside cards, and were deliberately kept, as in Round 5.

- SettingsScreen.kt, Accessible Businesses rows (the spot Asif named): the per-business Surface card became a plain row on the settings list (avatar, name, sub-line, active check, pencil and delete buttons unchanged), with a hairline divider after each row.
- VendorsAndReturnsSection.kt, vendor card action row: see the separate section below.
- VendorsAndReturnsSection.kt, VendorEditorDialog "Opening Account Balance" group box: tinted Surface replaced with a flat column under a divider.
- VendorsAndReturnsSection.kt, VendorPurchaseSettlementBox: tinted Surface root replaced with a flat column with a divider.
- VendorsAndReturnsSection.kt, vendor ledger detail: "Pending Stock Return Approval" tinted warning Surface and "Opening Balance Base Entry" Surface replaced with flat rows (warning colors stay on icon and text).
- VendorsAndReturnsSection.kt, StockReturnEditorDialog "Return Value Breakdown": tinted Surface replaced with a flat column between dividers.
- InventoryScreen.kt, ProductEditorDialog "Smart Cost & Margin Calculator": tinted Surface replaced with a flat column between dividers. Contents unchanged.
- PosCheckoutSheet.kt, "Apply Sales Tax / GST" section: tinted Surface replaced with a flat column; switch, preset chips and fields unchanged. The following "Payment Method" section card was deliberately kept: it is a standard single-level surface card on the sheet, consistent with Round 5.
- ReportsScreen.kt: "Focused Month Callout Strip" became a flat row under a divider inside the chart card; "Transactions by Admin / Staff" per-person tinted rows became flat rows with hairline dividers; the Export CSV row became a flat column with a divider.
- TeamManagementSection.kt, role "Included Access" info box in the user editor: tinted Surface replaced with a plain column of the same texts.

## Round 4 (continued): vendor card action row

From Asif's screenshot, the Vendors tab vendor card squeezed the "0 ledger entries" text, the Add Funds and Ledger buttons and a bare pencil icon into one cramped line. Fixed in VendorsAndReturnsSection.kt (VendorAccountCard): the entries count moved to its own line, and the actions sit on their own right-aligned row below it (Add Funds and Ledger as outlined buttons with non-wrapping labels, edit and delete icon buttons kept). Nothing else on the card changed.

## Round 4 (continued): Requirement A, panel import drafts now reach the app

Problem: drafts created in the admin panel never appeared in the app's IMPORTS tab.

Investigation: the whole path was traced and exercised on an isolated rig (panel draft created through PurchaseImportService, then the real SyncController pull run the way the app calls it, then the app's DTO/DAO/tab query logic checked step by step). The normal path was already correct: a fresh pull returns panel drafts and their items, and the app stores and lists them.

Root cause: the incremental sync watermark. The pull filtered purchase_imports and purchase_import_items by server_modified_at_ms >= the app's stored lastSyncTimestamp. If that watermark ever gets ahead of a panel draft's timestamp (clock skew between devices, or a watermark advanced by a call that does not apply pull data), the draft is skipped by that pull and by every later pull, forever, while everything else keeps syncing normally. Proven on the rig: with a watermark 60 seconds in the future, the panel draft was missed completely.

Fix (SyncController pull): purchase_imports and purchase_import_items are no longer watermark-filtered. They are two small draft tables; the full set for the user's businesses is returned on every pull and the app upserts by id, so this is cheap and idempotent. All other tables keep the incremental watermark. After the fix the poisoned-watermark rig test passes (the draft is returned despite the future watermark), and the normal-path pull test still passes (one older check in that test, "incremental pull does not resend the first draft", no longer applies by design: imports are now always resent in full).

Honest limitation: the exact live trigger on the production server could not be observed from here (no SSH); the root cause is proven on the rig and the fix removes the fragile link entirely, whichever way the watermark got ahead.

## Round 4 (continued): Requirement B, vendor delete asks what happens to the data

Both the app and the admin panel now ask at delete time. Nothing is ever hard-deleted; everything stays a soft delete with actor tracking.

App (Vendors tab): tapping delete opens a choice dialog with the vendor name, an outstanding-balance warning when the balance is not zero ("Payable outstanding to this vendor: Rs. X" or "Advance held with this vendor: Rs. X"), and three options: "Delete Vendor Only" (the safe default), "Delete Vendor & Products" (error-colored), and Cancel.

Panel (Vendors page): the Delete button now opens a dedicated delete modal with the same choice, the same balance warning (from the live balance), and the same two submit options plus Cancel.

What each option does:

| | Vendor only | Vendor & products |
|---|---|---|
| Vendor row | Soft-deleted (recycle bin, actor stamped) | Soft-deleted |
| Products linked to the vendor | Stay in inventory, untouched; they keep the recorded vendor name as history | Soft-deleted too (app: ProductDao.softDeleteByVendor; panel: products with that vendor_id, actor stamped, sync timestamps updated so the app receives the deletes) |
| Stock of those products | Unchanged | Leaves the active inventory with the products (soft delete, restorable) |
| Expenses | Untouched | Untouched |
| Vendor ledger / transactions | Untouched, full history stays | Untouched, full history stays |
| Past invoices | Untouched | Untouched |

## Round 4 (continued): Stock screen sub-tab pills

The unselected sub-tab pills on the Stock screen read as floating text: their fill was surfaceVariant at 60 percent alpha, nearly invisible on the page background, and the labels (with counts, e.g. "Products (63)") truncated in the equal-width quarters.

Fix (InventoryScreen.kt sub-tab row; this custom pill row exists only here - other screens use Material segmented controls, which already have proper fills and borders): unselected pills now sit on the solid surface color with a defined 1.dp outline border, visible in light and dark themes and on the EMERALD preset; the selected pill keeps the filled primary treatment; Returns/Imports with pending work keep the warning fill, now with a warning border so they also read as pills. Labels are the plain tab names (Products, Vendors, Returns, Imports) with tighter spacing, so all four fit fully with no truncation and no horizontal scrolling; the counts themselves are visible inside each tab.

## Round 4 (continued): MAJOR, imported items are draft products in Products/Stock

This supersedes the earlier "drafts only in Imports" presentation. The Imports view (panel page and app IMPORTS tab) remains for uploading and history; day-to-day draft handling now happens in the Products list itself.

### How draft products are represented
- A flag, not a separate table: `products.is_draft` (backend, new migration 2026_01_12_000000_add_is_draft_to_products, also self-healed by PurchaseImportService::ensureTablesExist) and `ProductEntity.isDraft` in the app (Room v7 to v8, MIGRATION_7_8). The link between a line and its draft product is the existing `purchase_import_items.product_id` column, now set at import time instead of only at approval.
- On import (panel service, app repository - mirrored logic), every line materializes a draft product carrying the CSV values, UNLESS an active product already matches (below).
- Draft products appear in the main Products/Stock list on both sides with a "Draft" badge (panel: amber badge next to the name; app: warning-colored Draft chip on the product card). In the app list they keep the normal edit (tap) and delete affordances.
- Drafts are NOT sellable: the app POS product list filters drafts out (BillingScreen), and a draft's stock only becomes available when the line completes.

### CSV to form field mapping (what the Add/Edit Product form shows pre-filled)
The draft product IS the product row, so the existing form opens with these values already in place, exactly as a manually added product's would be: product name (with pack size in the name as imported, and the pack size field itself), brand, company, batch, quantity (as the stock figure), and cost per unit = Value / Quantity (as the purchase/cost price). Policy is stored on the product as internal info, as before, and never appears on customer invoices. Every other field (prices, expiry, barcode, category, thresholds) sits at the same empty/default state as a normal Add Product, for the admin to fill. The form itself was not restructured: no field added, removed or moved, and its pricing/margin calculator and tax behavior are untouched (the editor builds its save entity with copy() from the existing product, so the draft flag flows through the save unchanged until completion flips it).

### Completion and the single-posting guard
- Saving the form for a draft product completes the line: panel AdminController@updateProduct detects the product was a draft and calls PurchaseImportService::finalizeDraftProduct; the app AppViewModel.saveProduct detects isDraft and calls repository.approvePurchaseImportItem for the linked pending line. Both funnel into the SAME approval code path as the Imports view's Approve action.
- Approval with a linked draft activates that product (is_draft off) WITHOUT adding stock again: the stock figure already carries the line quantity or the admin's form edit. It then posts the "Stock Purchase" expense for the item value and the STOCK_PURCHASE vendor transaction (signed -value, payable grows) exactly as before.
- Exactly once is guaranteed three ways: the item must be PENDING to approve (a second attempt is rejected), the vendor transaction is guarded by its reference id (the item id), and approving from one entry point marks the item APPROVED so the other entry point sees nothing left to post.
- Deleting a draft posts nothing, from either side and either list: deleting an import line (or a whole draft) voids its draft product; deleting a draft product from the Products list voids its pending import line(s). Both directions are implemented in the backend service and mirrored in the app repository.

### The active-match case
If a line matches an existing ACTIVE product (same business + name + pack size + batch, the existing approval match rule), NO draft product is created and the line carries no product link. It shows in the Imports view only until approved, and approval restocks the existing product exactly as it always did. There is never a duplicate product for an already-active item.

### Panel specifics
- Products page: the existing query already lists all non-deleted products, so drafts appear in the main list with the Draft badge; Edit opens the existing product form pre-filled from the draft row (expiry starts empty for drafts, the admin picks it during completion, as the form requires a date).
- Product delete from the list: deleting a draft also voids its pending import line(s) via PurchaseImportService::voidPendingItemsForProduct.
- Sync: products push/pull now carry is_draft/isDraft both ways, so panel drafts reach the app as drafts and app completions reach the panel as active products.

### Verification (isolated rig, Four Brothers sample data)
Backend service test, 22/22 checks passed: import of 4 sample lines created exactly 3 draft products (the 4th matched a pre-existing active product and got no draft); a draft carried the exact CSV values (stock 24, cost 855, batch, company) and its line was linked to it; no expenses or vendor transactions existed before completion; completing through finalizeDraftProduct (the form path) activated the product with stock unchanged at 24 (not doubled) and posted exactly Rs. 20,520 expense and -20,520 vendor payable; re-finalizing and re-approving posted nothing extra; approving a second line from the Imports path gave the identical end state (active, stock 48, totals 92,520); approving the active-match line restocked the existing product 5 to 25 with no duplicate; deleting a line soft-deleted its draft product and posted nothing; deleting a draft product from the list voided its line and posted nothing. Blade templates compile clean (view:cache). App side: static audit plus the full flow traced in code (no Android SDK here); all edited Kotlin files pass brace/paren balance.

## What Asif must do (round 4, complete)
1. Pull the repo, deploy the backend (deploy script) - this round includes ONE new migration (products.is_draft); the import service also self-heals the column, so imports work even before the migration runs, but run the deploy as usual.
2. Rebuild the Android app in Android Studio (Room database moves to version 8; the migration is included).
3. Retest: Soft Reset dialog opens without crashing; a panel-created import draft appears in the app IMPORTS tab after sync; a CSV import shows its items as Draft-badged products in the Stock list; a draft cannot be added to a POS sale; editing a draft opens the normal product form pre-filled, and saving it activates the product with the expense and vendor payable posted once; vendor delete offers the two choices with the balance warning.

## Round 5 (2026-12-03): vendor card buttons finished, designed empty state, same fix on three more cards

Round 4 fixed the vendor card layout but under-delivered on two points of Asif's screenshot request. Both are now done in VendorsAndReturnsSection.kt (VendorAccountCard):

1. **Edit and Delete are real buttons, not bare icons.** The actions row is now four same-to-same OutlinedButtons in one right-aligned row: "Add Funds", "Ledger", "Edit" (Edit icon + text) and "Delete" (Delete icon + text, error-tinted content and border). Edit/Delete match Add Funds/Ledger exactly: 36.dp height, RoundedCornerShape 12.dp, same content padding and label style. Click handlers unchanged; new testTags vendor_edit_btn_<id> and vendor_delete_btn_<id> sit alongside the existing vendor_add_payment_btn_<id> / vendor_ledger_btn_<id>.
2. **Designed empty state for zero ledger entries.** When the count is 0, the plain count line is replaced by a small Mizan-style empty state flat on the card: a muted History icon plus "No ledger entries yet" in muted label text, no box-in-a-box. Counts above 0 keep the existing "N ledger entries" line exactly as it was.

**Scope check (same inconsistency elsewhere).** The app was grepped for other primary card actions where a bare IconButton sat in the same actions row as outlined/filled text buttons. Three more cards had the identical pattern and were converted the same way, each matching its own row's existing button metrics, with error-tinted Delete buttons and added testTags:
- InventoryScreen.kt product card: bare Edit/Delete icons next to the "Return" and "Restock" OutlinedButtons are now "Edit"/"Delete" OutlinedButtons (34.dp row pattern; product_edit_btn_<id>, product_delete_btn_<id>).
- CustomersTabContent.kt customer card: bare Edit/Delete icons next to the filled "New Bill" button are now "Edit"/"Delete" OutlinedButtons (36.dp pattern; edit_customer_<id>, delete_customer_<id>).
- PurchaseImportsSection.kt import item card: the bare Delete icon next to the "Approve" and "Edit" OutlinedButtons is now a "Delete" OutlinedButton (34.dp row pattern; purchase_import_delete_btn_<id>).

Left untouched on purpose (no text buttons beside them): quantity steppers and clear/hold-cart icons in Billing/POS, month-arrow IconButtons in Expenses/Reports, the expense row's lone delete icon (no buttons in its row), team member/role list-row edit/delete icon pairs, Settings business-row icons, dialog close buttons, and field adornments such as the vendor selector's clear (x) icon and the password visibility toggle.

Verification: static audit only (no Android SDK here). Brace/paren/bracket balance is 0 on all four edited Kotlin files, and a grep confirms no bare Edit/Delete IconButton remains in the vendor card (the only IconButton left in VendorsAndReturnsSection.kt is the vendor selector's clear-field icon). Unused IconButton/stringResource imports left behind by the conversions were removed.

### What Asif must do (round 5)
1. Rebuild the Android app in Android Studio. No backend change and no migration in this round.
2. Retest: on the Vendors tab, a vendor with no entries shows "No ledger entries yet" with the small clock icon, and the card's bottom row shows four proper buttons: Add Funds, Ledger, Edit, Delete. The same button style now appears on product, customer and import item cards.

## Round 6 (2026-12-03): panel product form at full parity with the app, Purchase Imports module eliminated

Two binding instructions from Asif: (1) the panel Add/Edit Product form must be SAME-TO-SAME with the app product editor (all fields, same behavior); (2) the separate Purchase Imports module is eliminated as a management surface - only ONE Add Product module exists; CSV import stays as an upload action only, and drafts are managed only in the Products list.

### Gap list found (app field missing or different in the panel)
- Vendor picker entirely missing (products.vendor_id/vendor_name existed since migration 2026_01_09 and sync already carried them).
- Vendor settlement (NONE / VENDOR_ACCOUNT / DIRECT_PAYMENT) and purchase proof upload missing.
- Category was free text; the app uses the business's category list.
- Batch/expiry always shown with static labels; the app shows them only when the business tracks batch/expiry, with the business's own labels. Pack size label was static too.
- Stock Purchase accounting box was create-only with 4 hardcoded payment methods; the app uses the business payment methods, shows it on edit too (added quantity only), and defaults the record-expense checkbox off on edit.
- Margin mode/value not editable in the panel (business rules only, no Landed Cost / Base Floor display); tier labels static; no Auto/Custom tier hints.
- updateProduct had no suggestion fill and required retail_price; storeProduct filled blank tiers independently (no fallback chain); expense payee was brand only (app: vendor name else brand).
- No new DB columns were needed: margin mode/value are form-session state in the app too; proof lands on the existing expenses.proof_image_path / vendor_transactions.proof_path columns. No migration in this round.

### What was added (panel)
- products.blade.php rebuilt to app parity in app field order, using only the panel's existing Mizan custom controls (custom dropdowns, calendar picker, custom file picker; verified no native select is visible in the modal): Business, Product Name, Brand / Company, pack size (dynamic label), Company, Policy (internal-only hint), Supplier / Vendor select with per-business vendors and live balances plus quick-add vendor (new POST /products/quick-vendor endpoint), Category select rebuilt per business, Barcode / SKU, batch (conditional, dynamic label), expiry (conditional, calendar), Stock Qty, Low Stock Alert, Purchase / Cost Price, Stock Purchase Capital box (added-qty logic on create AND edit, business payment methods, checkbox defaults create on / edit off), Vendor Settlement box (current balance, three settlement modes, projected balance, proof upload), Smart Cost & Margin Calculator (editable margin mode + value initialized from the business pricing rules, Recalculate, Landed Cost / Base Floor line, Settings Steps hint), four tier price inputs with dynamic business labels and Auto (+step%) / Custom hints, app fallback chain on save (mrp -> retail -> wholesaler -> distributor).
- AdminController: storeProduct/updateProduct rewritten on shared helpers (productFormTierPrices, productFormExpiryMs, productFormVendor, recordProductPurchaseAccounting mirroring the app's settlement posting exactly, quickStoreVendor). Draft products still complete through the unchanged Round 4 finalizeDraftProduct path.
- Calculator parity proof (identical PHP, JS and hand-computed app formula): cost 1000, margin PERCENT 5, steps 0/5/12/20 -> Landed 1000, Base Floor 1050, Distributor 1050.00, Wholesaler 1102.50, Retail 1176.00, MRP 1260.00. FLAT override and odd-value cases (855 at 7.5%) also match exactly.
- Bug found and fixed during verification: the imports-method cleanup had also removed the CSV parser helpers purchaseCsvHeaderMap() / normalizePurchaseCsvHeader() that the kept parsePurchaseCsv calls; both are restored, mirroring the app CsvPurchaseParser alias table exactly (comma, semicolon and loose-header files all parse; sample invoice parses to the same 8 rows).
- Bug found and fixed during verification: editing a draft (no stored expiry) blanked the expiry field and the save then failed validation for expiry-tracking businesses; the form now defaults to today + 1 year, exactly like the app editor.

### Purchase Imports module: removed vs kept
Removed: the panel sidebar link, imports.blade.php and import_show.blade.php, all imports list/detail/item/approve routes and controller methods, the app IMPORTS sub-tab and PurchaseImportsSection.kt, the app ViewModel import-management wrappers. The Import CSV button (panel Products page and app Inventory) is now upload-only: panel opens a small upload modal (custom file picker), the app opens the system picker; both end with a confirmation that the drafts are in the Products list.
Kept: purchase_imports / purchase_import_items tables, PurchaseImportService, the CSV parser (both sides), the upload endpoints, the finalize/posting path, sync of both tables, and draft-delete voiding its import line. Upload still groups by vendor.
One deliberate behavior change: every import line now materializes a draft product, including a line matching an existing ACTIVE product (before, matched lines got no draft). With the Imports screens gone, a matched line would otherwise have no completion path. On completion, such a draft MERGES into the matched product (restock by the draft's stock figure, cost/vendor/blank fields filled, draft row soft-deleted, line repointed to the matched product) so no duplicate active product ever appears. The app repository mirrors the same merge.

### Verification
- Backend rig (isolated copy, SQLite): 25/25 checks - calculator parity (3 cases + fallback chain), merge-on-completion (restock 5 -> 25, draft removed, expense 18,720 and payable -18,720 posted exactly once, re-finalize posts nothing), normal draft activation, VENDOR_ACCOUNT and DIRECT_PAYMENT settlement postings from the form accounting helper, zero-added-qty posts nothing.
- Playwright against the locally served rig panel: 47/47 checks at 1366px and 390px - no horizontal overflow, all parity fields present, custom vendor dropdown lists the business vendor, calendar opens, JS calculator outputs the parity numbers, draft edit pre-fills all CSV values, CSV upload through the modal lands drafts in the Products list, sidebar has no Purchase Imports link.
- End-to-end: saving the Safner draft through the real panel form activated it (stock 24) with exactly one expense of 20,520 and one vendor transaction of -20,520, and the import line APPROVED.
- php -l clean on all changed PHP; Kotlin brace/paren/bracket balance 0 on all edited files (static audit only, no Android SDK here; Asif's Android Studio build is the runtime check).
- Known pre-existing rig notes (not regressions): test_pull.php has one stale expectation written before the Round 4 full-return sync fix; test_poison.php needs a pre-seeded app user from an older rig database.

### What Asif must do (round 6)
1. Pull, deploy the backend (deploy script). NO new migration this round.
2. Rebuild the Android app in Android Studio.
3. Retest: panel Add/Edit Product shows every field the app form has; there is no Purchase Imports page or Imports tab anymore; Import CSV only uploads, and the drafts appear in Products with a Draft badge, completed by opening and saving the product form.

## Round 7 (2026-12-03)

Eight fixes from Asif's live check of the Round 6 build. Headline first.

### 1) HEADLINE: imported products must land as DRAFTS, never live
Full trace of both import paths as the code stood at head 80449144: **no code path creates a live product from an import.** Backend createDraft -> materializeDraftProduct sets is_draft=true; the app repository materializeDraftProductForItem sets isDraft=true; sync carries isDraft in both directions (DTO, push, pull, pull-apply all verified); the product editor's save copy preserves isDraft and routes drafts with a pending import line to the shared approval path; POS excludes drafts (BillingScreen filter); the Draft badge exists on both lists. The most plausible cause of what Asif saw: the live run used a not-yet-deployed build - the Round 4 backend deploy (with the products.is_draft migration) and the APK rebuild were still pending steps on his side, so the old live code created plain products with no draft concept. Round 7 strengthens the badge so a draft cannot be missed (app: filled warning chip, bold DRAFT text, outline; panel: the existing filled amber badge, verified rendered) and proves the whole flow on the rig (section "Verification" below).
Go-live parity, proven field by field for Safner (value 20,520): completing the draft posts expense title "Stock Purchase: Safner 15 WP (24 x 855.00)", category "Stock Purchase", amount 20,520, payment method "Vendor Account", payee = vendor name, and one STOCK_PURCHASE vendor transaction of amount 20,520 / signed -20,520 - identical to the normal manual stock purchase of the same values through the panel's own accounting helper. One real divergence was found and fixed: the import expense title lacked the "(qty x cost)" suffix the manual path writes; PurchaseImportService now writes the identical title. Provenance markers that SHOULD differ do: the import expense notes carry a "CSV Import" marker and the vendor transaction references the import line id instead of the product id.

### 2) Imported products showed expiry 1970
Both materialization paths hardcoded expiry 0 (the CSV has no expiry column), and 0 renders as a 1970 "expired" date (Asif's card literally read "Expired (20790d ago)"). Fix: imported drafts now get expiry = import date + exactly 1 year (same calendar day, next year). Backend: PurchaseImportService::defaultImportExpiryMs computes the date through the same date-string + end-of-day conversion the product form uses, so the stored value is indistinguishable from a form-picked date; used at draft materialization and at the approval path's fresh-create fallback. App: HassanAgroRepository.importDefaultExpiryMillis (Calendar add YEAR, 1) used at materializeDraftProductForItem and at approvePurchaseImportItem's fresh-create fallback. The stored value wins in both editors (panel prefill already preferred the stored expiry; the app item-edit path copies the linked draft without touching expiry), and an admin edit overrides as usual. Manually added products are unchanged.

### 3) Brand and Company are ONE field: Company
Rule everywhere: Company wins, else Brand; no brand-only text is ever lost. The brand column stays in storage and sync (removing it would risk sync breakage) but no longer appears in any UI.
- Backend: PurchaseImportService::buildItemRow coalesces item company (company else brand); AdminController storeProduct/updateProduct coalesce the same way (update falls back to the stored brand), brand is preserved from the old product when the form sends none, and the purchase-accounting expense payee now prefers company over brand (the import posting's payee fallback was aligned too).
- Panel form: the "Brand / Company" input and the separate full-width Company field are replaced by ONE Company field beside Pack Size; the list meta line shows company else brand; edit prefill fills Company with company || brand; the search placeholder says "company".
- App: the editor's Brand field is removed, Company sits beside Pack Size, the editor opens with company else brand and preserves the stored brand on save; repository saveProduct coalesces company from brand on any save; import item builders (CSV draft create, manual add item, item edit) coalesce; the product card meta line shows company else brand. (The product search still also matches the stored brand text, so old products stay findable by it.)

### 4) Unsaved Add Product work becomes a DRAFT, never vanishes
Leaving the product form without Save, with meaningful input, lands the entered values in the Products list as a draft (same is_draft flag and badge as import drafts), posting nothing and not sellable.
- App: ProductEditorDialog wraps FormScreenDialog's onDismiss (every exit path - close button and system back - funnels through it; outside-tap dismiss is disabled in that dialog). Dirty rule: a NEW form counts as meaningful when a name is typed OR any substantive field is non-default (cost, company, pack size, batch, barcode, policy, vendor, or stock > 0); a name-less but otherwise meaningful form is kept with the placeholder name "Untitled product" so the row is identifiable. Leaving an existing DRAFT's edit persists the current values into the SAME draft (no duplicate). Leaving an ACTIVE product's edit creates nothing. The draft is written by AppViewModel.saveManualDraft as a plain repository upsert - no accounting by construction.
- Panel: the product modal tracks dirtiness (input/change listeners on #prodForm, reset on every open) and whether the form was opened on a draft; the X and Cancel buttons call closeProductModal(), which - when dirty AND a product name is present AND (creating OR editing a draft) - submits the form with a hidden save_as_draft flag via form.requestSubmit() (so the layout's custom-control sync still runs). Backend: storeProduct with save_as_draft stores the draft and skips all accounting; updateProduct with save_as_draft on a draft persists values and stays a draft. Panel judgment call: a non-blank name is required for the auto-draft, because the panel's product validation requires a name for ANY product row (the app has no such constraint, hence its placeholder name). Known gap, stated plainly: the layout's generic backdrop handler can close any modal by removing its open class; if the product modal is closed that way (not via its X or Cancel), the auto-draft hook does not run.
- Completing a manual draft is a NORMAL save: panel updateProduct activates it (finalizeDraftProduct flips is_draft) and runs the normal accounting on the FULL form quantity (a draft's stock was never live, so none of it is "already counted"); the app mirrors this in AppViewModel.saveProduct (a draft with no pending import line is flipped active and its full form quantity drives the settlement/expense blocks). Rig proof: an auto-draft created with qty 7, edited to 9 via close, then completed - exactly one expense of 900 (9 x 100) posted.

### 5) Icons removed from inside buttons (app-wide, Asif's rule)
A scripted sweep over every Button / OutlinedButton / TextButton / FilledTonalButton / ElevatedButton content lambda removed the Icon plus its adjacent width spacer: **60 buttons de-iconed across 12 files** (VendorsAndReturnsSection 12, InventoryScreen 8, PosCheckoutSheet 8, SettingsScreen 8, BillingScreen 7, CommonComponents 4, CustomersTabContent 4, AppDialogsAndMedia 2, DashboardScreen 2, ReportsScreen 2, TeamManagementSection 2, ExpensesScreen 1), then 38 now-unused icon imports removed. A re-run of the analyzer finds 0 icons inside buttons. The two Settings sync buttons keep their progress spinner (it replaces the icon slot only while syncing; the stray spacer was moved inside the syncing branch). NOT touched, by the rule's scope: standalone IconButtons (steppers, close, delete-row), bottom navigation and rail icons, segmented controls, text-field leading icons and adornments, the + FAB, empty-state and list-leading icons, status chips, and the drawer sign-out row (a clickable row, not a Material button). Borderline calls: the vendor picker's "+ New" TextButton lost its + icon (it is a labeled button, so the rule applies); the POS "Complete Sale" button lost its trailing check-circle icon the same way.

### 6) Vendor card Delete squeezed into a thin pink sliver
Root cause: the card's actions Row held four non-wrapping OutlinedButtons (about 440dp of intrinsic width) in a plain Row; Compose starved the LAST button, which collapsed to a sliver. Fix: the actions now use FlowRow (the pattern already used in CommonComponents, SettingsScreen and TeamManagementSection) with right-aligned wrapping, so every button keeps its full size and wraps to a second line on narrow cards. The product card's action row (Return / Restock / Edit / Delete, same failure in Asif's screenshot) got the same FlowRow conversion. With icons gone (fix 5) the rows usually fit on one line; wrapping is the safety net.

### 7) Field-height fixes (one standard height)
- App editor Policy field had minLines = 2 and rendered as a tall multi-line box: now singleLine, same height as the other fields, helper line kept. Panel Policy was a rows=2 textarea: now a single-line input.
- Calculator Min Margin / Min Profit field towered over the Profit % / Flat Rs. pills: the floating label is dropped on this one field (the placeholder carries the same words, and the helper sentence under the row still explains it) and the box is capped at 48.dp, level with the pills.
- POS Checkout cart-line Rate field was a full-height field beside the 34dp quantity stepper: capped at 48.dp.
- All three caps use 48.dp, the height the app's standard fields and buttons already use.

### 8) Products screen header + Select Vendor dialog + Dashboard owner line
- Products tab: five stacked control rows (sub-tabs, search + Scan, a whole row for Import CSV alone, status chips, category chips) left only about 1.5 product cards visible. Import CSV moved INTO the search row (text-only now, so it fits), deleting its dedicated row.
- Select Vendor dialog: the vendor name was maxLines=1 beside the balance chip and truncated ("Four Brothers Agri Servic..."); now 2 lines. The list had a FIXED 260.dp height, so the dialog opened as a tall empty box with one or two vendors; now heightIn(max = 260.dp), hugging its content.
- Dashboard profit card: the owner line ("Name - Business Owner - 0 units sold") was maxLines=1 and ellipsized mid-word; now up to 2 lines.

### Verification
- Backend rig (isolated copy, fresh SQLite): **21/21 checks** - import creates ONLY drafts with zero postings; every draft expiry equals import date + 1 year (Safner: imported 2026-12-03, expiry 2027-12-03) and survives completion unchanged; brand-only and both-filled merge rows; parser accepts both headers and the service maps brand into company; Safner completion vs normal manual purchase compared field by field (expense title/category/amount/method/payee and vendor tx type/amount/signed/method all identical, exactly one posting each); save_as_draft create/edit/completion flow (draft created silently, edit-by-close stays draft, completion posts exactly one 900 expense on the full quantity).
- Playwright against the locally served rig panel: **11/11 checks** - Safner listed with a filled amber Draft badge (bg rgb(253,239,195)); Add modal has no #prod_brand and no "Brand" text, exactly one Company field, Policy is an INPUT; typing a name + cost and pressing Cancel lands "Unsaved From UI" in the list with the Draft badge and (DB-checked) zero expenses and zero vendor transactions; editing the Safner draft pre-fills Company and expiry 2027-12-03.
- App side: static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Button-icon analyzer: 0 remaining. Brace/paren/bracket balance 0 on every edited Kotlin file. php -l clean on both changed PHP files.

### What Asif must do (round 7)
1. Pull, deploy the backend (deploy script). NO new migration this round.
2. Rebuild the Android app in Android Studio.
3. Retest the import: products must land in Products as DRAFTS with the DRAFT badge and a +1 year expiry; if they still land live, the deploy or the APK is still the old build - that is the one thing to confirm first, because the code at this head cannot create a live product from an import.

### Correction (after round 7)
- Dashboard owner line corrected per Asif's explicit instruction: the "units sold" third segment is removed from the ALL TIME NET PROFIT card; the line now shows only "<Owner Name> • Business Owner". (Round 7's maxLines change was the opposite of the instruction and is reverted.)

## Round 8 (2026-12-03): card action buttons back on ONE row, compact standard

Asif's correction to rounds 5-7: the icons were removed from buttons precisely to GAIN space, so wrapping Delete onto its own line (the Round 7 FlowRow safety net) defeats the purpose. On his rebuilt app the product card showed Return / Restock / Edit on line one and Delete alone at the bottom-right of the card, half covered by the + FAB. The real culprits were geometry: 8.dp FlowRow gaps PLUS stray 6.dp spacers between buttons (14.dp effective gaps) on the product card, and 12.dp horizontal content padding per side on the vendor and customer buttons.

### The compact card-action standard (app-wide, all card action rows)
- Gap between action buttons: **6.dp** (single spacedBy, no extra spacer elements).
- Button horizontal content padding: **8.dp per side** (vertical stays 4.dp).
- Labels text-only (icons already removed in round 7); font size, outlined style, heights (34.dp product, 36.dp vendor/customer) and Delete's error tint all unchanged.

### Changes
- **Product card** (InventoryScreen, ProductStockCard): FlowRow replaced by a single right-aligned Row with the standard above; the three stray 6.dp spacers between buttons removed; all four buttons (Return / Restock / Edit / Delete) at 8.dp horizontal padding. Return still only shows when stock > 0.
- **Vendor card** (VendorsAndReturnsSection, VendorAccountCard): FlowRow replaced by the same single Row; Add Funds / Ledger / Edit / Delete padding cut from 12.dp to 8.dp per side.
- **Customer card** (CustomersTabContent, CustomerDirectoryCard): was already a single Row; brought to the same standard (spacedBy 6.dp instead of Arrangement.End + manual spacers, padding 12.dp to 8.dp per side). New Bill keeps its filled style. Choice: single row, not the 2-row grid - its three short labels need barely two-thirds of the row (math below).
- The now-unused FlowRow imports were removed from InventoryScreen.kt and VendorsAndReturnsSection.kt. Click handlers and every testTag are unchanged; this round is layout only. None of the three cards has a fixed height (Surface + Column with 14.dp padding), so nothing can clip the row.

### Width math (why one row fits, no 2x2 fallback needed anywhere)
All three lists pad 16.dp per side and all three cards pad 14.dp per side, so at the smallest common phone width, 360.dp, every actions row gets 360 - 32 - 28 = **300.dp**. Button widths at labelMedium with the tightened padding, using Material3's 58.dp button minimum width as the floor where the label is short:
- Product: Return 58 + Restock 64 + Edit 58 + Delete 58 = 238, + 3 gaps x 6 = **256 of 300.dp** (44.dp spare; even at a pessimistic 70.dp per button it is 298 of 300).
- Vendor: Add Funds 80 + Ledger 58 + Edit 58 + Delete 58 = 254, + 18 = **272 of 300.dp** (28.dp spare).
- Customer: New Bill 67 + Edit 58 + Delete 58 = 183, + 2 gaps x 6 = **195 of 300.dp** (105.dp spare).
The 2-by-2 grid fallback was therefore NOT used on any card; there is no 3+1 dangling wrap left.

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Brace/paren/bracket balance 0 on all three edited Kotlin files (string/comment-aware count). Before -> after, per card: product FlowRow (8.dp gaps + 6.dp spacers, 10.dp padding, Delete wrapped alone) -> single Row (6.dp gaps, 8.dp padding); vendor FlowRow (8.dp gaps, 12.dp padding) -> single Row (6.dp gaps, 8.dp padding); customer plain Row (manual 6.dp spacers, 12.dp padding) -> single Row on the same standard.

### What Asif must do (round 8)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round).
2. Check the product, vendor and customer cards: all action buttons on one line, evenly spaced, Delete fully visible beside Edit.

## Round 9 (2026-12-03): Company field removed entirely, calculator row locked to one height, Settings Steps line removed, whole rupees on every working screen

Four orders from Asif: (1) the Company field goes completely - the supplier vendor IS the company (e.g. Four Brothers Agri Services), so a product needs no company of its own; (2) the calculator's Profit % / Flat pills and the Min Margin input must share ONE locked height; (3) the "Settings Steps: ..." summary line is deleted, the per-field Auto (+x%) hints already say it; (4) decimal places are removed from every working screen - money shows in whole rupees only; documents (invoice views, printed receipts, PDFs) keep their 2-decimal formatting exactly.

### 1) Company field removed (app + panel)
- App product editor: the Company input is gone (the Pack Size field now takes the full row width); the product card meta line no longer shows company/brand; the editor's save paths pass the stored values through untouched (storage preserved, nothing displayed or written by the form). The unsaved-form dirty check no longer lists company.
- App repository/import paths: materializeDraftProductForItem, the CSV sync import builders and the approval fallbacks now write brand = "" and company = "" - the CSV parser still ACCEPTS Brand/Company columns without error, the values are simply dropped. The draft-merge paths keep the existing product's stored values (storage only).
- Expense payee (app): AppViewModel and the repository now use the vendor name only (previously vendor, falling back to company/brand); the import approval payee fallback to brand is gone.
- Panel: the product form's Company input and the products list company/brand meta are removed; the search placeholder no longer mentions company; storeProduct writes brand/company as '', updateProduct preserves the stored values untouched on edit; the manual stock purchase and restock expense payees are the vendor name (restock previously used the product's brand); PurchaseImportService forces brand/company to '' in buildItemRow and the sync payload builders, drops the company writes in materialize/approve/merge, and its approval expense payee is the vendor name with no company/brand fallback. The panel dashboard product subtitle no longer falls back to brand.
- Storage: the brand/company columns, Room fields and sync DTO fields all stay exactly as they were (no migration, no sync change); forms and imports just stop writing them.
- INVOICE CHECK: the panel invoice view (invoice_show.blade.php) and the app's document renderers (InvoicePdfGenerator, the POS thermal receipt preview) contain no reference to product company or brand at all - company is printed NOWHERE on any invoice or receipt, so per Asif's condition the documents are untouched.

### 2) Calculator pills and Min Margin input: one locked height
- App: the Profit % pill, the Flat pill and the Min Margin input now all carry the same explicit height, 56.dp (the labelled-field height used across the editor), applied to each control in the row (InventoryScreen lines 1271, 1280, 1305), so the row cannot drift apart again. (Round 7's 48.dp cap on the input alone is superseded.)
- Panel: measured in the browser, the calculator row was NOT level - the custom dropdown trigger (.cs-btn, 46px panel-wide) stood next to the 40px .input. Fixed with a scoped rule in products.blade.php (.calc-mode-field .cs-btn matched down to 40px, this row only); re-measured after the fix: dropdown 40px, input 40px.

### 3) Settings Steps line removed
- App: the "Settings Steps: Distributor +x% - Wholesaler +x% - Retail +x% - MRP +x%" text under the calculator is deleted (the Landed Cost / Base Floor lines stay).
- Panel: the equivalent JS-written summary (#prod_margin_hint) is removed from the form and its writer code deleted. A grep for "Settings Steps" across app and backend now returns zero hits. The per-field Auto (+x%) hints under each selling price remain on both sides.

### 4) Whole rupees on working screens; documents exempt
- App Formatters: formatPkr now renders whole rupees (grouped, rounded to nearest); new formatWhole (grouped, no symbol) and formatWholePlain (plain digits for input pre-fills); the old up-to-2-decimals rendering survives ONLY as formatDocPkr, used by the POS thermal receipt preview's totals.
- InvoicePdfGenerator no longer borrows Formatters for money: it has its own docDecimal/docPkr helpers replicating the exact pre-change rendering, so invoice PDFs and printed reports are byte-identical in formatting.
- Calculator and saves: BusinessCustomization suggestions now round to whole rupees (roundWhole replaces round2 for tiers, landed cost and base floor); the editor pre-fills and auto-suggestions use whole values; HassanAgroRepository.saveProduct rounds all five price fields on save, so what the form shows is what is stored. Vendor opening-balance and stock-return rate pre-fills are whole too.
- Dashboard completion (this round's finishing pass): the recent-sales list and the sale-detail dialog were still rendering one-decimal money (formatPkrOneDecimal, "Rs. 1,250.5") - all nine money calls now use the whole-rupee formatPkr, the item unit price uses formatWhole, and the Settings pricing preview line's four tier prices use formatWhole. Percent values (tax rate, margin %, deduction %) are not money and keep their decimals.
- Panel: computeSuggestedTiersForBusiness and productFormTierPrices round to whole rupees; the product form JS formats and pre-fills whole values (wholeVal); purchase price is rounded on store/update; expense titles and notes in AdminController and PurchaseImportService use whole formatting; the customers and vendors blades render all money with 0 decimals (they used 2). The invoice view keeps number_format(..., 2) everywhere - verified unchanged.
- Deliberate exception, stated plainly: the compact K/M KPI abbreviations (formatShortPkr / formatCompactPkr / formatStockCompactPkr, e.g. "Rs. 1.25M", "Rs. 56.2K" on the dashboard hero sub-metrics, Reports KPI cards and vendor/customer totals) are unchanged. They are the app's established large-total abbreviations, not paisa decimals; every full money amount on every working screen is whole rupees.

### Verification
- Backend rig (isolated copy, fresh SQLite), test_round9.php run in full: **24/24 checks** - parser accepts the Brand/Company-filled CSV and returns all 8 rows; import creates exactly 8 DRAFT products, every one with company = '' and brand = '' and the vendor name linked; import items carry no brand/company; zero expenses while draft; completing Safner posts exactly one expense of 20,520 whose payee is "Four Brothers Agri Services" and whose title has no decimals; tier suggestions for cost 1050 at 3% are whole (1092 / 1103 / 1136 / 1190, matching hand-computed rounding); a typed decimal price (1189.65) rounds to 1190 on save; the rendered invoice view keeps "2,379.30" and "1,189.65" and contains no company/brand text.
- Playwright against the locally served rig panel: login, products list shows the drafts with NO company/brand text and the vendor name present; the Add Product modal has no Company field, no "Company" label, no Settings Steps line and no margin-hint element; typing cost 1050 fills whole-rupee tiers (1190 / 1092 / 1103 / 1136) and the calc summary shows "Base Floor: Rs. 1,082" with no decimals; the invoice page keeps 2,379.30 and 1,189.65 with no company text. The stock suite reads 14/15: its one failure is the script's own targeting (it clicks the row's first button, which is + Restock, not Edit) - a corrected check clicking the row's Edit button passes in full: prefill cost 855, tier pre-fills 969 / 889 / 898 / 925, all whole. Calculator row heights measured in the browser: 40px = 40px after the fix (46px vs 40px before).
- App side: static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Every Round 9 file diffed against remote head c298f0c1 and reviewed line by line; brace/paren balance 0 on all edited Kotlin files (InventoryScreen reads 2/2 under the naive counter both before and after this round - pre-existing string-template noise, unchanged by these edits); php -l clean on both changed PHP files. The app unit test's formatPkrOneDecimal assertions still hold (that formatter is unchanged; it is simply no longer used on any screen).

### What Asif must do (round 9)
1. Pull and deploy the backend (AdminController, PurchaseImportService and four blades changed; NO new migration this round).
2. Rebuild the Android app in Android Studio.
3. Check: product form has no Company field anywhere; calculator pills and the margin box sit at one height with no Settings Steps line under them; prices everywhere show whole rupees (1050, 1,190) while a printed invoice still shows its decimals (1,189.65).

## Round 10 (2026-12-03): POS Rate field value clipped - internal padding fixed, height unchanged

Asif's screenshot of POS Checkout: in the cart line row, the Rate field's value (1,433) was vertically clipped and unreadable - only the tops of the digits showed. His ruling on the fix: the field's height is fine as it is, do NOT change it; the defect is the field's internal content padding hiding the text.

### Root cause
The Rate field (PosCheckoutSheet, PosCartLineRow) is a labeled OutlinedTextField capped at height 48.dp. A stock OutlinedTextField's default internal content padding is sized for the standard 56.dp labeled field; inside the 48.dp height that padding pushed the single-line value down and the bottom of the digits was clipped by the field's own box. Every other labeled field in the sheet (Customer Name, Phone, Email, Tax Rate, Discount, Bill Note, Amount Received) carries no height cap and renders fully - this was the only field combining a short fixed height with the stock internal padding.

### Fix (padding, not height)
- Height unchanged: width 105.dp, height 48.dp, exactly as before.
- The field is now rendered as a BasicTextField with OutlinedTextFieldDefaults.DecorationBox (Material3 1.3, BOM 2024.09): same "Rate" floating label, same default outlined colors/container, same decimal keyboard and change handling. The only geometry change is the decoration's contentPadding: default internal padding -> PaddingValues(horizontal = 12.dp, vertical = 0.dp). With the vertical padding zeroed, the value renders fully inside the same 48.dp height. Text style is bodyLarge, matching the sibling fields; cursor uses the theme primary color, as the stock field did.

### App-wide audit (same lens)
- Every other contentPadding hit in the app belongs to buttons, chips or lazy lists, not text-field internals.
- The app's only other BasicTextField (CompactSearchBar in CommonComponents) sets no internal content padding and centers its text in its container - no clipping risk.
- All remaining labeled OutlinedTextFields app-wide use the default internal padding with NO height cap, so none can clip this way. The Rate field was the only case; nothing else changed.

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Brace/paren/bracket balance 0 on PosCheckoutSheet.kt (string/comment-aware count); the edited block re-read in full; height confirmed still 48.dp in the final code.

### What Asif must do (round 10)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round).
2. Open POS Checkout with an item in the cart: the Rate value must read fully (e.g. 1,433) inside the same-sized field.

## Round 12 (2026-12-03): another agent's server fix pulled in; sync errors are now one short human line

### Part 1: external commit pulled into the local copy
The repo head had moved one commit past Round 10 (522989d6): **ebf43d2f, "Fix Array to string conversion in AuditLogService diffSnapshots"**, made by the other agent Asif used, and already live on the server. It changes exactly one file, backend/app/Services/AuditLogService.php (+20/-3), and that file has been downloaded into the local copy so local == remote again (php -l clean; the pull is marked as an EXTERNAL PULL in the snapshot sync record, not a Muse push). What the fix does:

- In the snapshot value comparison used by the audit diff, if either side is an array the values are now compared by json_encode instead of falling through to a (string) cast - that cast was the "Array to string conversion" failure.
- A new formatElement() helper formats array elements safely (null -> "", bool -> Yes/No, scalar -> string, anything else -> JSON), and formatDisplayValue() now routes array values and decoded *_json values through it instead of array_map('strval', ...), which hit the same conversion error on nested arrays.

Effect: audit-log diffs for records whose fields hold arrays or nested JSON (categories, payment methods, tax presets, pricing rules) no longer error, and their before/after display strings render nested values as JSON instead of crashing. No other file was touched by the external commit; the rest of the tree was already identical to head 522989d6.

### Part 2: sync failure messages mapped to short human lines (app)
Asif's screenshot: with his IP blocked by the hosting firewall, the sync toast dumped a raw BoringSSL trace ("Sync failed (offline data safe): Read error: ssl=0xb4000074... Failure in SSL library... TLSV1_ALERT_INTERNAL_ERROR (external/boringssl/src/ssl/tls_record.cc:486 ...)"). His diagnosis was right - VPN or a router restart fixes it - and his ruling: the error must be SHORT, say what actually happened, and never be a raw exception dump. A correction from him fixed the scale: one brief line each, a few words, because the existing prefix already carries the reassurance.

- New single mapper: **SyncErrorMessages** (app util package). It returns only the short line; the raw error goes to Logcat (Log.e, tag "SyncError") so it stays diagnosable, and never reaches the UI.
- Both sync failure paths in HassanAgroRepository.syncWithCustomServer now build "Sync failed (offline data safe): " + the mapped line. The map (final wording, per Asif's correction):
  - TLS/SSL blocked (SSLException in the cause chain, or ssl/tls/handshake in the trace): "Connection blocked. Try VPN or restart router."
  - HTTP 500, or a "Server Error" body: "Server error. Try again later."
  - Timeout (SocketTimeoutException or timeout text): "Connection timed out. Try again."
  - Unreachable (UnknownHostException, ConnectException, no route to host, failed to connect, connection refused): "No internet connection."
  - HTTP 403 (attestation rejected): "App verification failed."
  - Anything else: "Please try again."
- HTTP 401 keeps the existing session-expired handling exactly ("Session expired. Please sign in again.", session cleared). Retry semantics, SyncResult fields and the Settings status flow are unchanged - only the displayed text changes. The Settings "Sync failed: Server Error" status and the toast both read this one string, so both are covered.
- Same pattern, same fix: the sign-in and register catches surfaced e.localizedMessage through AppSecurityVault.sanitizeNetworkError, which lets this exact SSL dump through untouched (proven by the screenshot). Both now use SyncErrorMessages.forThrowable, so a blocked connection at sign-in reads the same short line. Deliberate server messages in those flows travel in response bodies and are unaffected. (The team-management flows were audited and deliberately left alone: there the exceptions themselves carry deliberate server text, so blanket mapping would have eaten real messages.)
- sanitizeNetworkError itself is unchanged; after this round it has no callers left in main code (the sync and auth paths were its last ones) and remains in AppSecurityVault with its unit tests.

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). HassanAgroRepository.kt diffed against its sync base (remote 522989d6): exactly four changes - the SyncErrorMessages import, the two auth catches, and the two sync catches - nothing else. Brace/paren balance identical before and after (the naive counter's -1 on this file is pre-existing string-template noise, present in the untouched base too); SyncErrorMessages.kt balances 0. Grep confirms no sync or auth failure path still surfaces a raw exception message.

### What Asif must do (round 12)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round; the Part 1 backend file is already live on the server and now matches the local copy).
2. Optional check: with the VPN off and the IP blocked, run a sync - the toast should read one short line, e.g. "Sync failed (offline data safe): Connection blocked. Try VPN or restart router."

---

## Round 13 - Customer dues on the invoice, POS auto pricing tier, Businesses sheet flattening

Three items from Asif, one round, one push.

### 1. Customer dues printed on every saved-customer invoice (the headline)
Every sales invoice for a SAVED customer now carries two extra totals lines, in all three document renderings (app thermal receipt, app Minimal A4 PDF, panel web invoice in both its Thermal and Minimal views):

- **Previous Dues**: the customer's outstanding balance immediately before this sale.
- **Total Dues**: Previous Dues + this invoice's unpaid amount (its balance_due at creation).

**Snapshot, never live:** the two figures are computed once, at sale creation, and stored on the invoice record itself (new columns below). Reprinting or re-viewing an old invoice always shows the dues AS OF that invoice. Later payments and later sales never rewrite it. Two protections enforce this: the app freezes the values into the invoice row at creation (later payment/return flows copy the entity unchanged), and the sync push has a preservation guard - if a later push of the same invoice arrives WITHOUT the snapshot (older app, payment re-push), the server keeps the stored snapshot instead of nulling it.

**The dues source (no parallel formula):** the app computes Previous Dues with `computeCustomerStats` - the exact function the Customers tab card uses (customer opening balance + balance_due summed over the customer's earlier non-returned invoices, matched by customer id, or by name+phone for legacy id-less invoices). It runs inside `createInvoiceAndDeductStock` BEFORE the new invoice is inserted, so "before this sale" is exact. Total Dues = Previous Dues + the new invoice's balanceDue.

**The cash case (Asif re-emphasized it, implemented exactly):** the lines print on EVERY saved-customer invoice, including a fully paid cash sale. Nothing in any renderer conditions the dues lines on payment status or on a balance being due - only on the snapshot existing. A customer who owes 6,500 from before and pays this bill in full cash gets an invoice printing Previous Dues 6,500 / Total Dues 6,500. A brand-new customer's first cash sale prints Previous Dues 0 / Total Dues 0 (stored as real zeros, not null). Only a WALK-IN sale (no saved customer linked) has no snapshot and prints no dues lines, and invoices created before this feature behave the same (NULL snapshot).

**Storage and sync:** backend migration `2026_01_13_000000_add_dues_snapshot_to_invoices` adds nullable `previous_dues` / `total_dues` decimal(14,2) to invoices (NULL = no dues lines). SyncController push stores them (Schema-guarded, with the preservation guard above) and pull returns `previousDues` / `totalDues`. App: Room v9 (MIGRATION_8_9 adds nullable REAL `previousDues` / `totalDues` to invoices), InvoiceEntity and InvoiceDto carry them both directions. Documents keep the Round 9 document formatting (2 decimals, docPkr / formatDocPkr) for the new lines; screen formatters were not used on documents.

**Edit/delete decision (conservative, as specified):** recording a payment, collecting credit from the panel, or returning a sale changes only that invoice's own payment fields, exactly as before; NO invoice's snapshot is ever recomputed or touched after creation, and other invoices' snapshots never change. On a RETURNED invoice the dues lines are not printed (the sale was reversed; every renderer already suppresses its due lines for returned invoices) - the stored snapshot values themselves remain untouched.

### 2. POS auto pricing tier from the picked customer
- Source field: the customer record's existing **`pricingTier`** (customers.pricing_tier, set in the customer editor) - no new field was invented.
- Trace of what already existed: `selectBillingCustomer` already switched `pricingTier` to `PricingTier.fromName(customer.pricingTier)` on Pick and repriced every cart line through `product.priceForTier(tier)`; both POS surfaces (BillingScreen and PosCheckoutSheet, incl. the Customers tab "New Bill" path) route Pick through it. Example: tier Retail, pick a DISTRIBUTOR customer - tier becomes Distributor and a cart line's rate moves from retailPrice to distributorPrice immediately. A typed walk-in name changes nothing (`updateBillingCustomer` never touches the tier for unlinked typing).
- What was missing and is now added - **revert on clear**: the draft now remembers `tierBeforeCustomerPick` (the tier in effect before the FIRST customer pick of the sale; picking a second customer does not overwrite it). Clearing the customer (the X / clear action, the picker's no-customer option - both call `selectBillingCustomer(null)`) restores that tier and reprices the cart back. Typing over the picked customer's name, which unlinks the customer, reverts the same way. The tier is never locked: `updateBillingTier` still lets the cashier change it manually at any point, and the invoice records the tier actually used, as before. Held carts carry the saved pre-pick tier inside the draft, so hold/resume keeps the behavior.

### 3. Your Businesses sheet: nested filled rectangle removed
Asif's screenshot: the selected business row rendered as a filled rectangle nested inside a separate outlined box (box-in-a-box). The row in `BusinessSwitcherSheet` (CommonComponents.kt) was rebuilt as ONE flat layer: clip + background + border in a single modifier chain on the row element itself, content padded inside it, the elevated nested Surface (and its shadow) gone. Fill and outline now belong to the same element, so no inner rectangle can appear. Selection behavior, testTag and the check indicator are unchanged.

### Verification
- Backend rig (isolated copy, fresh SQLite, real SyncController push/pull with a real user token, real admin.invoice_show rendering): **23/23 checks** - prior credit invoice builds 5,000 dues; credit sale 2,000 with 500 paid stores and prints Previous 5,000 / Total 6,500; full-cash sale 1,000 for the same customer stores 6,500 / 6,500 and its rendered invoice PRINTS both dues lines with 6,500.00 (the cash case); brand-new customer cash sale stores real 0 / 0 and prints the lines with 0.00; walk-in invoice stores NULL and prints no dues lines; a payment re-push of the credit sale without snapshot keys leaves 5,000 / 6,500 untouched; pull returns the snapshots (and null for walk-in); re-rendering the first invoice after all later sales and the payment still shows 5,000.00 / 6,500.00; dues lines present in both panel views.
- App side is static audit only (no Android SDK here): brace/paren/bracket balance 0 on all seven edited Kotlin files; the tier chain traced end to end (Pick -> fromName -> priceForTier(DISTRIBUTOR) = distributorPrice; clear -> revert + reprice); the generator's dues blocks confirmed conditioned only on snapshot presence and not-returned, never on payment status; held-cart hold/resume carries the new draft field.
- The Android PDF path itself cannot run on this machine (no SDK), so the app receipt/PDF dues lines are verified by code audit; the panel document rendering of the same figures is rig-proven above.

### What Asif must do (round 13)
1. Pull and deploy the backend (ONE new migration: `2026_01_13_000000_add_dues_snapshot_to_invoices` - nullable previous_dues / total_dues on invoices).
2. Rebuild the app in Android Studio (Room DB version 9; the migration runs automatically on first launch).
3. Check: sell on credit to a saved customer with existing dues - the receipt shows Previous Dues and Total Dues; pay a bill in full cash for the same customer - the lines still show the old dues; a walk-in sale shows no dues lines; in POS, pick a Distributor customer and watch the tier and rates switch on their own, then clear the customer and watch them revert; open the Your Businesses sheet - the business row is one flat filled, outlined row.

---

## Round 14 (2026-12-03): invoice dues missing from the phone's receipt preview - the one renderer Round 13 missed

Asif's report, with his screenshot of Bill HA-0014 (credit sale to the saved customer Raheel, Rs. 1,979.85, paid 0): the receipt dialog on the phone shows TOTAL / PAID / CREDIT DUE for this sale only - no Previous Dues, no Total Dues. He is right, and the cause is specific, not a data or sync failure.

### Root cause (plain)
The POS sale path was never missing the figures. A POS completion funnels through the same shared creation function as every other sale (`AppViewModel` sale completion -> `HassanAgroRepository.createInvoiceAndDeductStock`), which stamps the dues snapshot (previousDues / totalDues via `computeCustomerStats`) onto the invoice before insert, and picking a saved customer always sets the invoice's customerId (`selectBillingCustomer`), so the snapshot is computed for every saved-customer POS sale. Round 13 then added the two lines to the DOCUMENT generators - the thermal receipt canvas (which produces both the shared receipt image and the thermal PDF), the Minimal A4 PDF, and the panel web invoice - but NOT to `ThermalReceiptPreviewCard`, the Compose preview composable that is the default view inside the post-sale "Receipt & Invoice Ready" dialog. That preview is the receipt Asif actually looks at on the phone, and it rendered only this sale's own CREDIT DUE. The figures were already stored on his invoices (HA-0014 included); this one renderer simply never drew them. Round 13's verification stated the app receipt lines were "verified by code audit" - the audit covered the PDF generator and missed this composable. That gap is what this round closes.

### Surfaces checked, and their state
- **Post-sale dialog, Thermal mode (`ThermalReceiptPreviewCard`, PosCheckoutSheet)** - MISSING the lines. **Fixed this round:** PREVIOUS DUES (muted) and TOTAL DUES (bold) now render under the existing TOTAL / PAID / CREDIT DUE block, in the same order and document (2-decimal) formatting as the printed receipt, shown whenever the snapshot exists and the sale is not returned - never conditioned on a balance being due, so a full-cash sale for a customer with standing dues shows them, and a first credit sale shows Previous 0 / Total = this sale's credit.
- **Post-sale dialog, Minimal mode summary card (InvoiceShareDialog)** - the visible summary text showed only Total / Paid / Due. **Fixed this round:** it now appends "Previous Dues: X | Total Dues: Y" (document formatting) under the same snapshot condition. The Minimal PDF it shares already had the lines.
- **Thermal receipt image + thermal PDF (`InvoicePdfGenerator.drawThermalReceiptOnCanvas`)** - already correct since Round 13 (one shared canvas draws both the WhatsApp image and the print PDF); re-verified in code, unchanged.
- **Minimal A4 PDF (`generateMinimalA4Pdf`)** - already correct since Round 13; re-verified in code, unchanged.
- **Dashboard sale-detail dialog** - a full in-app invoice view (items, totals, Paid, Balance Due) that also lacked the standing. **Fixed this round:** Previous Dues / Total Dues summary lines under the same condition, using the whole-rupee SCREEN formatter (it is a screen, not a document).
- **Panel web invoice (Thermal and Minimal views)** - already correct since Round 13; rig-proven again this round (below).
- Not receipts, deliberately unchanged: the POS checkout sheet's pre-sale totals, and the customer picker's live "customer currently owes X" hint (that one is live data, not the frozen snapshot).

### Sync round trip (unchanged, re-proven)
App push carries previousDues/totalDues; SyncController stores them (Schema-guarded on the 2026_01_13 columns, with the Round 13 preservation guard); pull returns them; the panel renders them. Nothing in that chain changed this round - the defect was purely the app preview renderer. NOTE for the live server: the panel half of this only works once the Round 13 backend (with migration 2026_01_13) is deployed; if Asif's live deploy is still pending, panel invoices cannot show the lines yet - that is a deploy step, not a code defect. The phone preview fix in this round does not depend on the backend at all: the snapshot is computed and stored locally in the app.

### Verification
- Backend rig (fresh isolated copy, SQLite, real HTTP via artisan serve, static sync token): POS-shaped pushes through the real SyncController - prior credit invoice (5,000 due), then a POS credit sale of 2,000 with 500 paid carrying the snapshot the app computes (5,000 / 6,500), then a POS full-cash sale of 1,000 carrying 6,500 / 6,500. Push accepted; the stored rows hold exactly those snapshots; pull returns previousDues/totalDues for all three invoices; the real panel invoice view rendered for the credit sale contains Previous Dues 5,000.00 and TOTAL DUES 6,500.00 (both views), and the cash sale's invoice prints both lines with 6,500.00 - the cash case prints.
- App side: static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). The creation chain was traced end to end in code (Pick -> draft.customerId -> InvoiceEntity -> createInvoiceAndDeductStock stamping -> saved event -> every renderer). Brace/paren/bracket balance 0 on both edited Kotlin files (PosCheckoutSheet.kt, DashboardScreen.kt); the new blocks were re-read in full.

### What Asif must do (round 14)
1. Rebuild the Android app in Android Studio (no backend change, no new migration this round).
2. If not already done: deploy the Round 13 backend (migration 2026_01_13) so the PANEL invoices show the lines too - the phone preview does not need it.
3. Check: complete a credit sale to a saved customer who already owes money - the receipt dialog itself (Thermal view) now shows PREVIOUS DUES and TOTAL DUES under this sale's CREDIT DUE; open the same bill from the Dashboard - the sale detail shows them too; a full-cash sale for the same customer still prints his standing dues; Bill HA-0014 itself will show its lines in the preview after the rebuild, because its snapshot was stored at sale time.

## Round 15 (2026-12-03): the auto share message now carries the customer's name and full dues picture

Asif: the auto-generated message that goes out when a receipt is shared carried only this bill's total. It must be a little more complete: this bill's total, then the previous outstanding (bakaya), then the Total Dues - and for a saved customer, his name as well.

### Where the share text actually lives (checked, not assumed)
Every share action in the Receipt & Invoice Ready dialog (`InvoiceShareDialog`, PosCheckoutSheet) attaches text; there is no text-less share path in this dialog:
- **Send on WhatsApp, Thermal mode** - shares the receipt IMAGE with the dialog's caption as the accompanying text.
- **Send on WhatsApp, Minimal mode** - shares the PDF with the same caption.
- **Share Image / Print / Share (generic share)** - shares the image or PDF with the same caption as extra text.
- **Email** - attaches the image or PDF and uses its own body text (it never used the caption).
The caption is ONE shared builder in the dialog, and the invoice-history share (Billing screen) opens this same dialog, so history shares get the change too. Other generated texts checked and deliberately untouched: the Reports CSV shares (inventory / expenses / sales CSV files, not customer messages), and there is no separate customer due-reminder message anywhere in the app (the Customers tab has no reminder builder).

### What changed (app-only, one file: PosCheckoutSheet.kt)
- **Caption**: now built in segments in the caption's own one-line style. A saved customer (`customerId` set on the invoice) gains a `Customer: <name>` segment with the bill details. When the invoice carries the Round 13 dues snapshot (and the sale is not returned), `Previous Dues: X | Total Dues: Y` is appended after the bill total, formatted with the caption's own formatter (`formatPkr`, whole rupees) like the Total beside it. A walk-in's caption is byte-for-byte the original string - no name segment (the caption never carried a typed name), no dues lines.
- **Email body**: same wording as before; when the snapshot exists (and the sale is not returned), two lines are added after the totaling sentence: `Previous Dues: X` and `Total Dues: Y` (same `formatPkr`). The email already greeted the customer by name ("Dear <name>,") for every sale - that is unchanged, so the name was already in the email text; the dues lines are what it gains. A walk-in's email body is byte-for-byte the original.

### Before / after (standard case: saved customer Raheel, previous dues Rs. 5,000, new credit sale total Rs. 2,000 fully unpaid, so total dues Rs. 7,000)
Caption before:
`Receipt #HA-0014 from Hassan Agro | Total: Rs. 2,000`
Caption after:
`Receipt #HA-0014 from Hassan Agro | Customer: Raheel | Total: Rs. 2,000 | Previous Dues: Rs. 5,000 | Total Dues: Rs. 7,000`
Email body before:
`Dear Raheel,` / `Please find attached your receipt #HA-0014 totaling Rs. 2,000.` / `Regards, Hassan Agro`
Email body after: the same, with `Previous Dues: Rs. 5,000` and `Total Dues: Rs. 7,000` lines between the totaling sentence and the Regards sign-off.

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Both edited blocks re-read in full; brace/paren/bracket balance 0 on PosCheckoutSheet.kt; the guard conditions mirror the dialog's own Round 14 summary block (snapshot present + not returned), and the snapshot itself is only ever stamped for saved customers (repository stamps it only when customerId is set), so walk-ins cannot gain the lines.

### What Asif must do (round 15)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round).
2. Check: complete a credit sale to a saved customer who already owes money and tap Send on WhatsApp - the message above the receipt image now shows his name, this bill's total, his previous dues and the total dues. Share a walk-in bill - the message is exactly the old one line.

## Round 16 (2026-12-03): the share caption now reads as a proper message to the customer

Asif: the Round 15 caption was a data string ("Receipt #HA-0014 from Hassan Agro | Customer: Raheel | ..."). The message goes TO the customer, so it must read as a proper, polite message addressed to him, not as labelled fields.

### What changed (app-only, one file: PosCheckoutSheet.kt)
- **Caption** (`InvoiceShareDialog`): rebuilt to a greeting template. A saved customer is addressed by name ("Dear Raheel, ..."); a walk-in is addressed as "Dear Customer". The bill total follows, and when the invoice carries the Round 13 dues snapshot (and the sale is not returned, the same guard as Round 15), the Previous Dues / Total Dues segment rides along after the bill total, still with the caption's own formatter (`formatPkr`, whole rupees). Without a snapshot, the message ends after the bill total.
- **Email body**: untouched. It already opens as a proper letter ("Dear <name>,") and keeps its Round 15 dues lines.

### Before / after (standard case: saved customer Raheel, previous dues Rs. 5,000, new credit sale total Rs. 2,000 fully unpaid, so total dues Rs. 7,000)
Caption before:
`Receipt #HA-0014 from Hassan Agro | Customer: Raheel | Total: Rs. 2,000 | Previous Dues: Rs. 5,000 | Total Dues: Rs. 7,000`
Caption after:
`Dear Raheel, your bill #HA-0014 from Hassan Agro is ready. Bill Total: Rs. 2,000 | Previous Dues: Rs. 5,000 | Total Dues: Rs. 7,000. Thank you for your business!`
Saved customer without a dues snapshot:
`Dear Raheel, your bill #HA-0014 from Hassan Agro is ready. Bill Total: Rs. 2,000. Thank you for your business!`
Walk-in:
`Dear Customer, your bill #HA-0014 from Hassan Agro is ready. Bill Total: Rs. 2,000. Thank you for your business!`

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). The edited caption block was re-read in full; the name comes from the invoice's saved customer exactly as Round 15 resolved it (`customerName` when `customerId` is set), and the dues segment keeps the Round 15 guard (snapshot present + not returned).

### What Asif must do (round 16)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round).
2. Check: share a credit bill of a saved customer who already owes money on WhatsApp - the message now greets him by name and shows the bill total, his previous dues and the total dues. Share a walk-in bill - the same message, greeted as "Dear Customer", with no dues segment.

## Round 17 (2026-12-03): Customize Business - margin pills now match the Owner Margin field height

Asif's screenshot of the Customize Business dialog, "Default Profit Margin & Tier Auto-Pricing" block: the Percent % / Flat Rs. pills rendered much shorter than the Owner Margin % field beside them, so the row did not line up.

### What changed (app-only, one file: SettingsScreen.kt)
- Both mode pills (`AgriFilterChip` "Percent %" and "Flat ...") in that one row now carry `Modifier.height(56.dp)`.
- The Owner Margin % `OutlinedTextField` in the same row is pinned to the same explicit height (`Modifier.weight(1f).height(56.dp)`), so the equality does not depend on theme defaults. 56.dp is the standard field height already used for this same pill+field row in the product form calculator (Round 9); the field keeps its floating label and all behaviour. Nothing else in the dialog was touched.

### Verification
Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). The edited row was re-read in full; brace/paren/bracket balance 0 on SettingsScreen.kt; the `height` import was already present in the file.

### What Asif must do (round 17)
1. Rebuild the Android app in Android Studio (no backend change, no migration this round).
2. Check: open Customize Business and scroll to Default Profit Margin & Tier Auto-Pricing - the Percent % and Flat pills are now exactly as tall as the Owner Margin % field.

## Round 18 (2026-12-03): Pricing tiers are now FULLY DYNAMIC

Asif's requirement: the 4 fixed tiers (MRP / Distributor / Wholesaler / Retail) become a per-business list. A business can create as many tiers as it wants, rename them to anything (Dealer, Field Officer, FO...), reorder them, set each tier's step %, and delete tiers - managed the same in the Android app and the web admin panel, kept in sync.

### Data model
- A tier has a STABLE string id; the name is only a label. Renaming a tier never touches product prices or customer links.
- Seeded tiers keep the legacy ids MRP / DISTRIBUTOR / WHOLESALER / RETAIL, so every stored customer.pricing_tier and invoice.pricing_tier value keeps pointing at the same tier. New tiers get generated ids ("T" + 10 uppercase hex chars).
- `businesses.pricing_tiers_json` = JSON array [{"id":"RETAIL","name":"Retail","step":12},...] in list order. `products.tier_prices_json` = JSON object {tierId: price}.
- The legacy fields stay and are MIRRORED on every save for legacy ids still in the list (businesses.pricing_tier_labels_json, the four step fields inside pricing_rules_json, products' four price columns), so older builds/readers never contradict the dynamic list.
- Resolver (derive-on-read): when a stored JSON is empty, readers derive the tier list from the legacy labels + pricing-rule steps (+ industry preset labels) and the product price map from the legacy columns. Both migrations are therefore lossless and idempotent with no risky data rewriting.
- Seed/list order is [RETAIL, WHOLESALER, DISTRIBUTOR, MRP] (the historical order). The FIRST tier is Retail, which is today's POS walk-in default, so nothing changes for existing businesses until they edit the list. The fallback tier when POS has no customer is the first tier in the list.

### Step semantics (preserved exactly)
Each tier's suggested price is computed INDEPENDENTLY as floor x (1 + step/100), where floor = purchase cost with the owner margin applied (PERCENT or FLAT) - that is what both existing implementations (Kotlin and PHP) actually did, verified numerically against the Round 6 parity numbers. The dynamic implementation generalizes the same formula to N tiers. Suggestions round to whole rupees in all three calculators (app, panel JS, PHP service), per the Round 9 whole-rupee rule. Stored prices are never rounded by the migration.

### Delete rule (chosen, identical in app and panel)
Deletion is ALLOWED. Customers assigned to the deleted tier are reassigned to the first remaining tier; the deleted tier's prices are dropped from every product (price-map entry removed; a deleted legacy tier's legacy price column is zeroed); touched rows get fresh timestamps so the change syncs. Deleting the last remaining tier is refused - a business always keeps at least 1 tier.

### Migrations
- Backend: `2026_01_14_000000_add_dynamic_pricing_tiers.php` adds businesses.pricing_tiers_json and products.tier_prices_json (both Schema-guarded) with an idempotent PHP backfill (only rows whose new column is NULL/''): businesses get their tier list derived from current labels + rules steps; products get their price map from the four legacy columns.
- Android: Room v9 to v10, MIGRATION_9_10 adds businesses.pricingTiersJson and products.tierPricesJson (TEXT NOT NULL DEFAULT '').

### What changed
Backend: new PricingTierService (resolveTiers / tierName / resolveTierId / effectivePriceMap / priceForTier / suggestedPrices / resolveFormPrices / legacyMirrors); SyncController push/pull carry both new JSON fields with a preservation guard (an old app pushing a product without tierPricesJson never erases the stored map; the app pushes its RESOLVED tier list and EFFECTIVE price map); AdminController uses the service for the product-form calculator, customer tier resolution, reports tier names, and CSV exports (single-business product export uses that business's tier names as price columns; invoice export prints tier names); AuthController seeds pricing_tiers_json on business creation; PurchaseImportService writes an all-zero tier map for import-created products; businesses panel gets a dynamic tier editor (add / rename / reorder / delete / step %, custom controls only); products panel generates one price field per tier of the selected business; customers panel builds the tier select from the business's dynamic list; invoices list + invoice page print tier NAMES.
Android: BusinessCustomization (PricingTierDef, dynamic calculator, form-price resolver, JSON codecs); Entities (BusinessEntity.pricingTiers / tierLabelForId / resolveTierId / defaultTierId, ProductEntity.tierPricesMap / priceForTierId); AppDatabase v10; SyncModels DTOs; repository saveBusiness applies the delete rule in a transaction; AppViewModel billing draft carries a tier id (customer pick resolves against the dynamic list, clearing reverts to the pre-pick tier, fresh sales start on the first tier, saveProduct fills missing per-tier prices from dynamic suggestions); POS (BillingScreen + PosCheckoutSheet) tier chips iterate the dynamic list and cart pricing uses priceForTierId; CustomersTabContent tier chips + card badge use the dynamic list; InventoryScreen product card shows one pill per tier and the product form generates one editable price field per tier with Auto (+step%) / Custom hints; SettingsScreen has ONE shared PricingTiersEditor (name + step % + Up / Down / Delete + Add Tier, text-only buttons, 56.dp fields, delete refused at 1 tier) used by both the full Customize Business sheet and the quick Profit Margin card; InvoicePdfGenerator prints the tier name via tierLabelForId.

### Verification (isolated rig, production untouched)
- Backend rig 19/19: pre-Round-18 database seeded with a business whose MRP slot is named "FO" and steps 5/2/1/10 (Retail/Wholesaler/Distributor/MRP) plus a product with cost 1000 and stored prices 1176 / 1102.50 / 1050 / 1260. After the migration: pricing_tiers_json carries the custom names and steps in seeded order; tier_prices_json equals the four stored prices exactly (lossless, 1102.50 kept); running the migration a second time changes nothing (idempotent). Calculator parity (cost 1000, margin 5%): 1050 / 1103 / 1176 / 1260 (whole-rupee suggestions). Adding a 5th tier "Dealer" step 8 at margin 30%: floor 1300, Dealer suggestion 1404, FO 1430, and priceForTier returns the Dealer price for POS. Rename FO to "Field Officer": product price map keys and the customer's tier id untouched, new name resolves. Delete the in-use MRP tier via the real AdminController code path: the customer is reassigned to the first tier (RETAIL), the MRP price is dropped from the product map, the legacy mrp_price column is zeroed, other prices intact.
- Sync round trip over real HTTP 9/9: login, push a business with 5 tiers (incl. Dealer) and a product with a Dealer price, pull returns both byte-identical; an old-style push without tierPricesJson does not erase the stored price map.
- Panel (Playwright, 1366px and 390px): login; businesses editor renders all 5 tier rows with Dealer and FO; products form generates a price field per tier including Dealer after switching the business; no horizontal overflow at 390px.
- Android: static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). Brace/paren/bracket balance 0 on all 12 edited Kotlin files; no remaining PricingTier.entries iteration or priceForTier( calls in POS/customer/product UI.

### Known leftovers (honest)
- The app's sales CSV export (CsvExporter.buildSalesCsv) still prints the raw tier id, because that function has no BusinessEntity in scope; for seeded tiers the ids are the legacy names (RETAIL etc.), so the output reads the same as before. Giving it names needs the business passed in - a small follow-up.
- Panel invoice/receipt tier names and reports were converted; any older stored invoice keeps its tier id and resolves its name against the business's CURRENT list (a renamed tier shows its new name on old invoices, which is the intended label behavior).

### What Asif must do (round 18)
1. Deploy the backend (ONE new migration: 2026_01_14) - this also runs the still-pending 2026_01_13 migration if it has not run yet.
2. Rebuild the Android app in Android Studio (Room v10).
3. Check: Customize Business shows your tiers as FO / Distributor / Wholesaler / Retail with steps 10 / 1 / 2 / 5 - unchanged until you edit. Add a test tier (e.g. Dealer), open a product, and its price field appears in the calculator; POS shows the new tier chip.

## Round 19 (2026-12-03): Tier prices now resolve LIVE - Auto prices follow step % and new tiers with no product edit; calculator block cleaned up

Asif's complaint after Round 18: adding a new tier in Customize Business, or changing an existing tier's step %, did NOT change the prices shown in Stock/Inventory and POS. Every product kept the prices frozen into its stored price map at its last form save; the new values only appeared after opening each product's Edit and pressing Recalculate. He wants prices to refresh automatically wherever they are shown or used, the moment those screens load, computed from the current tier list and percentages.

### Root cause
Round 18 made the tier LIST dynamic but kept PRICES as stored snapshots. The product form's calculator materialized its suggestions into products.tier_prices_json on every save, and every reader (POS, inventory, panel) served the stored map. Nothing at read time knew which stored prices were calculator-made (safe to move) and which the user had typed (must never move) - the form's Auto/Custom state (manualTiers) existed only as form-session UI state and was never persisted.

### The resolver (one rule, both sides)
Every price read for display or selling now goes through a single effective-price resolver - `PricingTierService::resolvedPriceMap / priceForTierResolved` on the backend, `ProductEntity.resolvedTierPrices / resolvedPriceForTierId` in the app - with identical semantics:

- **Custom tier** (price the user typed): the stored price, exactly as set. It never moves when steps or margins change.
- **Auto tier** (price the calculator made): the LIVE suggestion from the product's CURRENT purchase cost, the business's CURRENT margin settings (pricing_rules_json owner margin) and the tier's CURRENT step %. Never read from storage.
- A tier with no stored price at all (e.g. a tier added after the product was saved) resolves to the live suggestion, so a new tier prices every Auto product immediately.
- A tier whose suggestion is 0 (no cost recorded on the product) falls back to the stored price, so cost-less products keep the prices they have always shown.
- Fallback shape is unchanged: unknown tier id -> first tier's resolved price -> legacy retail column.

Converted readers - app: POS product tiles (BillingScreen), cart pricing on add / tier switch / customer pick / customer clear (AppViewModel), inventory product card tier pills (InventoryScreen). Panel: the products list Tier Prices column AND the edit form's prefill (both read the same resolved map in products.blade.php), and the single-business inventory CSV export. The product EDIT form keeps its behaviour (fields prefilled, live calculation while typing) but now prefills from the resolver, and its Auto/Custom state initializes from the persisted flags instead of "any stored price exists". Invoice documents keep their sale-time prices, as always.

### Custom-flag persistence + the migration inference
New storage: `products.tier_price_custom_json` - a JSON object {tierId: true} holding ONLY the Custom tiers. "{}" means "flags recorded, all Auto"; NULL/blank means "never recorded".

- Backend migration `2026_01_15_000000_add_tier_price_custom_to_products.php` adds the column and backfills every NULL row by INFERENCE: for each product and tier of its business, a stored price that is set and differs from the live suggestion (current cost + margin + step) by more than Rs. 1 is Custom; anything else is Auto. The one-rupee tolerance is deliberate: suggestions are whole rupees (Round 9) while older stored prices can carry a sub-rupee artifact (1102.50 stored where today's suggestion is 1103) - that is rounding, not a user price. The migration is idempotent (only NULL rows are touched).
- Room v10 -> v11 (MIGRATION_10_11) adds `tierPriceCustomJson TEXT NOT NULL DEFAULT ''`. No Room backfill is possible in SQL, so an unrecorded product's flags are INFERRED LIVE by the app resolver with the identical rule until the product is next saved or a sync pull delivers the server's recorded flags - both sides therefore agree on every product.
- Form saves persist the flags from the form's (now silent) manual tracking: the app writes `tierPriceCustomJson` on both the Save and the abandoned-draft paths; the panel submits hidden `tier_custom[<id>]` inputs and AdminController stores them (with a suggestion-comparison fallback for submissions that carry no flags). Deleting a tier strips its flag along with its price, on both sides.
- Sync carries the field both ways (`tierPriceCustomJson`): push accepts it with the Round 13/18 preservation guard (a push carrying no flags - an older app build - never erases recorded ones; when neither side has flags, the server derives them once at push time with the same inference); pull returns the recorded flags verbatim, blank when never recorded.

### Calculator block cleanup (Asif's detailed spec, app AND panel forms)
The Add/Edit Product form's calculator block was decluttered exactly as specified:

- REMOVED the "Smart Cost & Margin Calculator" heading line and the "Recalculate" button. The calculation is already live as the user types in the cost/margin fields (the watcher applies it), so both were dead weight; everything below moves up.
- REMOVED every status/helper text around the tier price fields: no "Auto filled and editable", no "(Rs.)" helper wording in the "Selling Prices" header (it is now just "Selling Prices"), and NO status line under a tier price at all - no "Auto (x%)", no "Custom", nothing, ever.
- INSTEAD the tier's step % moved INTO the field label, in brackets next to the tier name: "Retail (5%)", "FO (10%)".
- Internal behaviour unchanged: live auto-calculation while typing stays, and the Auto/Custom tracking keeps working silently underneath (it is what the resolver reads) - only the visible wording went.

Before (both forms had the same shape):
```
Smart Cost & Margin Calculator                    [ Recalculate ]
[ Profit % ] [ Flat Rs. ]   [ Min Margin: 30            ]
Landed Cost: Rs. 1,000 - Base Floor: Rs. 1,300
Selling Prices (Rs.) (Auto-filled & Editable)
[ Retail              ]  [ Wholesaler           ]
  Auto (+5%)               Auto (+2%)
[ Distributor         ]  [ FO                   ]
  Auto (+1%)               Auto (+10%)
```
After:
```
[ Profit % ] [ Flat Rs. ]   [ Min Margin: 30            ]
Landed Cost: Rs. 1,000 - Base Floor: Rs. 1,300
Selling Prices
[ Retail (5%)         ]  [ Wholesaler (2%)      ]
[ Distributor (1%)    ]  [ FO (10%)             ]
```

### Verification (isolated rig, production untouched)
- Backend rig 18/18 (fresh pre-Round-19 schema, migration run standalone, twice): inference on the all-Auto product records {}; the mixed product records only {RETAIL: true} (typed 1500 vs suggestion 1365); THE known cost-1000 parity product (margin 5%, steps 12/5/0/20, stored 1176 / 1102.50 / 1050 / 1260) infers ALL Auto - the 1102.50 wholesaler price sits within the one-rupee tolerance of the 1103 suggestion; second migration run changes nothing. Resolver: baseline matches suggestions; Retail step 5->7 moves the Auto product 1365 -> 1391 with NO product edit while the Custom product stays 1500 (and the POS read agrees); Wholesaler step 2->4 moves BOTH products' Auto wholesaler price 1326 -> 1352 while the Custom Retail stays 1500; adding a "Dealer" tier at step 8 makes its price (1404) appear in both products' resolved maps and POS reads immediately. A product whose flags are NULL again (old-build write) still infers live and resolves identically.
- Sync round trip over real HTTP 8/8: login; push with flags -> pull returns {RETAIL: true} exactly; old-build push without the field -> recorded flags preserved; brand-new unflagged product pushed -> the server derives {RETAIL: true} by inference at push time.
- Panel (Playwright, 1366px + 390px) 17/17 + save flow 6/6: the products list renders the resolved values (Auto Product Retail 2,000 inferred-Custom / Wholesaler 1,352 / Dealer 1,404; Mixed Product Retail 1,500 / Wholesaler 1,352); the edit form contains no "Smart Cost" heading, no Recalculate button, no "Auto-filled" wording and zero hint elements; the Retail label reads "Retail (7%)"; the field prefills 1500 from the resolver; the hidden flags read tier_custom[RETAIL]=1, tier_custom[WHOLESALER]=0; typing 2000 over Wholesaler and saving persists flags {RETAIL: true, WHOLESALER: true} and the 2000 price while untouched tiers stay Auto; no horizontal overflow at 390px.
- Android: static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). String/comment-aware brace/paren/bracket balance 0 on all 8 edited Kotlin files; no remaining priceForTierId( call sites outside its own definition (all readers use the resolver); the two imports orphaned by the heading/button removal (AutoFixHigh, TextButton) were removed.

### What Asif must do (round 19)
1. Deploy the backend (ONE new migration: 2026_01_15) - this also runs any still-pending earlier migrations (2026_01_13 / 2026_01_14) if they have not run yet.
2. Rebuild the Android app in Android Studio (Room v11).
3. Check: in Customize Business change a tier's step % (e.g. Retail 5 -> 7) and open Stock or POS - every Auto product's price for that tier has already moved; a price you once typed by hand on any product has NOT moved. Add a new tier and it is priced everywhere at once. Open a product's Edit: no calculator heading, no Recalculate button, no Auto/Custom words - just the tier fields labelled like "Retail (7%)".

## Round 20 (2026-12-03): Business Reset wipes ONLY operational data - configuration is untouchable, on both sides and across sync

Asif's rule, stated plainly: resetting a business clears the records created by doing business, and must NEVER destroy the business's setup. Whatever he configured - pricing tiers and their percentages, tax presets, theme and colors, categories, payment methods, margin defaults, business profile - stays same to same after a reset, in the app and in the admin panel, and a reset on one side must not carry a settings wipe to the other side through sync.

### Audit: what the reset actually did before this round (code-verified, both sides)

The reset already had the right shape: one shared backend service (`BusinessResetService::softResetBusiness`) behind BOTH entry points (panel `AdminController::resetBusiness`, API `SyncController::resetBusiness` for the app), and the app additionally wipes its local Room copies of the same sets. All configuration lives on the `businesses` row itself (server) / `BusinessEntity` (app), and no reset path modified that row beyond bumping its two timestamps. The audit table:

| WIPED by reset (soft-delete, identical on server, panel and app) | PRESERVED (never touched by any reset path) |
|---|---|
| products (incl. drafts and their stock) | The whole business profile: name, tagline, phone, email, address, tax id, invoice prefix & footer, default tax rate |
| invoices / sales (orders) | Pricing tiers: `pricing_tiers_json` (the Round 18 dynamic list incl. custom names & step %), legacy tier labels and `pricing_rules_json` (default margin mode/value + steps) |
| customers | Tax presets (`tax_presets_json`) |
| expenses | Theme (`theme_key`) and the panel's brand/palette settings |
| vendors + vendor_transactions (ledgers & balances) | Product categories & expense categories |
| stock_returns | Payment methods |
| purchase_imports + purchase_import_items | Business type preset, currency, track expiry/batch switches & field labels, logo, owner link |
| | Team roles (global + per-business), staff users & logins, app settings, authorized apps, audit log, and the reset backup snapshots themselves |

Two audit notes:
- **Invoice items** (`invoice_items`) have no business_id / is_deleted columns anywhere in the system and are never deleted by any flow; after a reset their parent invoices are soft-deleted, and every read path (panel invoice views, Profit & Loss, sync pull, the app's invoice relation) reaches items only through a non-deleted invoice, so the orphaned rows are inert. They are deliberately retained: a snapshot restore un-deletes the invoices and their items reattach exactly (rig-proven below).
- **Sync cannot carry a settings wipe in either direction.** An app reset never modifies or marks the business row PENDING, so no configuration change is pushed; the reset also stamps the reset time into `updated_at_ms` of every wiped row AND of the business row, and both push handlers (server) and pull handlers (app) are last-write-wins on that timestamp - so a stale pre-reset push from any device is skipped on the server, and post-reset pulls apply the deletes on phones. One system-wide LWW caveat, not specific to reset: a record whose `updated_at_ms` is NEWER than the reset moment (genuinely edited after the reset on another device, or a device clock running ahead of the server) wins over the reset; and records created offline on a phone that had never synced before a PANEL reset are unknown to the server and arrive as new data on that phone's next push (an app-initiated reset is immune - the app pushes pending changes before calling the reset endpoint).

### Vendor decision (Asif, confirmed 2026-12-03)
Vendors are wiped in a reset exactly like customers, together with their ledgers and balances (vendor balances derive from the wiped purchases, so keeping the vendors would keep meaningless balances). This was already the behavior; Asif confirmed it as his choice - it is not an open question.

### What was fixed this round
1. **Caution wording, app and panel.** Both dialogs previously said the business would start "fresh/clean like a newly created business" - which wrongly implies preset defaults come back - and only vaguely promised "settings remain untouched". The app Danger Zone card, the app caution dialog and the panel reset modal now state the two lists plainly: what will be DELETED (products and stock, invoices and sales, customers, expenses, vendors with their ledgers and balances, stock returns, purchase import records) and what will NOT change (pricing tiers and their percentages, tax presets, theme and brand colors, product and expense categories, payment methods, default margin settings, business profile and owner login). Buttons remain text-only, as everywhere.
2. **App reset honesty fix (`HassanAgroRepository.softResetBusiness`).** The flow pushes pending changes, calls the server reset, then soft-deletes locally. It marked the local deletes SYNCED whenever the server reset succeeded - even when the pre-reset push had FAILED, in which case records that exist only on that phone would be stranded: never delivered to the server and missing from the restore snapshot. The push result is now captured, and local deletes are marked SYNCED only when the server reset ran AND the pre-reset push actually landed; otherwise they stay PENDING and the next sync delivers them.
3. No backend logic change was needed: the service already preserved configuration exactly; the panel reset exists and already used the same service with identical behavior.

### Verification (isolated rig, SQLite copy of the real backend; production untouched)
- Backend rig **45/45** through the real controllers: seeded a business with 5 dynamic tiers (incl. "Dealer", custom steps), 3 tax presets, CRIMSON theme, custom product/expense categories, custom payment methods, margin rules, plus 11 operational records (2 products incl. a draft, customer, invoice + item, expense, vendor with 2 ledger entries, stock return, purchase import + item) and a control business. API reset (the app's path) cleared exactly 11; every operational table had 0 active rows for the business while a second business stayed fully untouched; **the businesses row was byte-identical after the reset except the two timestamps**; pull returned the config JSONs verbatim and the wiped rows as deleted; a stale pre-reset push (old theme/tiers/taxes on the business, and an un-delete of a wiped product) changed nothing on the server; the panel reset (`AdminController`, ADMIN_PANEL snapshot) behaved identically on a third business; a snapshot restore brought all 11 records back with the configuration still intact.
- Panel Playwright **9/9** at 1366px and 390px: login, businesses page, reset modal opens with the new DELETE / will-NOT-change wording, no horizontal overflow at either width (screenshot-checked).
- App side static audit only (no Android SDK here): brace/paren/bracket balance 0 on both edited Kotlin files; the reset's DAO wipe list matches the backend table list one to one.

### What Asif must do (round 20)
1. Deploy the backend (this round changes only the panel's businesses view text - NO new migration; if Round 19's migration `2026_01_15` is not deployed yet it still goes with Round 19's deploy).
2. Rebuild the Android app in Android Studio (no Room change this round).
3. Check: open Settings -> Reset Business Data (or the panel's Reset Data) - the caution now lists what will be deleted and what will stay. Run a reset on a test business and confirm its tiers, tax presets, theme, categories and payment methods are exactly as before while products/customers/invoices are gone.

Push note: Round 19's work was fully staged in this local copy but not yet pushed when Round 20 was pushed, so this commit also carries Round 19's already-written report section above and its tier-flag hunk in `HassanAgroRepository.kt` (the local file state both rounds were built on); Round 20's own changes are the reset wording in `SettingsScreen.kt` + `businesses.blade.php`, the SYNCED/PENDING honesty fix in the same repository function, and this section.

## Round 21 (2026-12-04): Thermal receipt canvas height - footer and status stamp clear of the serrated edge

Asif shared two receipts from the rebuilt app. HA-0017 (1 item, saved customer with dues snapshot): the zig-zag bottom edge cut straight through the "Thank you for your business!" line and the "*** CREDIT ***" stamp sat squeezed on the very bottom edge. HA-0018 (8 items, walk-in credit sale): the receipt grew taller and the footer was clear, but the "*** CREDIT ***" stamp still overlapped the zig-zag teeth.

### Root cause (measured against the draw code, not guessed)

`InvoicePdfGenerator.computeThermalPageHeight` did not budget the bottom of the receipt. Its base (166) roughly equals the draw position of the FOOTER line of a minimal receipt, so the closing stamp line, the text descent, the 6pt serrated teeth and the 10pt paper bottom margin were never accounted for; per-line allowances were also slightly off from the real draw increments in both directions. Replaying `drawThermalReceiptOnCanvas` line by line:

- HA-0017: estimator gave page height 284; the draw code puts the footer baseline at 273 and the stamp baseline at exactly 284 (the page edge), while the teeth top edge sits at 268 - the teeth cut through the footer text and the stamp fell off the paper.
- HA-0018: estimator gave 428; footer baseline 404 (clear), stamp baseline 415, teeth top edge 412 - the teeth cut through the middle of the stamp glyphs, exactly as in Asif's screenshot.

### Fix (app-only, one function: InvoicePdfGenerator.kt)

`computeThermalPageHeight` now mirrors the draw increments line for line (fixed part 176 = the exact baseline of the closing stamp for a minimal receipt, 22 per item, 10 per optional header/meta line, 11/12/23 for discount/tax/balance/dues rows), then adds an explicit 27pt bottom allowance: stamp descent + clear space + the 6pt serrated teeth + the 10pt paper bottom margin. The 280pt minimum height is unchanged, so small receipts look as before. Both the shared receipt PNG and the thermal PDF use this one function, so both are fixed.

### Verification

Static audit only (no Android SDK here; Asif's Android Studio build is the runtime check). A line-by-line simulation of the draw code against the new estimator passes for every configuration, always with 8.5pt clearance between the stamp glyphs and the teeth top edge once past the minimum height: HA-0017 exact (height 284 -> 311), HA-0018 exact (428 -> 442), walk-in cash minimal (280 floor kept), full configuration with discount, notes, phone and tax ID at 8 and at 20 items, a returned invoice (no balance/dues rows), and a cash sale carrying only the previous-dues snapshot. Brace/paren/bracket balance 0 on the edited file. No backend change, no migration, no Room change.

### What Asif must do (round 21)

1. Rebuild the Android app in Android Studio (app-only change; no backend deploy, no migration).
2. Check: share a credit receipt as an image - the "Thank you" line and the "*** CREDIT ***" stamp now sit fully on the white paper with clear space above the zig-zag edge, on short and long receipts alike.
