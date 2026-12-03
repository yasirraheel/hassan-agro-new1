<?php

namespace App\Services;

use Carbon\Carbon;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Http\Request;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

class AuditLogService
{
    private bool $tableEnsured = false;

    /** @var array<string, string> */
    private array $businessNameCache = [];

    private const DEFAULT_IGNORE_KEYS = [
        'updated_at_ms',
        'server_modified_at_ms',
        'created_at_ms',
        'performed_by_id',
        'performed_by_name',
        'password_hash',
        'last_login_ms',
        'email_verified_at_ms',
    ];

    private const FIELD_LABELS = [
        'name' => 'Name',
        'title' => 'Title',
        'tagline' => 'Tagline',
        'phone' => 'Phone',
        'email' => 'Email',
        'address' => 'Address',
        'tax_id' => 'Tax ID',
        'invoice_prefix' => 'Invoice Prefix',
        'theme_key' => 'Theme',
        'business_type' => 'Business Type',
        'currency_symbol' => 'Currency',
        'track_expiry' => 'Track Expiry',
        'track_batch' => 'Track Batch',
        'batch_field_label' => 'Batch Label',
        'pack_size_label' => 'Pack Size Label',
        'default_tax_rate' => 'Default Tax Rate (%)',
        'invoice_footer' => 'Invoice Footer',
        'product_categories_json' => 'Product Categories',
        'expense_categories_json' => 'Expense Categories',
        'payment_methods_json' => 'Payment Methods',
        'pricing_tier_labels_json' => 'Pricing Tier Labels',
        'pricing_tiers_json' => 'Pricing Tiers',
        'tax_presets_json' => 'Tax Presets',
        'pricing_rules_json' => 'Pricing Margin Rules',
        'brand' => 'Brand',
        'category' => 'Category',
        'pack_size' => 'Pack Size',
        'barcode' => 'Barcode',
        'batch_number' => 'Batch Number',
        'expiry_date_millis' => 'Expiry Date',
        'stock_qty' => 'Stock Qty',
        'low_stock_threshold' => 'Low Stock Alert',
        'purchase_price' => 'Purchase Cost',
        'mrp_price' => 'MRP Price',
        'distributor_price' => 'Distributor Price',
        'wholesaler_price' => 'Wholesaler Price',
        'retail_price' => 'Retail Price',
        'tier_prices_json' => 'Tier Prices',
        'pricing_tier' => 'Pricing Tier',
        'credit_limit' => 'Credit Limit',
        'opening_balance' => 'Opening Balance',
        'notes' => 'Notes',
        'invoice_number' => 'Invoice #',
        'customer_name' => 'Customer Name',
        'customer_phone' => 'Customer Phone',
        'customer_email' => 'Customer Email',
        'subtotal' => 'Subtotal',
        'discount_amount' => 'Discount',
        'tax_enabled' => 'Tax Enabled',
        'tax_rate_percent' => 'Tax Rate (%)',
        'tax_amount' => 'Tax Amount',
        'grand_total' => 'Grand Total',
        'payment_method' => 'Payment Method',
        'payment_status' => 'Payment Status',
        'amount_paid' => 'Amount Paid',
        'balance_due' => 'Balance Due',
        'is_returned' => 'Returned',
        'is_deleted' => 'Soft Deleted',
        'amount' => 'Amount',
        'payee' => 'Payee / Vendor',
        'expense_date_millis' => 'Expense Date',
        'role_id' => 'Role',
        'role_name' => 'Role',
        'business_ids_json' => 'Assigned Businesses',
        'is_active' => 'Active Status',
        'is_email_verified' => 'Email Verified',
        'description' => 'Description',
        'permissions_json' => 'Permissions',
        'company_name' => 'Company Name',
        'vendor_id' => 'Vendor',
        'vendor_name' => 'Vendor Name',
        'type' => 'Transaction Type',
        'signed_amount' => 'Balance Delta',
        'reference_label' => 'Reference',
        'transaction_date_millis' => 'Transaction Date',
        'product_name' => 'Product',
        'quantity' => 'Quantity',
        'unit_rate' => 'Return Unit Rate',
        'gross_amount' => 'Gross Amount',
        'deduction_percent' => 'Deduction (%)',
        'deduction_amount' => 'Deduction Amount',
        'cargo_charges' => 'Cargo Charges',
        'net_refund_amount' => 'Net Refund / Credit',
        'status' => 'Status',
        'settlement_mode' => 'Settlement Mode',
        'refund_payment_method' => 'Refund Method',
        'reason' => 'Reason',
        'approved_by_name' => 'Approved By',
    ];

