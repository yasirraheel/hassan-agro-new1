<?php

namespace App\Services;

use Carbon\Carbon;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;

/**
 * CSV Purchase Imports (upload -> draft products -> form completion).
 *
 * A CSV import never touches expenses or vendor balances directly.
 * It lands as a DRAFT purchase_imports record with purchase_import_items,
 * and every line also materializes as a DRAFT product (products.is_draft)
 * inside the Products list, carrying the CSV values, so the admin can
 * complete it through the normal Add/Edit Product form. There is no
 * separate imports management module: the upload is the only import
 * screen, and drafts are managed only in the Products list. A draft
 * product is not sellable and its stock is not available until the line
 * is completed. Only when an item is COMPLETED (by saving its draft
 * product in the product form via finalizeDraftProduct, which runs the
 * shared approveItem path) does it:
 *   - activate the draft product (or, when an ACTIVE product already
 *     matches on name + pack size + batch, merge into it: the matched
 *     product is restocked and the draft row is removed, so a duplicate
 *     active product never appears),
 *   - log a "Stock Purchase" expense (settled via Vendor Account),
 *   - post a STOCK_PURCHASE vendor ledger entry with signed_amount = -value
 *     (negative balance = payable due to the vendor, per VendorLedgerService).
 *
 * The supplier "policy" text is stored on the item and copied to the product
 * info on approval. It is internal only and is never rendered on any
 * customer-facing invoice or receipt.
 */
class PurchaseImportService
{
    private bool $tablesEnsured = false;

    public function __construct(
        private readonly AuditLogService $audit
    ) {
    }

    public function nowMs(): int
    {
        return (int) round(microtime(true) * 1000);
    }

    /**
     * Self-healing table creation so CSV Imports work immediately even
     * before php artisan migrate is executed on a live host.
     */
    public function ensureTablesExist(): void
    {
        if ($this->tablesEnsured) {
            return;
        }

        if (Schema::hasTable('products')) {
            Schema::table('products', function (Blueprint $table) {
                if (!Schema::hasColumn('products', 'company')) {
                    $table->string('company', 200)->default('');
                }
                if (!Schema::hasColumn('products', 'policy')) {
                    $table->string('policy', 255)->default('');
                }
                if (!Schema::hasColumn('products', 'is_draft')) {
                    // Draft products: imported lines live in the Products list
                    // as drafts until completed through the product form.
                    // Drafts are not sellable.
                    $table->boolean('is_draft')->default(false);
                }
            });
        }

        if (!Schema::hasTable('purchase_imports')) {
            Schema::create('purchase_imports', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('vendor_id', 64)->default('')->index();
                $table->string('vendor_name', 200)->default('');
                $table->string('source_label', 255)->default('');
                $table->string('status', 32)->default('DRAFT')->index();
                $table->text('notes')->nullable();
                $table->string('performed_by_id', 64)->default('');
                $table->string('performed_by_name', 150)->default('');
                $table->bigInteger('created_at_ms')->default(0);
                $table->bigInteger('updated_at_ms')->default(0);
                $table->bigInteger('server_modified_at_ms')->default(0)->index();
                $table->boolean('is_deleted')->default(false)->index();
            });
        }

