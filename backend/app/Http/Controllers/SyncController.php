<?php

namespace App\Http\Controllers;

use App\Services\AuditLogService;
use App\Services\BusinessResetService;
use App\Services\PricingTierService;
use App\Services\PurchaseImportService;
use App\Services\RbacService;
use App\Services\VendorLedgerService;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

class SyncController extends Controller
{
    public function __construct(
        private readonly RbacService $rbac,
        private readonly AuditLogService $audit,
        private readonly VendorLedgerService $vendorLedger,
        private readonly BusinessResetService $businessReset,
        private readonly PurchaseImportService $purchaseImports
    ) {
    }

    private function nowMs(): int
    {
        return $this->rbac->nowMs();
    }

    public function health(Request $request): JsonResponse
    {
        $auth = $this->rbac->authenticateApiRequest($request);
        if (!$auth) {
            return response()->json([
                'status' => 'error',
                'message' => 'Unauthorized: please sign in or provide a valid Bearer token',
            ], 401);
        }

        return response()->json([
            'status' => 'ok',
            'serverTime' => $this->rbac->nowMs(),
            'message' => 'Business Manager Laravel Sync API ready',
        ]);
    }

    public function resetBusiness(Request $request, string $id): JsonResponse
    {
        $auth = $this->rbac->authenticateApiRequest($request);
        if (!$auth) {
            return response()->json([
                'ok' => false,
                'message' => 'Unauthorized: session expired or invalid token',
            ], 401);
        }

        $user = $auth['user'];
        if ($user && (!$this->rbac->hasPermission($user, 'manage_businesses') || !$this->rbac->canAccessBusiness($user, $id))) {
            return response()->json([
                'ok' => false,
                'message' => 'Only a Business Owner or Admin can reset this business.',
            ], 403);
        }

        $confirmText = strtoupper(trim((string) $request->input('confirmText', '')));
        if ($confirmText !== 'DELETE') {
            return response()->json([
                'ok' => false,
                'message' => 'Confirmation failed: please type DELETE to confirm soft reset.',
            ], 422);
        }

        $reason = trim((string) $request->input('reason', ''));
        $actor = $this->audit->actorFromApiUser($user, $request);
        $result = $this->businessReset->softResetBusiness($id, $reason, $actor, 'ANDROID_APP');

        if (!$result['ok']) {
            return response()->json([
                'ok' => false,
                'message' => $result['message'],
            ], 404);
        }

        return response()->json([
            'ok' => true,
            'snapshotId' => $result['snapshotId'] ?? '',
            'totalCleared' => $result['totalCleared'] ?? 0,
            'serverTime' => $result['serverTime'] ?? $this->nowMs(),
            'message' => $result['message'],
        ]);
    }