    private const DATE_MS_KEYS = [
        'expiry_date_millis',
        'expense_date_millis',
        'transaction_date_millis',
        'approved_at_ms',
    ];

    private const BOOL_KEYS = [
        'is_deleted',
        'is_returned',
        'tax_enabled',
        'track_expiry',
        'track_batch',
        'is_active',
        'is_email_verified',
        'is_system',
    ];

    public function nowMs(): int
    {
        return (int) round(microtime(true) * 1000);
    }

    /**
     * Self-healing table check so Audit Log & Soft-Delete Recovery works immediately
     * even before php artisan migrate is executed on the server.
     */
    public function ensureTablesExist(): void
    {
        if ($this->tableEnsured) {
            return;
        }

        if (!Schema::hasTable('audit_logs')) {
            Schema::create('audit_logs', function (Blueprint $table) {
                $table->bigIncrements('id');
                $table->string('business_id', 64)->nullable()->index();
                $table->string('business_name', 200)->default('');
                $table->string('action', 32)->index();
                $table->string('entity_type', 40)->index();
                $table->string('entity_id', 64)->index();
                $table->string('entity_label', 255)->default('');
                $table->string('actor_id', 64)->default('')->index();
                $table->string('actor_name', 150)->default('');
                $table->string('actor_email', 191)->default('')->index();
                $table->string('actor_role', 100)->default('');
                $table->string('source', 32)->default('ADMIN_PANEL')->index();
                $table->string('device_id', 100)->default('');
                $table->string('ip_address', 64)->default('');
                $table->string('summary', 500)->default('');
                $table->longText('old_values_json')->nullable();
                $table->longText('new_values_json')->nullable();
                $table->longText('changes_json')->nullable();
                $table->bigInteger('created_at_ms')->default(0)->index();
            });
        }

        $this->tableEnsured = true;
    }

    /**
     * Builds standardized actor metadata from an authenticated mobile API user.
     */
    public function actorFromApiUser(?array $user, Request $request): array
    {
        $deviceId = trim((string) ($request->input('deviceId', '') ?: $request->header('X-Device-Id', '')));
        $ip = (string) ($request->ip() ?? '');

        if (!$user) {
            return [
                'id' => 'api-token',
                'name' => 'Mobile Sync Client',
                'email' => '',
                'role' => 'API Client',
                'source' => 'ANDROID_APP',
                'device_id' => $deviceId,
                'ip_address' => $ip,
            ];
        }

        return [
            'id' => (string) ($user['id'] ?? ''),
            'name' => (string) ($user['name'] ?? 'App User'),
            'email' => (string) ($user['email'] ?? ''),
            'role' => (string) ($user['roleName'] ?? 'Staff'),
            'source' => 'ANDROID_APP',
            'device_id' => $deviceId,
            'ip_address' => $ip,
        ];
    }

