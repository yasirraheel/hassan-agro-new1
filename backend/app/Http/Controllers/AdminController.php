<?php

namespace App\Http\Controllers;

use App\Services\AppClientAuthService;
use App\Services\AuditLogService;
use App\Services\BusinessResetService;
use App\Services\PricingTierService;
use App\Services\ProfitLossService;
use App\Services\PurchaseImportService;
use App\Services\RbacService;
use App\Services\SmtpOtpService;
use App\Services\VendorLedgerService;
use Carbon\Carbon;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;
use Illuminate\View\View;
use Symfony\Component\HttpFoundation\StreamedResponse;

class AdminController extends Controller
{
    public function __construct(
        private readonly RbacService $rbac,
        private readonly ProfitLossService $pl,
        private readonly SmtpOtpService $smtpOtp,
        private readonly AppClientAuthService $appAuth,
        private readonly AuditLogService $audit,
        private readonly VendorLedgerService $vendorLedger,
        private readonly BusinessResetService $businessReset,
        private readonly PurchaseImportService $purchaseImports
    ) {
    }

    private function activeBusinesses()
    {
        return DB::table('businesses')
            ->where('is_deleted', false)
            ->orderBy('created_at_ms')
            ->get();
    }

    private function selectedBusinessId(Request $request): string
    {
        if ($request->has('business_id')) {
            $id = (string) $request->query('business_id', '');
            $request->session()->put('admin_selected_business_id', $id);
            return $id;
        }
        return (string) $request->session()->get('admin_selected_business_id', '');
    }

    private function currentAdminId(Request $request): string
    {
        return (string) $request->session()->get('bm_admin_id', 'user-super-admin');
    }

    private function currentAdminName(Request $request): string
    {
        return (string) $request->session()->get('bm_admin_name', 'Super Admin');
    }

    private function activeTheme(Request $request, $businesses): array
    {
        $themes = config('sync.themes', []);
        $selectedId = $this->selectedBusinessId($request);
        $biz = $businesses->firstWhere('id', $selectedId);
        $key = strtoupper((string) ($biz->theme_key ?? 'OCEAN'));
        return $themes[$key] ?? ($themes['OCEAN'] ?? ['label' => 'Ocean Blue', 'primary' => '#0D47A1', 'accent' => '#1565C0', 'soft' => '#E3F2FD']);
    }

    // ---------- Auth ----------

    public function showLogin(Request $request): View|RedirectResponse
    {
        $this->rbac->ensureSeeded();
        if ($request->session()->get('bm_admin_logged_in', false)) {
            return redirect()->route('admin.dashboard');
        }
        return view('admin.login');
    }

    public function login(Request $request): RedirectResponse
    {
        $this->rbac->ensureSeeded();

        $request->validate([
            'email' => ['required', 'string'],
            'password' => ['required', 'string'],
        ]);

        $email = strtolower(trim((string) $request->input('email')));
        $password = (string) $request->input('password');

        $envEmail = strtolower(trim((string) config('sync.admin_email', 'admin@hassanagro.com')));
        $envPass = (string) config('sync.admin_password', 'Admin@2026');

        // Check app_users first (allows any Super Admin or manage_roles user to log into Web Admin Panel)
        $user = DB::table('app_users')->where('email', $email)->first();
        if ($user) {
            $passOk = Hash::check($password, (string) $user->password_hash)
                || ($envEmail !== '' && hash_equals($envEmail, $email) && hash_equals($envPass, $password));

            if ($passOk) {
                if (!$user->is_active) {
                    return back()->withInput(['email' => $email])->with('error', 'Account is deactivated.');
                }
                $payload = $this->rbac->formatUserPayload($user);
                if (!in_array('manage_roles', $payload['permissions'], true) && $payload['roleName'] !== 'Super Admin') {
                    return back()->withInput(['email' => $email])
                        ->with('error', 'This staff account is for the mobile app and does not have Web Admin Panel permission.');
                }
                $request->session()->regenerate();
                $request->session()->put('bm_admin_logged_in', true);
                $request->session()->put('bm_admin_id', (string) $user->id);
                $request->session()->put('bm_admin_name', (string) $user->name);
                $request->session()->put('bm_admin_email', (string) $user->email);
                $request->session()->put('bm_admin_role', (string) $payload['roleName']);
                $this->audit->record(
                    $this->audit->actorFromAdminSession($request),
                    'LOGIN',
                    'auth',
                    (string) $user->id,
                    "{$user->name} ({$user->email})",
                    null,
                    null,
                    null,
                    null,
                    'Signed in to Web Admin Panel'
                );
                return redirect()->route('admin.dashboard');
            }
        } elseif ($envEmail !== '' && hash_equals($envEmail, $email) && hash_equals($envPass, $password)) {
            $request->session()->regenerate();
            $request->session()->put('bm_admin_logged_in', true);
            $request->session()->put('bm_admin_id', 'user-super-admin');
            $request->session()->put('bm_admin_name', (string) config('sync.admin_name', 'Super Admin'));
            $request->session()->put('bm_admin_email', $envEmail);
            $request->session()->put('bm_admin_role', 'Super Admin');
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'LOGIN',
                'auth',
                'user-super-admin',
                $envEmail,
                null,
                null,
                null,
                null,
                'Signed in to Web Admin Panel (Super Admin)'
            );
            return redirect()->route('admin.dashboard');
        }

