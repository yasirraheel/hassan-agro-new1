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