    /**
     * Builds standardized actor metadata from the logged-in Web Admin Panel session.
     */
    public function actorFromAdminSession(Request $request): array
    {
        $id = (string) $request->session()->get('bm_admin_id', 'user-super-admin');
        $name = (string) $request->session()->get('bm_admin_name', 'Super Admin');
        $email = (string) $request->session()->get('bm_admin_email', '');
        $role = (string) $request->session()->get('bm_admin_role', 'Super Admin');

        if ($email === '' && $id !== '') {
            $u = DB::table('app_users')->where('id', $id)->first();
            if ($u) {
                $email = (string) $u->email;
                if ($name === '' || $name === 'Super Admin') {
                    $name = (string) $u->name;
                }
            }
        }

        return [
            'id' => $id,
            'name' => $name ?: 'Admin',
            'email' => $email,
            'role' => $role ?: 'Super Admin',
            'source' => 'ADMIN_PANEL',
            'device_id' => '',
            'ip_address' => (string) ($request->ip() ?? ''),
        ];
    }

    public function resolveBusinessName(?string $businessId): string
    {
        $id = trim((string) ($businessId ?? ''));
        if ($id === '') {
            return 'All / System';
        }
        if (isset($this->businessNameCache[$id])) {
            return $this->businessNameCache[$id];
        }
        $name = (string) (DB::table('businesses')->where('id', $id)->value('name') ?? '');
        $this->businessNameCache[$id] = $name;
        return $name;
    }

    /**
     * Converts a DB row object or associative array to a clean snapshot array without secrets.
     */
    public function sanitizeSnapshot(array|object|null $row, array $extraExclude = []): ?array
    {
        if ($row === null) {
            return null;
        }
        $arr = is_object($row) ? (array) $row : $row;
        $exclude = array_merge(['password_hash', 'server_modified_at_ms'], $extraExclude);
        $clean = [];
        foreach ($arr as $k => $v) {
            if (in_array((string) $k, $exclude, true)) {
                continue;
            }
            $clean[(string) $k] = $this->formatDisplayValue((string) $k, $v);
        }
        return $clean;
    }

    /**
     * Computes a human-readable field-by-field diff between old and new records.
     *
     * @return array<int, array{field: string, label: string, old: string, new: string}>
     */
    public function diffSnapshots(array|object|null $old, array|object|null $new, array $extraIgnore = []): array
    {
        $oldArr = is_object($old) ? (array) $old : ($old ?? []);
        $newArr = is_object($new) ? (array) $new : ($new ?? []);
        $ignore = array_merge(self::DEFAULT_IGNORE_KEYS, $extraIgnore);

        $keys = array_unique(array_merge(array_keys($oldArr), array_keys($newArr)));
        $changes = [];

        foreach ($keys as $key) {
            $keyStr = (string) $key;
            if (in_array($keyStr, $ignore, true)) {
                continue;
            }
            $hasOld = array_key_exists($keyStr, $oldArr);
            $hasNew = array_key_exists($keyStr, $newArr);
            if (!$hasOld && !$hasNew) {
                continue;
            }
            $oldVal = $oldArr[$keyStr] ?? null;
            $newVal = $newArr[$keyStr] ?? null;

            if ($this->valuesEqual($keyStr, $oldVal, $newVal)) {
                continue;
            }

            $changes[] = [
                'field' => $keyStr,
                'label' => self::FIELD_LABELS[$keyStr] ?? ucwords(str_replace('_', ' ', $keyStr)),
                'old' => $this->formatDisplayValue($keyStr, $oldVal),
                'new' => $this->formatDisplayValue($keyStr, $newVal),
            ];
        }

        return $changes;
    }

    private function valuesEqual(string $key, mixed $a, mixed $b): bool
    {
        if (in_array($key, self::BOOL_KEYS, true)) {
            return (bool) $a === (bool) $b;
        }
        if (is_array($a) || is_array($b)) {
            return json_encode($a) === json_encode($b);
        }
        if (is_numeric($a) && is_numeric($b)) {
            return abs((float) $a - (float) $b) < 0.0001;
        }
        return trim((string) ($a ?? '')) === trim((string) ($b ?? ''));
    }