        return back()->withInput(['email' => $email])->with('error', 'Invalid admin email or password.');
    }

    public function logout(Request $request): RedirectResponse
    {
        $request->session()->invalidate();
        $request->session()->regenerateToken();
        return redirect()->route('admin.login')->with('success', 'Signed out safely.');
    }

    // ---------- Dashboard ----------

    public function dashboard(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $this->smtpOtp->ensureTablesExist();
        $businesses = $this->activeBusinesses();
        $this->attachOwnerDetails($businesses);
        $unverifiedBusinessCount = $businesses->filter(fn ($b) => !empty($b->owner_id) && !$b->owner_is_verified)->count();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $nowMs = $this->rbac->nowMs();
        $thirtyDaysMs = $nowMs + (30 * 86400 * 1000);

        $periodLabels = ProfitLossService::PERIOD_LABELS;
        if ($request->has('period')) {
            $reqPeriod = strtolower((string) $request->query('period', 'month'));
            $selectedPeriod = array_key_exists($reqPeriod, $periodLabels) ? $reqPeriod : 'month';
            $request->session()->put('admin_dashboard_period', $selectedPeriod);
        } else {
            $selectedPeriod = (string) $request->session()->get('admin_dashboard_period', 'month');
            if (!array_key_exists($selectedPeriod, $periodLabels)) {
                $selectedPeriod = 'month';
            }
        }

        [$startMs, $endMs] = $this->pl->periodBounds($selectedPeriod);
        $pl = $this->pl->summarize($selectedBizId, $startMs, $endMs, $nowMs);

        $totalRevenue = $pl['totalSales'];
        $totalCollected = $pl['totalCollected'];
        $totalCreditDue = $pl['totalCreditDue'];
        $invoiceCount = $pl['invoiceCount'];
        $totalExpenses = $pl['operatingExpenses'];
        $netProfit = $pl['netProfit'];

        $products = $pl['products'];
        $totalProducts = $pl['totalProducts'];
        $totalUnits = $pl['totalUnits'];
        $lowStockCount = $pl['lowStockCount'];
        $expiredCount = $pl['expiredCount'];
        $expiringSoonCount = $pl['expiringSoonCount'];

        $activeStaffCount = DB::table('app_users')->where('is_active', true)->count();

        $alertProducts = $products->filter(function ($p) use ($nowMs, $thirtyDaysMs) {
            $low = (int) $p->stock_qty <= (int) $p->low_stock_threshold;
            $exp = (int) $p->expiry_date_millis > 0 && (int) $p->expiry_date_millis <= $thirtyDaysMs;
            return $low || $exp;
        })->sortBy('expiry_date_millis')->take(8);

        $recentInvoices = DB::table('invoices')
            ->where('is_deleted', false)
            ->when($selectedBizId !== '', fn ($q) => $q->where('business_id', $selectedBizId))
            ->when($startMs !== null && $endMs !== null, fn ($q) => $q->whereBetween('created_at_ms', [$startMs, $endMs]))
            ->orderByDesc('created_at_ms')
            ->limit(8)
            ->get();

        return view('admin.dashboard', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme',
            'selectedPeriod', 'periodLabels', 'pl', 'unverifiedBusinessCount',
            'totalRevenue', 'totalCollected', 'totalCreditDue', 'invoiceCount',
            'totalExpenses', 'netProfit', 'totalProducts', 'totalUnits',
            'lowStockCount', 'expiredCount', 'expiringSoonCount', 'activeStaffCount',
            'alertProducts', 'recentInvoices', 'nowMs', 'thirtyDaysMs'
        ));
    }

    // ---------- Businesses ----------

    public function businesses(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $this->smtpOtp->ensureTablesExist();
        $businesses = $this->activeBusinesses();
        $this->attachOwnerDetails($businesses);
        $unverifiedBusinesses = $businesses->filter(fn ($b) => !empty($b->owner_id) && !$b->owner_is_verified)->values();
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $themes = config('sync.themes', []);
        $presets = config('sync.business_presets', []);

        $productCounts = DB::table('products')->where('is_deleted', false)
            ->selectRaw('business_id, COUNT(*) as cnt')->groupBy('business_id')->pluck('cnt', 'business_id');
        $invoiceCounts = DB::table('invoices')->where('is_deleted', false)
            ->selectRaw('business_id, COUNT(*) as cnt, COALESCE(SUM(CASE WHEN is_returned = 0 THEN grand_total ELSE 0 END), 0) as rev')
            ->groupBy('business_id')->get()->keyBy('business_id');
        $expenseSums = DB::table('expenses')->where('is_deleted', false)
            ->selectRaw('business_id, COALESCE(SUM(amount), 0) as total')->groupBy('business_id')->pluck('total', 'business_id');
        $businessResetCounts = $this->businessReset->getActiveCountsByBusiness();
        $resetSnapshots = $this->businessReset->listSnapshots();

        return view('admin.businesses', compact(
            'businesses', 'unverifiedBusinesses', 'selectedBizId', 'activeTheme', 'themes', 'presets',
            'productCounts', 'invoiceCounts', 'expenseSums', 'businessResetCounts', 'resetSnapshots'
        ));
    }

    public function resetBusiness(Request $request, string $id): RedirectResponse
    {
        $confirmText = strtoupper(trim((string) $request->input('confirm_text', '')));
        if ($confirmText !== 'DELETE') {
            return back()->with('error', 'Soft reset cancelled: you must type DELETE in the confirmation box.');
        }

        if (!$request->boolean('acknowledge_caution')) {
            return back()->with('error', 'Please check the caution acknowledgement box before resetting.');
        }

        $reason = trim((string) $request->input('reason', ''));
        $actor = $this->audit->actorFromAdminSession($request);
        $result = $this->businessReset->softResetBusiness($id, $reason, $actor, 'ADMIN_PANEL');

        if (!$result['ok']) {
            return back()->with('error', $result['message']);
        }
        return back()->with('success', $result['message']);
    }

    public function restoreBusinessSnapshot(Request $request, string $snapshotId): RedirectResponse
    {
        $actor = $this->audit->actorFromAdminSession($request);
        $result = $this->businessReset->restoreBusinessSnapshot($snapshotId, $actor);

        if (!$result['ok']) {
            return back()->with('error', $result['message']);
        }
        return back()->with('success', $result['message']);
    }

    private function parseCommaList(?string $csv, array $fallback): string
    {
        $items = array_values(array_unique(array_filter(array_map('trim', explode(',', (string) $csv)))));
        return json_encode(!empty($items) ? $items : $fallback);
    }

    private function ensureBusinessOwnerRole(): string
    {
        $roleId = 'role-business-owner';
        $now = $this->rbac->nowMs();
        if (!DB::table('roles')->where('id', $roleId)->exists()) {
            DB::table('roles')->insert([
                'id' => $roleId,
                'name' => 'Business Owner',
                'description' => 'Full control and customization of the assigned business(es).',
                'permissions_json' => json_encode([
                    'view_dashboard', 'manage_inventory', 'use_pos', 'collect_credit',
                    'return_sales', 'manage_expenses', 'view_reports', 'export_data',
                    'manage_businesses', 'manage_settings',
                ]),
                'is_system' => false,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
            ]);
        }
        return $roleId;
    }

    private function findBusinessOwner(object $business): ?object
    {
        $ownerId = (string) ($business->owner_user_id ?? '');
        if ($ownerId !== '') {
            $owner = DB::table('app_users')->where('id', $ownerId)->first();
            if ($owner) {
                return $owner;
            }
        }

        // Link legacy owners created before owner_user_id was added.
        $users = DB::table('app_users')->where('id', '!=', 'user-super-admin')->get();
        foreach ($users as $user) {
            $businessIds = json_decode((string) $user->business_ids_json, true) ?: [];
            if (in_array((string) $business->id, array_map('strval', $businessIds), true)) {
                return $user;
            }
        }
        return null;
    }

    private function attachOwnerDetails($businesses): void
    {
        foreach ($businesses as $business) {
            $owner = $this->findBusinessOwner($business);
            $business->owner_id = $owner?->id;
            $business->owner_email = $owner?->email;
            $business->owner_name = $owner?->name;
            $business->owner_is_verified = $owner ? $this->smtpOtp->isUserEmailVerified($owner) : true;
        }
    }

    private function syncBusinessOwner(string $businessId, string $businessName, array $data): void
    {
        $ownerEmail = strtolower(trim((string) ($data['owner_email'] ?? '')));
        $ownerPassword = (string) ($data['owner_password'] ?? '');
        if ($ownerEmail === '' && $ownerPassword === '') {
            return;
        }

        $business = DB::table('businesses')->where('id', $businessId)->first();
        $owner = $business ? $this->findBusinessOwner($business) : null;
        if ($ownerEmail !== '' && DB::table('app_users')->where('email', $ownerEmail)
            ->when($owner, fn ($q) => $q->where('id', '!=', $owner->id))->exists()) {
            throw new \RuntimeException('This owner email is already assigned to another account.');
        }

        $roleId = $this->ensureBusinessOwnerRole();
        $now = $this->rbac->nowMs();
        if (!$owner) {
            if ($ownerEmail === '' || $ownerPassword === '') {
                throw new \RuntimeException('Owner email and a password are required for a new business login.');
            }
            $ownerId = (string) Str::uuid();
            DB::table('app_users')->insert([
                'id' => $ownerId,
                'name' => trim((string) ($data['owner_name'] ?? '')) ?: $businessName,
                'email' => $ownerEmail,
                'password_hash' => Hash::make($ownerPassword),
                'role_id' => $roleId,
                'business_ids_json' => json_encode([$businessId]),
                'is_active' => true,
                'last_login_ms' => 0,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
            ]);
            DB::table('businesses')->where('id', $businessId)->update(['owner_user_id' => $ownerId]);
            return;
        }

        $update = [
            'role_id' => $roleId,
            'business_ids_json' => json_encode([$businessId]),
            'is_active' => true,
            'updated_at_ms' => $now,
        ];
        $ownerName = trim((string) ($data['owner_name'] ?? ''));
        if ($ownerName !== '') {
            $update['name'] = $ownerName;
        }
        if ($ownerEmail !== '') {
            $update['email'] = $ownerEmail;
        }
        if ($ownerPassword !== '') {
            $update['password_hash'] = Hash::make($ownerPassword);
            DB::table('app_user_tokens')->where('user_id', $owner->id)->delete();
        }
        DB::table('app_users')->where('id', $owner->id)->update($update);
        DB::table('businesses')->where('id', $businessId)->update(['owner_user_id' => $owner->id]);
    }

    public function storeBusiness(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'name' => ['required', 'string', 'max:200'],
            'tagline' => ['nullable', 'string', 'max:255'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'string', 'max:200'],
            'address' => ['nullable', 'string', 'max:500'],
            'tax_id' => ['nullable', 'string', 'max:100'],
            'invoice_prefix' => ['nullable', 'string', 'max:16'],
            'theme_key' => ['required', 'string', 'max:32'],
            'business_type' => ['nullable', 'string', 'max:32'],
            'currency_symbol' => ['nullable', 'string', 'max:12'],
            'batch_field_label' => ['nullable', 'string', 'max:64'],
            'pack_size_label' => ['nullable', 'string', 'max:64'],
            'product_categories_csv' => ['nullable', 'string', 'max:1000'],
            'expense_categories_csv' => ['nullable', 'string', 'max:1000'],
            'payment_methods_csv' => ['nullable', 'string', 'max:500'],
            'default_tax_rate' => ['nullable', 'numeric', 'min:0', 'max:100'],
            'invoice_footer' => ['nullable', 'string', 'max:500'],
            'owner_name' => ['nullable', 'string', 'max:150'],
            'owner_email' => ['nullable', 'email', 'max:191'],
            'owner_password' => ['nullable', 'string', 'min:6', 'max:100'],
            'owner_password_confirmation' => ['nullable', 'same:owner_password'],
            'owner_margin_mode' => ['nullable', 'in:PERCENT,FLAT'],
            'owner_margin_value' => ['nullable', 'numeric', 'min:0'],
            'distributor_step' => ['nullable', 'numeric', 'min:0'],
            'wholesaler_step' => ['nullable', 'numeric', 'min:0'],
            'retail_step' => ['nullable', 'numeric', 'min:0'],
            'mrp_step' => ['nullable', 'numeric', 'min:0'],
            'pricing_tiers_json' => ['nullable', 'string', 'max:20000'],
        ]);

        $presets = config('sync.business_presets', []);
        $bType = strtoupper((string) ($data['business_type'] ?? 'GENERAL'));
        $preset = $presets[$bType] ?? $presets['GENERAL'];

        // Dynamic pricing tiers (Round 18): the form's tier list, or
        // the industry preset's four tiers with the default steps.
        $tiers = PricingTierService::decodeTierList($data['pricing_tiers_json'] ?? null);
        if ($tiers === []) {
            $presetLabels = $preset['pricing_tier_labels'] ?? PricingTierService::DEFAULT_LABELS;
            foreach (PricingTierService::LEGACY_ORDER as $tierId) {
                $tiers[] = [
                    'id' => $tierId,
                    'name' => (string) ($presetLabels[$tierId] ?? PricingTierService::DEFAULT_LABELS[$tierId] ?? $tierId),
                    'step' => PricingTierService::DEFAULT_STEPS[$tierId] ?? 0.0,
                ];
            }
        }

        $now = $this->rbac->nowMs();
        $businessId = (string) Str::uuid();
        $insertData = [
            'id' => $businessId,
            'name' => trim($data['name']),
            'tagline' => (string) ($data['tagline'] ?: ($preset['tagline'] ?? '')),
            'phone' => (string) ($data['phone'] ?? ''),
            'email' => (string) ($data['email'] ?? ''),
            'address' => (string) ($data['address'] ?? ''),
            'tax_id' => (string) ($data['tax_id'] ?? ''),
            'invoice_prefix' => strtoupper(trim((string) ($data['invoice_prefix'] ?? 'BM'))) ?: 'BM',
            'theme_key' => strtoupper($data['theme_key']),
            'business_type' => $bType,
            'currency_symbol' => trim((string) ($data['currency_symbol'] ?? 'Rs.')) ?: 'Rs.',
            'track_expiry' => $request->boolean('track_expiry'),
            'track_batch' => $request->boolean('track_batch'),
            'batch_field_label' => trim((string) ($data['batch_field_label'] ?: ($preset['batch_field_label'] ?? 'Batch No.'))),
            'pack_size_label' => trim((string) ($data['pack_size_label'] ?: ($preset['pack_size_label'] ?? 'Pack / Size'))),
            'product_categories_json' => $this->parseCommaList($data['product_categories_csv'] ?? '', $preset['product_categories'] ?? ['General', 'Other']),
            'expense_categories_json' => $this->parseCommaList($data['expense_categories_csv'] ?? '', $preset['expense_categories'] ?? ['Stock Purchase', 'Rent', 'Utilities', 'Other']),
            'payment_methods_json' => $this->parseCommaList($data['payment_methods_csv'] ?? '', $preset['payment_methods'] ?? ['Cash', 'Bank Transfer']),
            'pricing_tier_labels_json' => json_encode($preset['pricing_tier_labels'] ?? ['MRP' => 'MRP', 'DISTRIBUTOR' => 'Distributor', 'WHOLESALER' => 'Wholesaler', 'RETAIL' => 'Retail']),
            'default_tax_rate' => (float) ($data['default_tax_rate'] ?? 0),
            'invoice_footer' => (string) ($data['invoice_footer'] ?? 'Thank you for your business!'),
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        if (\Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_rules_json')) {
            $insertData['pricing_rules_json'] = $this->buildPricingRulesJsonWithTiers($data, $tiers);
        }
        if (\Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_tiers_json')) {
            $insertData['pricing_tiers_json'] = PricingTierService::encodeTierList($tiers);
        }
        // Keep the legacy label map mirroring the tier list's legacy
        // tiers, so older readers never contradict the dynamic list.
        $insertData['pricing_tier_labels_json'] = json_encode(
            PricingTierService::legacyMirrors($tiers)['labels']
        );
        DB::table('businesses')->insert($insertData);

        try {
            $this->syncBusinessOwner($businessId, trim($data['name']), $data);
        } catch (\RuntimeException $e) {
            DB::table('businesses')->where('id', $businessId)->delete();
            return back()->withInput()->with('error', $e->getMessage());
        }

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'business',
            $businessId,
            $insertData['name'],
            $businessId,
            $insertData['name'],
            null,
            $insertData
        );

        return redirect()->route('admin.businesses')->with('success', 'Business created with custom theme, pricing margin & categories.');
    }

    private function buildPricingRulesJson(array $data): string
    {
        return json_encode([
            'ownerMarginMode' => strtoupper((string) ($data['owner_margin_mode'] ?? 'PERCENT')) === 'FLAT' ? 'FLAT' : 'PERCENT',
            'ownerMarginValue' => max(0.0, (float) ($data['owner_margin_value'] ?? 5.0)),
            'distributorStep' => max(0.0, (float) ($data['distributor_step'] ?? 0.0)),
            'wholesalerStep' => max(0.0, (float) ($data['wholesaler_step'] ?? 5.0)),
            'retailStep' => max(0.0, (float) ($data['retail_step'] ?? 12.0)),
            'mrpStep' => max(0.0, (float) ($data['mrp_step'] ?? 20.0)),
        ]);
    }

    /**
     * Dynamic pricing tiers (Round 18): decode the business form's
     * tier list (the editor submits it as one JSON field). Falls back
     * to the business's currently resolved list, then to the defaults,
     * so a post without the field can never wipe a business's tiers.
     * A list can never be empty: at least one tier must remain.
     *
     * @param  array<string, mixed>  $data
     * @return array<int, array{id: string, name: string, step: float}>
     */
    private function parsePricingTiersInput(array $data, ?object $existingBiz = null): array
    {
        $tiers = PricingTierService::decodeTierList($data['pricing_tiers_json'] ?? null);
        if ($tiers === []) {
            $tiers = $existingBiz
                ? PricingTierService::resolveTiers($existingBiz)
                : PricingTierService::defaultTiers();
        }
        return $tiers;
    }

    /**
     * Pricing rules JSON with the tier list's step mirrors applied:
     * the owner margin comes from the form, and the four legacy step
     * fields mirror the steps of the legacy tiers still in the list,
     * so the legacy fields never contradict the dynamic list.
     *
     * @param  array<string, mixed>  $data
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     */
    private function buildPricingRulesJsonWithTiers(array $data, array $tiers): string
    {
        $rules = json_decode($this->buildPricingRulesJson($data), true) ?: [];
        foreach (PricingTierService::legacyMirrors($tiers)['steps'] as $ruleKey => $step) {
            $rules[$ruleKey] = $step;
        }
        return json_encode($rules);
    }

    /**
     * Tier deletion side effects (Round 18, decided rule - identical
     * in the app): deleting a tier is allowed; customers assigned to
     * it move to the first remaining tier, and the tier's prices are
     * dropped from every product of the business (a deleted legacy
     * tier's legacy price column is zeroed). Touched rows get a fresh
     * server_modified_at_ms so the change syncs to the app.
     *
     * @param  array<int, array{id: string, name: string, step: float}>  $oldTiers
     * @param  array<int, array{id: string, name: string, step: float}>  $newTiers
     */
    private function applyTierDeletions(string $businessId, array $oldTiers, array $newTiers, int $now): void
    {
        $newIds = array_map(static fn ($t) => strtoupper((string) $t['id']), $newTiers);
        $removedIds = [];
        foreach ($oldTiers as $tier) {
            $id = strtoupper((string) $tier['id']);
            if (!in_array($id, $newIds, true)) {
                $removedIds[] = $id;
            }
        }
        if ($removedIds === [] || $newTiers === []) {
            return;
        }
        $fallbackTierId = (string) $newTiers[0]['id'];

        if (Schema::hasTable('customers')) {
            DB::table('customers')
                ->where('business_id', $businessId)
                ->whereIn('pricing_tier', $removedIds)
                ->update([
                    'pricing_tier' => $fallbackTierId,
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ]);
        }

        $hasTierPricesCol = Schema::hasColumn('products', 'tier_prices_json');
        $products = DB::table('products')->where('business_id', $businessId)->get();
        foreach ($products as $product) {
            $update = [];
            foreach ($removedIds as $removedId) {
                $column = PricingTierService::LEGACY_PRICE_COLUMNS[$removedId] ?? null;
                if ($column !== null && (float) ($product->{$column} ?? 0) != 0.0) {
                    $update[$column] = 0;
                }
            }
            if ($hasTierPricesCol) {
                $map = PricingTierService::effectivePriceMap($product);
                $changed = false;
                foreach ($removedIds as $removedId) {
                    if (array_key_exists($removedId, $map)) {
                        unset($map[$removedId]);
                        $changed = true;
                    }
                }
                if ($changed) {
                    $update['tier_prices_json'] = json_encode($map);
                }
            }
            if (Schema::hasColumn('products', 'tier_price_custom_json')) {
                // Round 19: a deleted tier's Custom flag goes with
                // its price (only when flags were recorded; an
                // unrecorded product keeps inferring live for the
                // surviving tiers).
                $recordedFlags = PricingTierService::decodeCustomFlags($product);
                if ($recordedFlags !== null) {
                    $keptFlags = array_filter(
                        $recordedFlags,
                        static fn ($isCustom, $tierId) => !in_array($tierId, $removedIds, true),
                        ARRAY_FILTER_USE_BOTH
                    );
                    if ($keptFlags !== $recordedFlags) {
                        $update['tier_price_custom_json'] = PricingTierService::encodeCustomFlags($keptFlags);
                    }
                }
            }
            if ($update !== []) {
                $update['updated_at_ms'] = $now;
                $update['server_modified_at_ms'] = $now;
                DB::table('products')->where('id', $product->id)->update($update);
            }
        }
    }

    /**
     * Suggested selling prices for the business's dynamic tier list,
     * keyed by tier id. The product form's Smart Cost & Margin
     * Calculator lets the admin override the margin mode/value for
     * this save, exactly like the app product editor (the override is
     * a form-session value only; it is never stored).
     *
     * @return array<string, float>
     */
    private function computeSuggestedTiersForBusiness(string $businessId, float $purchasePrice, ?string $marginMode = null, ?float $marginValue = null): array
    {
        $biz = DB::table('businesses')->where('id', $businessId)->first();
        $tiers = PricingTierService::resolveTiers($biz);
        $rules = [
            'ownerMarginMode' => 'PERCENT',
            'ownerMarginValue' => 5.0,
        ];
        if ($biz && \Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_rules_json') && !empty($biz->pricing_rules_json)) {
            $decoded = json_decode((string) $biz->pricing_rules_json, true);
            if (is_array($decoded)) {
                $rules = array_merge($rules, $decoded);
            }
        }
        if ($marginMode !== null && $marginMode !== '') {
            $rules['ownerMarginMode'] = strtoupper($marginMode);
        }
        if ($marginValue !== null) {
            $rules['ownerMarginValue'] = $marginValue;
        }
        return PricingTierService::suggestedPrices(
            $purchasePrice,
            (string) ($rules['ownerMarginMode'] ?? 'PERCENT'),
            (float) ($rules['ownerMarginValue'] ?? 5.0),
            $tiers
        );
    }

    /**
     * Tier price resolution with the app product editor's exact
     * fallback chain, generalized to the dynamic tier list: each tier
     * takes the typed value first, then the calculator suggestion,
     * then the previous tier's resolved price (the last tier resolves
     * first and the first tier falls back to it). With the seeded
     * order this is the historical chain (retail falls back to MRP,
     * wholesaler to retail, distributor to wholesaler). Typed values
     * come from the form's per-tier inputs; the four legacy price
     * fields are still honoured when per-tier inputs are absent.
     *
     * @param array<string, mixed> $data
     * @return array<string, float> prices keyed by tier id
     */
    private function productFormTierPrices(array $data, float $purchasePrice): array
    {
        $biz = DB::table('businesses')->where('id', (string) ($data['business_id'] ?? ''))->first();
        $tiers = PricingTierService::resolveTiers($biz);

        $typed = [];
        if (isset($data['tier_prices']) && is_array($data['tier_prices'])) {
            foreach ($data['tier_prices'] as $tierId => $value) {
                $typed[strtoupper((string) $tierId)] = (float) $value;
            }
        } else {
            foreach (PricingTierService::LEGACY_PRICE_COLUMNS as $tierId => $column) {
                // The legacy form fields share the column names
                // (mrp_price, distributor_price, ...).
                if (isset($data[$column])) {
                    $typed[$tierId] = (float) $data[$column];
                }
            }
        }

        $suggested = $purchasePrice > 0
            ? $this->computeSuggestedTiersForBusiness(
                (string) $data['business_id'],
                $purchasePrice,
                isset($data['margin_mode']) ? (string) $data['margin_mode'] : null,
                isset($data['margin_value']) && $data['margin_value'] !== null && $data['margin_value'] !== ''
                    ? (float) $data['margin_value']
                    : null
            )
            : [];

        // Whole rupees only: the form shows whole prices, so whole
        // prices are what save (no hidden paisas in any price field).
        return PricingTierService::resolveFormPrices($typed, $suggested, $tiers);
    }

    /**
     * The per-tier Auto/Custom flags (Round 19) for a product form
     * save, encoded for products.tier_price_custom_json. The form
     * submits its silent manual-tier tracking as tier_custom[<id>]
     * hidden inputs (a field the admin typed over is Custom; an
     * untouched one is Auto) - those win when present. When a
     * submission carries no flags (an older form), they are derived
     * by comparing each resolved price with the live suggestion the
     * form itself was showing: a price that differs from the
     * suggestion by more than the rounding tolerance was typed.
     *
     * @param array<string, mixed> $data
     * @param array<string, float> $resolvedPrices
     */
    private function productFormTierCustomJson(array $data, array $resolvedPrices, float $purchasePrice): string
    {
        $biz = DB::table('businesses')->where('id', (string) ($data['business_id'] ?? ''))->first();
        $tiers = PricingTierService::resolveTiers($biz);

        if (isset($data['tier_custom']) && is_array($data['tier_custom'])) {
            $flags = [];
            foreach ($tiers as $tier) {
                $id = (string) $tier['id'];
                $raw = $data['tier_custom'][$id] ?? ($data['tier_custom'][strtolower($id)] ?? null);
                $flags[$id] = $raw !== null && $raw !== '' && $raw !== '0' && $raw !== 0 && $raw !== false;
            }
            return PricingTierService::encodeCustomFlags($flags);
        }

        $suggested = $purchasePrice > 0
            ? $this->computeSuggestedTiersForBusiness(
                (string) ($data['business_id'] ?? ''),
                $purchasePrice,
                isset($data['margin_mode']) ? (string) $data['margin_mode'] : null,
                isset($data['margin_value']) && $data['margin_value'] !== null && $data['margin_value'] !== ''
                    ? (float) $data['margin_value']
                    : null
            )
            : [];
        $flags = [];
        foreach ($tiers as $tier) {
            $id = (string) $tier['id'];
            $price = (float) ($resolvedPrices[$id] ?? 0);
            $flags[$id] = $price > 0
                && abs($price - (float) ($suggested[$id] ?? 0)) > PricingTierService::CUSTOM_TOLERANCE;
        }
        return PricingTierService::encodeCustomFlags($flags);
    }

    /**
     * Expiry handling with app parity: the expiry field only exists when
     * the business tracks expiry. When it does, a date is required; when
     * it does not, the stored value is kept (edit) or defaults to one year
     * out (create), exactly like the app editor's hidden default.
     *
     * @param array<string, mixed> $data
     */
    private function productFormExpiryMs(array $data, ?object $oldProduct): int
    {
        $biz = DB::table('businesses')->where('id', (string) $data['business_id'])->first();
        $trackExpiry = $biz ? (bool) ($biz->track_expiry ?? false) : false;
        $raw = trim((string) ($data['expiry_date'] ?? ''));
        if ($raw === '') {
            if ($trackExpiry) {
                throw ValidationException::withMessages([
                    'expiry_date' => 'Expiry date is required for this business.',
                ]);
            }
            if ($oldProduct && (int) ($oldProduct->expiry_date_millis ?? 0) > 0) {
                return (int) $oldProduct->expiry_date_millis;
            }
            return Carbon::now()->addYear()->endOfDay()->getTimestampMs();
        }
        return Carbon::parse($raw)->endOfDay()->getTimestampMs();
    }

    /**
     * Resolves the product form's vendor picker value to a vendor of the
     * same business. Unknown or foreign ids are dropped, like the app
     * picker which can only select the active business's vendors.
     *
     * @param array<string, mixed> $data
     * @return array{0: string, 1: string} [vendorId, vendorName]
     */
    private function productFormVendor(array $data): array
    {
        $vendorId = trim((string) ($data['vendor_id'] ?? ''));
        if ($vendorId === '') {
            return ['', ''];
        }
        $vendor = DB::table('vendors')
            ->where('id', $vendorId)
            ->where('business_id', (string) $data['business_id'])
            ->where('is_deleted', false)
            ->first();
        if (!$vendor) {
            return ['', ''];
        }
        return [(string) $vendor->id, (string) $vendor->name];
    }

    /**
     * Stock purchase accounting for the product form (create and edit),
     * mirroring the app editor's save path (AppViewModel.saveProduct +
     * HassanAgroRepository.recordVendorStockPurchase):
     * - Only the ADDED quantity (new minus previous stock) is accounted.
     * - A linked vendor with a settlement mode posts the STOCK_PURCHASE
     *   vendor transaction (signed -total). DIRECT_PAYMENT also posts the
     *   matching VENDOR_PAYMENT (+total) so the net balance is unchanged;
     *   VENDOR_ACCOUNT leaves the payable standing.
     * - The Stock Purchase expense is logged only when the form's "Log as
     *   Stock Purchase spend" box is checked; its payment method becomes
     *   "Vendor Account" under vendor-account settlement, and its payee is
     *   the vendor name, as in the app.
     *
     * @param array<string, mixed> $data
     * @return string Extra success-message fragment ('' when nothing posted).
     */
    private function recordProductPurchaseAccounting(
        Request $request,
        array $data,
        object $product,
        int $addedQty,
        string $vendorId,
        string $vendorName,
        ?string $proofPath,
        bool $isRestock
    ): string {
        $unitCost = (float) ($data['purchase_price'] ?? 0);
        $total = round(max(0, $addedQty) * max(0.0, $unitCost), 2);
        if ($addedQty <= 0 || $total <= 0) {
            return '';
        }

        $now = $this->rbac->nowMs();
        $adminId = $this->currentAdminId($request);
        $adminName = $this->currentAdminName($request);
        $actor = $this->audit->actorFromAdminSession($request);
        $businessId = (string) $product->business_id;
        $productName = (string) $product->name;
        $payMethod = trim((string) $request->input('purchase_payment_method', 'Cash')) ?: 'Cash';

        $settlement = strtoupper(trim((string) ($data['vendor_settlement_mode'] ?? '')));
        if ($vendorId === '') {
            $settlement = 'NONE';
        } elseif (!in_array($settlement, ['VENDOR_ACCOUNT', 'DIRECT_PAYMENT', 'NONE'], true)) {
            $settlement = 'VENDOR_ACCOUNT';
        }

        $this->vendorLedger->ensureTablesExist();
        if ($settlement !== 'NONE' && Schema::hasTable('vendor_transactions')) {
            $label = "{$productName} (+{$addedQty})";
            $notes = "{$addedQty} units x " . number_format($unitCost, 0);
            $stockTx = [
                'id' => (string) Str::uuid(),
                'business_id' => $businessId,
                'vendor_id' => $vendorId,
                'vendor_name' => $vendorName,
                'type' => 'STOCK_PURCHASE',
                'amount' => $total,
                'signed_amount' => -$total,
                'payment_method' => $settlement === 'VENDOR_ACCOUNT' ? 'Vendor Account' : $payMethod,
                'reference_id' => (string) $product->id,
                'reference_label' => $label,
                'notes' => $notes,
                'proof_path' => $settlement === 'VENDOR_ACCOUNT' ? $proofPath : null,
                'performed_by_id' => $adminId,
                'performed_by_name' => $adminName,
                'transaction_date_millis' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];
            DB::table('vendor_transactions')->insert($stockTx);
            $this->audit->record($actor, 'CREATE', 'vendor_transaction', $stockTx['id'], $label, $businessId, null, null, $stockTx,
                "Vendor Ledger [{$vendorName}]: STOCK_PURCHASE -" . number_format($total, 0) . " ({$stockTx['payment_method']}) from product form");

            if ($settlement === 'DIRECT_PAYMENT') {
                $payTx = [
                    'id' => (string) Str::uuid(),
                    'business_id' => $businessId,
                    'vendor_id' => $vendorId,
                    'vendor_name' => $vendorName,
                    'type' => 'VENDOR_PAYMENT',
                    'amount' => $total,
                    'signed_amount' => $total,
                    'payment_method' => $payMethod,
                    'reference_id' => (string) $product->id,
                    'reference_label' => "Direct Payment: {$label}",
                    'notes' => 'Paid directly on stock purchase',
                    'proof_path' => $proofPath,
                    'performed_by_id' => $adminId,
                    'performed_by_name' => $adminName,
                    'transaction_date_millis' => $now + 1,
                    'updated_at_ms' => $now + 1,
                    'server_modified_at_ms' => $now + 1,
                    'is_deleted' => false,
                ];
                DB::table('vendor_transactions')->insert($payTx);
                $this->audit->record($actor, 'CREATE', 'vendor_transaction', $payTx['id'], $payTx['reference_label'], $businessId, null, null, $payTx,
                    "Vendor Ledger [{$vendorName}]: VENDOR_PAYMENT +" . number_format($total, 0) . " ({$payMethod}) from product form");
            }
        }

        if (!$request->boolean('record_stock_expense')) {
            return $settlement === 'VENDOR_ACCOUNT'
                ? ' & deducted ' . number_format($total, 0) . " from {$vendorName} balance."
                : '';
        }

        $expenseMethod = $settlement === 'VENDOR_ACCOUNT' ? 'Vendor Account' : $payMethod;
        $stockExpId = (string) Str::uuid();
        $stockExpInsert = [
            'id' => $stockExpId,
            'business_id' => $businessId,
            'title' => "Stock Purchase: {$productName} ({$addedQty} × " . number_format($unitCost, 0) . ')',
            'category' => 'Stock Purchase',
            'amount' => $total,
            'payment_method' => $expenseMethod,
            'payee' => $vendorName,
            'notes' => ($isRestock
                ? "Auto-logged when restocking {$addedQty} units of {$productName} via product edit"
                : "Auto-logged when adding {$addedQty} units of {$productName}")
                . ($settlement === 'VENDOR_ACCOUNT' ? ' (Settled via Vendor Balance)' : ''),
            'performed_by_id' => $adminId,
            'performed_by_name' => $adminName,
            'expense_date_millis' => Carbon::now()->startOfDay()->getTimestampMs(),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        if (Schema::hasColumn('expenses', 'proof_image_path')) {
            $stockExpInsert['proof_image_path'] = $proofPath;
        }
        DB::table('expenses')->insert($stockExpInsert);
        $this->audit->record($actor, 'CREATE', 'expense', $stockExpId, $stockExpInsert['title'], $businessId, null, null, $stockExpInsert);

        return ' & Stock Purchase expense (Rs. ' . number_format($total, 0) . ') logged.';
    }

    /**
     * Quick-add vendor used by the product form's vendor picker (the app
     * picker has the same quick-add). Creates the vendor with a zero
     * opening balance and returns it as JSON so the picker can select it
     * without leaving the form; full vendor details stay editable on the
     * Vendors page.
     */
    public function quickStoreVendor(Request $request)
    {
        $this->vendorLedger->ensureTablesExist();
        $data = $request->validate([
            'business_id' => ['required', 'string', 'max:64'],
            'name' => ['required', 'string', 'max:200'],
        ]);

        $now = $this->vendorLedger->nowMs();
        $id = (string) Str::uuid();
        $adminId = $this->currentAdminId($request);
        $adminName = $this->currentAdminName($request);
        $row = [
            'id' => $id,
            'business_id' => trim((string) $data['business_id']),
            'name' => trim((string) $data['name']),
            'company_name' => '',
            'phone' => '',
            'email' => '',
            'address' => '',
            'opening_balance' => 0,
            'opening_proof_path' => null,
            'notes' => 'Quick-added from the product form',
            'performed_by_id' => $adminId,
            'performed_by_name' => $adminName,
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        DB::table('vendors')->insert($row);
        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'vendor',
            $id,
            $row['name'],
            $row['business_id'],
            null,
            null,
            $row,
            "Created vendor account {$row['name']} (quick add from product form)"
        );

        return response()->json([
            'ok' => true,
            'vendor' => ['id' => $id, 'name' => $row['name'], 'balance' => 0.0],
        ]);
    }

    public function updateBusiness(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'name' => ['required', 'string', 'max:200'],
            'tagline' => ['nullable', 'string', 'max:255'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'string', 'max:200'],
            'address' => ['nullable', 'string', 'max:500'],
            'tax_id' => ['nullable', 'string', 'max:100'],
            'invoice_prefix' => ['nullable', 'string', 'max:16'],
            'theme_key' => ['required', 'string', 'max:32'],
            'business_type' => ['nullable', 'string', 'max:32'],
            'currency_symbol' => ['nullable', 'string', 'max:12'],
            'batch_field_label' => ['nullable', 'string', 'max:64'],
            'pack_size_label' => ['nullable', 'string', 'max:64'],
            'product_categories_csv' => ['nullable', 'string', 'max:1000'],
            'expense_categories_csv' => ['nullable', 'string', 'max:1000'],
            'payment_methods_csv' => ['nullable', 'string', 'max:500'],
            'default_tax_rate' => ['nullable', 'numeric', 'min:0', 'max:100'],
            'invoice_footer' => ['nullable', 'string', 'max:500'],
            'owner_name' => ['nullable', 'string', 'max:150'],
            'owner_email' => ['nullable', 'email', 'max:191'],
            'owner_password' => ['nullable', 'string', 'min:6', 'max:100'],
            'owner_password_confirmation' => ['nullable', 'same:owner_password'],
            'owner_margin_mode' => ['nullable', 'in:PERCENT,FLAT'],
            'owner_margin_value' => ['nullable', 'numeric', 'min:0'],
            'distributor_step' => ['nullable', 'numeric', 'min:0'],
            'wholesaler_step' => ['nullable', 'numeric', 'min:0'],
            'retail_step' => ['nullable', 'numeric', 'min:0'],
            'mrp_step' => ['nullable', 'numeric', 'min:0'],
            'pricing_tiers_json' => ['nullable', 'string', 'max:20000'],
        ]);

        $presets = config('sync.business_presets', []);
        $bType = strtoupper((string) ($data['business_type'] ?? 'GENERAL'));
        $preset = $presets[$bType] ?? $presets['GENERAL'];

        $now = $this->rbac->nowMs();
        $oldBusiness = DB::table('businesses')->where('id', $id)->where('is_deleted', false)->first();
        if (!$oldBusiness) {
            return back()->with('error', 'Business not found.');
        }

        try {
            $this->syncBusinessOwner($id, trim($data['name']), $data);
        } catch (\RuntimeException $e) {
            return back()->withInput()->with('error', $e->getMessage());
        }

        $updateData = [
            'name' => trim($data['name']),
            'tagline' => (string) ($data['tagline'] ?? ''),
            'phone' => (string) ($data['phone'] ?? ''),
            'email' => (string) ($data['email'] ?? ''),
            'address' => (string) ($data['address'] ?? ''),
            'tax_id' => (string) ($data['tax_id'] ?? ''),
            'invoice_prefix' => strtoupper(trim((string) ($data['invoice_prefix'] ?? 'BM'))) ?: 'BM',
            'theme_key' => strtoupper($data['theme_key']),
            'business_type' => $bType,
            'currency_symbol' => trim((string) ($data['currency_symbol'] ?? 'Rs.')) ?: 'Rs.',
            'track_expiry' => $request->boolean('track_expiry'),
            'track_batch' => $request->boolean('track_batch'),
            'batch_field_label' => trim((string) ($data['batch_field_label'] ?: 'Batch No.')),
            'pack_size_label' => trim((string) ($data['pack_size_label'] ?: 'Pack / Size')),
            'product_categories_json' => $this->parseCommaList($data['product_categories_csv'] ?? '', $preset['product_categories'] ?? ['General', 'Other']),
            'expense_categories_json' => $this->parseCommaList($data['expense_categories_csv'] ?? '', $preset['expense_categories'] ?? ['Stock Purchase', 'Rent', 'Utilities', 'Other']),
            'payment_methods_json' => $this->parseCommaList($data['payment_methods_csv'] ?? '', $preset['payment_methods'] ?? ['Cash', 'Bank Transfer']),
            'default_tax_rate' => (float) ($data['default_tax_rate'] ?? 0),
            'invoice_footer' => (string) ($data['invoice_footer'] ?? ''),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        // Dynamic pricing tiers (Round 18): the submitted list
        // replaces the stored one; deletions reassign customers to
        // the first remaining tier and drop the deleted tiers'
        // product prices (see PricingTierService / applyTierDeletions).
        $oldTiers = PricingTierService::resolveTiers($oldBusiness);
        $newTiers = $this->parsePricingTiersInput($data, $oldBusiness);
        if (\Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_rules_json')) {
            $updateData['pricing_rules_json'] = $this->buildPricingRulesJsonWithTiers($data, $newTiers);
        }
        if (\Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_tiers_json')) {
            $updateData['pricing_tiers_json'] = PricingTierService::encodeTierList($newTiers);
        }
        $updateData['pricing_tier_labels_json'] = json_encode(
            PricingTierService::legacyMirrors($newTiers)['labels']
        );
        DB::transaction(function () use ($id, $updateData, $oldTiers, $newTiers, $now) {
            DB::table('businesses')->where('id', $id)->update($updateData);
            $this->applyTierDeletions($id, $oldTiers, $newTiers, $now);
        });
        $newBusiness = DB::table('businesses')->where('id', $id)->first();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'business',
            $id,
            $updateData['name'],
            $id,
            $updateData['name'],
            $oldBusiness,
            $newBusiness
        );

        return redirect()->route('admin.businesses')->with('success', 'Business profile, theme & pricing margins updated and synced.');
    }

    public function verifyBusinessEmail(Request $request, string $id): RedirectResponse
    {
        $this->smtpOtp->ensureTablesExist();
        $business = DB::table('businesses')->where('id', $id)->where('is_deleted', false)->first();
        if (!$business) {
            return redirect()->route('admin.businesses')->with('error', 'Business not found.');
        }

        $owner = $this->findBusinessOwner($business);
        if (!$owner) {
            return redirect()->route('admin.businesses')->with('error', 'No owner account is linked to this business.');
        }

        $this->smtpOtp->markUserEmailVerified((string) $owner->id, (string) $owner->email);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'VERIFY',
            'business',
            $id,
            (string) $business->name,
            $id,
            (string) $business->name,
            ['is_email_verified' => false, 'owner_email' => (string) $owner->email],
            ['is_email_verified' => true, 'owner_email' => (string) $owner->email],
            "Manually verified business email for {$business->name} ({$owner->email})"
        );

        return redirect()->route('admin.businesses')->with(
            'success',
            "Email verified manually for {$business->name} ({$owner->email}). The owner can now sign in from the app."
        );
    }

    public function deleteBusiness(Request $request, string $id): RedirectResponse
    {
        if (DB::table('businesses')->where('is_deleted', false)->count() <= 1) {
            return redirect()->route('admin.businesses')->with('error', 'Cannot delete the only remaining business.');
        }

        $this->smtpOtp->ensureTablesExist();
        $business = DB::table('businesses')->where('id', $id)->first();
        if (!$business) {
            return redirect()->route('admin.businesses')->with('error', 'Business not found.');
        }
        $owner = $this->findBusinessOwner($business);

        $now = $this->rbac->nowMs();
        DB::table('businesses')->where('id', $id)->update([
            'is_deleted' => true,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        // Revoke active mobile tokens for unverified single-business owners without permanently erasing records
        if ($owner && !$this->smtpOtp->isUserEmailVerified($owner) && (string) $owner->id !== 'user-super-admin') {
            $bizIds = json_decode((string) ($owner->business_ids_json ?? '[]'), true) ?: [];
            if (count($bizIds) <= 1) {
                DB::table('app_user_tokens')->where('user_id', $owner->id)->delete();
                DB::table('email_otps')->where('email', strtolower((string) $owner->email))->delete();
            }
        }

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'DELETE',
            'business',
            $id,
            (string) $business->name,
            $id,
            (string) $business->name,
            $business,
            array_merge((array) $business, ['is_deleted' => true]),
            "Moved business '{$business->name}' to Deleted Records"
        );

        return redirect()->route('admin.businesses')->with('success', 'Business moved to Deleted Records and synced. You can restore it anytime from Activity Log & Deleted.');
    }

    // ---------- Products / Inventory ----------

    public function products(Request $request): View
    {
        $this->purchaseImports->ensureTablesExist();
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $search = trim((string) $request->query('q', ''));
        $filter = (string) $request->query('filter', 'all');
        $nowMs = $this->rbac->nowMs();
        $thirtyDaysMs = $nowMs + (30 * 86400 * 1000);

        $query = DB::table('products')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $query->where('business_id', $selectedBizId);
        }
        if ($search !== '') {
            $query->where(function ($q) use ($search) {
                $q->where('name', 'like', "%{$search}%")
                    ->orWhere('brand', 'like', "%{$search}%")
                    ->orWhere('barcode', 'like', "%{$search}%")
                    ->orWhere('batch_number', 'like', "%{$search}%")
                    ->orWhere('performed_by_name', 'like', "%{$search}%");
            });
        }
        if ($filter === 'low') {
            $query->whereColumn('stock_qty', '<=', 'low_stock_threshold');
        } elseif ($filter === 'expired') {
            $query->where('expiry_date_millis', '>', 0)->where('expiry_date_millis', '<', $nowMs);
        } elseif ($filter === 'expiring') {
            $query->where('expiry_date_millis', '>=', $nowMs)->where('expiry_date_millis', '<=', $thirtyDaysMs);
        }

        $products = $query->orderBy('name')->get();

        // Vendors per business (with live balances) for the product form's
        // Supplier / Vendor picker and settlement box, mirroring the app
        // product editor, which lists the active business's vendors.
        $this->vendorLedger->ensureTablesExist();
        $balanceMap = $this->vendorLedger->computeVendorBalanceMap();
        $bizVendors = [];
        $allVendors = DB::table('vendors')
            ->where('is_deleted', false)
            ->orderBy('name')
            ->get(['id', 'business_id', 'name']);
        foreach ($allVendors as $v) {
            $bizVendors[(string) $v->business_id][] = [
                'id' => (string) $v->id,
                'name' => (string) $v->name,
                'balance' => (float) ($balanceMap[(string) $v->id] ?? 0),
            ];
        }

        return view('admin.products', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme',
            'products', 'search', 'filter', 'nowMs', 'thirtyDaysMs', 'bizVendors'
        ));
    }

    public function storeProduct(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'name' => ['required', 'string', 'max:200'],
            'brand' => ['nullable', 'string', 'max:200'],
            'company' => ['nullable', 'string', 'max:200'],
            'policy' => ['nullable', 'string', 'max:255'],
            'category' => ['required', 'string', 'max:64'],
            'pack_size' => ['nullable', 'string', 'max:64'],
            'barcode' => ['nullable', 'string', 'max:128'],
            'batch_number' => ['nullable', 'string', 'max:128'],
            'expiry_date' => ['nullable', 'date'],
            'stock_qty' => ['required', 'integer', 'min:0'],
            'low_stock_threshold' => ['required', 'integer', 'min:0'],
            'purchase_price' => ['nullable', 'numeric', 'min:0'],
            'mrp_price' => ['nullable', 'numeric', 'min:0'],
            'distributor_price' => ['nullable', 'numeric', 'min:0'],
            'wholesaler_price' => ['nullable', 'numeric', 'min:0'],
            'retail_price' => ['nullable', 'numeric', 'min:0'],
            'tier_prices' => ['nullable', 'array'],
            'tier_prices.*' => ['nullable', 'numeric', 'min:0'],
            'tier_custom' => ['nullable', 'array'],
            'tier_custom.*' => ['nullable'],
            'vendor_id' => ['nullable', 'string', 'max:64'],
            'vendor_settlement_mode' => ['nullable', 'string', 'in:NONE,VENDOR_ACCOUNT,DIRECT_PAYMENT'],
            'margin_mode' => ['nullable', 'string', 'in:PERCENT,FLAT'],
            'margin_value' => ['nullable', 'numeric', 'min:0'],
            'purchase_proof' => ['nullable', 'file', 'max:6144'],
            'save_as_draft' => ['nullable', 'boolean'],
        ]);

        $this->purchaseImports->ensureTablesExist();
        $now = $this->rbac->nowMs();
        $expiryMs = $this->productFormExpiryMs($data, null);
        $purchasePrice = round((float) ($data['purchase_price'] ?? 0));
        $tiers = $this->productFormTierPrices($data, $purchasePrice);
        $mrpPrice = (float) ($tiers['MRP'] ?? 0);
        $distPrice = (float) ($tiers['DISTRIBUTOR'] ?? 0);
        $whlsPrice = (float) ($tiers['WHOLESALER'] ?? 0);
        $retailPrice = (float) ($tiers['RETAIL'] ?? 0);
        [$vendorId, $vendorName] = $this->productFormVendor($data);

        // No Company field anymore: the supplier vendor IS the company.
        // The brand/company columns stay in storage (sync carries them)
        // but the form no longer writes them; new products store ''.
        // Unsaved-work auto-draft: the form posts save_as_draft when it
        // is closed with meaningful input. A draft posts NO accounting.
        $saveAsDraft = $request->boolean('save_as_draft');

        $stockQty = (int) $data['stock_qty'];
        $productName = trim($data['name']);
        $adminId = $this->currentAdminId($request);
        $adminName = $this->currentAdminName($request);

        $productId = (string) Str::uuid();
        $productInsert = [
            'id' => $productId,
            'business_id' => $data['business_id'],
            'name' => $productName,
            'brand' => '',
            'company' => '',
            'policy' => (string) ($data['policy'] ?? ''),
            'category' => $data['category'],
            'pack_size' => (string) ($data['pack_size'] ?? ''),
            'barcode' => (string) ($data['barcode'] ?? ''),
            'batch_number' => (string) ($data['batch_number'] ?? ''),
            'expiry_date_millis' => $expiryMs,
            'stock_qty' => $stockQty,
            'low_stock_threshold' => (int) $data['low_stock_threshold'],
            'purchase_price' => $purchasePrice,
            'mrp_price' => $mrpPrice,
            'distributor_price' => $distPrice,
            'wholesaler_price' => $whlsPrice,
            'retail_price' => $retailPrice,
            'performed_by_id' => $adminId,
            'performed_by_name' => $adminName,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        if (Schema::hasColumn('products', 'vendor_id')) {
            $productInsert['vendor_id'] = $vendorId;
            $productInsert['vendor_name'] = $vendorName;
        }
        if (Schema::hasColumn('products', 'tier_prices_json')) {
            // Dynamic tier price map (Round 18); the four legacy
            // columns above mirror it for the legacy tier ids.
            $productInsert['tier_prices_json'] = json_encode($tiers);
        }
        if (Schema::hasColumn('products', 'tier_price_custom_json')) {
            // Per-tier Auto/Custom flags (Round 19): which of the
            // prices above the admin typed (Custom) and which the
            // calculator produced (Auto). Auto prices are resolved
            // live at read time from then on.
            $productInsert['tier_price_custom_json'] = $this->productFormTierCustomJson($data, $tiers, $purchasePrice);
        }
        if ($saveAsDraft && Schema::hasColumn('products', 'is_draft')) {
            $productInsert['is_draft'] = true;
        }
        DB::table('products')->insert($productInsert);

        $actor = $this->audit->actorFromAdminSession($request);
        $this->audit->record(
            $actor,
            'CREATE',
            'product',
            $productId,
            $productName,
            $data['business_id'],
            null,
            null,
            $productInsert,
            "Added product '{$productName}' (Stock: {$stockQty}, Retail: " . number_format($retailPrice, 0) . ')'
        );

        $savedProduct = DB::table('products')->where('id', $productId)->first();
        if ($saveAsDraft) {
            // A draft is not a purchase: no expense, no vendor movement.
            return redirect()->route('admin.products')
                ->with('success', 'Product saved as a Draft. Open it any time to complete it.');
        }
        $proofPath = $this->storeProofUpload($request, 'purchase_proof');
        $loggedExpenseMsg = $this->recordProductPurchaseAccounting(
            $request,
            $data,
            $savedProduct,
            $stockQty,
            $vendorId,
            $vendorName,
            $proofPath,
            false
        );

        return redirect()->route('admin.products')->with('success', 'Product added and queued for sync' . $loggedExpenseMsg);
    }

    public function updateProduct(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'name' => ['required', 'string', 'max:200'],
            'brand' => ['nullable', 'string', 'max:200'],
            'company' => ['nullable', 'string', 'max:200'],
            'policy' => ['nullable', 'string', 'max:255'],
            'category' => ['required', 'string', 'max:64'],
            'pack_size' => ['nullable', 'string', 'max:64'],
            'barcode' => ['nullable', 'string', 'max:128'],
            'batch_number' => ['nullable', 'string', 'max:128'],
            'expiry_date' => ['nullable', 'date'],
            'stock_qty' => ['required', 'integer', 'min:0'],
            'low_stock_threshold' => ['required', 'integer', 'min:0'],
            'purchase_price' => ['nullable', 'numeric', 'min:0'],
            'mrp_price' => ['nullable', 'numeric', 'min:0'],
            'distributor_price' => ['nullable', 'numeric', 'min:0'],
            'wholesaler_price' => ['nullable', 'numeric', 'min:0'],
            'retail_price' => ['nullable', 'numeric', 'min:0'],
            'tier_prices' => ['nullable', 'array'],
            'tier_prices.*' => ['nullable', 'numeric', 'min:0'],
            'tier_custom' => ['nullable', 'array'],
            'tier_custom.*' => ['nullable'],
            'vendor_id' => ['nullable', 'string', 'max:64'],
            'vendor_settlement_mode' => ['nullable', 'string', 'in:NONE,VENDOR_ACCOUNT,DIRECT_PAYMENT'],
            'margin_mode' => ['nullable', 'string', 'in:PERCENT,FLAT'],
            'margin_value' => ['nullable', 'numeric', 'min:0'],
            'purchase_proof' => ['nullable', 'file', 'max:6144'],
            'save_as_draft' => ['nullable', 'boolean'],
        ]);

        $this->purchaseImports->ensureTablesExist();
        $oldProduct = DB::table('products')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        $expiryMs = $this->productFormExpiryMs($data, $oldProduct);
        $purchasePrice = round((float) ($data['purchase_price'] ?? 0));
        $tiers = $this->productFormTierPrices($data, $purchasePrice);
        [$vendorId, $vendorName] = $this->productFormVendor($data);

        // No Company field anymore (see storeProduct): the stored
        // brand/company values are preserved untouched on edit; the
        // form neither shows nor writes them.
        $saveAsDraft = $request->boolean('save_as_draft');

        $prodUpdate = [
            'business_id' => $data['business_id'],
            'name' => trim($data['name']),
            'brand' => (string) ($oldProduct->brand ?? ''),
            'company' => (string) ($oldProduct->company ?? ''),
            'policy' => (string) ($data['policy'] ?? ''),
            'category' => $data['category'],
            'pack_size' => (string) ($data['pack_size'] ?? ''),
            'barcode' => (string) ($data['barcode'] ?? ''),
            'batch_number' => (string) ($data['batch_number'] ?? ''),
            'expiry_date_millis' => $expiryMs,
            'stock_qty' => (int) $data['stock_qty'],
            'low_stock_threshold' => (int) $data['low_stock_threshold'],
            'purchase_price' => $purchasePrice,
            'mrp_price' => (float) ($tiers['MRP'] ?? 0),
            'distributor_price' => (float) ($tiers['DISTRIBUTOR'] ?? 0),
            'wholesaler_price' => (float) ($tiers['WHOLESALER'] ?? 0),
            'retail_price' => (float) ($tiers['RETAIL'] ?? 0),
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        if (Schema::hasColumn('products', 'vendor_id')) {
            $prodUpdate['vendor_id'] = $vendorId;
            $prodUpdate['vendor_name'] = $vendorName;
        }
        if (Schema::hasColumn('products', 'tier_prices_json')) {
            $prodUpdate['tier_prices_json'] = json_encode($tiers);
        }
        if (Schema::hasColumn('products', 'tier_price_custom_json')) {
            // Per-tier Auto/Custom flags (Round 19), same as store.
            $prodUpdate['tier_price_custom_json'] = $this->productFormTierCustomJson($data, $tiers, $purchasePrice);
        }
        DB::table('products')->where('id', $id)->update($prodUpdate);
        $newProduct = DB::table('products')->where('id', $id)->first();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'product',
            $id,
            $prodUpdate['name'],
            $data['business_id'],
            null,
            $oldProduct,
            $newProduct
        );

        $wasDraft = $oldProduct && !empty($oldProduct->is_draft);
        if ($wasDraft && $saveAsDraft) {
            // The form was closed without Save on a draft: the values
            // above are persisted and it STAYS a draft. Nothing posts.
            return redirect()->route('admin.products')
                ->with('success', 'Draft saved. It stays a Draft until you open it and complete it.');
        }

        // Saving a DRAFT product through this form completes it. An
        // IMPORT draft completes through its pending line: the shared
        // approval path activates the product and posts the Stock
        // Purchase expense + vendor payable exactly once. A MANUAL draft
        // (unsaved form work, no import line) is simply activated here
        // and then runs the normal accounting below on its FULL form
        // quantity, exactly like a fresh product add.
        $completingManualDraft = false;
        if ($wasDraft) {
            $hasPendingLine = DB::table('purchase_import_items')
                ->where('product_id', $id)
                ->where('is_deleted', false)
                ->where('status', 'PENDING')
                ->exists();
            if ($hasPendingLine) {
                $finalize = $this->purchaseImports->finalizeDraftProduct(
                    $id,
                    $this->audit->actorFromAdminSession($request)
                );
                if (($finalize['ok'] ?? false) === true) {
                    return redirect()->route('admin.products')
                        ->with('success', 'Product completed and activated. ' . (string) ($finalize['message'] ?? ''));
                }
                return redirect()->route('admin.products')
                    ->with('error', 'Product saved, but completing the import line failed: ' . (string) ($finalize['message'] ?? 'unknown error'));
            }
            $finalize = $this->purchaseImports->finalizeDraftProduct(
                $id,
                $this->audit->actorFromAdminSession($request)
            );
            if (($finalize['ok'] ?? false) !== true) {
                return redirect()->route('admin.products')
                    ->with('error', 'Product saved, but activating the draft failed: ' . (string) ($finalize['message'] ?? 'unknown error'));
            }
            $completingManualDraft = true;
        }

        // Manual purchase accounting for the ADDED quantity only, exactly
        // like the app editor (import-line completions skip this: the
        // approval path above already posted their money, exactly once).
        $addedQty = $completingManualDraft
            ? (int) $data['stock_qty']
            : ($oldProduct
                ? max(0, (int) $data['stock_qty'] - (int) $oldProduct->stock_qty)
                : (int) $data['stock_qty']);
        $proofPath = $this->storeProofUpload($request, 'purchase_proof');
        $accountingMsg = $this->recordProductPurchaseAccounting(
            $request,
            $data,
            $newProduct,
            $addedQty,
            $vendorId,
            $vendorName,
            $proofPath,
            true
        );

        return redirect()->route('admin.products')->with('success', 'Product updated and synced.' . $accountingMsg);
    }

    public function adjustStock(Request $request, string $id): RedirectResponse
    {
        $request->validate([
            'delta' => ['required', 'integer'],
            'unit_cost' => ['nullable', 'numeric', 'min:0'],
            'purchase_payment_method' => ['nullable', 'string', 'max:64'],
        ]);
        $product = DB::table('products')->where('id', $id)->first();
        if (!$product) {
            return back()->with('error', 'Product not found.');
        }

        $delta = (int) $request->input('delta');
        $newQty = max(0, (int) $product->stock_qty + $delta);
        $now = $this->rbac->nowMs();
        $adminId = $this->currentAdminId($request);
        $adminName = $this->currentAdminName($request);

        $unitCost = $request->filled('unit_cost')
            ? (float) $request->input('unit_cost')
            : (float) ($product->purchase_price ?? 0);

        $updatePayload = [
            'stock_qty' => $newQty,
            'performed_by_id' => $adminId,
            'performed_by_name' => $adminName,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        if ($delta > 0 && $request->filled('unit_cost') && $unitCost > 0) {
            $updatePayload['purchase_price'] = $unitCost;
        }

        DB::table('products')->where('id', $id)->update($updatePayload);
        $updatedProduct = DB::table('products')->where('id', $id)->first();
        $actor = $this->audit->actorFromAdminSession($request);
        $deltaLabel = $delta >= 0 ? "+{$delta}" : (string) $delta;
        $this->audit->record(
            $actor,
            'STOCK_ADJUST',
            'product',
            $id,
            (string) $product->name,
            (string) $product->business_id,
            null,
            $product,
            $updatedProduct,
            "Adjusted stock for '{$product->name}' ({$deltaLabel}): {$product->stock_qty} -> {$newQty}"
        );

        $extraMsg = '';
        if ($delta > 0 && $request->boolean('record_stock_expense') && $unitCost > 0) {
            $totalCost = $delta * $unitCost;
            $payMethod = trim((string) $request->input('purchase_payment_method', 'Cash')) ?: 'Cash';
            $restockExpId = (string) Str::uuid();
            $restockExpInsert = [
                'id' => $restockExpId,
                'business_id' => (string) $product->business_id,
                'title' => "Stock Restock: {$product->name} (+{$delta} × " . number_format($unitCost, 0) . ')',
                'category' => 'Stock Purchase',
                'amount' => $totalCost,
                'payment_method' => $payMethod,
                'payee' => (string) ($product->vendor_name ?? ''),
                'notes' => "Restocked +{$delta} units via Admin Panel",
                'performed_by_id' => $adminId,
                'performed_by_name' => $adminName,
                'expense_date_millis' => Carbon::now()->startOfDay()->getTimestampMs(),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];
            DB::table('expenses')->insert($restockExpInsert);
            $this->audit->record($actor, 'CREATE', 'expense', $restockExpId, $restockExpInsert['title'], (string) $product->business_id, null, null, $restockExpInsert);
            $extraMsg = ' & Stock Purchase spend (Rs. ' . number_format($totalCost, 0) . ') logged.';
        }

        return back()->with('success', "Stock for {$product->name} updated to {$newQty}{$extraMsg}");
    }

    public function deleteProduct(Request $request, string $id): RedirectResponse
    {
        $oldProduct = DB::table('products')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        DB::table('products')->where('id', $id)->update([
            'is_deleted' => true,
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        if ($oldProduct) {
            // Deleting a DRAFT product from the list also voids its pending
            // import line(s). A pending line never posted anything, so no
            // stock, expense or balance changes follow from this.
            if (!empty($oldProduct->is_draft)) {
                $this->purchaseImports->voidPendingItemsForProduct(
                    $id,
                    $this->audit->actorFromAdminSession($request)
                );
            }
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'DELETE',
                'product',
                $id,
                (string) $oldProduct->name,
                (string) $oldProduct->business_id,
                null,
                $oldProduct,
                array_merge((array) $oldProduct, ['is_deleted' => true]),
                "Deleted product '{$oldProduct->name}' (Stock: {$oldProduct->stock_qty}, Retail: " . number_format((float) $oldProduct->retail_price, 0) . ')'
            );
        }

        return redirect()->route('admin.products')->with('success', 'Product moved to Deleted Records and synced. You can restore it anytime from Activity Log & Deleted.');
    }

    // ---------- POS Sales & Invoices ----------

    public function invoices(Request $request): View
    {
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $status = strtoupper((string) $request->query('status', 'ALL'));
        $search = trim((string) $request->query('q', ''));

        $query = DB::table('invoices')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $query->where('business_id', $selectedBizId);
        }
        if (in_array($status, ['PAID', 'PARTIAL', 'CREDIT'], true)) {
            $query->where('payment_status', $status)->where('is_returned', false);
        } elseif ($status === 'RETURNED') {
            $query->where('is_returned', true);
        }
        if ($search !== '') {
            $query->where(function ($q) use ($search) {
                $q->where('invoice_number', 'like', "%{$search}%")
                    ->orWhere('customer_name', 'like', "%{$search}%")
                    ->orWhere('customer_phone', 'like', "%{$search}%")
                    ->orWhere('performed_by_name', 'like', "%{$search}%");
            });
        }

        $invoices = $query->orderByDesc('created_at_ms')->limit(200)->get();

        return view('admin.invoices', compact('businesses', 'bizMap', 'selectedBizId', 'activeTheme', 'invoices', 'status', 'search'));
    }

    public function showInvoice(Request $request, string $id): View|RedirectResponse
    {
        $invoice = DB::table('invoices')->where('id', $id)->where('is_deleted', false)->first();
        if (!$invoice) {
            return redirect()->route('admin.invoices')->with('error', 'Invoice not found.');
        }

        $businesses = $this->activeBusinesses();
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $business = DB::table('businesses')->where('id', $invoice->business_id)->first();
        $items = DB::table('invoice_items')->where('invoice_id', $id)->get();

        return view('admin.invoice_show', compact('businesses', 'selectedBizId', 'activeTheme', 'invoice', 'business', 'items'));
    }

    public function collectCredit(Request $request, string $id): RedirectResponse
    {
        $request->validate(['amount' => ['required', 'numeric', 'min:0.01']]);
        $invoice = DB::table('invoices')->where('id', $id)->first();
        if (!$invoice || $invoice->is_returned) {
            return back()->with('error', 'Invoice cannot receive payment.');
        }

        $collect = (float) $request->input('amount');
        $newPaid = min((float) $invoice->grand_total, (float) $invoice->amount_paid + $collect);
        $newBalance = max(0.0, (float) $invoice->grand_total - $newPaid);
        $newStatus = $newBalance <= 0.01 ? 'PAID' : 'PARTIAL';
        $now = $this->rbac->nowMs();

        DB::table('invoices')->where('id', $id)->update([
            'amount_paid' => $newPaid,
            'balance_due' => $newBalance,
            'payment_status' => $newStatus,
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        $updatedInvoice = DB::table('invoices')->where('id', $id)->first();
        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'PAYMENT',
            'invoice',
            $id,
            (string) ($invoice->invoice_number ?: $id),
            (string) $invoice->business_id,
            null,
            $invoice,
            $updatedInvoice,
            "Collected +" . number_format($collect, 0) . " on {$invoice->invoice_number} (Status: {$newStatus}, Due: " . number_format($newBalance, 0) . ')'
        );

        return back()->with('success', 'Payment recorded and synced.');
    }

    public function returnInvoice(Request $request, string $id): RedirectResponse
    {
        $invoice = DB::table('invoices')->where('id', $id)->first();
        if (!$invoice || $invoice->is_returned) {
            return back()->with('error', 'Invoice already returned or not found.');
        }

        $now = $this->rbac->nowMs();
        $adminId = $this->currentAdminId($request);
        $adminName = $this->currentAdminName($request);

        DB::transaction(function () use ($id, $now, $adminId, $adminName) {
            $items = DB::table('invoice_items')->where('invoice_id', $id)->get();
            foreach ($items as $item) {
                if (!empty($item->product_id)) {
                    $prod = DB::table('products')->where('id', $item->product_id)->first();
                    if ($prod) {
                        DB::table('products')->where('id', $prod->id)->update([
                            'stock_qty' => (int) $prod->stock_qty + (int) $item->quantity,
                            'performed_by_id' => $adminId,
                            'performed_by_name' => $adminName,
                            'updated_at_ms' => $now,
                            'server_modified_at_ms' => $now,
                        ]);
                    }
                }
            }

            DB::table('invoices')->where('id', $id)->update([
                'is_returned' => true,
                'balance_due' => 0,
                'performed_by_id' => $adminId,
                'performed_by_name' => $adminName,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
        });

        $returnedInvoice = DB::table('invoices')->where('id', $id)->first();
        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'RETURN',
            'invoice',
            $id,
            (string) ($invoice->invoice_number ?: $id),
            (string) $invoice->business_id,
            null,
            $invoice,
            $returnedInvoice,
            "Returned sale {$invoice->invoice_number} (Customer: {$invoice->customer_name}, Total: " . number_format((float) $invoice->grand_total, 0) . ')'
        );

        return back()->with('success', 'Sale returned, stock restored, and synced.');
    }

    // ---------- Customers & Credit (Udhaar) Directory ----------

    public function customers(Request $request): View
    {
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $search = trim((string) $request->query('q', ''));

        if (!Schema::hasTable('customers')) {
            $customers = collect();
            $totalOutstanding = 0.0;
            $totalBilled = 0.0;
            $customersWithDue = 0;
            return view('admin.customers', compact(
                'businesses', 'bizMap', 'selectedBizId', 'activeTheme',
                'customers', 'search', 'totalOutstanding', 'totalBilled', 'customersWithDue'
            ));
        }

        $query = DB::table('customers')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $query->where('business_id', $selectedBizId);
        }
        if ($search !== '') {
            $query->where(function ($q) use ($search) {
                $q->where('name', 'like', "%{$search}%")
                    ->orWhere('phone', 'like', "%{$search}%")
                    ->orWhere('address', 'like', "%{$search}%");
            });
        }

        $rawCustomers = $query->orderBy('name')->get();
        $invQuery = DB::table('invoices')->where('is_deleted', false)->where('is_returned', false);
        if ($selectedBizId !== '') {
            $invQuery->where('business_id', $selectedBizId);
        }
        $invoices = $invQuery->get();

        $customers = $rawCustomers->map(function ($c) use ($invoices) {
            $matched = $invoices->filter(function ($inv) use ($c) {
                if ((string) $inv->business_id !== (string) $c->business_id) {
                    return false;
                }
                if (!empty($inv->customer_id) && $inv->customer_id === $c->id) {
                    return true;
                }
                if (!empty($c->phone) && !empty($inv->customer_phone) && trim($inv->customer_phone) === trim($c->phone)) {
                    return true;
                }
                return strtolower(trim((string) $inv->customer_name)) === strtolower(trim((string) $c->name));
            });
            $c->total_billed = (float) $matched->sum('grand_total');
            $c->invoice_due = (float) $matched->sum('balance_due');
            $c->outstanding_balance = (float) $c->opening_balance + $c->invoice_due;
            return $c;
        });

        $totalOutstanding = (float) $customers->sum('outstanding_balance');
        $totalBilled = (float) $customers->sum('total_billed');
        $customersWithDue = $customers->filter(fn ($c) => $c->outstanding_balance > 0.01)->count();

        return view('admin.customers', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme',
            'customers', 'search', 'totalOutstanding', 'totalBilled', 'customersWithDue'
        ));
    }

    public function storeCustomer(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'name' => ['required', 'string', 'max:200'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'email', 'max:200'],
            'address' => ['nullable', 'string', 'max:500'],
            'pricing_tier' => ['nullable', 'string', 'max:32'],
            'credit_limit' => ['nullable', 'numeric', 'min:0'],
            'opening_balance' => ['nullable', 'numeric', 'min:0'],
            'notes' => ['nullable', 'string', 'max:500'],
        ]);

        $now = $this->rbac->nowMs();
        $custId = (string) Str::uuid();
        $custInsert = [
            'id' => $custId,
            'business_id' => $data['business_id'],
            'name' => trim($data['name']),
            'phone' => trim((string) ($data['phone'] ?? '')),
            'email' => trim((string) ($data['email'] ?? '')),
            'address' => trim((string) ($data['address'] ?? '')),
            // Dynamic tiers (Round 18): the stored value must be a
            // tier of the customer's business; anything else resolves
            // to the business's first tier.
            'pricing_tier' => PricingTierService::resolveTierId(
                PricingTierService::resolveTiers(DB::table('businesses')->where('id', $data['business_id'])->first()),
                (string) ($data['pricing_tier'] ?? '')
            ),
            'credit_limit' => (float) ($data['credit_limit'] ?? 0),
            'opening_balance' => (float) ($data['opening_balance'] ?? 0),
            'notes' => trim((string) ($data['notes'] ?? '')),
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        DB::table('customers')->insert($custInsert);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'customer',
            $custId,
            $custInsert['name'],
            $data['business_id'],
            null,
            null,
            $custInsert
        );

        return redirect()->route('admin.customers')->with('success', 'Customer added and synced.');
    }

    public function updateCustomer(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'name' => ['required', 'string', 'max:200'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'email', 'max:200'],
            'address' => ['nullable', 'string', 'max:500'],
            'pricing_tier' => ['nullable', 'string', 'max:32'],
            'credit_limit' => ['nullable', 'numeric', 'min:0'],
            'opening_balance' => ['nullable', 'numeric', 'min:0'],
            'notes' => ['nullable', 'string', 'max:500'],
        ]);

        $oldCustomer = DB::table('customers')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        $custUpdate = [
            'business_id' => $data['business_id'],
            'name' => trim($data['name']),
            'phone' => trim((string) ($data['phone'] ?? '')),
            'email' => trim((string) ($data['email'] ?? '')),
            'address' => trim((string) ($data['address'] ?? '')),
            'pricing_tier' => PricingTierService::resolveTierId(
                PricingTierService::resolveTiers(DB::table('businesses')->where('id', $data['business_id'])->first()),
                (string) ($data['pricing_tier'] ?? '')
            ),
            'credit_limit' => (float) ($data['credit_limit'] ?? 0),
            'opening_balance' => (float) ($data['opening_balance'] ?? 0),
            'notes' => trim((string) ($data['notes'] ?? '')),
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        DB::table('customers')->where('id', $id)->update($custUpdate);
        $newCustomer = DB::table('customers')->where('id', $id)->first();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'customer',
            $id,
            $custUpdate['name'],
            $data['business_id'],
            null,
            $oldCustomer,
            $newCustomer
        );

        return redirect()->route('admin.customers')->with('success', 'Customer updated and synced.');
    }

    public function deleteCustomer(Request $request, string $id): RedirectResponse
    {
        $oldCustomer = DB::table('customers')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        DB::table('customers')->where('id', $id)->update([
            'is_deleted' => true,
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        if ($oldCustomer) {
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'DELETE',
                'customer',
                $id,
                (string) $oldCustomer->name,
                (string) $oldCustomer->business_id,
                null,
                $oldCustomer,
                array_merge((array) $oldCustomer, ['is_deleted' => true]),
                "Deleted customer '{$oldCustomer->name}' (" . ($oldCustomer->phone ?: 'No phone') . ')'
            );
        }

        return redirect()->route('admin.customers')->with('success', 'Customer moved to Deleted Records and synced. You can restore it anytime from Activity Log & Deleted.');
    }

    // ---------- Expenses ----------

    public function expenses(Request $request): View
    {
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $month = (string) $request->query('month', '');

        $query = DB::table('expenses')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $query->where('business_id', $selectedBizId);
        }
        if ($month !== '' && preg_match('/^\d{4}-\d{2}$/', $month)) {
            $startMs = Carbon::createFromFormat('Y-m', $month)->startOfMonth()->getTimestampMs();
            $endMs = Carbon::createFromFormat('Y-m', $month)->endOfMonth()->getTimestampMs();
            $query->whereBetween('expense_date_millis', [$startMs, $endMs]);
        }

        $expenses = $query->orderByDesc('expense_date_millis')->limit(250)->get();
        $totalAmount = (float) $expenses->sum('amount');

        return view('admin.expenses', compact('businesses', 'bizMap', 'selectedBizId', 'activeTheme', 'expenses', 'month', 'totalAmount'));
    }

    public function storeExpense(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'title' => ['required', 'string', 'max:200'],
            'category' => ['required', 'string', 'max:64'],
            'amount' => ['required', 'numeric', 'min:0.01'],
            'payment_method' => ['required', 'string', 'max:64'],
            'payee' => ['nullable', 'string', 'max:200'],
            'notes' => ['nullable', 'string', 'max:500'],
            'expense_date' => ['required', 'date'],
        ]);

        $now = $this->rbac->nowMs();
        $dateMs = Carbon::parse($data['expense_date'])->startOfDay()->getTimestampMs();
        $expId = (string) Str::uuid();
        $expInsert = [
            'id' => $expId,
            'business_id' => $data['business_id'],
            'title' => trim($data['title']),
            'category' => $data['category'],
            'amount' => (float) $data['amount'],
            'payment_method' => $data['payment_method'],
            'payee' => (string) ($data['payee'] ?? ''),
            'notes' => (string) ($data['notes'] ?? ''),
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'expense_date_millis' => $dateMs,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];
        DB::table('expenses')->insert($expInsert);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'expense',
            $expId,
            $expInsert['title'],
            $data['business_id'],
            null,
            null,
            $expInsert,
            "Added expense '{$expInsert['title']}' (" . number_format($expInsert['amount'], 0) . ", {$expInsert['category']})"
        );

        return redirect()->route('admin.expenses')->with('success', 'Expense recorded and synced.');
    }

    public function updateExpense(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'title' => ['required', 'string', 'max:200'],
            'category' => ['required', 'string', 'max:64'],
            'amount' => ['required', 'numeric', 'min:0.01'],
            'payment_method' => ['required', 'string', 'max:64'],
            'payee' => ['nullable', 'string', 'max:200'],
            'notes' => ['nullable', 'string', 'max:500'],
            'expense_date' => ['required', 'date'],
        ]);

        $oldExpense = DB::table('expenses')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        $dateMs = Carbon::parse($data['expense_date'])->startOfDay()->getTimestampMs();
        $expUpdate = [
            'business_id' => $data['business_id'],
            'title' => trim($data['title']),
            'category' => $data['category'],
            'amount' => (float) $data['amount'],
            'payment_method' => $data['payment_method'],
            'payee' => (string) ($data['payee'] ?? ''),
            'notes' => (string) ($data['notes'] ?? ''),
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'expense_date_millis' => $dateMs,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];
        DB::table('expenses')->where('id', $id)->update($expUpdate);
        $newExpense = DB::table('expenses')->where('id', $id)->first();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'expense',
            $id,
            $expUpdate['title'],
            $data['business_id'],
            null,
            $oldExpense,
            $newExpense
        );

        return redirect()->route('admin.expenses')->with('success', 'Expense updated and synced.');
    }

    public function deleteExpense(Request $request, string $id): RedirectResponse
    {
        $oldExpense = DB::table('expenses')->where('id', $id)->first();
        $now = $this->rbac->nowMs();
        DB::table('expenses')->where('id', $id)->update([
            'is_deleted' => true,
            'performed_by_id' => $this->currentAdminId($request),
            'performed_by_name' => $this->currentAdminName($request),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        if ($oldExpense) {
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'DELETE',
                'expense',
                $id,
                (string) $oldExpense->title,
                (string) $oldExpense->business_id,
                null,
                $oldExpense,
                array_merge((array) $oldExpense, ['is_deleted' => true]),
                "Deleted expense '{$oldExpense->title}' (" . number_format((float) $oldExpense->amount, 0) . ", {$oldExpense->category})"
            );
        }

        return redirect()->route('admin.expenses')->with('success', 'Expense moved to Deleted Records and synced. You can restore it anytime from Activity Log & Deleted.');
    }

    // ---------- Roles & Permissions (RBAC) ----------

    public function roles(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $permissionsCatalog = config('sync.permissions', []);

        $hasBizCol = Schema::hasColumn('roles', 'business_id');
        $rolesQuery = DB::table('roles')->orderByDesc('is_system')->orderBy('name');
        if ($hasBizCol && $selectedBizId !== '') {
            $rolesQuery->where(function ($q) use ($selectedBizId) {
                $q->whereNull('business_id')
                    ->orWhere('business_id', '')
                    ->orWhere('business_id', $selectedBizId);
            });
        }

        $roles = $rolesQuery->get()->map(function ($r) use ($bizMap, $hasBizCol) {
            $r->permissions = json_decode((string) $r->permissions_json, true) ?: [];
            $r->user_count = DB::table('app_users')->where('role_id', $r->id)->count();
            $r->business_id_val = $hasBizCol ? (string) ($r->business_id ?? '') : '';
            $r->business_label = $r->business_id_val !== '' ? ($bizMap[$r->business_id_val]->name ?? 'Custom Business') : 'Global / Shared';
            return $r;
        });

        return view('admin.roles', compact('businesses', 'bizMap', 'selectedBizId', 'activeTheme', 'roles', 'permissionsCatalog'));
    }

    public function storeRole(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'name' => ['required', 'string', 'max:100'],
            'description' => ['nullable', 'string', 'max:255'],
            'permissions' => ['nullable', 'array'],
        ]);

        $validKeys = array_keys(config('sync.permissions', []));
        $chosen = array_values(array_intersect($validKeys, $data['permissions'] ?? []));
        if (empty($chosen)) {
            $chosen = ['view_dashboard'];
        }

        if (DB::table('roles')->where('name', trim($data['name']))->exists()) {
            return back()->with('error', 'A role with this name already exists.');
        }

        $now = $this->rbac->nowMs();
        $roleId = (string) Str::uuid();
        $roleInsert = [
            'id' => $roleId,
            'name' => trim($data['name']),
            'description' => (string) ($data['description'] ?? ''),
            'permissions_json' => json_encode($chosen),
            'is_system' => false,
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
        ];
        DB::table('roles')->insert($roleInsert);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'role',
            $roleId,
            $roleInsert['name'],
            null,
            null,
            null,
            $roleInsert
        );

        return redirect()->route('admin.roles')->with('success', 'Role created! Assign it to any staff/admin user.');
    }

    public function updateRole(Request $request, string $id): RedirectResponse
    {
        $role = DB::table('roles')->where('id', $id)->first();
        if (!$role) {
            return back()->with('error', 'Role not found.');
        }
        if ($role->is_system) {
            return back()->with('error', 'Super Admin system role always retains all permissions.');
        }

        $data = $request->validate([
            'name' => ['required', 'string', 'max:100'],
            'description' => ['nullable', 'string', 'max:255'],
            'permissions' => ['nullable', 'array'],
        ]);

        $validKeys = array_keys(config('sync.permissions', []));
        $chosen = array_values(array_intersect($validKeys, $data['permissions'] ?? []));
        if (empty($chosen)) {
            $chosen = ['view_dashboard'];
        }

        $roleUpdate = [
            'name' => trim($data['name']),
            'description' => (string) ($data['description'] ?? ''),
            'permissions_json' => json_encode($chosen),
            'updated_at_ms' => $this->rbac->nowMs(),
        ];
        DB::table('roles')->where('id', $id)->update($roleUpdate);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'role',
            $id,
            $roleUpdate['name'],
            null,
            null,
            $role,
            array_merge((array) $role, $roleUpdate)
        );

        return redirect()->route('admin.roles')->with('success', 'Role permissions updated. Phones will apply them on next sync.');
    }

    public function deleteRole(Request $request, string $id): RedirectResponse
    {
        $role = DB::table('roles')->where('id', $id)->first();
        if (!$role || $role->is_system) {
            return back()->with('error', 'Cannot delete system role.');
        }
        if (DB::table('app_users')->where('role_id', $id)->exists()) {
            return back()->with('error', 'Reassign users away from this role before deleting it.');
        }

        DB::table('roles')->where('id', $id)->delete();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'DELETE',
            'role',
            $id,
            (string) $role->name,
            null,
            null,
            $role,
            null,
            "Deleted role '{$role->name}'"
        );

        return redirect()->route('admin.roles')->with('success', 'Role deleted.');
    }

    // ---------- Staff / Multi-Admin Users ----------

    public function users(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $this->smtpOtp->ensureTablesExist();
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);

        $hasBizCol = Schema::hasColumn('roles', 'business_id');
        $rolesQuery = DB::table('roles')->orderByDesc('is_system')->orderBy('name');
        if ($hasBizCol && $selectedBizId !== '') {
            $rolesQuery->where(function ($q) use ($selectedBizId) {
                $q->whereNull('business_id')->orWhere('business_id', '')->orWhere('business_id', $selectedBizId);
            });
        }
        $roles = $rolesQuery->get();
        $allRolesMap = DB::table('roles')->get()->keyBy('id');

        $tokenCounts = DB::table('app_user_tokens')
            ->selectRaw('user_id, COUNT(*) as cnt')
            ->groupBy('user_id')
            ->pluck('cnt', 'user_id');

        // Build map of owner_user_id -> owned business IDs
        $ownerBizMap = [];
        foreach ($businesses as $b) {
            if (!empty($b->owner_user_id)) {
                $ownerBizMap[(string) $b->owner_user_id][] = (string) $b->id;
            }
        }

        $allUsers = DB::table('app_users')->orderBy('created_at_ms')->get()->map(function ($u) use ($allRolesMap, $tokenCounts, $ownerBizMap, $bizMap) {
            $role = $allRolesMap[$u->role_id] ?? null;
            $rolePerms = $role ? (json_decode((string) $role->permissions_json, true) ?: []) : [];
            $u->role_name = $role->name ?? 'Unknown';
            $u->business_ids = array_values(array_unique(array_map('strval', json_decode((string) $u->business_ids_json, true) ?: ['*'])));
            $u->active_sessions = (int) ($tokenCounts[$u->id] ?? 0);
            $u->owned_business_ids = $ownerBizMap[(string) $u->id] ?? [];
            $u->is_owner = !empty($u->owned_business_ids)
                || $u->role_id === 'role-business-owner'
                || in_array('manage_team', $rolePerms, true);
            $u->is_email_verified = $this->smtpOtp->isUserEmailVerified($u);
            $u->business_names = in_array('*', $u->business_ids, true)
                ? ['All Businesses']
                : array_values(array_map(fn ($id) => $bizMap[$id]->name ?? $id, $u->business_ids));
            return $u;
        });

        // Business-scoped filtering: when a specific business is selected, show ONLY its owners & staff!
        $users = $selectedBizId !== ''
            ? $allUsers->filter(function ($u) use ($selectedBizId) {
                if (in_array($selectedBizId, $u->business_ids, true)) {
                    return true;
                }
                if (in_array($selectedBizId, $u->owned_business_ids, true)) {
                    return true;
                }
                return false;
            })->values()
            : $allUsers->values();

        return view('admin.users', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme', 'roles', 'users'
        ));
    }

    public function verifyUserEmail(Request $request, string $id): RedirectResponse
    {
        $this->smtpOtp->ensureTablesExist();
        $user = DB::table('app_users')->where('id', $id)->first();
        if (!$user) {
            return redirect()->route('admin.users')->with('error', 'User account not found.');
        }

        $this->smtpOtp->markUserEmailVerified((string) $user->id, (string) $user->email);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'VERIFY',
            'user',
            $id,
            "{$user->name} ({$user->email})",
            null,
            null,
            ['is_email_verified' => false],
            ['is_email_verified' => true],
            "Manually verified user email for {$user->name} ({$user->email})"
        );

        return redirect()->route('admin.users')->with(
            'success',
            "Email verified manually for {$user->name} ({$user->email}). They can now sign in."
        );
    }

    public function storeUser(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'name' => ['required', 'string', 'max:150'],
            'email' => ['required', 'email', 'max:191'],
            'password' => ['required', 'string', 'min:6', 'max:100'],
            'role_id' => ['required', 'string'],
            'all_businesses' => ['nullable', 'boolean'],
            'business_ids' => ['nullable', 'array'],
        ]);

        $email = strtolower(trim($data['email']));
        if (DB::table('app_users')->where('email', $email)->exists()) {
            return back()->with('error', 'An admin/staff account with this email already exists.');
        }

        $bizIds = $request->boolean('all_businesses') || empty($data['business_ids'])
            ? ['*']
            : array_values(array_unique(array_map('strval', $data['business_ids'])));

        $now = $this->rbac->nowMs();
        $userId = (string) Str::uuid();
        $userInsert = [
            'id' => $userId,
            'name' => trim($data['name']),
            'email' => $email,
            'password_hash' => Hash::make($data['password']),
            'role_id' => $data['role_id'],
            'business_ids_json' => json_encode($bizIds),
            'is_active' => true,
            'last_login_ms' => 0,
            'created_at_ms' => $now,
            'updated_at_ms' => $now,
        ];
        DB::table('app_users')->insert($userInsert);

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'CREATE',
            'user',
            $userId,
            "{$userInsert['name']} ({$email})",
            count($bizIds) === 1 && $bizIds[0] !== '*' ? $bizIds[0] : null,
            null,
            null,
            $userInsert,
            "Created staff/admin account {$userInsert['name']} ({$email})"
        );

        return redirect()->route('admin.users')->with('success', 'Admin/staff account created. They can now sign in on the Android app.');
    }

    public function updateUser(Request $request, string $id): RedirectResponse
    {
        $user = DB::table('app_users')->where('id', $id)->first();
        if (!$user) {
            return back()->with('error', 'User not found.');
        }

        $data = $request->validate([
            'name' => ['required', 'string', 'max:150'],
            'email' => ['required', 'email', 'max:191'],
            'password' => ['nullable', 'string', 'min:6', 'max:100'],
            'role_id' => ['required', 'string'],
            'all_businesses' => ['nullable', 'boolean'],
            'business_ids' => ['nullable', 'array'],
        ]);

        $email = strtolower(trim($data['email']));
        if (DB::table('app_users')->where('email', $email)->where('id', '!=', $id)->exists()) {
            return back()->with('error', 'Another user already uses this email.');
        }

        $bizIds = $request->boolean('all_businesses') || empty($data['business_ids'])
            ? ['*']
            : array_values(array_unique(array_map('strval', $data['business_ids'])));

        $update = [
            'name' => trim($data['name']),
            'email' => $email,
            'role_id' => $data['role_id'],
            'business_ids_json' => json_encode($bizIds),
            'updated_at_ms' => $this->rbac->nowMs(),
        ];
        if (!empty($data['password'])) {
            $update['password_hash'] = Hash::make($data['password']);
        }

        DB::table('app_users')->where('id', $id)->update($update);
        $updatedUser = DB::table('app_users')->where('id', $id)->first();

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'UPDATE',
            'user',
            $id,
            "{$update['name']} ({$email})",
            count($bizIds) === 1 && $bizIds[0] !== '*' ? $bizIds[0] : null,
            null,
            $user,
            $updatedUser
        );

        return redirect()->route('admin.users')->with('success', 'User updated.');
    }

    public function toggleUser(Request $request, string $id): RedirectResponse
    {
        if ($id === 'user-super-admin') {
            return back()->with('error', 'Cannot deactivate the primary Super Admin.');
        }
        $user = DB::table('app_users')->where('id', $id)->first();
        if (!$user) {
            return back()->with('error', 'User not found.');
        }

        $newActive = !$user->is_active;
        DB::table('app_users')->where('id', $id)->update([
            'is_active' => $newActive,
            'updated_at_ms' => $this->rbac->nowMs(),
        ]);
        if (!$newActive) {
            DB::table('app_user_tokens')->where('user_id', $id)->delete();
        }

        $this->audit->record(
            $this->audit->actorFromAdminSession($request),
            'TOGGLE',
            'user',
            $id,
            "{$user->name} ({$user->email})",
            null,
            null,
            $user,
            array_merge((array) $user, ['is_active' => $newActive]),
            $newActive ? "Reactivated user {$user->name} ({$user->email})" : "Deactivated user {$user->name} ({$user->email}) and revoked sessions"
        );

        return back()->with('success', $newActive ? 'User reactivated.' : 'User deactivated and mobile sessions revoked.');
    }

    public function revokeUserTokens(Request $request, string $id): RedirectResponse
    {
        $user = DB::table('app_users')->where('id', $id)->first();
        DB::table('app_user_tokens')->where('user_id', $id)->delete();

        if ($user) {
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'REVOKE',
                'user',
                $id,
                "{$user->name} ({$user->email})",
                null,
                null,
                null,
                null,
                "Revoked all active mobile sessions for {$user->name} ({$user->email})"
            );
        }

        return back()->with('success', 'All mobile app sessions signed out for this user.');
    }

    public function deleteUser(Request $request, string $id): RedirectResponse
    {
        if ($id === 'user-super-admin') {
            return back()->with('error', 'Cannot delete the primary Super Admin.');
        }
        $user = DB::table('app_users')->where('id', $id)->first();
        DB::table('app_user_tokens')->where('user_id', $id)->delete();
        DB::table('app_users')->where('id', $id)->delete();

        if ($user) {
            $this->audit->record(
                $this->audit->actorFromAdminSession($request),
                'DELETE',
                'user',
                $id,
                "{$user->name} ({$user->email})",
                null,
                null,
                $user,
                null,
                "Deleted user account {$user->name} ({$user->email})"
            );
        }

        return redirect()->route('admin.users')->with('success', 'User deleted.');
    }

    // ---------- Monthly Reports ----------

    public function reports(Request $request): View
    {
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);
        $month = (string) $request->query('month', Carbon::now()->format('Y-m'));
        if (!preg_match('/^\d{4}-\d{2}$/', $month)) {
            $month = Carbon::now()->format('Y-m');
        }

        $startMs = Carbon::createFromFormat('Y-m', $month)->startOfMonth()->getTimestampMs();
        $endMs = Carbon::createFromFormat('Y-m', $month)->endOfMonth()->getTimestampMs();

        $pl = $this->pl->summarize($selectedBizId, $startMs, $endMs);
        $invoices = $pl['invoices'];
        $expenses = $pl['expenses'];

        $salesTotal = $pl['totalSales'];
        $taxTotal = $pl['taxTotal'];
        $discountTotal = $pl['discountTotal'];
        $cashCollected = $pl['totalCollected'];
        $creditOutstanding = $pl['totalCreditDue'];
        $expensesTotal = $pl['operatingExpenses'];
        $netProfit = $pl['netProfit'];

        $expensesByCategory = $pl['expensesByCategory'];
        $salesByPayment = $invoices->groupBy('payment_method')->map(fn ($g) => (float) $g->sum('grand_total'))->sortDesc();
        $salesByTier = $invoices->groupBy('pricing_tier')->map(fn ($g) => (float) $g->sum('grand_total'))->sortDesc();
        if ($selectedBizId !== '') {
            // Dynamic tiers (Round 18): show tier names, not raw ids.
            $tierList = PricingTierService::resolveTiers($bizMap[$selectedBizId] ?? null);
            $salesByTier = $salesByTier->mapWithKeys(
                fn ($amt, $tierId) => [PricingTierService::tierName($tierList, (string) $tierId) => $amt]
            );
        }
        $salesByAdmin = $invoices->groupBy(fn ($i) => $i->performed_by_name ?: 'Unassigned')
            ->map(fn ($g) => (float) $g->sum('grand_total'))->sortDesc();

        return view('admin.reports', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme', 'month', 'pl',
            'invoices', 'expenses', 'salesTotal', 'taxTotal', 'discountTotal',
            'cashCollected', 'creditOutstanding', 'expensesTotal', 'netProfit',
            'expensesByCategory', 'salesByPayment', 'salesByTier', 'salesByAdmin'
        ));
    }

    // ---------- Settings / Sync Status ----------

    public function updateAdminAccount(Request $request): RedirectResponse
    {
        $adminId = $this->currentAdminId($request);
        $user = DB::table('app_users')->where('id', $adminId)->first();
        if (!$user) {
            return back()->with('error', 'Admin account was not found. Please sign out and sign in again.');
        }

        $data = $request->validate([
            'email' => ['required', 'email', 'max:191'],
            'password' => ['nullable', 'string', 'min:6', 'max:100', 'confirmed'],
        ]);
        $email = strtolower(trim($data['email']));
        if (DB::table('app_users')->where('email', $email)->where('id', '!=', $adminId)->exists()) {
            return back()->withInput()->with('error', 'Another account already uses this email.');
        }

        $update = ['email' => $email, 'updated_at_ms' => $this->rbac->nowMs()];
        if (!empty($data['password'])) {
            $update['password_hash'] = Hash::make($data['password']);
            DB::table('app_user_tokens')->where('user_id', $adminId)->delete();
        }
        DB::table('app_users')->where('id', $adminId)->update($update);
        $request->session()->put('bm_admin_email', $email);

        return redirect()->route('admin.settings')->with('success', 'Admin email/password updated successfully.');
    }

    public function settings(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $businesses = $this->activeBusinesses();
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);

        $stats = [
            'businesses' => DB::table('businesses')->where('is_deleted', false)->count(),
            'products' => DB::table('products')->where('is_deleted', false)->count(),
            'invoices' => DB::table('invoices')->where('is_deleted', false)->count(),
            'expenses' => DB::table('expenses')->where('is_deleted', false)->count(),
            'users' => DB::table('app_users')->where('is_active', true)->count(),
            'roles' => DB::table('roles')->count(),
        ];

        $lastSyncMs = max(
            (int) DB::table('businesses')->max('server_modified_at_ms'),
            (int) DB::table('products')->max('server_modified_at_ms'),
            (int) DB::table('invoices')->max('server_modified_at_ms'),
            (int) DB::table('expenses')->max('server_modified_at_ms'),
        );

        $apiBaseUrl = rtrim(url('/'), '/') . '/';
        $apiToken = (string) config('sync.api_token', '');
        $currentAdmin = DB::table('app_users')->where('id', $this->currentAdminId($request))->first();
        $adminEmail = (string) ($currentAdmin->email ?? $request->session()->get('bm_admin_email', config('sync.admin_email', '')));
        $adminName = (string) ($currentAdmin->name ?? $this->currentAdminName($request));
        $smtpSettings = $this->smtpOtp->getSettings();
        $enforceAppAttestation = $this->appAuth->isEnforcementEnabled();
        $authorizedApps = $this->appAuth->listApps();

        return view('admin.settings', compact(
            'businesses', 'selectedBizId', 'activeTheme', 'stats', 'lastSyncMs',
            'apiBaseUrl', 'apiToken', 'adminEmail', 'adminName', 'smtpSettings',
            'enforceAppAttestation', 'authorizedApps'
        ));
    }

    public function updateAppSecurityToggle(Request $request): RedirectResponse
    {
        $enabled = $request->boolean('enforce_app_attestation');
        if ($enabled) {
            $activeCount = $this->appAuth->listApps()->where('is_active', true)->count();
            if ($activeCount === 0) {
                return back()->with('error', 'Add and activate at least one Android package before enabling Strict App Verification.');
            }
        }

        $this->appAuth->setEnforcementEnabled($enabled);
        $statusText = $enabled
            ? 'Strict App Verification is now ACTIVE. Only signed APKs with a registered package name and secret key can connect.'
            : 'Strict App Verification is now OFF (Setup Mode).';

        return redirect()->route('admin.settings')->with('success', $statusText);
    }

    public function storeAuthorizedApp(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'app_name' => ['required', 'string', 'max:120'],
            'package_name' => ['required', 'string', 'max:191', 'regex:/^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$/'],
            'cert_sha256' => ['nullable', 'string', 'max:128'],
        ], [
            'package_name.regex' => 'Enter a valid Android package name such as com.company.appname.',
        ]);

        try {
            $app = $this->appAuth->createApp(
                $data['app_name'],
                $data['package_name'],
                $data['cert_sha256'] ?? null
            );
            return redirect()->route('admin.settings')->with(
                'success',
                "Package {$app->package_name} registered with a fresh 64-character App Secret Key. Copy it into your Android build secrets before compiling."
            );
        } catch (\RuntimeException $e) {
            return back()->withInput()->with('error', $e->getMessage());
        }
    }

    public function rotateAuthorizedAppKey(string $id): RedirectResponse
    {
        $app = $this->appAuth->rotateKey($id);
        if (!$app) {
            return back()->with('error', 'Authorized app not found.');
        }

        return redirect()->route('admin.settings')->with(
            'success',
            "Generated a new App Secret Key for {$app->package_name}. Rebuild your APK with the new APP_CLIENT_SECRET."
        );
    }

    public function toggleAuthorizedApp(string $id): RedirectResponse
    {
        $app = $this->appAuth->toggleApp($id);
        if (!$app) {
            return back()->with('error', 'Authorized app not found.');
        }

        $label = $app->is_active ? 'enabled' : 'disabled';
        return redirect()->route('admin.settings')->with('success', "Package {$app->package_name} is now {$label}.");
    }

    public function updateAuthorizedAppCert(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'cert_sha256' => ['nullable', 'string', 'max:128'],
        ]);

        try {
            $app = $this->appAuth->updateCertLock($id, $data['cert_sha256'] ?? null);
            if (!$app) {
                return back()->with('error', 'Authorized app not found.');
            }
            $msg = !empty($app->cert_sha256)
                ? "Signing certificate SHA-256 locked for {$app->package_name}. Repackaged clones with a different keystore will be blocked."
                : "Signing certificate lock cleared for {$app->package_name}.";
            return redirect()->route('admin.settings')->with('success', $msg);
        } catch (\RuntimeException $e) {
            return back()->with('error', $e->getMessage());
        }
    }

    public function deleteAuthorizedApp(string $id): RedirectResponse
    {
        if (!$this->appAuth->deleteApp($id)) {
            return back()->with('error', 'Authorized app not found.');
        }

        return redirect()->route('admin.settings')->with('success', 'Authorized package removed.');
    }

    public function updateSmtpSettings(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'smtp_host' => ['nullable', 'string', 'max:191'],
            'smtp_port' => ['nullable', 'integer', 'min:1', 'max:65535'],
            'smtp_encryption' => ['nullable', 'in:tls,ssl,none'],
            'smtp_username' => ['nullable', 'string', 'max:191'],
            'smtp_password' => ['nullable', 'string', 'max:255'],
            'smtp_from_address' => ['nullable', 'email', 'max:191'],
            'smtp_from_name' => ['nullable', 'string', 'max:120'],
        ]);

        $otpEnabled = $request->boolean('otp_verification_enabled');
        $existing = $this->smtpOtp->getSettings();
        $resolvedHost = trim((string) ($data['smtp_host'] ?? ''));
        $resolvedFrom = trim((string) ($data['smtp_from_address'] ?? '')) ?: trim((string) ($data['smtp_username'] ?? ''));

        if ($otpEnabled && ($resolvedHost === '' || $resolvedFrom === '')) {
            return back()->withInput()->with('error', 'To enable Email OTP Verification, please provide at least the SMTP Host and From Email (or SMTP Username).');
        }

        $data['otp_verification_enabled'] = $otpEnabled;
        if (empty($data['smtp_password']) && !empty($existing['smtp_password'])) {
            $data['smtp_password'] = $existing['smtp_password'];
        }

        $this->smtpOtp->saveSettings($data);

        $statusLabel = $otpEnabled ? 'enabled' : 'disabled';
        return redirect()->route('admin.settings')->with('success', "SMTP settings saved. Registration Email OTP verification is now {$statusLabel}.");
    }

    public function sendTestSmtpEmail(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'test_email' => ['required', 'email', 'max:191'],
        ]);

        try {
            $this->smtpOtp->sendTestEmail(strtolower(trim($data['test_email'])));
            return redirect()->route('admin.settings')->with('success', "Test OTP email sent to {$data['test_email']}.");
        } catch (\Throwable $e) {
            return redirect()->route('admin.settings')->with('error', 'SMTP test failed: ' . $e->getMessage());
        }
    }

    // ---------- CSV Exports ----------

    public function exportProductsCsv(Request $request): StreamedResponse
    {
        $selectedBizId = $this->selectedBusinessId($request);
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->pluck('name', 'id');
        $rows = DB::table('products')->where('is_deleted', false)
            ->when($selectedBizId !== '', fn ($q) => $q->where('business_id', $selectedBizId))
            ->orderBy('name')->get();

        // Dynamic tiers (Round 18): with one business selected, the
        // price columns are that business's tiers by name; across
        // businesses the four legacy columns remain the common set.
        $selectedTiers = $selectedBizId !== ''
            ? PricingTierService::resolveTiers($businesses->firstWhere('id', $selectedBizId))
            : [];
        $selectedBiz = $selectedBizId !== '' ? $businesses->firstWhere('id', $selectedBizId) : null;

        return response()->streamDownload(function () use ($rows, $bizMap, $selectedTiers, $selectedBiz) {
            $out = fopen('php://output', 'w');
            $priceHeaders = $selectedTiers !== []
                ? array_map(static fn ($t) => (string) $t['name'], $selectedTiers)
                : ['MRP', 'Distributor', 'Wholesaler', 'Retail'];
            fputcsv($out, array_merge(
                ['Business', 'Product', 'Brand', 'Category', 'Pack Size', 'Barcode', 'Batch', 'Expiry Date', 'Stock Qty', 'Low Alert', 'Cost'],
                $priceHeaders,
                ['Updated By']
            ));
            foreach ($rows as $p) {
                $exp = $p->expiry_date_millis > 0 ? Carbon::createFromTimestampMs($p->expiry_date_millis)->format('Y-m-d') : '';
                if ($selectedTiers !== []) {
                    // Round 19: exported prices are the RESOLVED ones,
                    // the same values the products list shows.
                    $map = PricingTierService::resolvedPriceMap($p, $selectedBiz);
                    $prices = array_map(static fn ($t) => $map[(string) $t['id']] ?? 0, $selectedTiers);
                } else {
                    $prices = [$p->mrp_price, $p->distributor_price, $p->wholesaler_price, $p->retail_price];
                }
                fputcsv($out, array_merge(
                    [
                        $bizMap[$p->business_id] ?? '',
                        $p->name, $p->brand, $p->category, $p->pack_size, $p->barcode, $p->batch_number,
                        $exp, $p->stock_qty, $p->low_stock_threshold, $p->purchase_price,
                    ],
                    $prices,
                    [$p->performed_by_name ?? '']
                ));
            }
            fclose($out);
        }, 'business-manager-inventory-' . date('Y-m-d') . '.csv', ['Content-Type' => 'text/csv']);
    }

    public function exportInvoicesCsv(Request $request): StreamedResponse
    {
        $selectedBizId = $this->selectedBusinessId($request);
        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->pluck('name', 'id');
        $bizTiers = $businesses->mapWithKeys(
            fn ($b) => [(string) $b->id => PricingTierService::resolveTiers($b)]
        );
        $rows = DB::table('invoices')->where('is_deleted', false)
            ->when($selectedBizId !== '', fn ($q) => $q->where('business_id', $selectedBizId))
            ->orderByDesc('created_at_ms')->get();

        return response()->streamDownload(function () use ($rows, $bizMap, $bizTiers) {
            $out = fopen('php://output', 'w');
            fputcsv($out, ['Business', 'Invoice #', 'Date', 'Customer', 'Phone', 'Tier', 'Subtotal', 'Discount', 'Tax', 'Grand Total', 'Paid', 'Balance Due', 'Payment Method', 'Status', 'Returned', 'Performed By']);
            foreach ($rows as $i) {
                $dt = $i->created_at_ms > 0 ? Carbon::createFromTimestampMs($i->created_at_ms)->format('Y-m-d H:i') : '';
                fputcsv($out, [
                    $bizMap[$i->business_id] ?? '',
                    $i->invoice_number, $dt, $i->customer_name, $i->customer_phone,
                    PricingTierService::tierName($bizTiers[(string) $i->business_id] ?? [], (string) ($i->pricing_tier ?? '')),
                    $i->subtotal, $i->discount_amount, $i->tax_amount, $i->grand_total,
                    $i->amount_paid, $i->balance_due, $i->payment_method, $i->payment_status,
                    $i->is_returned ? 'YES' : 'NO', $i->performed_by_name ?? '',
                ]);
            }
            fclose($out);
        }, 'business-manager-invoices-' . date('Y-m-d') . '.csv', ['Content-Type' => 'text/csv']);
    }

    public function exportExpensesCsv(Request $request): StreamedResponse
    {
        $selectedBizId = $this->selectedBusinessId($request);
        $bizMap = $this->activeBusinesses()->pluck('name', 'id');
        $rows = DB::table('expenses')->where('is_deleted', false)
            ->when($selectedBizId !== '', fn ($q) => $q->where('business_id', $selectedBizId))
            ->orderByDesc('expense_date_millis')->get();

        return response()->streamDownload(function () use ($rows, $bizMap) {
            $out = fopen('php://output', 'w');
            fputcsv($out, ['Business', 'Date', 'Title', 'Category', 'Amount', 'Payment Method', 'Payee', 'Notes', 'Performed By']);
            foreach ($rows as $e) {
                $dt = $e->expense_date_millis > 0 ? Carbon::createFromTimestampMs($e->expense_date_millis)->format('Y-m-d') : '';
                fputcsv($out, [
                    $bizMap[$e->business_id] ?? '',
                    $dt, $e->title, $e->category, $e->amount, $e->payment_method, $e->payee, $e->notes,
                    $e->performed_by_name ?? '',
                ]);
            }
            fclose($out);
        }, 'business-manager-expenses-' . date('Y-m-d') . '.csv', ['Content-Type' => 'text/csv']);
    }

    // ---------- Activity Log & Deleted Records (Soft-Delete Recovery Module) ----------

    public function auditLogs(Request $request): View
    {
        $this->rbac->ensureSeeded();
        $this->audit->ensureTablesExist();

        $businesses = $this->activeBusinesses();
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);

        $tab = strtolower((string) $request->query('tab', 'logs'));
        if (!in_array($tab, ['logs', 'deleted'], true)) {
            $tab = 'logs';
        }

        $actionFilter = strtoupper(trim((string) $request->query('action', 'ALL')));
        $entityFilter = strtolower(trim((string) $request->query('entity_type', 'all')));
        $sourceFilter = strtoupper(trim((string) $request->query('source', 'ALL')));
        $search = trim((string) $request->query('q', ''));
        $dateFrom = trim((string) $request->query('date_from', ''));
        $dateTo = trim((string) $request->query('date_to', ''));

        $baseQuery = DB::table('audit_logs');
        if ($selectedBizId !== '') {
            $baseQuery->where('business_id', $selectedBizId);
        }

        $totalLoggedCount = (clone $baseQuery)->count();
        $editsCount = (clone $baseQuery)->where('action', 'UPDATE')->count();
        $deletionsCount = (clone $baseQuery)->where('action', 'DELETE')->count();
        $activeActorsCount = (clone $baseQuery)->where('actor_name', '!=', '')->distinct('actor_email')->count('actor_email');

        $logsQuery = clone $baseQuery;
        if ($actionFilter !== '' && $actionFilter !== 'ALL') {
            $logsQuery->where('action', $actionFilter);
        }
        if ($entityFilter !== '' && $entityFilter !== 'all') {
            $logsQuery->where('entity_type', $entityFilter);
        }
        if ($sourceFilter !== '' && $sourceFilter !== 'ALL') {
            $logsQuery->where('source', $sourceFilter);
        }
        if ($search !== '') {
            $logsQuery->where(function ($q) use ($search) {
                $q->where('actor_name', 'like', "%{$search}%")
                    ->orWhere('actor_email', 'like', "%{$search}%")
                    ->orWhere('actor_role', 'like', "%{$search}%")
                    ->orWhere('entity_label', 'like', "%{$search}%")
                    ->orWhere('business_name', 'like', "%{$search}%")
                    ->orWhere('summary', 'like', "%{$search}%");
            });
        }
        if ($dateFrom !== '' && preg_match('/^\d{4}-\d{2}-\d{2}$/', $dateFrom)) {
            $logsQuery->where('created_at_ms', '>=', Carbon::parse($dateFrom)->startOfDay()->getTimestampMs());
        }
        if ($dateTo !== '' && preg_match('/^\d{4}-\d{2}-\d{2}$/', $dateTo)) {
            $logsQuery->where('created_at_ms', '<=', Carbon::parse($dateTo)->endOfDay()->getTimestampMs());
        }

        $logs = $logsQuery->orderByDesc('created_at_ms')->orderByDesc('id')->paginate(50)->withQueryString();

        $softDeletedMap = $this->audit->getSoftDeletedLookupMap();
        $allDeletedForBadge = $this->audit->getDeletedRecords($selectedBizId !== '' ? $selectedBizId : null, 'all', '');
        $recoverableDeletedCount = $allDeletedForBadge->count();

        $deletedRecords = $tab === 'deleted'
            ? $this->audit->getDeletedRecords(
                $selectedBizId !== '' ? $selectedBizId : null,
                $entityFilter !== '' ? $entityFilter : 'all',
                $search
            )
            : $allDeletedForBadge;

        return view('admin.audit_logs', compact(
            'businesses', 'selectedBizId', 'activeTheme',
            'tab', 'actionFilter', 'entityFilter', 'sourceFilter', 'search', 'dateFrom', 'dateTo',
            'totalLoggedCount', 'editsCount', 'deletionsCount', 'activeActorsCount', 'recoverableDeletedCount',
            'logs', 'deletedRecords', 'softDeletedMap'
        ));
    }

    public function restoreDeletedRecord(Request $request, string $entityType, string $id): RedirectResponse
    {
        $actor = $this->audit->actorFromAdminSession($request);
        $result = $this->audit->restoreRecord($entityType, $id, $actor);

        if (!$result['ok']) {
            return back()->with('error', $result['message']);
        }

        return back()->with('success', $result['message']);
    }

    public function exportAuditLogsCsv(Request $request): StreamedResponse
    {
        $this->audit->ensureTablesExist();
        $selectedBizId = $this->selectedBusinessId($request);
        $actionFilter = strtoupper(trim((string) $request->query('action', 'ALL')));
        $entityFilter = strtolower(trim((string) $request->query('entity_type', 'all')));
        $sourceFilter = strtoupper(trim((string) $request->query('source', 'ALL')));
        $search = trim((string) $request->query('q', ''));
        $dateFrom = trim((string) $request->query('date_from', ''));
        $dateTo = trim((string) $request->query('date_to', ''));

        $query = DB::table('audit_logs');
        if ($selectedBizId !== '') {
            $query->where('business_id', $selectedBizId);
        }
        if ($actionFilter !== '' && $actionFilter !== 'ALL') {
            $query->where('action', $actionFilter);
        }
        if ($entityFilter !== '' && $entityFilter !== 'all') {
            $query->where('entity_type', $entityFilter);
        }
        if ($sourceFilter !== '' && $sourceFilter !== 'ALL') {
            $query->where('source', $sourceFilter);
        }
        if ($search !== '') {
            $query->where(function ($q) use ($search) {
                $q->where('actor_name', 'like', "%{$search}%")
                    ->orWhere('actor_email', 'like', "%{$search}%")
                    ->orWhere('actor_role', 'like', "%{$search}%")
                    ->orWhere('entity_label', 'like', "%{$search}%")
                    ->orWhere('business_name', 'like', "%{$search}%")
                    ->orWhere('summary', 'like', "%{$search}%");
            });
        }
        if ($dateFrom !== '' && preg_match('/^\d{4}-\d{2}-\d{2}$/', $dateFrom)) {
            $query->where('created_at_ms', '>=', Carbon::parse($dateFrom)->startOfDay()->getTimestampMs());
        }
        if ($dateTo !== '' && preg_match('/^\d{4}-\d{2}-\d{2}$/', $dateTo)) {
            $query->where('created_at_ms', '<=', Carbon::parse($dateTo)->endOfDay()->getTimestampMs());
        }

        $rows = $query->orderByDesc('created_at_ms')->limit(5000)->get();

        return response()->streamDownload(function () use ($rows) {
            $out = fopen('php://output', 'w');
            fputcsv($out, [
                'Date & Time', 'Business', 'Action', 'Module', 'Record Name',
                'User Name', 'User Email', 'Role', 'Source', 'Device ID', 'IP Address', 'Summary', 'Changed Fields',
            ]);
            foreach ($rows as $row) {
                $dt = $row->created_at_ms > 0
                    ? Carbon::createFromTimestampMs((int) $row->created_at_ms)->format('Y-m-d H:i:s')
                    : '';
                $changesText = '';
                if (!empty($row->changes_json)) {
                    $decoded = json_decode((string) $row->changes_json, true);
                    if (is_array($decoded)) {
                        $parts = [];
                        foreach ($decoded as $ch) {
                            $parts[] = ($ch['label'] ?? $ch['field'] ?? '') . ': ' . ($ch['old'] ?? '') . ' -> ' . ($ch['new'] ?? '');
                        }
                        $changesText = implode(' | ', $parts);
                    }
                }
                fputcsv($out, [
                    $dt,
                    $row->business_name,
                    $row->action,
                    strtoupper((string) $row->entity_type),
                    $row->entity_label,
                    $row->actor_name,
                    $row->actor_email,
                    $row->actor_role,
                    $row->source,
                    $row->device_id,
                    $row->ip_address,
                    $row->summary,
                    $changesText,
                ]);
            }
            fclose($out);
        }, 'business-manager-audit-log-' . date('Y-m-d') . '.csv', ['Content-Type' => 'text/csv']);
    }

    // ---------- Vendors, Vendor Balances & Supplier Stock Returns ----------

    private function storeProofUpload(Request $request, string $fieldName): ?string
    {
        if (!$request->hasFile($fieldName)) {
            return null;
        }
        $file = $request->file($fieldName);
        if (!$file || !$file->isValid()) {
            return null;
        }
        $ext = strtolower((string) $file->getClientOriginalExtension());
        if (!in_array($ext, ['jpg', 'jpeg', 'png', 'webp', 'pdf'], true)) {
            $ext = 'jpg';
        }
        $dir = public_path('uploads/proofs');
        if (!is_dir($dir)) {
            @mkdir($dir, 0775, true);
        }
        $filename = 'proof_' . date('Ymd_His') . '_' . Str::random(8) . '.' . $ext;
        $file->move($dir, $filename);
        return '/uploads/proofs/' . $filename;
    }

    public function vendors(Request $request): View
    {
        $this->vendorLedger->ensureTablesExist();
        $this->audit->ensureTablesExist();

        $businesses = $this->activeBusinesses();
        $bizMap = $businesses->keyBy('id');
        $selectedBizId = $this->selectedBusinessId($request);
        $activeTheme = $this->activeTheme($request, $businesses);

        $tab = strtolower(trim((string) $request->query('tab', 'vendors')));
        if (!in_array($tab, ['vendors', 'returns'], true)) {
            $tab = 'vendors';
        }
        $search = trim((string) $request->query('q', ''));
        $returnStatus = strtoupper(trim((string) $request->query('status', 'ALL')));

        $vendorQuery = DB::table('vendors')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $vendorQuery->where('business_id', $selectedBizId);
        }
        if ($search !== '' && $tab === 'vendors') {
            $vendorQuery->where(function ($q) use ($search) {
                $q->where('name', 'like', "%{$search}%")
                    ->orWhere('company_name', 'like', "%{$search}%")
                    ->orWhere('phone', 'like', "%{$search}%");
            });
        }
        $vendors = $vendorQuery->orderBy('name')->get();

        $balanceMap = $this->vendorLedger->computeVendorBalanceMap($selectedBizId !== '' ? $selectedBizId : null);
        $pendingMap = $this->vendorLedger->computePendingReturnMap($selectedBizId !== '' ? $selectedBizId : null);

        $totalAdvance = 0.0;
        $totalPayable = 0.0;
        foreach ($vendors as $v) {
            $bal = (float) ($balanceMap[$v->id] ?? (float) $v->opening_balance);
            $v->live_balance = $bal;
            $v->pending_returns = (float) ($pendingMap[$v->id] ?? 0.0);
            if ($bal > 0) {
                $totalAdvance += $bal;
            } elseif ($bal < 0) {
                $totalPayable += abs($bal);
            }
        }

        $txQuery = DB::table('vendor_transactions')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $txQuery->where('business_id', $selectedBizId);
        }
        $vendorTransactions = $txQuery->orderByDesc('transaction_date_millis')->limit(400)->get();
        $transactionsByVendor = $vendorTransactions->groupBy('vendor_id');

        $retQuery = DB::table('stock_returns')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $retQuery->where('business_id', $selectedBizId);
        }
        if ($returnStatus !== '' && $returnStatus !== 'ALL') {
            $retQuery->where('status', $returnStatus);
        }
        if ($search !== '' && $tab === 'returns') {
            $retQuery->where(function ($q) use ($search) {
                $q->where('product_name', 'like', "%{$search}%")
                    ->orWhere('vendor_name', 'like', "%{$search}%")
                    ->orWhere('reason', 'like', "%{$search}%");
            });
        }
        $stockReturns = $retQuery->orderByDesc('created_at_ms')->limit(300)->get();

        // KPI counts across selected business (unfiltered by status)
        $allReturnsQuery = DB::table('stock_returns')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $allReturnsQuery->where('business_id', $selectedBizId);
        }
        $allReturns = $allReturnsQuery->get(['status', 'quantity', 'net_refund_amount']);
        $pendingReturnCount = $allReturns->where('status', 'PENDING')->count();
        $pendingReturnUnits = (int) $allReturns->where('status', 'PENDING')->sum('quantity');
        $pendingReturnTotal = (float) $allReturns->where('status', 'PENDING')->sum('net_refund_amount');
        $approvedReturnTotal = (float) $allReturns->where('status', 'APPROVED')->sum('net_refund_amount');

        $productsQuery = DB::table('products')->where('is_deleted', false);
        if ($selectedBizId !== '') {
            $productsQuery->where('business_id', $selectedBizId);
        }
        $products = $productsQuery->orderBy('name')->get([
            'id', 'business_id', 'name', 'stock_qty', 'purchase_price', 'vendor_id', 'vendor_name'
        ]);

        return view('admin.vendors', compact(
            'businesses', 'bizMap', 'selectedBizId', 'activeTheme',
            'tab', 'search', 'returnStatus',
            'vendors', 'transactionsByVendor', 'stockReturns', 'products',
            'totalAdvance', 'totalPayable', 'pendingReturnCount', 'pendingReturnUnits',
            'pendingReturnTotal', 'approvedReturnTotal'
        ));
    }

    public function storeVendor(Request $request): RedirectResponse
    {
        $this->vendorLedger->ensureTablesExist();
        $data = $request->validate([
            'business_id' => ['required', 'string', 'max:64'],
            'name' => ['required', 'string', 'max:200'],
            'company_name' => ['nullable', 'string', 'max:200'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'email', 'max:191'],
            'address' => ['nullable', 'string', 'max:500'],
            'opening_amount' => ['nullable', 'numeric', 'min:0'],
            'opening_type' => ['nullable', 'in:advance,payable'],
            'notes' => ['nullable', 'string', 'max:1000'],
            'opening_proof' => ['nullable', 'file', 'max:6144'],
        ]);

        $rawAmt = abs((float) ($data['opening_amount'] ?? 0));
        $openingSigned = (($data['opening_type'] ?? 'advance') === 'payable') ? -$rawAmt : $rawAmt;
        $proofPath = $this->storeProofUpload($request, 'opening_proof');
        $now = $this->vendorLedger->nowMs();
        $id = (string) Str::uuid();
        $actor = $this->audit->actorFromAdminSession($request);

        $row = [
            'id' => $id,
            'business_id' => trim((string) $data['business_id']),
            'name' => trim((string) $data['name']),
            'company_name' => trim((string) ($data['company_name'] ?? '')),
            'phone' => trim((string) ($data['phone'] ?? '')),
            'email' => trim((string) ($data['email'] ?? '')),
            'address' => trim((string) ($data['address'] ?? '')),
            'opening_balance' => round($openingSigned, 2),
            'opening_proof_path' => $proofPath,
            'notes' => trim((string) ($data['notes'] ?? '')),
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
            $row['name'],
            $row['business_id'],
            null,
            null,
            $row,
            "Created vendor account {$row['name']} (Opening: " . number_format($openingSigned, 0) . ")"
        );

        return redirect()->route('admin.vendors', ['tab' => 'vendors', 'business_id' => $this->selectedBusinessId($request) ?: null])
            ->with('success', "Vendor account '{$row['name']}' created.");
    }

    public function updateVendor(Request $request, string $id): RedirectResponse
    {
        $this->vendorLedger->ensureTablesExist();
        $existing = DB::table('vendors')->where('id', $id)->where('is_deleted', false)->first();
        if (!$existing) {
            return back()->with('error', 'Vendor not found.');
        }

        $data = $request->validate([
            'business_id' => ['required', 'string', 'max:64'],
            'name' => ['required', 'string', 'max:200'],
            'company_name' => ['nullable', 'string', 'max:200'],
            'phone' => ['nullable', 'string', 'max:64'],
            'email' => ['nullable', 'email', 'max:191'],
            'address' => ['nullable', 'string', 'max:500'],
            'opening_amount' => ['nullable', 'numeric', 'min:0'],
            'opening_type' => ['nullable', 'in:advance,payable'],
            'notes' => ['nullable', 'string', 'max:1000'],
            'opening_proof' => ['nullable', 'file', 'max:6144'],
        ]);

        $rawAmt = abs((float) ($data['opening_amount'] ?? 0));
        $openingSigned = (($data['opening_type'] ?? 'advance') === 'payable') ? -$rawAmt : $rawAmt;
        $proofPath = $this->storeProofUpload($request, 'opening_proof') ?: $existing->opening_proof_path;
        $now = $this->vendorLedger->nowMs();
        $actor = $this->audit->actorFromAdminSession($request);

        $update = [
            'business_id' => trim((string) $data['business_id']),
            'name' => trim((string) $data['name']),
            'company_name' => trim((string) ($data['company_name'] ?? '')),
            'phone' => trim((string) ($data['phone'] ?? '')),
            'email' => trim((string) ($data['email'] ?? '')),
            'address' => trim((string) ($data['address'] ?? '')),
            'opening_balance' => round($openingSigned, 2),
            'opening_proof_path' => $proofPath,
            'notes' => trim((string) ($data['notes'] ?? '')),
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ];

        DB::table('vendors')->where('id', $id)->update($update);
        $after = DB::table('vendors')->where('id', $id)->first();
        $this->audit->record(
            $actor,
            'UPDATE',
            'vendor',
            $id,
            $update['name'],
            $update['business_id'],
            null,
            $existing,
            $after,
            "Updated vendor account {$update['name']}"
        );

        return back()->with('success', "Vendor '{$update['name']}' updated.");
    }

    public function deleteVendor(Request $request, string $id): RedirectResponse
    {
        $this->vendorLedger->ensureTablesExist();
        $existing = DB::table('vendors')->where('id', $id)->where('is_deleted', false)->first();
        if (!$existing) {
            return back()->with('error', 'Vendor not found.');
        }

        $now = $this->vendorLedger->nowMs();
        $actor = $this->audit->actorFromAdminSession($request);

        // Delete scope chosen in the delete dialog: vendor only (default and
        // safe), or vendor + its products. Ledger entries, invoices and
        // expenses are financial history and are NEVER deleted either way.
        // Everything is a soft delete with actor tracking.
        $scope = (string) $request->input('delete_scope', 'vendor_only');
        $withProducts = $scope === 'vendor_and_products';

        DB::table('vendors')->where('id', $id)->update([
            'is_deleted' => true,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
        ]);

        $deletedProducts = 0;
        if ($withProducts && Schema::hasColumn('products', 'vendor_id')) {
            $deletedProducts = DB::table('products')
                ->where('vendor_id', $id)
                ->where('business_id', (string) $existing->business_id)
                ->where('is_deleted', false)
                ->update([
                    'is_deleted' => true,
                    'performed_by_id' => (string) ($actor['id'] ?? ''),
                    'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ]);
        }

        $this->audit->record(
            $actor,
            'DELETE',
            'vendor',
            $id,
            (string) $existing->name,
            (string) $existing->business_id,
            null,
            $existing,
            null,
            $withProducts
                ? "Deleted vendor account {$existing->name} and {$deletedProducts} linked product(s); ledger, invoices and expenses kept as history"
                : "Deleted vendor account {$existing->name} (products and history kept)"
        );

        return back()->with('success', $withProducts
            ? "Vendor '{$existing->name}' and {$deletedProducts} product(s) moved to Recycle Bin. Ledger and invoices kept."
            : "Vendor '{$existing->name}' moved to Recycle Bin.");
    }

    public function storeVendorPayment(Request $request, string $id): RedirectResponse
    {
        $this->vendorLedger->ensureTablesExist();
        $vendor = DB::table('vendors')->where('id', $id)->where('is_deleted', false)->first();
        if (!$vendor) {
            return back()->with('error', 'Vendor not found.');
        }

        $data = $request->validate([
            'amount' => ['required', 'numeric', 'min:1'],
            'payment_method' => ['required', 'string', 'max:80'],
            'notes' => ['nullable', 'string', 'max:1000'],
            'proof' => ['nullable', 'file', 'max:6144'],
        ]);

        $amount = round((float) $data['amount'], 2);
        $proofPath = $this->storeProofUpload($request, 'proof');
        $now = $this->vendorLedger->nowMs();
        $txId = (string) Str::uuid();
        $actor = $this->audit->actorFromAdminSession($request);

        $row = [
            'id' => $txId,
            'business_id' => (string) $vendor->business_id,
            'vendor_id' => (string) $vendor->id,
            'vendor_name' => (string) $vendor->name,
            'type' => 'VENDOR_PAYMENT',
            'amount' => $amount,
            'signed_amount' => $amount,
            'payment_method' => trim((string) $data['payment_method']),
            'reference_id' => '',
            'reference_label' => 'Advance / Balance Deposit',
            'notes' => trim((string) ($data['notes'] ?? '')),
            'proof_path' => $proofPath,
            'performed_by_id' => (string) ($actor['id'] ?? ''),
            'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
            'transaction_date_millis' => $now,
            'updated_at_ms' => $now,
            'server_modified_at_ms' => $now,
            'is_deleted' => false,
        ];

        DB::table('vendor_transactions')->insert($row);
        $this->audit->record(
            $actor,
            'PAYMENT',
            'vendor_transaction',
            $txId,
            "{$vendor->name} (+Rs. " . number_format($amount, 0) . ")",
            (string) $vendor->business_id,
            null,
            null,
            $row,
            "Recorded payment of Rs. " . number_format($amount, 0) . " to {$vendor->name} ({$row['payment_method']})"
        );

        return back()->with('success', "Recorded payment of Rs. " . number_format($amount, 0) . " for {$vendor->name}.");
    }

    public function storeStockReturn(Request $request): RedirectResponse
    {
        $this->vendorLedger->ensureTablesExist();
        $data = $request->validate([
            'product_id' => ['required', 'string', 'max:64'],
            'vendor_id' => ['nullable', 'string', 'max:64'],
            'quantity' => ['required', 'integer', 'min:1'],
            'unit_rate' => ['required', 'numeric', 'min:0.01'],
            'deduction_percent' => ['nullable', 'numeric', 'min:0', 'max:100'],
            'cargo_charges' => ['nullable', 'numeric', 'min:0'],
            'reason' => ['nullable', 'string', 'max:255'],
            'notes' => ['nullable', 'string', 'max:1000'],
            'proof' => ['nullable', 'file', 'max:6144'],
        ]);

        $proofPath = $this->storeProofUpload($request, 'proof');
        $actor = $this->audit->actorFromAdminSession($request);

        $result = DB::transaction(function () use ($data, $proofPath, $actor) {
            $product = DB::table('products')->where('id', $data['product_id'])->where('is_deleted', false)->first();
            if (!$product) {
                return ['ok' => false, 'message' => 'Product not found.'];
            }
            $qty = (int) $data['quantity'];
            if ($qty > (int) $product->stock_qty) {
                return ['ok' => false, 'message' => "Cannot return {$qty} units; only {$product->stock_qty} units in stock."];
            }

            $vendorId = trim((string) ($data['vendor_id'] ?? $product->vendor_id ?? ''));
            $vendorName = trim((string) ($product->vendor_name ?? ''));
            if ($vendorId !== '') {
                $vendor = DB::table('vendors')->where('id', $vendorId)->where('is_deleted', false)->first();
                if ($vendor) {
                    $vendorName = (string) $vendor->name;
                }
            }

            $calc = $this->vendorLedger->calculateStockReturn(
                $qty,
                (float) $data['unit_rate'],
                (float) ($data['deduction_percent'] ?? 0),
                (float) ($data['cargo_charges'] ?? 0)
            );
            $now = $this->vendorLedger->nowMs();
            $returnId = (string) Str::uuid();

            DB::table('products')->where('id', $product->id)->update([
                'stock_qty' => (int) $product->stock_qty - $qty,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);

            $returnRow = [
                'id' => $returnId,
                'business_id' => (string) $product->business_id,
                'product_id' => (string) $product->id,
                'product_name' => (string) $product->name,
                'vendor_id' => $vendorId,
                'vendor_name' => $vendorName,
                'quantity' => $qty,
                'unit_rate' => round((float) $data['unit_rate'], 2),
                'gross_amount' => $calc['gross'],
                'deduction_percent' => $calc['deduction_percent'],
                'deduction_amount' => $calc['deduction_amount'],
                'cargo_charges' => $calc['cargo_charges'],
                'net_refund_amount' => $calc['net_refund'],
                'status' => 'PENDING',
                'settlement_mode' => 'NONE',
                'refund_payment_method' => '',
                'reason' => trim((string) ($data['reason'] ?? '')),
                'notes' => trim((string) ($data['notes'] ?? '')),
                'proof_path' => $proofPath,
                'settlement_proof_path' => null,
                'performed_by_id' => (string) ($actor['id'] ?? ''),
                'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'approved_by_id' => '',
                'approved_by_name' => '',
                'approved_at_ms' => 0,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];
            DB::table('stock_returns')->insert($returnRow);

            $this->audit->record(
                $actor,
                'RETURN',
                'stock_return',
                $returnId,
                "{$product->name} ({$qty} units)",
                (string) $product->business_id,
                null,
                null,
                $returnRow,
                "Submitted stock return of {$qty} units of {$product->name} (Net Refund: Rs. " . number_format($calc['net_refund'], 0) . ", Pending Approval)"
            );

            return [
                'ok' => true,
                'message' => "Return submitted for {$qty} units of {$product->name} (Pending company approval: Rs. " . number_format($calc['net_refund'], 0) . ").",
            ];
        });

        $routeParams = ['tab' => 'returns', 'business_id' => $this->selectedBusinessId($request) ?: null];
        if (!$result['ok']) {
            return redirect()->route('admin.vendors', $routeParams)->with('error', $result['message']);
        }
        return redirect()->route('admin.vendors', $routeParams)->with('success', $result['message']);
    }

    public function approveStockReturn(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'settlement_mode' => ['required', 'in:VENDOR_CREDIT,DIRECT_REFUND'],
            'refund_payment_method' => ['nullable', 'string', 'max:80'],
            'settlement_notes' => ['nullable', 'string', 'max:1000'],
            'settlement_proof' => ['nullable', 'file', 'max:6144'],
        ]);

        $proofPath = $this->storeProofUpload($request, 'settlement_proof');
        $actor = $this->audit->actorFromAdminSession($request);

        $result = $this->vendorLedger->approveStockReturn(
            $id,
            (string) $data['settlement_mode'],
            (string) ($data['refund_payment_method'] ?? 'Cash'),
            (string) ($data['settlement_notes'] ?? ''),
            $proofPath,
            $actor
        );

        if (!$result['ok']) {
            return back()->with('error', $result['message']);
        }
        return back()->with('success', $result['message']);
    }

    public function rejectStockReturn(Request $request, string $id): RedirectResponse
    {
        $data = $request->validate([
            'reason' => ['nullable', 'string', 'max:500'],
        ]);

        $actor = $this->audit->actorFromAdminSession($request);
        $result = $this->vendorLedger->rejectStockReturn(
            $id,
            (string) ($data['reason'] ?? ''),
            $actor
        );

        if (!$result['ok']) {
            return back()->with('error', $result['message']);
        }
        return back()->with('success', $result['message']);
    }

    // ---------- CSV Purchase Import (upload only) ----------
    // There is no separate imports management module: the upload creates
    // DRAFT products in the Products list (grouped by vendor in the
    // purchase_imports tables), and drafts are completed or deleted from
    // the Products list through the normal product form. The draft data,
    // PurchaseImportService and the finalize/posting path stay in place.

    public function storeImport(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'business_id' => ['required', 'string'],
            'csv_file' => ['required', 'file', 'max:10240'],
        ]);

        $this->purchaseImports->ensureTablesExist();
        $file = $request->file('csv_file');
        $parsed = $this->parsePurchaseCsv($file->getRealPath());
        if (!$parsed['ok']) {
            return back()->with('error', 'Could not read the CSV file. Please upload a valid CSV with a header row.');
        }
        if (!$parsed['headers_recognized']) {
            return back()->with('error', 'The column headers in this CSV were not recognized, so no rows could be imported. Expected headers: Product Name, Pack Size, Brand, Company, Batch, Quantity, Value, Policy, Vendor. Please make sure the first row of the file uses these column names.');
        }
        $rows = $parsed['rows'];
        if (empty($rows)) {
            return back()->with('error', 'No data rows found in the CSV file.');
        }

        $actor = $this->audit->actorFromAdminSession($request);
        $result = $this->purchaseImports->createDraftsFromRows(
            (string) $data['business_id'],
            $rows,
            (string) $file->getClientOriginalName(),
            $actor
        );

        if (empty($result['imports'])) {
            return back()->with('error', 'No valid rows found. Each row needs a product name and a quantity above zero. ' . $result['skipped'] . ' row(s) skipped.');
        }

        $msg = 'Imported ' . $result['created_items'] . ' product(s) as drafts. They are in the Products list below with a Draft badge - open a draft in the product form and save it to complete it. Nothing has been added to sellable stock, expenses or vendor balances yet.';
        if ($result['skipped'] > 0) {
            $msg .= ' ' . $result['skipped'] . ' invalid row(s) were skipped.';
        }

        return redirect()->route('admin.products')->with('success', $msg);
    }

    /**
     * Normalized CSV header -> row field, mirroring the app parser
     * (CsvPurchaseParser) alias for alias so a file parses identically on
     * both sides.
     */
    private function purchaseCsvHeaderMap(): array
    {
        return [
            'productname' => 'product_name', 'product' => 'product_name', 'itemname' => 'product_name', 'item' => 'product_name',
            'packsize' => 'pack_size', 'pack' => 'pack_size', 'size' => 'pack_size', 'unitpacksize' => 'pack_size', 'unitsize' => 'pack_size',
            'brand' => 'brand',
            'company' => 'company',
            'batch' => 'batch_number', 'batchnumber' => 'batch_number', 'batchno' => 'batch_number', 'batchlot' => 'batch_number', 'lot' => 'batch_number',
            'quantity' => 'quantity', 'qty' => 'quantity',
            'value' => 'value', 'amount' => 'value', 'totalvalue' => 'value', 'total' => 'value',
            'policy' => 'policy',
            'vendor' => 'vendor', 'vendorname' => 'vendor', 'supplier' => 'vendor', 'suppliername' => 'vendor',
        ];
    }

    /**
     * Squashes a header cell for matching, same rule as the app parser:
     * lowercase, drop parenthetical notes such as "(pcs)", then remove
     * every remaining non-alphanumeric character ("Qty." -> "qty",
     * "Product_Name" -> "productname").
     */
    private function normalizePurchaseCsvHeader(string $raw): string
    {
        $h = strtolower(trim(trim($raw), '"'));
        $h = preg_replace('/\([^)]*\)/', ' ', $h) ?? $h;
        return preg_replace('/[^a-z0-9]+/', '', $h) ?? '';
    }

    private function parsePurchaseCsv(string $path): array
    {
        $raw = @file_get_contents($path);
        if ($raw === false) {
            return ['ok' => false, 'headers_recognized' => false, 'rows' => []];
        }

        // Encoding: UTF-16 with a byte order mark -> UTF-8; strip a UTF-8 BOM.
        if (str_starts_with($raw, "\xFF\xFE")) {
            $raw = mb_convert_encoding(substr($raw, 2), 'UTF-8', 'UTF-16LE');
        } elseif (str_starts_with($raw, "\xFE\xFF")) {
            $raw = mb_convert_encoding(substr($raw, 2), 'UTF-8', 'UTF-16BE');
        }
        if (str_starts_with($raw, "\xEF\xBB\xBF")) {
            $raw = substr($raw, 3);
        }

        $headerMap = $this->purchaseCsvHeaderMap();

        // Delimiter auto-detection: score each candidate on the header line by
        // how many known columns it produces (then by field count). This is
        // what saves semicolon files exported by Excel in many locales, which
        // a comma-only parse collapses into a single field per line.
        $headerLine = '';
        foreach (preg_split('/\r\n|\r|\n/', $raw) ?: [] as $candidateLine) {
            if (trim($candidateLine) !== '') {
                $headerLine = $candidateLine;
                break;
            }
        }
        $delimiter = ',';
        $bestScore = -1;
        foreach ([',', ';', "\t"] as $candidate) {
            $fields = str_getcsv($headerLine, $candidate);
            $matched = 0;
            foreach ($fields as $field) {
                if (isset($headerMap[$this->normalizePurchaseCsvHeader((string) $field)])) {
                    $matched++;
                }
            }
            $score = $matched * 100 + count($fields);
            if ($score > $bestScore) {
                $bestScore = $score;
                $delimiter = $candidate;
            }
        }

        $stream = fopen('php://temp', 'r+');
        if ($stream === false) {
            return ['ok' => false, 'headers_recognized' => false, 'rows' => []];
        }
        fwrite($stream, $raw);
        rewind($stream);

        $rows = [];
        $columns = null;
        while (($line = fgetcsv($stream, 0, $delimiter)) !== false) {
            if ($columns === null) {
                if (count($line) === 1 && trim((string) ($line[0] ?? '')) === '') {
                    continue; // skip leading blank lines before the header row
                }
                $columns = [];
                foreach ($line as $idx => $header) {
                    $key = $this->normalizePurchaseCsvHeader((string) $header);
                    if (isset($headerMap[$key]) && !in_array($headerMap[$key], $columns, true)) {
                        $columns[$idx] = $headerMap[$key];
                    }
                }
                continue;
            }
            if (count($line) === 1 && trim((string) ($line[0] ?? '')) === '') {
                continue;
            }
            $row = [
                'product_name' => '',
                'pack_size' => '',
                'brand' => '',
                'company' => '',
                'batch_number' => '',
                'quantity' => 0,
                'value' => 0.0,
                'policy' => '',
                'vendor' => '',
            ];
            foreach ($columns as $idx => $field) {
                $rawValue = trim((string) ($line[$idx] ?? ''));
                if ($field === 'quantity') {
                    $row['quantity'] = (int) round((float) str_replace([',', ' '], '', $rawValue));
                } elseif ($field === 'value') {
                    $row['value'] = (float) str_replace([',', ' ', 'Rs.', 'Rs'], '', $rawValue);
                } else {
                    $row[$field] = $rawValue;
                }
            }
            $rows[] = $row;
        }
        fclose($stream);

        return [
            'ok' => true,
            'headers_recognized' => $columns !== null && in_array('product_name', $columns, true),
            'rows' => $rows,
        ];
    }
}