        if (!Schema::hasTable('purchase_import_items')) {
            Schema::create('purchase_import_items', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('import_id', 64)->index();
                $table->string('business_id', 64)->index();
                $table->string('product_name', 200);
                $table->string('pack_size', 64)->default('');
                $table->string('brand', 200)->default('');
                $table->string('company', 200)->default('');
                $table->string('batch_number', 128)->default('');
                $table->integer('quantity')->default(0);
                $table->decimal('value', 15, 2)->default(0);
                $table->decimal('cost_per_unit', 15, 2)->default(0);
                $table->string('policy', 255)->default('');
                $table->string('status', 32)->default('PENDING')->index();
                $table->string('product_id', 64)->default('');
                $table->string('expense_id', 64)->default('');
                $table->string('vendor_transaction_id', 64)->default('');
                $table->string('approved_by_id', 64)->default('');
                $table->string('approved_by_name', 150)->default('');
                $table->bigInteger('approved_at_ms')->default(0);
                $table->string('performed_by_id', 64)->default('');
                $table->string('performed_by_name', 150)->default('');
                $table->bigInteger('created_at_ms')->default(0);
                $table->bigInteger('updated_at_ms')->default(0);
                $table->bigInteger('server_modified_at_ms')->default(0)->index();
                $table->boolean('is_deleted')->default(false)->index();
            });
        }

        $this->tablesEnsured = true;
    }

    /**
     * Default expiry for a product created by a CSV import: the CSV has
     * no expiry column, so the product gets the import date plus one
     * year (same calendar day, next year) - never 0, which renders as
     * 1970. Computed through the same date-string + end-of-day
     * conversion the product form uses (AdminController::
     * productFormExpiryMs), so an imported draft's stored expiry is
     * indistinguishable from a form-picked date.
     */
    private function defaultImportExpiryMs(int $importMs): int
    {
        $date = Carbon::createFromTimestampMs($importMs)
            ->setTimezone(config('app.timezone'))
            ->addYear()
            ->format('Y-m-d');

        return Carbon::parse($date)->endOfDay()->getTimestampMs();
    }

    public static function costPerUnit(int $quantity, float $value): float
    {
        if ($quantity <= 0) {
            return 0.0;
        }
        return round($value / $quantity, 2);
    }

    /**
     * Matches a vendor by name inside the business (case-insensitive) or
     * creates it with a zero opening balance, following vendor conventions.
     */
    public function resolveOrCreateVendor(string $businessId, string $vendorName, array $actor): ?object
    {
        $name = trim($vendorName);
        if ($name === '') {
            return null;
        }

        $existing = DB::table('vendors')
            ->where('business_id', $businessId)
            ->where('is_deleted', false)
            ->get()
            ->first(fn ($v) => strcasecmp(trim((string) $v->name), $name) === 0);
        if ($existing) {
            return $existing;
        }

        $now = $this->nowMs();
        $id = (string) Str::uuid();
        $row = [
            'id' => $id,
            'business_id' => $businessId,
            'name' => $name,
            'company_name' => '',
            'phone' => '',
            'email' => '',
            'address' => '',
            'opening_balance' => 0,
            'opening_proof_path' => null,
            'notes' => 'Auto-created from CSV purchase import',
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        DB::table('vendors')->insert($row);
        $this->audit->record(
            $actor,
            'CREATE',
            'vendor',
            $id,
            $name,
            $businessId,
            null,
            null,
            $row,
            "Created vendor account {$name} (auto-created from CSV purchase import)"
        );

        return DB::table('vendors')->where('id', $id)->first();
    }

    /**
     * Creates one DRAFT import per vendor group from normalized CSV rows.
     * Rows with an empty product name or non-positive quantity are skipped.
     *
     * @param array<int, array<string, mixed>> $rows
     * @return array{imports: array<int, object>, created_items: int, skipped: int}
     */
    public function createDraftsFromRows(string $businessId, array $rows, string $sourceLabel, array $actor): array
    {
        $this->ensureTablesExist();

        $groups = [];
        $skipped = 0;
        foreach ($rows as $row) {
            $name = trim((string) ($row['product_name'] ?? ''));
            $qty = (int) ($row['quantity'] ?? 0);
            if ($name === '' || $qty <= 0) {
                $skipped++;
                continue;
            }
            $vendorName = trim((string) ($row['vendor'] ?? ''));
            $groups[$vendorName][] = $row;
        }

        $imports = [];
        $createdItems = 0;
        foreach ($groups as $vendorName => $groupRows) {
            $created = $this->createDraft($businessId, $vendorName, $groupRows, $sourceLabel, $actor);
            if ($created) {
                $imports[] = $created;
                $createdItems += count($groupRows);
            }
        }

        return ['imports' => $imports, 'created_items' => $createdItems, 'skipped' => $skipped];
    }

    /**
     * Creates a single DRAFT import (header + items) for one vendor.
     *
     * @param array<int, array<string, mixed>> $rows
     */
    public function createDraft(string $businessId, string $vendorName, array $rows, string $sourceLabel, array $actor): ?object
    {
        $this->ensureTablesExist();
        if (empty($rows)) {
            return null;
        }

        return DB::transaction(function () use ($businessId, $vendorName, $rows, $sourceLabel, $actor) {
            $vendor = $this->resolveOrCreateVendor($businessId, $vendorName, $actor);
            $now = $this->nowMs();
            $importId = (string) Str::uuid();

            $importRow = [
                'id' => $importId,
                'business_id' => $businessId,
                'vendor_id' => $vendor ? (string) $vendor->id : '',
                'vendor_name' => $vendor ? (string) $vendor->name : trim($vendorName),
                'source_label' => trim($sourceLabel),
                'status' => 'DRAFT',
                'notes' => '',
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];
            DB::table('purchase_imports')->insert($importRow);

            foreach ($rows as $row) {
                $itemRow = $this->buildItemRow(
                    $importId,
                    $businessId,
                    $row,
                    $actor,
                    $now
                );
                DB::table('purchase_import_items')->insert($itemRow);
                // Every imported line also becomes a DRAFT product in the
                // Products list (unless it matches an existing ACTIVE
                // product, which approval simply restocks as before).
                $draftProductId = $this->materializeDraftProduct($itemRow, $vendor, $actor, $now);
                if ($draftProductId !== '') {
                    DB::table('purchase_import_items')->where('id', $itemRow['id'])->update([
                        'product_id' => $draftProductId,
                    ]);
                }
            }

            $total = collect($rows)->sum(fn ($r) => (float) ($r['value'] ?? 0));
            $this->audit->record(
                $actor,
                'CREATE',
                'purchase_import',
                $importId,
                ($importRow['vendor_name'] !== '' ? $importRow['vendor_name'] : 'No Vendor') . ' · ' . count($rows) . ' items',
                $businessId,
                null,
                null,
                $importRow,
                'Created draft purchase import (' . count($rows) . ' items, Total: ' . number_format((float) $total, 0) . ') from ' . ($sourceLabel !== '' ? $sourceLabel : 'CSV')
            );

            return DB::table('purchase_imports')->where('id', $importId)->first();
        });
    }

    /**
     * @param array<string, mixed> $row
     * @return array<string, mixed>
     */
    private function buildItemRow(string $importId, string $businessId, array $row, array $actor, int $now): array
    {
        $qty = (int) ($row['quantity'] ?? 0);
        $value = round((float) ($row['value'] ?? 0), 2);

        return [
            'id' => (string) Str::uuid(),
            'import_id' => $importId,
            'business_id' => $businessId,
            'product_name' => trim((string) ($row['product_name'] ?? '')),
            'pack_size' => trim((string) ($row['pack_size'] ?? '')),
            'brand' => trim((string) ($row['brand'] ?? '')),
            // Brand and Company are one field now (Company): the Company
            // column wins, a Brand-only row lands in Company, so no brand
            // text is ever lost.
            'company' => trim((string) ($row['company'] ?? '')) !== ''
                ? trim((string) ($row['company'] ?? ''))
                : trim((string) ($row['brand'] ?? '')),
            'batch_number' => trim((string) ($row['batch_number'] ?? '')),
            'quantity' => $qty,
            'value' => $value,
            'cost_per_unit' => self::costPerUnit($qty, $value),
            'policy' => trim((string) ($row['policy'] ?? '')),
            'status' => 'PENDING',
            'product_id' => '',
            'expense_id' => '',
            'vendor_transaction_id' => '',
            'approved_by_id' => '',
            'approved_by_name' => '',
            'approved_at_ms' => 0,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
    }

    /**
     * The approval product-match rule: same business + product name + pack
     * size + batch number, not deleted.
     */
    private function findProductMatch(string $businessId, string $name, string $packSize, string $batchNumber, bool $activeOnly = false): ?object
    {
        $query = DB::table('products')
            ->where('business_id', $businessId)
            ->where('is_deleted', false)
            ->where('name', $name)
            ->where('pack_size', $packSize)
            ->where('batch_number', $batchNumber);
        if ($activeOnly && Schema::hasColumn('products', 'is_draft')) {
            $query->where('is_draft', false);
        }
        return $query->first();
    }

    /**
     * Creates the DRAFT product for one imported line, so the line is
     * visible and editable in the Products list from the moment of import.
     *
     * The draft carries the CSV values (name, pack size, brand, company,
     * batch, quantity as its stock figure, cost per unit as purchase price)
     * and is flagged is_draft: it is NOT sellable and its stock only becomes
     * available when the line is completed (product form save), which is
     * also when the money is posted, exactly once.
     *
     * A draft is created for EVERY line, including a line that matches an
     * existing ACTIVE product (the approval match rule): since the imports
     * module was removed, the Products list is the only place a line can
     * be reviewed and completed. On completion such a draft merges into
     * the matched product (restock + draft row removed, see approveItem),
     * so no duplicate active product ever appears.
     *
     * @param array<string, mixed> $itemRow
     */
    private function materializeDraftProduct(array $itemRow, ?object $vendor, array $actor, int $now): string
    {
        if (!Schema::hasColumn('products', 'is_draft')) {
            return '';
        }
        $businessId = (string) $itemRow['business_id'];
        $qty = (int) $itemRow['quantity'];
        $cost = self::costPerUnit($qty, (float) $itemRow['value']);
        $productId = (string) Str::uuid();
        $productRow = [
            'id' => $productId,
            'business_id' => $businessId,
            'name' => (string) $itemRow['product_name'],
            'brand' => (string) $itemRow['brand'],
            'category' => 'General',
            'pack_size' => (string) $itemRow['pack_size'],
            'barcode' => '',
            'batch_number' => (string) $itemRow['batch_number'],
            'expiry_date_millis' => $this->defaultImportExpiryMs($now),
            'stock_qty' => $qty,
            'low_stock_threshold' => 10,
            'purchase_price' => $cost,
            'mrp_price' => 0,
            'distributor_price' => 0,
            'wholesaler_price' => 0,
            'retail_price' => 0,
            'is_draft' => true,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        if (Schema::hasColumn('products', 'vendor_id')) {
            $productRow['vendor_id'] = $vendor ? (string) $vendor->id : '';
            $productRow['vendor_name'] = $vendor ? (string) $vendor->name : '';
        }
        if (Schema::hasColumn('products', 'company')) {
            $productRow['company'] = (string) $itemRow['company'];
        }
        if (Schema::hasColumn('products', 'policy')) {
            $productRow['policy'] = (string) $itemRow['policy'];
        }
        DB::table('products')->insert($productRow);
        $this->audit->record(
            $actor,
            'CREATE',
            'product',
            $productId,
            (string) $itemRow['product_name'],
            $businessId,
            null,
            null,
            $productRow,
            "Draft product '{$itemRow['product_name']}' created from CSV import (Qty: {$qty}, Cost: " . number_format($cost, 2) . '), pending completion in the product form'
        );

        return $productId;
    }

    /**
     * Soft-deletes a line's draft product when the line itself is removed.
     * Only ever touches a product that is still a draft and has no other
     * pending line linked to it. Active products are never touched here.
     */
    private function voidDraftProduct(string $productId, array $actor, int $now): void
    {
        if ($productId === '' || !Schema::hasColumn('products', 'is_draft')) {
            return;
        }
        $product = DB::table('products')->where('id', $productId)->where('is_deleted', false)->first();
        if (!$product || !(bool) $product->is_draft) {
            return;
        }
        $otherPending = DB::table('purchase_import_items')
            ->where('product_id', $productId)
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->count();
        if ($otherPending > 0) {
            return;
        }
        DB::table('products')->where('id', $productId)->update([
            'is_deleted' => true,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);
    }

    /**
     * Counterpart of voidDraftProduct for the other delete direction: when
     * a DRAFT product is deleted directly from the Products list, its
     * pending import lines are voided with it (the caller soft-deletes the
     * product row itself). Nothing was ever posted for a pending line, so
     * nothing financial changes. Active products are never touched here.
     */
    public function voidPendingItemsForProduct(string $productId, array $actor): void
    {
        $this->ensureTablesExist();
        if (!Schema::hasColumn('products', 'is_draft')) {
            return;
        }
        $product = DB::table('products')->where('id', $productId)->first();
        if (!$product || !(bool) ($product->is_draft ?? false)) {
            return;
        }
        $now = $this->nowMs();
        $items = DB::table('purchase_import_items')
            ->where('product_id', $productId)
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->get();
        foreach ($items as $item) {
            DB::table('purchase_import_items')->where('id', $item->id)->update([
                'is_deleted' => true,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
            $this->refreshImportStatus((string) $item->import_id, $now);
        }
    }

    /**
     * Completion entry point used when a draft product is saved through the
     * normal Add/Edit Product form: approving its linked pending line is
     * what flips the product active and posts the money, exactly once (the
     * line must be PENDING to approve, and the vendor transaction is
     * guarded by its reference id, so a second completion posts nothing).
     *
     * @return array{ok: bool, message: string}
     */
    public function finalizeDraftProduct(string $productId, array $actor): array
    {
        $this->ensureTablesExist();
        $item = DB::table('purchase_import_items')
            ->where('product_id', $productId)
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->orderBy('created_at_ms')
            ->first();
        if ($item) {
            return $this->approveItem((string) $item->id, $actor);
        }
        if (Schema::hasColumn('products', 'is_draft')) {
            $now = $this->nowMs();
            DB::table('products')->where('id', $productId)->update([
                'is_draft' => false,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
        }
        return ['ok' => true, 'message' => 'Product activated.'];
    }

    /**
     * Adds one manual PENDING line item to an existing draft.
     *
     * @param array<string, mixed> $fields
     * @return array{ok: bool, message: string, item: ?object}
     */
    public function addItem(string $importId, array $fields, array $actor): array
    {
        $this->ensureTablesExist();
        $import = DB::table('purchase_imports')->where('id', $importId)->where('is_deleted', false)->first();
        if (!$import) {
            return ['ok' => false, 'message' => 'Draft import not found.', 'item' => null];
        }
        if (trim((string) ($fields['product_name'] ?? '')) === '' || (int) ($fields['quantity'] ?? 0) <= 0) {
            return ['ok' => false, 'message' => 'Product name and a quantity above zero are required.', 'item' => null];
        }

        $now = $this->nowMs();
        $row = $this->buildItemRow($importId, (string) $import->business_id, $fields, $actor, $now);
        DB::table('purchase_import_items')->insert($row);
        // A manually added line gets its draft product too, like a CSV line.
        $vendor = ((string) ($import->vendor_id ?? '')) !== ''
            ? DB::table('vendors')->where('id', (string) $import->vendor_id)->first()
            : null;
        $draftProductId = $this->materializeDraftProduct($row, $vendor, $actor, $now);
        if ($draftProductId !== '') {
            DB::table('purchase_import_items')->where('id', $row['id'])->update([
                'product_id' => $draftProductId,
            ]);
            $row['product_id'] = $draftProductId;
        }
        $this->refreshImportStatus($importId, $now);

        $this->audit->record(
            $actor,
            'CREATE',
            'purchase_import_item',
            $row['id'],
            $row['product_name'],
            (string) $import->business_id,
            null,
            null,
            $row,
            "Added draft line '{$row['product_name']}' ({$row['quantity']} units, " . number_format((float) $row['value'], 0) . ') to import draft'
        );

        return ['ok' => true, 'message' => "Line '{$row['product_name']}' added to the draft.", 'item' => DB::table('purchase_import_items')->where('id', $row['id'])->first()];
    }

    /**
     * Edits a PENDING draft line item. Approved items are locked.
     *
     * @param array<string, mixed> $fields
     * @return array{ok: bool, message: string}
     */
    public function updateItem(string $itemId, array $fields, array $actor): array
    {
        $this->ensureTablesExist();
        $item = DB::table('purchase_import_items')->where('id', $itemId)->where('is_deleted', false)->first();
        if (!$item) {
            return ['ok' => false, 'message' => 'Draft line not found.'];
        }
        if (strtoupper((string) $item->status) !== 'PENDING') {
            return ['ok' => false, 'message' => 'Approved lines can no longer be edited.'];
        }
        if (trim((string) ($fields['product_name'] ?? '')) === '' || (int) ($fields['quantity'] ?? 0) <= 0) {
            return ['ok' => false, 'message' => 'Product name and a quantity above zero are required.'];
        }

        $qty = (int) $fields['quantity'];
        $value = round((float) ($fields['value'] ?? 0), 2);
        $now = $this->nowMs();
        $update = [
            'product_name' => trim((string) $fields['product_name']),
            'pack_size' => trim((string) ($fields['pack_size'] ?? '')),
            'brand' => trim((string) ($fields['brand'] ?? '')),
            'company' => trim((string) ($fields['company'] ?? '')),
            'batch_number' => trim((string) ($fields['batch_number'] ?? '')),
            'quantity' => $qty,
            'value' => $value,
            'cost_per_unit' => self::costPerUnit($qty, $value),
            'policy' => trim((string) ($fields['policy'] ?? '')),
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        DB::table('purchase_import_items')->where('id', $itemId)->update($update);
        $after = DB::table('purchase_import_items')->where('id', $itemId)->first();

        // Keep the linked draft product in step with the edited line, so the
        // Products list and the product form show the same values.
        if ((string) ($item->product_id ?? '') !== '' && Schema::hasColumn('products', 'is_draft')) {
            $linked = DB::table('products')->where('id', (string) $item->product_id)->where('is_deleted', false)->first();
            if ($linked && (bool) $linked->is_draft) {
                $productSync = [
                    'name' => $update['product_name'],
                    'pack_size' => $update['pack_size'],
                    'brand' => $update['brand'],
                    'batch_number' => $update['batch_number'],
                    'stock_qty' => $qty,
                    'purchase_price' => $update['cost_per_unit'],
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ];
                if (Schema::hasColumn('products', 'company')) {
                    $productSync['company'] = $update['company'];
                }
                if (Schema::hasColumn('products', 'policy')) {
                    $productSync['policy'] = $update['policy'];
                }
                DB::table('products')->where('id', (string) $item->product_id)->update($productSync);
            }
        }

        $this->audit->record(
            $actor,
            'UPDATE',
            'purchase_import_item',
            $itemId,
            $update['product_name'],
            (string) $item->business_id,
            null,
            $item,
            $after,
            "Edited draft line '{$update['product_name']}'"
        );

        return ['ok' => true, 'message' => "Draft line '{$update['product_name']}' updated."];
    }

    /**
     * Soft-deletes one PENDING draft line. Never touches stock, expenses
     * or vendor balances: a pending line has created none of them.
     *
     * @return array{ok: bool, message: string}
     */
    public function deleteItem(string $itemId, array $actor): array
    {
        $this->ensureTablesExist();
        $item = DB::table('purchase_import_items')->where('id', $itemId)->where('is_deleted', false)->first();
        if (!$item) {
            return ['ok' => false, 'message' => 'Draft line not found.'];
        }
        if (strtoupper((string) $item->status) !== 'PENDING') {
            return ['ok' => false, 'message' => 'Approved lines cannot be removed from the draft.'];
        }

        $now = $this->nowMs();
        DB::table('purchase_import_items')->where('id', $itemId)->update([
            'is_deleted' => true,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);
        // Removing the line also removes its draft product; nothing was
        // ever posted for a pending line.
        $this->voidDraftProduct((string) ($item->product_id ?? ''), $actor, $now);
        $this->refreshImportStatus((string) $item->import_id, $now);

        $this->audit->record(
            $actor,
            'DELETE',
            'purchase_import_item',
            $itemId,
            (string) $item->product_name,
            (string) $item->business_id,
            null,
            $item,
            null,
            "Removed draft line '{$item->product_name}' from import draft (no stock, expense or balance was affected)"
        );

        return ['ok' => true, 'message' => "Draft line '{$item->product_name}' removed."];
    }

    /**
     * Soft-deletes a whole draft and its lines. Drafts have no stock,
     * expense or balance effects, so deleting one changes nothing else.
     *
     * @return array{ok: bool, message: string}
     */
    public function deleteImport(string $importId, array $actor): array
    {
        $this->ensureTablesExist();
        $import = DB::table('purchase_imports')->where('id', $importId)->where('is_deleted', false)->first();
        if (!$import) {
            return ['ok' => false, 'message' => 'Draft import not found.'];
        }

        $now = $this->nowMs();
        // The draft products of this draft's pending lines go with it.
        $pendingProductIds = DB::table('purchase_import_items')
            ->where('import_id', $importId)
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->pluck('product_id')
            ->all();
        DB::transaction(function () use ($importId, $import, $actor, $now) {
            DB::table('purchase_import_items')->where('import_id', $importId)->where('is_deleted', false)->update([
                'is_deleted' => true,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
            DB::table('purchase_imports')->where('id', $importId)->update([
                'is_deleted' => true,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
        });
        foreach ($pendingProductIds as $pendingProductId) {
            $this->voidDraftProduct((string) $pendingProductId, $actor, $now);
        }

        $label = ($import->vendor_name !== '' ? $import->vendor_name : 'Draft Import');
        $this->audit->record(
            $actor,
            'DELETE',
            'purchase_import',
            $importId,
            $label,
            (string) $import->business_id,
            null,
            $import,
            null,
            "Deleted draft purchase import for {$label} (no stock, expense or balance was affected)"
        );

        return ['ok' => true, 'message' => 'Draft import deleted. No stock, expenses or balances were affected.'];
    }

    /**
     * Approves one PENDING draft line inside a DB transaction with
     * duplicate protection. Creates/updates the product, logs the Stock
     * Purchase expense and posts the vendor payable entry.
     *
     * @return array{ok: bool, message: string}
     */
    public function approveItem(string $itemId, array $actor): array
    {
        $this->ensureTablesExist();

        return DB::transaction(function () use ($itemId, $actor) {
            $item = DB::table('purchase_import_items')->where('id', $itemId)->where('is_deleted', false)->first();
            if (!$item) {
                return ['ok' => false, 'message' => 'Draft line not found.'];
            }
            if (strtoupper((string) $item->status) !== 'PENDING') {
                return ['ok' => false, 'message' => 'This line is already ' . strtolower((string) $item->status) . '.'];
            }
            $import = DB::table('purchase_imports')->where('id', $item->import_id)->where('is_deleted', false)->first();
            if (!$import) {
                return ['ok' => false, 'message' => 'Draft import not found.'];
            }

            $now = $this->nowMs();
            $businessId = (string) $item->business_id;
            $qty = (int) $item->quantity;
            $value = round((float) $item->value, 2);
            $cost = self::costPerUnit($qty, $value);
            $vendorId = (string) ($import->vendor_id ?? '');
            $vendorName = (string) ($import->vendor_name ?? '');
            if ($vendorId !== '') {
                $vendor = DB::table('vendors')->where('id', $vendorId)->where('is_deleted', false)->first();
                if ($vendor) {
                    $vendorName = (string) $vendor->name;
                } else {
                    $vendorId = '';
                }
            }

            // 1) Product resolution.
            // A line linked to a DRAFT product (materialized at import time)
            // completes through THAT draft: its stock figure already carries
            // the line quantity (or the admin's edit from the product form),
            // so stock is NOT added again here. This is the single posting
            // path, reached by saving the draft in the Add/Edit Product form
            // (finalizeDraftProduct), and the line-status check above plus
            // the vendor-transaction reference guard below make a second
            // posting impossible.
            // Exception: when an ACTIVE product already matches the line
            // (name + pack size + batch), the draft MERGES into it instead
            // of activating as a duplicate: the matched product is restocked
            // by the draft's stock figure and the draft row is removed.
            $linkedDraft = null;
            if ((string) ($item->product_id ?? '') !== '' && Schema::hasColumn('products', 'is_draft')) {
                $candidate = DB::table('products')->where('id', (string) $item->product_id)->where('is_deleted', false)->first();
                if ($candidate && (bool) $candidate->is_draft) {
                    $linkedDraft = $candidate;
                }
            }

            if ($linkedDraft) {
                $activeMatch = $this->findProductMatch($businessId, (string) $item->product_name, (string) $item->pack_size, (string) $item->batch_number, true);
                if ($activeMatch) {
                    $addedQty = (int) $linkedDraft->stock_qty;
                    $mergeUpdate = [
                        'stock_qty' => (int) $activeMatch->stock_qty + $addedQty,
                        'performed_by_id' => (string) ($actor['id'] ?? ''),
                        'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                        'updated_at_ms' => $now,
                        'server_modified_at_ms' => $now,
                    ];
                    if ((float) ($linkedDraft->purchase_price ?? 0) > 0) {
                        $mergeUpdate['purchase_price'] = (float) $linkedDraft->purchase_price;
                    }
                    if ($vendorId !== '') {
                        $mergeUpdate['vendor_id'] = $vendorId;
                        $mergeUpdate['vendor_name'] = $vendorName;
                    }
                    if (trim((string) ($activeMatch->brand ?? '')) === '' && trim((string) $item->brand) !== '') {
                        $mergeUpdate['brand'] = (string) $item->brand;
                    }
                    if (Schema::hasColumn('products', 'company') && trim((string) ($activeMatch->company ?? '')) === '' && trim((string) $item->company) !== '') {
                        $mergeUpdate['company'] = (string) $item->company;
                    }
                    if (Schema::hasColumn('products', 'policy') && trim((string) ($activeMatch->policy ?? '')) === '' && trim((string) $item->policy) !== '') {
                        $mergeUpdate['policy'] = (string) $item->policy;
                    }
                    DB::table('products')->where('id', $activeMatch->id)->update($mergeUpdate);
                    $productId = (string) $activeMatch->id;
                    $afterProduct = DB::table('products')->where('id', $productId)->first();
                    $this->audit->record(
                        $actor,
                        'STOCK_ADJUST',
                        'product',
                        $productId,
                        (string) $item->product_name,
                        $businessId,
                        null,
                        $activeMatch,
                        $afterProduct,
                        "Completed import draft merged into existing product '{$item->product_name}': {$activeMatch->stock_qty} -> " . ((int) $activeMatch->stock_qty + $addedQty)
                    );
                    // The staging draft row goes away; the line's product_id
                    // is repointed to the matched product at step 4 below.
                    DB::table('products')->where('id', $linkedDraft->id)->update([
                        'is_deleted' => true,
                        'performed_by_id' => (string) ($actor['id'] ?? ''),
                        'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                        'updated_at_ms' => $now,
                        'server_modified_at_ms' => $now,
                    ]);
                    $this->audit->record(
                        $actor,
                        'DELETE',
                        'product',
                        (string) $linkedDraft->id,
                        (string) $item->product_name,
                        $businessId,
                        null,
                        $linkedDraft,
                        null,
                        "Draft product '{$item->product_name}' merged into existing product on import completion (no duplicate created)"
                    );
                } else {
                    $productId = (string) $linkedDraft->id;
                    DB::table('products')->where('id', $productId)->update([
                        'is_draft' => false,
                        'performed_by_id' => (string) ($actor['id'] ?? ''),
                        'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                        'updated_at_ms' => $now,
                        'server_modified_at_ms' => $now,
                    ]);
                    $afterProduct = DB::table('products')->where('id', $productId)->first();
                    $this->audit->record(
                        $actor,
                        'UPDATE',
                        'product',
                        $productId,
                        (string) $item->product_name,
                        $businessId,
                        null,
                        $linkedDraft,
                        $afterProduct,
                        "Activated draft product '{$item->product_name}' from import (stock of {$linkedDraft->stock_qty} units now available)"
                    );
                }
            } else {
            // No linked draft: match an ACTIVE product on name + pack size +
            // batch in this business (drafts of other lines are excluded),
            // restock it, or create a fresh active product, as before.
            $product = $this->findProductMatch($businessId, (string) $item->product_name, (string) $item->pack_size, (string) $item->batch_number, true);

            if ($product) {
                $productUpdate = [
                    'stock_qty' => (int) $product->stock_qty + $qty,
                    'performed_by_id' => (string) ($actor['id'] ?? ''),
                    'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ];
                if ($cost > 0) {
                    $productUpdate['purchase_price'] = $cost;
                }
                if ($vendorId !== '') {
                    $productUpdate['vendor_id'] = $vendorId;
                    $productUpdate['vendor_name'] = $vendorName;
                }
                if (trim((string) ($product->brand ?? '')) === '' && trim((string) $item->brand) !== '') {
                    $productUpdate['brand'] = (string) $item->brand;
                }
                if (Schema::hasColumn('products', 'company') && trim((string) ($product->company ?? '')) === '' && trim((string) $item->company) !== '') {
                    $productUpdate['company'] = (string) $item->company;
                }
                if (Schema::hasColumn('products', 'policy') && trim((string) ($product->policy ?? '')) === '' && trim((string) $item->policy) !== '') {
                    $productUpdate['policy'] = (string) $item->policy;
                }
                DB::table('products')->where('id', $product->id)->update($productUpdate);
                $productId = (string) $product->id;
                $afterProduct = DB::table('products')->where('id', $productId)->first();
                $this->audit->record(
                    $actor,
                    'STOCK_ADJUST',
                    'product',
                    $productId,
                    (string) $item->product_name,
                    $businessId,
                    null,
                    $product,
                    $afterProduct,
                    "Approved import added +{$qty} units to '{$item->product_name}': {$product->stock_qty} -> " . ((int) $product->stock_qty + $qty)
                );
            } else {
                $productId = (string) Str::uuid();
                $productRow = [
                    'id' => $productId,
                    'business_id' => $businessId,
                    'name' => (string) $item->product_name,
                    'brand' => (string) $item->brand,
                    'category' => 'General',
                    'pack_size' => (string) $item->pack_size,
                    'barcode' => '',
                    'batch_number' => (string) $item->batch_number,
                    // Same import default as a materialized draft: the
                    // line's import date plus one year, never 1970.
                    'expiry_date_millis' => $this->defaultImportExpiryMs(
                        (int) ($item->created_at_ms ?? 0) > 0
                            ? (int) $item->created_at_ms
                            : ((int) ($import->created_at_ms ?? 0) > 0 ? (int) $import->created_at_ms : $now)
                    ),
                    'stock_qty' => $qty,
                    'low_stock_threshold' => 10,
                    'purchase_price' => $cost,
                    'mrp_price' => 0,
                    'distributor_price' => 0,
                    'wholesaler_price' => 0,
                    'retail_price' => 0,
                    'performed_by_id' => (string) ($actor['id'] ?? ''),
                    'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                    'is_deleted' => false,
                ];
                if (Schema::hasColumn('products', 'vendor_id')) {
                    $productRow['vendor_id'] = $vendorId;
                    $productRow['vendor_name'] = $vendorName;
                }
                if (Schema::hasColumn('products', 'company')) {
                    $productRow['company'] = (string) $item->company;
                }
                if (Schema::hasColumn('products', 'policy')) {
                    $productRow['policy'] = (string) $item->policy;
                }
                DB::table('products')->insert($productRow);
                $this->audit->record(
                    $actor,
                    'CREATE',
                    'product',
                    $productId,
                    (string) $item->product_name,
                    $businessId,
                    null,
                    null,
                    $productRow,
                    "Added product '{$item->product_name}' from approved import (Stock: {$qty}, Cost: " . number_format($cost, 2) . ')'
                );
            }
            }

            // 2) Expense: Stock Purchase settled via the vendor account.
            $expenseId = (string) Str::uuid();
            $expenseRow = [
                'id' => $expenseId,
                'business_id' => $businessId,
                // Same title the normal product-form purchase posts
                // (AdminController::recordProductPurchaseAccounting), so a
                // completed import is indistinguishable from a manual add.
                'title' => "Stock Purchase: {$item->product_name} ({$qty} × " . number_format($cost, 2) . ')',
                'category' => 'Stock Purchase',
                'amount' => $value,
                'payment_method' => 'Vendor Account',
                'payee' => $vendorName !== '' ? $vendorName : (string) ($item->company ?: $item->brand),
                'notes' => "{$qty} units x " . number_format($cost, 2) . ' (Settled via Vendor Balance) · CSV Import',
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'expense_date_millis' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];
            if (Schema::hasColumn('expenses', 'proof_image_path')) {
                $expenseRow['proof_image_path'] = null;
            }
            DB::table('expenses')->insert($expenseRow);
            $this->audit->record(
                $actor,
                'CREATE',
                'expense',
                $expenseId,
                $expenseRow['title'],
                $businessId,
                null,
                null,
                $expenseRow,
                "Logged Stock Purchase expense of " . number_format($value, 0) . " for '{$item->product_name}' from approved import"
            );

            // 3) Vendor ledger: payable grows by the item value (signed -value).
            $txId = '';
            if ($vendorId !== '' && $value > 0) {
                $already = DB::table('vendor_transactions')
                    ->where('reference_id', (string) $item->id)
                    ->where('type', 'STOCK_PURCHASE')
                    ->where('is_deleted', false)
                    ->first();
                if (!$already) {
                    $txId = (string) Str::uuid();
                    $txRow = [
                        'id' => $txId,
                        'business_id' => $businessId,
                        'vendor_id' => $vendorId,
                        'vendor_name' => $vendorName,
                        'type' => 'STOCK_PURCHASE',
                        'amount' => $value,
                        'signed_amount' => -$value,
                        'payment_method' => 'Vendor Account',
                        'reference_id' => (string) $item->id,
                        'reference_label' => "{$item->product_name} (+{$qty})",
                        'notes' => 'Approved CSV purchase import line',
                        'proof_path' => null,
                        'performed_by_id' => (string) ($actor['id'] ?? ''),
                        'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                        'transaction_date_millis' => $now,
                        'updated_at_ms' => $now,
                        'server_modified_at_ms' => $now,
                        'is_deleted' => false,
                    ];
                    DB::table('vendor_transactions')->insert($txRow);
                    $this->audit->record(
                        $actor,
                        'CREATE',
                        'vendor_transaction',
                        $txId,
                        $txRow['reference_label'],
                        $businessId,
                        null,
                        null,
                        $txRow,
                        "Vendor Ledger [{$vendorName}]: STOCK_PURCHASE -" . number_format($value, 0) . ' (Vendor Account) from approved import'
                    );
                } else {
                    $txId = (string) $already->id;
                }
            }

            // 4) Mark the line approved and refresh the draft status.
            DB::table('purchase_import_items')->where('id', $item->id)->update([
                'status' => 'APPROVED',
                'cost_per_unit' => $cost,
                'product_id' => $productId,
                'expense_id' => $expenseId,
                'vendor_transaction_id' => $txId,
                'approved_by_id' => (string) ($actor['id'] ?? ''),
                'approved_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'approved_at_ms' => $now,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
            $this->refreshImportStatus((string) $item->import_id, $now);

            $this->audit->record(
                $actor,
                'APPROVE',
                'purchase_import_item',
                (string) $item->id,
                (string) $item->product_name,
                $businessId,
                null,
                $item,
                DB::table('purchase_import_items')->where('id', $item->id)->first(),
                "Approved import line '{$item->product_name}' ({$qty} units, " . number_format($value, 0) . '): stock added, expense logged' . ($vendorId !== '' ? ", payable +" . number_format($value, 0) . " for {$vendorName}" : '')
            );

            return ['ok' => true, 'message' => "Approved '{$item->product_name}': stock +{$qty}, expense " . number_format($value, 0) . ' logged' . ($vendorId !== '' ? ", payable updated for {$vendorName}." : '.')];
        });
    }

    /**
     * Approves every PENDING line of a draft, one by one.
     *
     * @return array{ok: bool, message: string, approved: int, failed: int}
     */
    public function approveAllItems(string $importId, array $actor): array
    {
        $this->ensureTablesExist();
        $import = DB::table('purchase_imports')->where('id', $importId)->where('is_deleted', false)->first();
        if (!$import) {
            return ['ok' => false, 'message' => 'Draft import not found.', 'approved' => 0, 'failed' => 0];
        }

        $pendingIds = DB::table('purchase_import_items')
            ->where('import_id', $importId)
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->orderBy('created_at_ms')
            ->pluck('id')
            ->all();

        $approved = 0;
        $failed = 0;
        foreach ($pendingIds as $itemId) {
            $result = $this->approveItem((string) $itemId, $actor);
            if ($result['ok']) {
                $approved++;
            } else {
                $failed++;
            }
        }

        if ($approved === 0 && $failed === 0) {
            return ['ok' => true, 'message' => 'No pending lines to approve.', 'approved' => 0, 'failed' => 0];
        }
        return [
            'ok' => $failed === 0,
            'message' => "Approved {$approved} line(s)" . ($failed > 0 ? ", {$failed} failed." : ' from the draft.'),
            'approved' => $approved,
            'failed' => $failed,
        ];
    }

    /**
     * Recomputes the draft header status from its live lines:
     * all approved -> COMPLETED, some approved -> PARTIAL, else DRAFT.
     */
    public function refreshImportStatus(string $importId, ?int $now = null): void
    {
        $now = $now ?? $this->nowMs();
        $items = DB::table('purchase_import_items')
            ->where('import_id', $importId)
            ->where('is_deleted', false)
            ->get(['status']);
        $total = $items->count();
        $approved = $items->where('status', 'APPROVED')->count();
        $status = 'DRAFT';
        if ($total > 0 && $approved === $total) {
            $status = 'COMPLETED';
        } elseif ($approved > 0) {
            $status = 'PARTIAL';
        }
        DB::table('purchase_imports')->where('id', $importId)->update([
            'status' => $status,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);
    }
}