    private function formatElement(mixed $item): string
    {
        if ($item === null) {
            return '';
        }
        if (is_bool($item)) {
            return $item ? 'Yes' : 'No';
        }
        if (is_scalar($item)) {
            return (string) $item;
        }
        return json_encode($item, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES) ?: '';
    }

    private function formatDisplayValue(string $key, mixed $val): string
    {
        if ($val === null || $val === '') {
            return '';
        }
        if (in_array($key, self::BOOL_KEYS, true)) {
            return ((bool) $val) ? 'Yes' : 'No';
        }
        if (in_array($key, self::DATE_MS_KEYS, true) && is_numeric($val)) {
            $ms = (int) $val;
            if ($ms <= 0) {
                return 'Not set';
            }
            try {
                return Carbon::createFromTimestampMs($ms)->format('Y-m-d');
            } catch (\Throwable $e) {
                return (string) $ms;
            }
        }
        if (is_bool($val)) {
            return $val ? 'Yes' : 'No';
        }
        if (is_array($val)) {
            return implode(', ', array_map(fn ($item) => $this->formatElement($item), $val));
        }
        $str = (string) $val;
        if (str_ends_with($key, '_json')) {
            $decoded = json_decode($str, true);
            if (is_array($decoded)) {
                if (array_is_list($decoded)) {
                    return implode(', ', array_map(fn ($item) => $this->formatElement($item), $decoded));
                }
                $parts = [];
                foreach ($decoded as $dk => $dv) {
                    $parts[] = "{$dk}: " . $this->formatElement($dv);
                }
                return implode(', ', $parts);
            }
        }
        if (is_float($val) || (is_numeric($val) && str_contains($str, '.'))) {
            return rtrim(rtrim(number_format((float) $val, 2, '.', ''), '0'), '.');
        }
        return $str;
    }

    /**
     * Persists a single immutable audit event.
     */
    public function record(
        array $actor,
        string $action,
        string $entityType,
        string $entityId,
        string $entityLabel,
        ?string $businessId = null,
        ?string $businessName = null,
        array|object|null $oldValues = null,
        array|object|null $newValues = null,
        ?string $summary = null,
        ?array $precomputedChanges = null
    ): void {
        try {
            $this->ensureTablesExist();

            $bizId = trim((string) ($businessId ?? ''));
            $resolvedBizName = $businessName !== null && $businessName !== ''
                ? $businessName
                : ($bizId !== '' ? $this->resolveBusinessName($bizId) : '');

            $changes = $precomputedChanges;
            if ($changes === null && $oldValues !== null && $newValues !== null) {
                $changes = $this->diffSnapshots($oldValues, $newValues);
            }

            $oldClean = $this->sanitizeSnapshot($oldValues);
            $newClean = $this->sanitizeSnapshot($newValues);

            $finalSummary = trim((string) ($summary ?? ''));
            if ($finalSummary === '') {
                $finalSummary = $this->buildDefaultSummary($action, $entityType, $entityLabel, $changes ?? []);
            }

            DB::table('audit_logs')->insert([
                'business_id' => $bizId !== '' ? $bizId : null,
                'business_name' => substr($resolvedBizName, 0, 200),
                'action' => strtoupper(substr($action, 0, 32)),
                'entity_type' => strtolower(substr($entityType, 0, 40)),
                'entity_id' => substr($entityId, 0, 64),
                'entity_label' => substr(trim($entityLabel), 0, 255),
                'actor_id' => substr((string) ($actor['id'] ?? ''), 0, 64),
                'actor_name' => substr((string) ($actor['name'] ?? 'Unknown'), 0, 150),
                'actor_email' => substr((string) ($actor['email'] ?? ''), 0, 191),
                'actor_role' => substr((string) ($actor['role'] ?? ''), 0, 100),
                'source' => substr((string) ($actor['source'] ?? 'ADMIN_PANEL'), 0, 32),
                'device_id' => substr((string) ($actor['device_id'] ?? ''), 0, 100),
                'ip_address' => substr((string) ($actor['ip_address'] ?? ''), 0, 64),
                'summary' => substr($finalSummary, 0, 500),
                'old_values_json' => $oldClean !== null ? json_encode($oldClean) : null,
                'new_values_json' => $newClean !== null ? json_encode($newClean) : null,
                'changes_json' => !empty($changes) ? json_encode($changes) : null,
                'created_at_ms' => $this->nowMs(),
            ]);
        } catch (\Throwable $e) {
            // Audit logging must never interrupt core POS or sync operations.
        }
    }