    public function push(Request $request): JsonResponse
    {
        $auth = $this->rbac->authenticateApiRequest($request);
        if (!$auth) {
            return response()->json([
                'accepted' => false,
                'serverTime' => $this->rbac->nowMs(),
                'message' => 'Unauthorized: session expired or invalid token',
            ], 401);
        }

        $user = $auth['user'];
        $actor = $this->audit->actorFromApiUser($user, $request);
        $serverTime = $this->rbac->nowMs();
        $hasTaxPresetsCol = Schema::hasColumn('businesses', 'tax_presets_json');
        $hasPricingRulesCol = Schema::hasColumn('businesses', 'pricing_rules_json');
        $hasCustomersTable = Schema::hasTable('customers');
        $hasInvoiceCustomerCol = Schema::hasColumn('invoices', 'customer_id');
        $hasInvoiceDuesCols = Schema::hasColumn('invoices', 'previous_dues') && Schema::hasColumn('invoices', 'total_dues');

        $this->audit->ensureTablesExist();
        $this->vendorLedger->ensureTablesExist();
        $this->purchaseImports->ensureTablesExist();
        $hasProductVendorCols = Schema::hasColumn('products', 'vendor_id');
        $hasProductCompanyPolicyCols = Schema::hasColumn('products', 'company') && Schema::hasColumn('products', 'policy');
        $hasPurchaseImportTables = Schema::hasTable('purchase_imports') && Schema::hasTable('purchase_import_items');
        $hasPricingTiersCol = Schema::hasColumn('businesses', 'pricing_tiers_json');
        $hasProductTierPricesCol = Schema::hasColumn('products', 'tier_prices_json');
        $hasProductTierCustomCol = Schema::hasColumn('products', 'tier_price_custom_json');

        DB::transaction(function () use (
            $request, $serverTime, $user, $actor, $hasTaxPresetsCol, $hasPricingRulesCol, $hasCustomersTable, $hasInvoiceCustomerCol, $hasInvoiceDuesCols, $hasProductVendorCols, $hasProductCompanyPolicyCols, $hasPurchaseImportTables, $hasPricingTiersCol, $hasProductTierPricesCol, $hasProductTierCustomCol
        ) {
            foreach ($request->input('businesses', []) as $b) {
                $bizId = (string) ($b['id'] ?? '');
                if ($bizId === '') {
                    continue;
                }
                if ($user && !$this->rbac->hasPermission($user, 'manage_businesses') && !$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $existing = DB::table('businesses')->where('id', $bizId)->first();
                $incomingUpdated = (int) ($b['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }

                $bizPayload = [
                    'name' => (string) ($b['name'] ?? ''),
                    'tagline' => (string) ($b['tagline'] ?? ''),
                    'phone' => (string) ($b['phone'] ?? ''),
                    'email' => (string) ($b['email'] ?? ''),
                    'address' => (string) ($b['address'] ?? ''),
                    'tax_id' => (string) ($b['taxId'] ?? ''),
                    'invoice_prefix' => (string) ($b['invoicePrefix'] ?? 'BM'),
                    'theme_key' => strtoupper((string) ($b['themeKey'] ?? ($existing->theme_key ?? 'OCEAN'))),
                    'business_type' => strtoupper((string) ($b['businessType'] ?? ($existing->business_type ?? 'GENERAL'))),
                    'currency_symbol' => (string) ($b['currencySymbol'] ?? ($existing->currency_symbol ?? 'Rs.')),
                    'track_expiry' => (bool) ($b['trackExpiry'] ?? ($existing->track_expiry ?? true)),
                    'track_batch' => (bool) ($b['trackBatch'] ?? ($existing->track_batch ?? true)),
                    'batch_field_label' => (string) ($b['batchFieldLabel'] ?? ($existing->batch_field_label ?? 'Batch No.')),
                    'pack_size_label' => (string) ($b['packSizeLabel'] ?? ($existing->pack_size_label ?? 'Pack / Size')),
                    'product_categories_json' => (string) ($b['productCategoriesJson'] ?? ($existing->product_categories_json ?? '')),
                    'expense_categories_json' => (string) ($b['expenseCategoriesJson'] ?? ($existing->expense_categories_json ?? '')),
                    'payment_methods_json' => (string) ($b['paymentMethodsJson'] ?? ($existing->payment_methods_json ?? '')),
                    'pricing_tier_labels_json' => (string) ($b['pricingTierLabelsJson'] ?? ($existing->pricing_tier_labels_json ?? '')),
                    'default_tax_rate' => (float) ($b['defaultTaxRate'] ?? 0),
                    'invoice_footer' => (string) ($b['invoiceFooter'] ?? ''),
                    'created_at_ms' => (int) ($b['createdAt'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($b['isDeleted'] ?? false),
                ];
                if ($hasTaxPresetsCol) {
                    $bizPayload['tax_presets_json'] = (string) ($b['taxPresetsJson'] ?? ($existing->tax_presets_json ?? ''));
                }
                if ($hasPricingRulesCol) {
                    $bizPayload['pricing_rules_json'] = (string) ($b['pricingRulesJson'] ?? ($existing->pricing_rules_json ?? ''));
                }
                if ($hasPricingTiersCol) {
                    // Dynamic pricing tiers (Round 18). An older app
                    // build does not send the key at all; the stored
                    // list is then kept untouched.
                    $bizPayload['pricing_tiers_json'] = (string) ($b['pricingTiersJson'] ?? ($existing->pricing_tiers_json ?? ''));
                }

                DB::table('businesses')->updateOrInsert(['id' => $bizId], $bizPayload);

                $bizLabel = $bizPayload['name'] ?: ($existing->name ?? $bizId);
                $incomingDeleted = (bool) $bizPayload['is_deleted'];
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'business',
                        $bizId,
                        $bizLabel,
                        $bizId,
                        $bizLabel,
                        null,
                        $bizPayload
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record($actor, 'DELETE', 'business', $bizId, $bizLabel, $bizId, $bizLabel, $existing, $bizPayload);
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'business', $bizId, $bizLabel, $bizId, $bizLabel, $existing, $bizPayload);
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $bizPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'business', $bizId, $bizLabel, $bizId, $bizLabel, $existing, $bizPayload, null, $changes);
                    }
                }
            }

            if ($hasCustomersTable) {
                foreach ($request->input('customers', []) as $c) {
                    $bizId = (string) ($c['businessId'] ?? '');
                    if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                        continue;
                    }
                    $custId = (string) $c['id'];
                    $existing = DB::table('customers')->where('id', $custId)->first();
                    $incomingUpdated = (int) ($c['updatedAt'] ?? $serverTime);
                    if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                        continue;
                    }
                    $perfId = (string) (($c['performedById'] ?? '') ?: ($user['id'] ?? ''));
                    $perfName = (string) (($c['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                    $custPayload = [
                        'business_id' => $bizId,
                        'name' => (string) ($c['name'] ?? ''),
                        'phone' => (string) ($c['phone'] ?? ''),
                        'email' => (string) ($c['email'] ?? ''),
                        'address' => (string) ($c['address'] ?? ''),
                        'pricing_tier' => (string) ($c['pricingTier'] ?? 'RETAIL'),
                        'credit_limit' => (float) ($c['creditLimit'] ?? 0),
                        'opening_balance' => (float) ($c['openingBalance'] ?? 0),
                        'notes' => (string) ($c['notes'] ?? ''),
                        'performed_by_id' => $perfId,
                        'performed_by_name' => $perfName,
                        'created_at_ms' => (int) ($c['createdAt'] ?? $serverTime),
                        'updated_at_ms' => $incomingUpdated,
                        'server_modified_at_ms' => $serverTime,
                        'is_deleted' => (bool) ($c['isDeleted'] ?? false),
                    ];

                    DB::table('customers')->updateOrInsert(['id' => $custId], $custPayload);

                    $custLabel = $custPayload['name'] ?: ($existing->name ?? $custId);
                    $incomingDeleted = (bool) $custPayload['is_deleted'];
                    if (!$existing) {
                        $this->audit->record($actor, $incomingDeleted ? 'DELETE' : 'CREATE', 'customer', $custId, $custLabel, $bizId, null, null, $custPayload);
                    } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                        $this->audit->record($actor, 'DELETE', 'customer', $custId, $custLabel, $bizId, null, $existing, $custPayload);
                    } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                        $this->audit->record($actor, 'RESTORE', 'customer', $custId, $custLabel, $bizId, null, $existing, $custPayload);
                    } else {
                        $changes = $this->audit->diffSnapshots($existing, $custPayload);
                        if (!empty($changes)) {
                            $this->audit->record($actor, 'UPDATE', 'customer', $custId, $custLabel, $bizId, null, $existing, $custPayload, null, $changes);
                        }
                    }
                }
            }

            foreach ($request->input('products', []) as $p) {
                $bizId = (string) ($p['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $prodId = (string) $p['id'];
                $existing = DB::table('products')->where('id', $prodId)->first();
                $incomingUpdated = (int) ($p['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($p['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($p['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $prodPayload = [
                    'business_id' => $bizId,
                    'name' => (string) ($p['name'] ?? ''),
                    'brand' => (string) ($p['brand'] ?? ''),
                    'category' => (string) ($p['category'] ?? 'General'),
                    'pack_size' => (string) ($p['packSize'] ?? ''),
                    'barcode' => (string) ($p['barcode'] ?? ''),
                    'batch_number' => (string) ($p['batchNumber'] ?? ''),
                    'expiry_date_millis' => (int) ($p['expiryDateMillis'] ?? 0),
                    'stock_qty' => (int) ($p['stockQty'] ?? 0),
                    'low_stock_threshold' => (int) ($p['lowStockThreshold'] ?? 10),
                    'purchase_price' => (float) ($p['purchasePrice'] ?? 0),
                    'mrp_price' => (float) ($p['mrpPrice'] ?? 0),
                    'distributor_price' => (float) ($p['distributorPrice'] ?? 0),
                    'wholesaler_price' => (float) ($p['wholesalerPrice'] ?? 0),
                    'retail_price' => (float) ($p['retailPrice'] ?? 0),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($p['isDeleted'] ?? false),
                ];
                if ($hasProductVendorCols) {
                    $prodPayload['vendor_id'] = (string) ($p['vendorId'] ?? '');
                    $prodPayload['vendor_name'] = (string) ($p['vendorName'] ?? '');
                }
                if ($hasProductCompanyPolicyCols) {
                    $prodPayload['company'] = (string) ($p['company'] ?? '');
                    $prodPayload['policy'] = (string) ($p['policy'] ?? '');
                }
                if (Schema::hasColumn('products', 'is_draft')) {
                    $prodPayload['is_draft'] = (bool) ($p['isDraft'] ?? false);
                }
                if ($hasProductTierPricesCol) {
                    // Dynamic tier price map (Round 18), with the
                    // Round 13 style preservation guard: a push that
                    // carries no map (older app build) never erases a
                    // stored one, and when neither side has a map the
                    // map is derived from the legacy price columns so
                    // it exists from the first sync on.
                    $incomingTierPrices = trim((string) ($p['tierPricesJson'] ?? ''));
                    $existingTierPrices = trim((string) ($existing->tier_prices_json ?? ''));
                    if ($incomingTierPrices !== '') {
                        $prodPayload['tier_prices_json'] = $incomingTierPrices;
                    } elseif ($existingTierPrices !== '') {
                        $prodPayload['tier_prices_json'] = $existingTierPrices;
                    } else {
                        $prodPayload['tier_prices_json'] = json_encode(PricingTierService::legacyPriceMap($prodPayload));
                    }
                }
                if ($hasProductTierCustomCol) {
                    // Per-tier Auto/Custom flags (Round 19), with the
                    // same preservation guard as the price map: a push
                    // that carries no flags (an app build from before
                    // Round 19) never erases recorded ones. When
                    // neither side has flags yet, they are derived
                    // once, here, by the same inference the Round 19
                    // migration backfill uses (a stored price that
                    // differs from the live suggestion is Custom), so
                    // the server always ends up with recorded flags.
                    $incomingTierCustom = trim((string) ($p['tierPriceCustomJson'] ?? ''));
                    $existingTierCustom = trim((string) ($existing->tier_price_custom_json ?? ''));
                    if ($incomingTierCustom !== '') {
                        $prodPayload['tier_price_custom_json'] = $incomingTierCustom;
                    } elseif ($existingTierCustom !== '') {
                        $prodPayload['tier_price_custom_json'] = $existingTierCustom;
                    } else {
                        $bizForFlags = DB::table('businesses')->where('id', $bizId)->first();
                        $prodPayload['tier_price_custom_json'] = PricingTierService::encodeCustomFlags(
                            PricingTierService::inferCustomFlags($prodPayload, $bizForFlags)
                        );
                    }
                }

                DB::table('products')->updateOrInsert(['id' => $prodId], $prodPayload);

                $prodLabel = $prodPayload['name'] ?: ($existing->name ?? $prodId);
                $incomingDeleted = (bool) $prodPayload['is_deleted'];
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'product',
                        $prodId,
                        $prodLabel,
                        $bizId,
                        null,
                        null,
                        $prodPayload,
                        "Added product '{$prodLabel}' (Stock: {$prodPayload['stock_qty']}, Retail: " . number_format($prodPayload['retail_price'], 0) . ')'
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record(
                        $actor,
                        'DELETE',
                        'product',
                        $prodId,
                        $prodLabel,
                        $bizId,
                        null,
                        $existing,
                        $prodPayload,
                        "Deleted product '{$prodLabel}' (Stock: {$existing->stock_qty}, Retail: " . number_format((float) $existing->retail_price, 0) . ')'
                    );
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'product', $prodId, $prodLabel, $bizId, null, $existing, $prodPayload);
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $prodPayload);
                    if (!empty($changes)) {
                        $isStockOnly = count($changes) === 1 && $changes[0]['field'] === 'stock_qty';
                        $action = $isStockOnly ? 'STOCK_ADJUST' : 'UPDATE';
                        $summary = $isStockOnly
                            ? "Stock changed for '{$prodLabel}': {$existing->stock_qty} -> {$prodPayload['stock_qty']}"
                            : null;
                        $this->audit->record($actor, $action, 'product', $prodId, $prodLabel, $bizId, null, $existing, $prodPayload, $summary, $changes);
                    }
                }
            }

            foreach ($request->input('invoices', []) as $inv) {
                $bizId = (string) ($inv['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $invId = (string) $inv['id'];
                $existing = DB::table('invoices')->where('id', $invId)->first();
                $incomingUpdated = (int) ($inv['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($inv['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($inv['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $invPayload = [
                    'business_id' => $bizId,
                    'invoice_number' => (string) ($inv['invoiceNumber'] ?? ''),
                    'customer_name' => (string) ($inv['customerName'] ?? 'Walk-in Customer'),
                    'customer_phone' => (string) ($inv['customerPhone'] ?? ''),
                    'customer_email' => (string) ($inv['customerEmail'] ?? ''),
                    'pricing_tier' => (string) ($inv['pricingTier'] ?? 'RETAIL'),
                    'subtotal' => (float) ($inv['subtotal'] ?? 0),
                    'discount_amount' => (float) ($inv['discountAmount'] ?? 0),
                    'tax_enabled' => (bool) ($inv['taxEnabled'] ?? false),
                    'tax_rate_percent' => (float) ($inv['taxRatePercent'] ?? 0),
                    'tax_amount' => (float) ($inv['taxAmount'] ?? 0),
                    'grand_total' => (float) ($inv['grandTotal'] ?? 0),
                    'payment_method' => (string) ($inv['paymentMethod'] ?? 'Cash'),
                    'payment_status' => (string) ($inv['paymentStatus'] ?? 'PAID'),
                    'amount_paid' => (float) ($inv['amountPaid'] ?? 0),
                    'balance_due' => (float) ($inv['balanceDue'] ?? 0),
                    'is_returned' => (bool) ($inv['isReturned'] ?? false),
                    'notes' => (string) ($inv['notes'] ?? ''),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'created_at_ms' => (int) ($inv['createdAt'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($inv['isDeleted'] ?? false),
                ];
                if ($hasInvoiceCustomerCol) {
                    $invPayload['customer_id'] = (string) ($inv['customerId'] ?? '');
                }
                if ($hasInvoiceDuesCols) {
                    // Customer dues snapshot (Round 13): written once by the
                    // creating app at sale time and historical afterwards.
                    // A later push that carries no snapshot (older app, or a
                    // payment re-push) must never erase or rewrite it, so an
                    // existing snapshot always wins over an absent one.
                    $prevDues = (array_key_exists('previousDues', $inv) && $inv['previousDues'] !== null)
                        ? (float) $inv['previousDues'] : null;
                    $totDues = (array_key_exists('totalDues', $inv) && $inv['totalDues'] !== null)
                        ? (float) $inv['totalDues'] : null;
                    if ($existing && $prevDues === null && $existing->previous_dues !== null) {
                        $prevDues = (float) $existing->previous_dues;
                        $totDues = $existing->total_dues !== null ? (float) $existing->total_dues : null;
                    }
                    $invPayload['previous_dues'] = $prevDues;
                    $invPayload['total_dues'] = $totDues;
                }

                DB::table('invoices')->updateOrInsert(['id' => $invId], $invPayload);

                $hasItemCostCol = Schema::hasColumn('invoice_items', 'cost_price');
                DB::table('invoice_items')->where('invoice_id', $invId)->delete();
                $itemsList = $inv['items'] ?? [];
                foreach ($itemsList as $item) {
                    $itemRow = [
                        'id' => (string) $item['id'],
                        'invoice_id' => $invId,
                        'product_id' => (string) ($item['productId'] ?? ''),
                        'product_name' => (string) ($item['productName'] ?? ''),
                        'pack_size' => (string) ($item['packSize'] ?? ''),
                        'batch_number' => (string) ($item['batchNumber'] ?? ''),
                        'quantity' => (int) ($item['quantity'] ?? 1),
                        'unit_price' => (float) ($item['unitPrice'] ?? 0),
                        'line_total' => (float) ($item['lineTotal'] ?? 0),
                    ];
                    if ($hasItemCostCol) {
                        $itemRow['cost_price'] = (float) ($item['costPrice'] ?? 0);
                    }
                    DB::table('invoice_items')->insert($itemRow);
                }

                $invLabel = $invPayload['invoice_number'] ?: $invId;
                $incomingDeleted = (bool) $invPayload['is_deleted'];
                $incomingReturned = (bool) $invPayload['is_returned'];
                $itemCount = count($itemsList);
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'invoice',
                        $invId,
                        $invLabel,
                        $bizId,
                        null,
                        null,
                        $invPayload,
                        "POS Sale {$invLabel} for {$invPayload['customer_name']} ({$itemCount} items, Total: " . number_format($invPayload['grand_total'], 0) . ", {$invPayload['payment_status']})"
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record(
                        $actor,
                        'DELETE',
                        'invoice',
                        $invId,
                        $invLabel,
                        $bizId,
                        null,
                        $existing,
                        $invPayload,
                        "Deleted invoice {$invLabel} (Customer: {$existing->customer_name}, Total: " . number_format((float) $existing->grand_total, 0) . ')'
                    );
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'invoice', $invId, $invLabel, $bizId, null, $existing, $invPayload);
                } elseif (!(bool) $existing->is_returned && $incomingReturned) {
                    $changes = $this->audit->diffSnapshots($existing, $invPayload);
                    $this->audit->record(
                        $actor,
                        'RETURN',
                        'invoice',
                        $invId,
                        $invLabel,
                        $bizId,
                        null,
                        $existing,
                        $invPayload,
                        "Returned sale {$invLabel} (Customer: {$invPayload['customer_name']}, Total: " . number_format($invPayload['grand_total'], 0) . ')',
                        $changes
                    );
                } elseif ((float) $invPayload['amount_paid'] > (float) $existing->amount_paid + 0.001) {
                    $deltaPaid = (float) $invPayload['amount_paid'] - (float) $existing->amount_paid;
                    $changes = $this->audit->diffSnapshots($existing, $invPayload);
                    $this->audit->record(
                        $actor,
                        'PAYMENT',
                        'invoice',
                        $invId,
                        $invLabel,
                        $bizId,
                        null,
                        $existing,
                        $invPayload,
                        "Collected payment +" . number_format($deltaPaid, 0) . " on {$invLabel} (Status: {$invPayload['payment_status']}, Due: " . number_format($invPayload['balance_due'], 0) . ')',
                        $changes
                    );
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $invPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'invoice', $invId, $invLabel, $bizId, null, $existing, $invPayload, null, $changes);
                    }
                }
            }

            foreach ($request->input('expenses', []) as $e) {
                $bizId = (string) ($e['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $expId = (string) $e['id'];
                $existing = DB::table('expenses')->where('id', $expId)->first();
                $incomingUpdated = (int) ($e['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($e['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($e['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $expPayload = [
                    'business_id' => $bizId,
                    'title' => (string) ($e['title'] ?? ''),
                    'category' => (string) ($e['category'] ?? 'Other'),
                    'amount' => (float) ($e['amount'] ?? 0),
                    'payment_method' => (string) ($e['paymentMethod'] ?? 'Cash'),
                    'payee' => (string) ($e['payee'] ?? ''),
                    'notes' => (string) ($e['notes'] ?? ''),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'expense_date_millis' => (int) ($e['expenseDateMillis'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($e['isDeleted'] ?? false),
                ];

                DB::table('expenses')->updateOrInsert(['id' => $expId], $expPayload);

                $expLabel = $expPayload['title'] ?: ($existing->title ?? $expId);
                $incomingDeleted = (bool) $expPayload['is_deleted'];
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'expense',
                        $expId,
                        $expLabel,
                        $bizId,
                        null,
                        null,
                        $expPayload,
                        "Added expense '{$expLabel}' (" . number_format($expPayload['amount'], 0) . ", {$expPayload['category']})"
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record(
                        $actor,
                        'DELETE',
                        'expense',
                        $expId,
                        $expLabel,
                        $bizId,
                        null,
                        $existing,
                        $expPayload,
                        "Deleted expense '{$expLabel}' (" . number_format((float) $existing->amount, 0) . ", {$existing->category})"
                    );
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'expense', $expId, $expLabel, $bizId, null, $existing, $expPayload);
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $expPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'expense', $expId, $expLabel, $bizId, null, $existing, $expPayload, null, $changes);
                    }
                }
            }

            foreach ($request->input('vendors', []) as $v) {
                $bizId = (string) ($v['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $vendId = (string) $v['id'];
                $existing = DB::table('vendors')->where('id', $vendId)->first();
                $incomingUpdated = (int) ($v['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($v['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($v['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $vendPayload = [
                    'business_id' => $bizId,
                    'name' => (string) ($v['name'] ?? ''),
                    'company_name' => (string) ($v['companyName'] ?? ''),
                    'phone' => (string) ($v['phone'] ?? ''),
                    'email' => (string) ($v['email'] ?? ''),
                    'address' => (string) ($v['address'] ?? ''),
                    'opening_balance' => (float) ($v['openingBalance'] ?? 0),
                    'notes' => (string) ($v['notes'] ?? ''),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'created_at_ms' => (int) ($v['createdAt'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($v['isDeleted'] ?? false),
                ];

                DB::table('vendors')->updateOrInsert(['id' => $vendId], $vendPayload);

                $vendLabel = $vendPayload['name'] ?: ($existing->name ?? $vendId);
                $incomingDeleted = (bool) $vendPayload['is_deleted'];
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'vendor',
                        $vendId,
                        $vendLabel,
                        $bizId,
                        null,
                        null,
                        $vendPayload,
                        "Created vendor '{$vendLabel}' (Opening Balance: " . number_format($vendPayload['opening_balance'], 0) . ')'
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record($actor, 'DELETE', 'vendor', $vendId, $vendLabel, $bizId, null, $existing, $vendPayload);
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'vendor', $vendId, $vendLabel, $bizId, null, $existing, $vendPayload);
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $vendPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'vendor', $vendId, $vendLabel, $bizId, null, $existing, $vendPayload, null, $changes);
                    }
                }
            }

            foreach ($request->input('vendorTransactions', []) as $vt) {
                $bizId = (string) ($vt['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $txId = (string) $vt['id'];
                $existing = DB::table('vendor_transactions')->where('id', $txId)->first();
                $incomingUpdated = (int) ($vt['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($vt['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($vt['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $txPayload = [
                    'business_id' => $bizId,
                    'vendor_id' => (string) ($vt['vendorId'] ?? ''),
                    'vendor_name' => (string) ($vt['vendorName'] ?? ''),
                    'type' => strtoupper((string) ($vt['type'] ?? 'VENDOR_PAYMENT')),
                    'amount' => (float) ($vt['amount'] ?? 0),
                    'signed_amount' => (float) ($vt['signedAmount'] ?? 0),
                    'payment_method' => (string) ($vt['paymentMethod'] ?? 'Cash'),
                    'reference_id' => (string) ($vt['referenceId'] ?? ''),
                    'reference_label' => (string) ($vt['referenceLabel'] ?? ''),
                    'notes' => (string) ($vt['notes'] ?? ''),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'transaction_date_millis' => (int) ($vt['transactionDateMillis'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($vt['isDeleted'] ?? false),
                ];

                DB::table('vendor_transactions')->updateOrInsert(['id' => $txId], $txPayload);

                $txLabel = $txPayload['reference_label'] ?: ($txPayload['vendor_name'] . ' ' . $txPayload['type']);
                $incomingDeleted = (bool) $txPayload['is_deleted'];
                if (!$existing) {
                    $signPrefix = $txPayload['signed_amount'] > 0 ? '+' : ($txPayload['signed_amount'] < 0 ? '-' : '');
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'vendor_transaction',
                        $txId,
                        $txLabel,
                        $bizId,
                        null,
                        null,
                        $txPayload,
                        "Vendor Ledger [{$txPayload['vendor_name']}]: {$txPayload['type']} {$signPrefix}" . number_format($txPayload['amount'], 0) . " ({$txPayload['payment_method']})"
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record($actor, 'DELETE', 'vendor_transaction', $txId, $txLabel, $bizId, null, $existing, $txPayload);
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'vendor_transaction', $txId, $txLabel, $bizId, null, $existing, $txPayload);
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $txPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'vendor_transaction', $txId, $txLabel, $bizId, null, $existing, $txPayload, null, $changes);
                    }
                }
            }

            foreach ($request->input('stockReturns', []) as $sr) {
                $bizId = (string) ($sr['businessId'] ?? '');
                if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                    continue;
                }
                $srId = (string) $sr['id'];
                $existing = DB::table('stock_returns')->where('id', $srId)->first();
                $incomingUpdated = (int) ($sr['updatedAt'] ?? $serverTime);
                if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                    continue;
                }
                $perfId = (string) (($sr['performedById'] ?? '') ?: ($user['id'] ?? ''));
                $perfName = (string) (($sr['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                $srPayload = [
                    'business_id' => $bizId,
                    'product_id' => (string) ($sr['productId'] ?? ''),
                    'product_name' => (string) ($sr['productName'] ?? ''),
                    'vendor_id' => (string) ($sr['vendorId'] ?? ''),
                    'vendor_name' => (string) ($sr['vendorName'] ?? ''),
                    'quantity' => (int) ($sr['quantity'] ?? 0),
                    'unit_rate' => (float) ($sr['unitRate'] ?? 0),
                    'gross_amount' => (float) ($sr['grossAmount'] ?? 0),
                    'deduction_percent' => (float) ($sr['deductionPercent'] ?? 0),
                    'deduction_amount' => (float) ($sr['deductionAmount'] ?? 0),
                    'cargo_charges' => (float) ($sr['cargoCharges'] ?? 0),
                    'net_refund_amount' => (float) ($sr['netRefundAmount'] ?? 0),
                    'status' => strtoupper((string) ($sr['status'] ?? 'PENDING')),
                    'settlement_mode' => strtoupper((string) ($sr['settlementMode'] ?? 'NONE')),
                    'refund_payment_method' => (string) ($sr['refundPaymentMethod'] ?? ''),
                    'reason' => (string) ($sr['reason'] ?? ''),
                    'notes' => (string) ($sr['notes'] ?? ''),
                    'performed_by_id' => $perfId,
                    'performed_by_name' => $perfName,
                    'approved_by_id' => (string) ($sr['approvedById'] ?? ''),
                    'approved_by_name' => (string) ($sr['approvedByName'] ?? ''),
                    'approved_at_ms' => (int) ($sr['approvedAt'] ?? 0),
                    'created_at_ms' => (int) ($sr['createdAt'] ?? $serverTime),
                    'updated_at_ms' => $incomingUpdated,
                    'server_modified_at_ms' => $serverTime,
                    'is_deleted' => (bool) ($sr['isDeleted'] ?? false),
                ];

                DB::table('stock_returns')->updateOrInsert(['id' => $srId], $srPayload);

                $srLabel = "{$srPayload['product_name']} ({$srPayload['quantity']} units)";
                $incomingDeleted = (bool) $srPayload['is_deleted'];
                if (!$existing) {
                    $this->audit->record(
                        $actor,
                        $incomingDeleted ? 'DELETE' : 'CREATE',
                        'stock_return',
                        $srId,
                        $srLabel,
                        $bizId,
                        null,
                        null,
                        $srPayload,
                        "Submitted stock return: {$srLabel} to {$srPayload['vendor_name']} (Net Pending: " . number_format($srPayload['net_refund_amount'], 0) . ')'
                    );
                } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                    $this->audit->record($actor, 'DELETE', 'stock_return', $srId, $srLabel, $bizId, null, $existing, $srPayload);
                } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                    $this->audit->record($actor, 'RESTORE', 'stock_return', $srId, $srLabel, $bizId, null, $existing, $srPayload);
                } elseif (strtoupper((string) $existing->status) !== $srPayload['status']) {
                    $action = $srPayload['status'] === 'APPROVED' ? 'APPROVE' : ($srPayload['status'] === 'REJECTED' ? 'REJECT' : 'UPDATE');
                    $changes = $this->audit->diffSnapshots($existing, $srPayload);
                    $this->audit->record(
                        $actor,
                        $action,
                        'stock_return',
                        $srId,
                        $srLabel,
                        $bizId,
                        null,
                        $existing,
                        $srPayload,
                        "Stock return {$srLabel} status changed {$existing->status} -> {$srPayload['status']} (Net: " . number_format($srPayload['net_refund_amount'], 0) . ')',
                        $changes
                    );
                } else {
                    $changes = $this->audit->diffSnapshots($existing, $srPayload);
                    if (!empty($changes)) {
                        $this->audit->record($actor, 'UPDATE', 'stock_return', $srId, $srLabel, $bizId, null, $existing, $srPayload, null, $changes);
                    }
                }
            }

            if ($hasPurchaseImportTables) {
                foreach ($request->input('purchaseImports', []) as $pi) {
                    $bizId = (string) ($pi['businessId'] ?? '');
                    if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                        continue;
                    }
                    $piId = (string) $pi['id'];
                    $existing = DB::table('purchase_imports')->where('id', $piId)->first();
                    $incomingUpdated = (int) ($pi['updatedAt'] ?? $serverTime);
                    if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                        continue;
                    }
                    $perfId = (string) (($pi['performedById'] ?? '') ?: ($user['id'] ?? ''));
                    $perfName = (string) (($pi['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                    $piPayload = [
                        'business_id' => $bizId,
                        'vendor_id' => (string) ($pi['vendorId'] ?? ''),
                        'vendor_name' => (string) ($pi['vendorName'] ?? ''),
                        'source_label' => (string) ($pi['sourceLabel'] ?? ''),
                        'status' => strtoupper((string) ($pi['status'] ?? 'DRAFT')),
                        'notes' => (string) ($pi['notes'] ?? ''),
                        'performed_by_id' => $perfId,
                        'performed_by_name' => $perfName,
                        'created_at_ms' => (int) ($pi['createdAt'] ?? $serverTime),
                        'updated_at_ms' => $incomingUpdated,
                        'server_modified_at_ms' => $serverTime,
                        'is_deleted' => (bool) ($pi['isDeleted'] ?? false),
                    ];

                    DB::table('purchase_imports')->updateOrInsert(['id' => $piId], $piPayload);

                    $piLabel = ($piPayload['vendor_name'] !== '' ? $piPayload['vendor_name'] : 'Purchase Import') . ' · ' . $piPayload['status'];
                    $incomingDeleted = (bool) $piPayload['is_deleted'];
                    if (!$existing) {
                        $this->audit->record(
                            $actor,
                            $incomingDeleted ? 'DELETE' : 'CREATE',
                            'purchase_import',
                            $piId,
                            $piLabel,
                            $bizId,
                            null,
                            null,
                            $piPayload,
                            "Synced draft purchase import for {$piPayload['vendor_name']} ({$piPayload['status']})"
                        );
                    } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                        $this->audit->record($actor, 'DELETE', 'purchase_import', $piId, $piLabel, $bizId, null, $existing, $piPayload);
                    } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                        $this->audit->record($actor, 'RESTORE', 'purchase_import', $piId, $piLabel, $bizId, null, $existing, $piPayload);
                    } else {
                        $changes = $this->audit->diffSnapshots($existing, $piPayload);
                        if (!empty($changes)) {
                            $this->audit->record($actor, 'UPDATE', 'purchase_import', $piId, $piLabel, $bizId, null, $existing, $piPayload, null, $changes);
                        }
                    }
                }

                foreach ($request->input('purchaseImportItems', []) as $it) {
                    $bizId = (string) ($it['businessId'] ?? '');
                    if (!$this->rbac->canAccessBusiness($user, $bizId)) {
                        continue;
                    }
                    $itId = (string) $it['id'];
                    $existing = DB::table('purchase_import_items')->where('id', $itId)->first();
                    $incomingUpdated = (int) ($it['updatedAt'] ?? $serverTime);
                    if ($existing && (int) $existing->updated_at_ms > $incomingUpdated) {
                        continue;
                    }
                    $perfId = (string) (($it['performedById'] ?? '') ?: ($user['id'] ?? ''));
                    $perfName = (string) (($it['performedByName'] ?? '') ?: ($user['name'] ?? ''));

                    $qty = (int) ($it['quantity'] ?? 0);
                    $val = (float) ($it['value'] ?? 0);
                    $itPayload = [
                        'import_id' => (string) ($it['importId'] ?? ''),
                        'business_id' => $bizId,
                        'product_name' => (string) ($it['productName'] ?? ''),
                        'pack_size' => (string) ($it['packSize'] ?? ''),
                        'brand' => (string) ($it['brand'] ?? ''),
                        'company' => (string) ($it['company'] ?? ''),
                        'batch_number' => (string) ($it['batchNumber'] ?? ''),
                        'quantity' => $qty,
                        'value' => $val,
                        'cost_per_unit' => (float) ($it['costPerUnit'] ?? ($qty > 0 ? round($val / $qty, 2) : 0)),
                        'policy' => (string) ($it['policy'] ?? ''),
                        'status' => strtoupper((string) ($it['status'] ?? 'PENDING')),
                        'product_id' => (string) ($it['productId'] ?? ''),
                        'expense_id' => (string) ($it['expenseId'] ?? ''),
                        'vendor_transaction_id' => (string) ($it['vendorTransactionId'] ?? ''),
                        'approved_by_id' => (string) ($it['approvedById'] ?? ''),
                        'approved_by_name' => (string) ($it['approvedByName'] ?? ''),
                        'approved_at_ms' => (int) ($it['approvedAtMillis'] ?? 0),
                        'performed_by_id' => $perfId,
                        'performed_by_name' => $perfName,
                        'created_at_ms' => (int) ($it['createdAt'] ?? $serverTime),
                        'updated_at_ms' => $incomingUpdated,
                        'server_modified_at_ms' => $serverTime,
                        'is_deleted' => (bool) ($it['isDeleted'] ?? false),
                    ];

                    DB::table('purchase_import_items')->updateOrInsert(['id' => $itId], $itPayload);

                    $itLabel = "{$itPayload['product_name']} ({$itPayload['quantity']} units)";
                    $incomingDeleted = (bool) $itPayload['is_deleted'];
                    if (!$existing) {
                        $this->audit->record(
                            $actor,
                            $incomingDeleted ? 'DELETE' : 'CREATE',
                            'purchase_import_item',
                            $itId,
                            $itLabel,
                            $bizId,
                            null,
                            null,
                            $itPayload,
                            "Synced draft import line: {$itLabel} (" . number_format($itPayload['value'], 0) . ", {$itPayload['status']})"
                        );
                    } elseif (!(bool) $existing->is_deleted && $incomingDeleted) {
                        $this->audit->record($actor, 'DELETE', 'purchase_import_item', $itId, $itLabel, $bizId, null, $existing, $itPayload);
                    } elseif ((bool) $existing->is_deleted && !$incomingDeleted) {
                        $this->audit->record($actor, 'RESTORE', 'purchase_import_item', $itId, $itLabel, $bizId, null, $existing, $itPayload);
                    } elseif (strtoupper((string) $existing->status) !== $itPayload['status']) {
                        $action = $itPayload['status'] === 'APPROVED' ? 'APPROVE' : 'UPDATE';
                        $changes = $this->audit->diffSnapshots($existing, $itPayload);
                        $this->audit->record(
                            $actor,
                            $action,
                            'purchase_import_item',
                            $itId,
                            $itLabel,
                            $bizId,
                            null,
                            $existing,
                            $itPayload,
                            "Import line {$itLabel} status changed {$existing->status} -> {$itPayload['status']}",
                            $changes
                        );
                    } else {
                        $changes = $this->audit->diffSnapshots($existing, $itPayload);
                        if (!empty($changes)) {
                            $this->audit->record($actor, 'UPDATE', 'purchase_import_item', $itId, $itLabel, $bizId, null, $existing, $itPayload, null, $changes);
                        }
                    }
                }
            }
        });

        return response()->json([
            'accepted' => true,
            'serverTime' => $serverTime,
            'message' => 'Synced successfully',
        ]);
    }

    public function pull(Request $request): JsonResponse
    {
        $auth = $this->rbac->authenticateApiRequest($request);
        if (!$auth) {
            return response()->json([
                'status' => 'error',
                'message' => 'Unauthorized: session expired or invalid token',
            ], 401);
        }

        $user = $auth['user'];
        $allowed = $user ? ($user['allowedBusinessIds'] ?? ['*']) : ['*'];
        $restrictBusinesses = !in_array('*', $allowed, true);

        $this->vendorLedger->ensureTablesExist();
        $this->purchaseImports->ensureTablesExist();
        $hasInvoiceDuesCols = Schema::hasColumn('invoices', 'previous_dues') && Schema::hasColumn('invoices', 'total_dues');
        $hasPricingTiersCol = Schema::hasColumn('businesses', 'pricing_tiers_json');
        $hasProductTierPricesCol = Schema::hasColumn('products', 'tier_prices_json');
        $hasProductTierCustomCol = Schema::hasColumn('products', 'tier_price_custom_json');
        $since = (int) $request->query('since', 0);
        $serverTime = $this->nowMs();

        $timeFilter = fn ($query) => $since > 0
            ? $query->where('server_modified_at_ms', '>', $since)
            : $query;

        $bizQuery = $timeFilter(DB::table('businesses'));
        if ($restrictBusinesses) {
            $bizQuery->whereIn('id', $allowed);
        }
        $businesses = $bizQuery->get()->map(fn ($b) => [
            'id' => (string) $b->id,
            'name' => (string) $b->name,
            'tagline' => (string) ($b->tagline ?? ''),
            'phone' => (string) ($b->phone ?? ''),
            'email' => (string) ($b->email ?? ''),
            'address' => (string) ($b->address ?? ''),
            'taxId' => (string) ($b->tax_id ?? ''),
            'invoicePrefix' => (string) ($b->invoice_prefix ?? 'BM'),
            'themeKey' => (string) ($b->theme_key ?? 'OCEAN'),
            'businessType' => (string) ($b->business_type ?? 'GENERAL'),
            'currencySymbol' => (string) ($b->currency_symbol ?? 'Rs.'),
            'trackExpiry' => (bool) ($b->track_expiry ?? true),
            'trackBatch' => (bool) ($b->track_batch ?? true),
            'batchFieldLabel' => (string) ($b->batch_field_label ?? 'Batch No.'),
            'packSizeLabel' => (string) ($b->pack_size_label ?? 'Pack / Size'),
            'productCategoriesJson' => (string) ($b->product_categories_json ?? ''),
            'expenseCategoriesJson' => (string) ($b->expense_categories_json ?? ''),
            'paymentMethodsJson' => (string) ($b->payment_methods_json ?? ''),
            'pricingTierLabelsJson' => (string) ($b->pricing_tier_labels_json ?? ''),
            'taxPresetsJson' => (string) ($b->tax_presets_json ?? ''),
            'pricingRulesJson' => (string) ($b->pricing_rules_json ?? ''),
            'pricingTiersJson' => $hasPricingTiersCol ? (string) ($b->pricing_tiers_json ?? '') : '',
            'defaultTaxRate' => (float) $b->default_tax_rate,
            'invoiceFooter' => (string) ($b->invoice_footer ?? ''),
            'createdAt' => (int) $b->created_at_ms,
            'updatedAt' => (int) $b->updated_at_ms,
            'isDeleted' => (bool) $b->is_deleted,
        ])->values();

        $customers = collect();
        if (Schema::hasTable('customers')) {
            $custQuery = $timeFilter(DB::table('customers'));
            if ($restrictBusinesses) {
                $custQuery->whereIn('business_id', $allowed);
            }
            $customers = $custQuery->get()->map(fn ($c) => [
                'id' => (string) $c->id,
                'businessId' => (string) $c->business_id,
                'name' => (string) $c->name,
                'phone' => (string) ($c->phone ?? ''),
                'email' => (string) ($c->email ?? ''),
                'address' => (string) ($c->address ?? ''),
                'pricingTier' => (string) ($c->pricing_tier ?? 'RETAIL'),
                'creditLimit' => (float) $c->credit_limit,
                'openingBalance' => (float) $c->opening_balance,
                'notes' => (string) ($c->notes ?? ''),
                'performedById' => (string) ($c->performed_by_id ?? ''),
                'performedByName' => (string) ($c->performed_by_name ?? ''),
                'createdAt' => (int) $c->created_at_ms,
                'updatedAt' => (int) $c->updated_at_ms,
                'isDeleted' => (bool) $c->is_deleted,
            ])->values();
        }

        $prodQuery = $timeFilter(DB::table('products'));
        if ($restrictBusinesses) {
            $prodQuery->whereIn('business_id', $allowed);
        }
        $products = $prodQuery->get()->map(fn ($p) => [
            'id' => (string) $p->id,
            'businessId' => (string) $p->business_id,
            'name' => (string) $p->name,
            'brand' => (string) ($p->brand ?? ''),
            'company' => (string) ($p->company ?? ''),
            'policy' => (string) ($p->policy ?? ''),
            'vendorId' => (string) ($p->vendor_id ?? ''),
            'vendorName' => (string) ($p->vendor_name ?? ''),
            'category' => (string) ($p->category ?? 'General'),
            'packSize' => (string) ($p->pack_size ?? ''),
            'barcode' => (string) ($p->barcode ?? ''),
            'batchNumber' => (string) ($p->batch_number ?? ''),
            'expiryDateMillis' => (int) $p->expiry_date_millis,
            'stockQty' => (int) $p->stock_qty,
            'lowStockThreshold' => (int) $p->low_stock_threshold,
            'purchasePrice' => (float) $p->purchase_price,
            'mrpPrice' => (float) $p->mrp_price,
            'distributorPrice' => (float) $p->distributor_price,
            'wholesalerPrice' => (float) $p->wholesaler_price,
            'retailPrice' => (float) $p->retail_price,
            // Dynamic tier price map (Round 18): the stored map, or
            // one derived from the legacy columns when the row has
            // none yet, so a current app always receives a full map.
            'tierPricesJson' => $hasProductTierPricesCol
                ? (trim((string) ($p->tier_prices_json ?? '')) !== ''
                    ? (string) $p->tier_prices_json
                    : (string) json_encode(PricingTierService::legacyPriceMap($p)))
                : '',
            // Per-tier Auto/Custom flags (Round 19): the recorded
            // flags verbatim. Blank means "never recorded" - the app
            // then infers them live with the identical rule (stored
            // price vs live suggestion), so both sides agree.
            'tierPriceCustomJson' => $hasProductTierCustomCol
                ? (string) ($p->tier_price_custom_json ?? '')
                : '',
            'performedById' => (string) ($p->performed_by_id ?? ''),
            'performedByName' => (string) ($p->performed_by_name ?? ''),
            'updatedAt' => (int) $p->updated_at_ms,
            'isDeleted' => (bool) $p->is_deleted,
            'isDraft' => (bool) ($p->is_draft ?? false),
        ])->values();

        $invQuery = $timeFilter(DB::table('invoices'));
        if ($restrictBusinesses) {
            $invQuery->whereIn('business_id', $allowed);
        }
        $invoiceRows = $invQuery->get();
        $invoiceIds = $invoiceRows->pluck('id')->all();
        $itemsByInvoice = empty($invoiceIds)
            ? collect()
            : DB::table('invoice_items')->whereIn('invoice_id', $invoiceIds)->get()->groupBy('invoice_id');

        $invoices = $invoiceRows->map(function ($inv) use ($itemsByInvoice, $hasInvoiceDuesCols) {
            $items = ($itemsByInvoice[$inv->id] ?? collect())->map(fn ($it) => [
                'id' => (string) $it->id,
                'invoiceId' => (string) $it->invoice_id,
                'productId' => (string) $it->product_id,
                'productName' => (string) $it->product_name,
                'packSize' => (string) ($it->pack_size ?? ''),
                'batchNumber' => (string) ($it->batch_number ?? ''),
                'quantity' => (int) $it->quantity,
                'unitPrice' => (float) $it->unit_price,
                'costPrice' => (float) ($it->cost_price ?? 0),
                'lineTotal' => (float) $it->line_total,
            ])->values();

            return [
                'id' => (string) $inv->id,
                'businessId' => (string) $inv->business_id,
                'invoiceNumber' => (string) $inv->invoice_number,
                'customerId' => (string) ($inv->customer_id ?? ''),
                'customerName' => (string) $inv->customer_name,
                'customerPhone' => (string) ($inv->customer_phone ?? ''),
                'customerEmail' => (string) ($inv->customer_email ?? ''),
                'pricingTier' => (string) ($inv->pricing_tier ?? 'RETAIL'),
                'subtotal' => (float) $inv->subtotal,
                'discountAmount' => (float) $inv->discount_amount,
                'taxEnabled' => (bool) $inv->tax_enabled,
                'taxRatePercent' => (float) $inv->tax_rate_percent,
                'taxAmount' => (float) $inv->tax_amount,
                'grandTotal' => (float) $inv->grand_total,
                'paymentMethod' => (string) ($inv->payment_method ?? 'Cash'),
                'paymentStatus' => (string) ($inv->payment_status ?? 'PAID'),
                'amountPaid' => (float) $inv->amount_paid,
                'balanceDue' => (float) $inv->balance_due,
                'previousDues' => $hasInvoiceDuesCols && $inv->previous_dues !== null ? (float) $inv->previous_dues : null,
                'totalDues' => $hasInvoiceDuesCols && $inv->total_dues !== null ? (float) $inv->total_dues : null,
                'isReturned' => (bool) $inv->is_returned,
                'notes' => (string) ($inv->notes ?? ''),
                'performedById' => (string) ($inv->performed_by_id ?? ''),
                'performedByName' => (string) ($inv->performed_by_name ?? ''),
                'createdAt' => (int) $inv->created_at_ms,
                'updatedAt' => (int) $inv->updated_at_ms,
                'isDeleted' => (bool) $inv->is_deleted,
                'items' => $items,
            ];
        })->values();

        $expQuery = $timeFilter(DB::table('expenses'));
        if ($restrictBusinesses) {
            $expQuery->whereIn('business_id', $allowed);
        }
        $expenses = $expQuery->get()->map(fn ($e) => [
            'id' => (string) $e->id,
            'businessId' => (string) $e->business_id,
            'title' => (string) $e->title,
            'category' => (string) ($e->category ?? 'Other'),
            'amount' => (float) $e->amount,
            'paymentMethod' => (string) ($e->payment_method ?? 'Cash'),
            'payee' => (string) ($e->payee ?? ''),
            'notes' => (string) ($e->notes ?? ''),
            'performedById' => (string) ($e->performed_by_id ?? ''),
            'performedByName' => (string) ($e->performed_by_name ?? ''),
            'expenseDateMillis' => (int) $e->expense_date_millis,
            'updatedAt' => (int) $e->updated_at_ms,
            'isDeleted' => (bool) $e->is_deleted,
        ])->values();

        $vendQuery = $timeFilter(DB::table('vendors'));
        if ($restrictBusinesses) {
            $vendQuery->whereIn('business_id', $allowed);
        }
        $vendors = $vendQuery->get()->map(fn ($v) => [
            'id' => (string) $v->id,
            'businessId' => (string) $v->business_id,
            'name' => (string) $v->name,
            'companyName' => (string) ($v->company_name ?? ''),
            'phone' => (string) ($v->phone ?? ''),
            'email' => (string) ($v->email ?? ''),
            'address' => (string) ($v->address ?? ''),
            'openingBalance' => (float) $v->opening_balance,
            'notes' => (string) ($v->notes ?? ''),
            'performedById' => (string) ($v->performed_by_id ?? ''),
            'performedByName' => (string) ($v->performed_by_name ?? ''),
            'createdAt' => (int) $v->created_at_ms,
            'updatedAt' => (int) $v->updated_at_ms,
            'isDeleted' => (bool) $v->is_deleted,
        ])->values();

        $vtQuery = $timeFilter(DB::table('vendor_transactions'));
        if ($restrictBusinesses) {
            $vtQuery->whereIn('business_id', $allowed);
        }
        $vendorTransactions = $vtQuery->get()->map(fn ($vt) => [
            'id' => (string) $vt->id,
            'businessId' => (string) $vt->business_id,
            'vendorId' => (string) $vt->vendor_id,
            'vendorName' => (string) ($vt->vendor_name ?? ''),
            'type' => (string) ($vt->type ?? 'VENDOR_PAYMENT'),
            'amount' => (float) $vt->amount,
            'signedAmount' => (float) $vt->signed_amount,
            'paymentMethod' => (string) ($vt->payment_method ?? 'Cash'),
            'referenceId' => (string) ($vt->reference_id ?? ''),
            'referenceLabel' => (string) ($vt->reference_label ?? ''),
            'notes' => (string) ($vt->notes ?? ''),
            'performedById' => (string) ($vt->performed_by_id ?? ''),
            'performedByName' => (string) ($vt->performed_by_name ?? ''),
            'transactionDateMillis' => (int) $vt->transaction_date_millis,
            'updatedAt' => (int) $vt->updated_at_ms,
            'isDeleted' => (bool) $vt->is_deleted,
        ])->values();

        $srQuery = $timeFilter(DB::table('stock_returns'));
        if ($restrictBusinesses) {
            $srQuery->whereIn('business_id', $allowed);
        }
        $stockReturns = $srQuery->get()->map(fn ($sr) => [
            'id' => (string) $sr->id,
            'businessId' => (string) $sr->business_id,
            'productId' => (string) $sr->product_id,
            'productName' => (string) $sr->product_name,
            'vendorId' => (string) ($sr->vendor_id ?? ''),
            'vendorName' => (string) ($sr->vendor_name ?? ''),
            'quantity' => (int) $sr->quantity,
            'unitRate' => (float) $sr->unit_rate,
            'grossAmount' => (float) $sr->gross_amount,
            'deductionPercent' => (float) $sr->deduction_percent,
            'deductionAmount' => (float) $sr->deduction_amount,
            'cargoCharges' => (float) $sr->cargo_charges,
            'netRefundAmount' => (float) $sr->net_refund_amount,
            'status' => (string) ($sr->status ?? 'PENDING'),
            'settlementMode' => (string) ($sr->settlement_mode ?? 'NONE'),
            'refundPaymentMethod' => (string) ($sr->refund_payment_method ?? ''),
            'reason' => (string) ($sr->reason ?? ''),
            'notes' => (string) ($sr->notes ?? ''),
            'performedById' => (string) ($sr->performed_by_id ?? ''),
            'performedByName' => (string) ($sr->performed_by_name ?? ''),
            'approvedById' => (string) ($sr->approved_by_id ?? ''),
            'approvedByName' => (string) ($sr->approved_by_name ?? ''),
            'approvedAt' => (int) $sr->approved_at_ms,
            'createdAt' => (int) $sr->created_at_ms,
            'updatedAt' => (int) $sr->updated_at_ms,
            'isDeleted' => (bool) $sr->is_deleted,
        ])->values();

        $purchaseImports = collect();
        $purchaseImportItems = collect();
        // Purchase imports are intentionally NOT watermark-filtered: these are
        // two small draft tables, and a draft created in the admin panel must
        // always reach the app. With the incremental $since filter, any
        // watermark that ever advanced past a panel draft's
        // server_modified_at_ms (clock skew, a watermark stored by another
        // call) made that draft permanently invisible to the app. A full
        // return every pull is cheap and idempotent (the app upserts by id).
        if (Schema::hasTable('purchase_imports')) {
            $piQuery = DB::table('purchase_imports');
            if ($restrictBusinesses) {
                $piQuery->whereIn('business_id', $allowed);
            }
            $purchaseImports = $piQuery->get()->map(fn ($pi) => [
                'id' => (string) $pi->id,
                'businessId' => (string) $pi->business_id,
                'vendorId' => (string) ($pi->vendor_id ?? ''),
                'vendorName' => (string) ($pi->vendor_name ?? ''),
                'sourceLabel' => (string) ($pi->source_label ?? ''),
                'status' => (string) ($pi->status ?? 'DRAFT'),
                'notes' => (string) ($pi->notes ?? ''),
                'performedById' => (string) ($pi->performed_by_id ?? ''),
                'performedByName' => (string) ($pi->performed_by_name ?? ''),
                'createdAt' => (int) $pi->created_at_ms,
                'updatedAt' => (int) $pi->updated_at_ms,
                'isDeleted' => (bool) $pi->is_deleted,
            ])->values();
        }
        if (Schema::hasTable('purchase_import_items')) {
            $piiQuery = DB::table('purchase_import_items');
            if ($restrictBusinesses) {
                $piiQuery->whereIn('business_id', $allowed);
            }
            $purchaseImportItems = $piiQuery->get()->map(fn ($it) => [
                'id' => (string) $it->id,
                'importId' => (string) $it->import_id,
                'businessId' => (string) $it->business_id,
                'productName' => (string) $it->product_name,
                'packSize' => (string) ($it->pack_size ?? ''),
                'brand' => (string) ($it->brand ?? ''),
                'company' => (string) ($it->company ?? ''),
                'batchNumber' => (string) ($it->batch_number ?? ''),
                'quantity' => (int) $it->quantity,
                'value' => (float) $it->value,
                'costPerUnit' => (float) $it->cost_per_unit,
                'policy' => (string) ($it->policy ?? ''),
                'status' => (string) ($it->status ?? 'PENDING'),
                'productId' => (string) ($it->product_id ?? ''),
                'expenseId' => (string) ($it->expense_id ?? ''),
                'vendorTransactionId' => (string) ($it->vendor_transaction_id ?? ''),
                'approvedById' => (string) ($it->approved_by_id ?? ''),
                'approvedByName' => (string) ($it->approved_by_name ?? ''),
                'approvedAtMillis' => (int) $it->approved_at_ms,
                'performedById' => (string) ($it->performed_by_id ?? ''),
                'performedByName' => (string) ($it->performed_by_name ?? ''),
                'createdAt' => (int) $it->created_at_ms,
                'updatedAt' => (int) $it->updated_at_ms,
                'isDeleted' => (bool) $it->is_deleted,
            ])->values();
        }

        return response()->json([
            'serverTime' => $serverTime,
            'user' => $user,
            'businesses' => $businesses,
            'customers' => $customers,
            'products' => $products,
            'invoices' => $invoices,
            'expenses' => $expenses,
            'vendors' => $vendors,
            'vendorTransactions' => $vendorTransactions,
            'stockReturns' => $stockReturns,
            'purchaseImports' => $purchaseImports,
            'purchaseImportItems' => $purchaseImportItems,
        ]);
    }
}