    private function buildDefaultSummary(string $action, string $entityType, string $label, array $changes): string
    {
        $typeTitle = ucfirst(strtolower($entityType));
        $act = strtoupper($action);

        if ($act === 'CREATE') {
            return "Created {$typeTitle}: {$label}";
        }
        if ($act === 'DELETE') {
            return "Moved {$typeTitle} to Deleted Records: {$label}";
        }
        if ($act === 'RESTORE') {
            return "Restored {$typeTitle}: {$label}";
        }
        if ($act === 'RETURN') {
            return "Marked sale as returned: {$label}";
        }
        if ($act === 'PAYMENT') {
            return "Recorded payment on {$label}";
        }
        if ($act === 'STOCK_ADJUST') {
            return "Adjusted stock for {$label}";
        }
        if ($act === 'UPDATE' && !empty($changes)) {
            $parts = [];
            foreach (array_slice($changes, 0, 3) as $c) {
                $parts[] = "{$c['label']}: {$c['old']} -> {$c['new']}";
            }
            $more = count($changes) > 3 ? ' (+' . (count($changes) - 3) . ' more)' : '';
            return "Updated {$typeTitle} ({$label}): " . implode(', ', $parts) . $more;
        }
        return "{$act} {$typeTitle}: {$label}";
    }

    /**
     * Returns all soft-deleted records across businesses, products, customers, invoices, and expenses,
     * enriched with the exact actor who deleted each record (name, email, role, source, timestamp).
     */
    public function getDeletedRecords(?string $businessId = null, string $entityType = 'all', string $search = ''): Collection
    {
        $this->ensureTablesExist();
        $bizFilter = trim((string) ($businessId ?? ''));
        $typeFilter = strtolower(trim($entityType));
        $q = strtolower(trim($search));

        $bizNames = DB::table('businesses')->pluck('name', 'id')->all();

        // Load latest DELETE log per (entity_type, entity_id)
        $deleteLogs = DB::table('audit_logs')
            ->where('action', 'DELETE')
            ->orderByDesc('created_at_ms')
            ->get();

        $deleteLogMap = [];
        foreach ($deleteLogs as $log) {
            $k = strtolower((string) $log->entity_type) . ':' . (string) $log->entity_id;
            if (!isset($deleteLogMap[$k])) {
                $deleteLogMap[$k] = $log;
            }
        }

        $items = collect();

        $appendItem = function (
            string $type,
            string $id,
            string $label,
            string $bizId,
            string $details,
            int $fallbackDeletedAtMs,
            string $fallbackActorName = ''
        ) use (&$items, $bizNames, $deleteLogMap, $q) {
            $log = $deleteLogMap["{$type}:{$id}"] ?? null;
            $bizName = $type === 'business'
                ? $label
                : (string) ($bizNames[$bizId] ?? ($log->business_name ?? 'Unknown Business'));

            $actorName = $log && $log->actor_name !== '' ? (string) $log->actor_name : ($fallbackActorName !== '' ? $fallbackActorName : 'Unknown User');
            $actorEmail = $log ? (string) $log->actor_email : '';
            $actorRole = $log ? (string) $log->actor_role : '';
            $source = $log ? (string) $log->source : 'SYNC';
            $deletedAtMs = $log && (int) $log->created_at_ms > 0 ? (int) $log->created_at_ms : $fallbackDeletedAtMs;

            if ($q !== '') {
                $haystack = strtolower("{$type} {$label} {$bizName} {$details} {$actorName} {$actorEmail} {$actorRole}");
                if (!str_contains($haystack, $q)) {
                    return;
                }
            }

            $items->push((object) [
                'entity_type' => $type,
                'entity_id' => $id,
                'label' => $label,
                'business_id' => $bizId,
                'business_name' => $bizName,
                'details' => $details,
                'deleted_by_name' => $actorName,
                'deleted_by_email' => $actorEmail,
                'deleted_by_role' => $actorRole,
                'deleted_source' => $source,
                'deleted_at_ms' => $deletedAtMs,
                'audit_log_id' => $log ? (int) $log->id : null,
            ]);
        };

        if ($typeFilter === 'all' || $typeFilter === 'business') {
            $rows = DB::table('businesses')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = trim(($r->business_type ?? 'GENERAL') . ' | ' . ($r->phone ?: ($r->email ?: 'Business Profile')));
                $appendItem('business', (string) $r->id, (string) $r->name, (string) $r->id, $info, (int) $r->updated_at_ms);
            }
        }

        if ($typeFilter === 'all' || $typeFilter === 'product') {
            $rows = DB::table('products')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = "Category: {$r->category} | Stock: {$r->stock_qty} | Retail: " . number_format((float) $r->retail_price, 0);
                $appendItem('product', (string) $r->id, (string) $r->name, (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        if (($typeFilter === 'all' || $typeFilter === 'customer') && Schema::hasTable('customers')) {
            $rows = DB::table('customers')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = trim(($r->phone ?: 'No phone') . " | Tier: {$r->pricing_tier} | Opening Bal: " . number_format((float) $r->opening_balance, 0));
                $appendItem('customer', (string) $r->id, (string) $r->name, (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        if ($typeFilter === 'all' || $typeFilter === 'invoice') {
            $rows = DB::table('invoices')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = "Customer: {$r->customer_name} | Total: " . number_format((float) $r->grand_total, 0) . " | Status: {$r->payment_status}";
                $appendItem('invoice', (string) $r->id, (string) ($r->invoice_number ?: $r->id), (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        if ($typeFilter === 'all' || $typeFilter === 'expense') {
            $rows = DB::table('expenses')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = "Category: {$r->category} | Amount: " . number_format((float) $r->amount, 0) . " | Method: {$r->payment_method}";
                $appendItem('expense', (string) $r->id, (string) $r->title, (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        if (($typeFilter === 'all' || $typeFilter === 'vendor') && Schema::hasTable('vendors')) {
            $rows = DB::table('vendors')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = trim(($r->company_name ?: 'Vendor Account') . ' | Opening Bal: ' . number_format((float) $r->opening_balance, 0));
                $appendItem('vendor', (string) $r->id, (string) $r->name, (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        if (($typeFilter === 'all' || $typeFilter === 'stock_return') && Schema::hasTable('stock_returns')) {
            $rows = DB::table('stock_returns')
                ->where('is_deleted', true)
                ->when($bizFilter !== '', fn ($qb) => $qb->where('business_id', $bizFilter))
                ->get();
            foreach ($rows as $r) {
                $info = "Vendor: {$r->vendor_name} | Qty: {$r->quantity} | Net: " . number_format((float) $r->net_refund_amount, 0) . " | Status: {$r->status}";
                $appendItem('stock_return', (string) $r->id, (string) $r->product_name, (string) $r->business_id, $info, (int) $r->updated_at_ms, (string) ($r->performed_by_name ?? ''));
            }
        }

        return $items->sortByDesc('deleted_at_ms')->values();
    }

    /**
     * Checks if a given record is currently soft-deleted (for showing inline Restore buttons in logs).
     *
     * @return array<string, bool> keyed by "entity_type:entity_id"
     */
    public function getSoftDeletedLookupMap(): array
    {
        $map = [];
        $tables = [
            'business' => 'businesses',
            'product' => 'products',
            'invoice' => 'invoices',
            'expense' => 'expenses',
        ];
        if (Schema::hasTable('customers')) {
            $tables['customer'] = 'customers';
        }
        if (Schema::hasTable('vendors')) {
            $tables['vendor'] = 'vendors';
        }
        if (Schema::hasTable('vendor_transactions')) {
            $tables['vendor_transaction'] = 'vendor_transactions';
        }
        if (Schema::hasTable('stock_returns')) {
            $tables['stock_return'] = 'stock_returns';
        }

        foreach ($tables as $type => $table) {
            if (!Schema::hasTable($table)) {
                continue;
            }
            $ids = DB::table($table)->where('is_deleted', true)->pluck('id');
            foreach ($ids as $id) {
                $map["{$type}:{$id}"] = true;
            }
        }
        return $map;
    }

    /**
     * Restores a soft-deleted record and bumps sync timestamps so all Android devices receive it.
     *
     * @return array{ok: bool, message: string}
     */
    public function restoreRecord(string $entityType, string $entityId, array $actor): array
    {
        $this->ensureTablesExist();
        $type = strtolower(trim($entityType));
        $tableMap = [
            'business' => ['table' => 'businesses', 'label_col' => 'name', 'has_actor_cols' => false],
            'product' => ['table' => 'products', 'label_col' => 'name', 'has_actor_cols' => true],
            'customer' => ['table' => 'customers', 'label_col' => 'name', 'has_actor_cols' => true],
            'invoice' => ['table' => 'invoices', 'label_col' => 'invoice_number', 'has_actor_cols' => true],
            'expense' => ['table' => 'expenses', 'label_col' => 'title', 'has_actor_cols' => true],
            'vendor' => ['table' => 'vendors', 'label_col' => 'name', 'has_actor_cols' => true],
            'vendor_transaction' => ['table' => 'vendor_transactions', 'label_col' => 'reference_label', 'has_actor_cols' => true],
            'stock_return' => ['table' => 'stock_returns', 'label_col' => 'product_name', 'has_actor_cols' => true],
        ];

        if (!isset($tableMap[$type])) {
            return ['ok' => false, 'message' => 'This record type cannot be restored automatically.'];
        }

        $meta = $tableMap[$type];
        $table = $meta['table'];
        if (!Schema::hasTable($table)) {
            return ['ok' => false, 'message' => 'Target table does not exist.'];
        }

        $row = DB::table($table)->where('id', $entityId)->first();
        if (!$row) {
            return ['ok' => false, 'message' => 'Record not found.'];
        }
        if (!$row->is_deleted) {
            return ['ok' => false, 'message' => 'This record is already active.'];
        }

        $now = $this->nowMs();
        $update = [
            'is_deleted' => false,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        if ($meta['has_actor_cols']) {
            $update['performed_by_id'] = (string) ($actor['id'] ?? '');
            $update['performed_by_name'] = (string) ($actor['name'] ?? 'Admin');
        }

        DB::table($table)->where('id', $entityId)->update($update);

        $restoredRow = DB::table($table)->where('id', $entityId)->first();
        $labelCol = $meta['label_col'];
        $label = (string) ($row->{$labelCol} ?? $entityId);
        $bizId = $type === 'business' ? (string) $row->id : (string) ($row->business_id ?? '');

        $this->record(
            actor: $actor,
            action: 'RESTORE',
            entityType: $type,
            entityId: $entityId,
            entityLabel: $label,
            businessId: $bizId,
            businessName: $type === 'business' ? $label : null,
            oldValues: $row,
            newValues: $restoredRow,
            summary: "Restored {$type} '{$label}' from Deleted Records (will sync back to all devices)."
        );

        return [
            'ok' => true,
            'message' => ucfirst($type) . " '{$label}' has been restored and queued to sync back to all devices.",
        ];
    }
}
