<?php

namespace App\Http\Controllers;

use App\Services\AuditLogService;
use App\Services\RbacService;
use App\Services\SmtpOtpService;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Str;

class AuthController extends Controller
{
    public function __construct(
        private readonly RbacService $rbac,
        private readonly SmtpOtpService $smtpOtp,
        private readonly AuditLogService $audit
    ) {
    }

    public function login(Request $request): JsonResponse
    {
        $this->rbac->ensureSeeded();
        $this->smtpOtp->ensureTablesExist();

        $email = strtolower(trim((string) $request->input('email', '')));
        $password = (string) $request->input('password', '');
        $otpCode = trim((string) $request->input('otpCode', ''));
        $deviceId = (string) ($request->input('deviceId', '') ?: $request->header('X-Device-Id', ''));

        if ($email === '' || $password === '') {
            return response()->json([
                'success' => false,
                'message' => 'Email and password are required.',
            ], 422);
        }

        $user = DB::table('app_users')->where('email', $email)->first();

        $envEmail = strtolower(trim((string) config('sync.admin_email', '')));
        $envPass = (string) config('sync.admin_password', '');

        $passwordMatches = false;
        if ($user && Hash::check($password, (string) $user->password_hash)) {
            $passwordMatches = true;
        } elseif ($user && $envEmail !== '' && hash_equals($envEmail, $email) && hash_equals($envPass, $password)) {
            $passwordMatches = true;
            DB::table('app_users')->where('id', $user->id)->update([
                'password_hash' => Hash::make($password),
                'updated_at_ms' => $this->rbac->nowMs(),
            ]);
        }

        if (!$user || !$passwordMatches) {
            return response()->json([
                'success' => false,
                'message' => 'Invalid email or password.',
            ], 401);
        }

        if (!$user->is_active) {
            return response()->json([
                'success' => false,
                'message' => 'This admin account has been deactivated.',
            ], 403);
        }

        // If user registered a business earlier and did not verify their email yet,
        // guide them straight to the OTP verification process instead of failing login.
        if (!$this->smtpOtp->isUserEmailVerified($user)) {
            $biz = $this->findPrimaryBusinessForUser($user);
            $bizName = (string) ($biz->name ?? $user->name);
            $bizTheme = (string) ($biz->theme_key ?? 'OCEAN');

            if ($otpCode === '') {
                try {
                    $sent = $this->smtpOtp->sendRegistrationOtp($email, (string) $user->name, $bizName, $bizTheme);
                    return response()->json([
                        'success' => true,
                        'otpRequired' => true,
                        'email' => $sent['email'],
                        'businessName' => $bizName,
                        'expiresInSeconds' => $sent['expiresInSeconds'],
                        'message' => "Your account email is not verified yet. A new 6-digit verification code has been sent to {$sent['email']}.",
                    ], 200);
                } catch (\Throwable $e) {
                    return response()->json([
                        'success' => true,
                        'otpRequired' => true,
                        'email' => $email,
                        'businessName' => $bizName,
                        'expiresInSeconds' => 600,
                        'message' => 'Your account email is not verified yet. Enter your 6-digit verification code, tap Resend Code, or ask the administrator to verify your account.',
                    ], 200);
                }
            }

            $verification = $this->smtpOtp->verifyAndConsumeOtp($email, $otpCode);
            if (!$verification['ok']) {
                return response()->json([
                    'success' => false,
                    'otpRequired' => true,
                    'email' => $email,
                    'businessName' => $bizName,
                    'message' => $verification['message'],
                ], 422);
            }

            $this->smtpOtp->markUserEmailVerified((string) $user->id, $email);
            $user = DB::table('app_users')->where('id', $user->id)->first();
            $verifiedPayload = $this->rbac->formatUserPayload($user);
            $this->audit->record(
                $this->audit->actorFromApiUser($verifiedPayload, $request),
                'VERIFY',
                'auth',
                (string) $user->id,
                "{$user->name} ({$user->email})",
                $biz ? (string) $biz->id : null,
                $bizName,
                null,
                null,
                "Verified account email via OTP during sign-in"
            );
        }

        $token = $this->rbac->issueToken((string) $user->id, $deviceId);
        $userPayload = $this->rbac->formatUserPayload($user);
        $primaryBiz = $this->findPrimaryBusinessForUser($user);
        $this->audit->record(
            $this->audit->actorFromApiUser($userPayload, $request),
            'LOGIN',
            'auth',
            (string) $user->id,
            "{$user->name} ({$user->email})",
            $primaryBiz ? (string) $primaryBiz->id : null,
            $primaryBiz ? (string) $primaryBiz->name : null,
            null,
            null,
            "Signed in from Android app" . ($deviceId !== '' ? " (Device: {$deviceId})" : '')
        );

        return response()->json([
            'success' => true,
            'message' => 'Signed in successfully.',
            'token' => $token,
            'user' => $userPayload,
            'serverTime' => $this->rbac->nowMs(),
        ]);
    }

    private function findPrimaryBusinessForUser(object $user): ?object
    {
        $owned = DB::table('businesses')
            ->where('owner_user_id', $user->id)
            ->where('is_deleted', false)
            ->orderBy('created_at_ms')
            ->first();
        if ($owned) {
            return $owned;
        }

        $ids = json_decode((string) ($user->business_ids_json ?? '[]'), true) ?: [];
        foreach ($ids as $id) {
            if ($id !== '*') {
                $biz = DB::table('businesses')
                    ->where('id', (string) $id)
                    ->where('is_deleted', false)
                    ->first();
                if ($biz) {
                    return $biz;
                }
            }
        }
        return null;
    }

    /**
     * Self-signup: creates a new Business Owner user + their fully customizable Business
     * scoped strictly to their own business!
     * When Email OTP is ON, the business & user are saved as unverified immediately so they
     * appear in Admin Panel for optional manual verification, and login/verification stays seamless.
     */
    public function register(Request $request): JsonResponse
    {
        $this->rbac->ensureSeeded();
        $this->smtpOtp->ensureTablesExist();

        $name = trim((string) $request->input('name', ''));
        $email = strtolower(trim((string) $request->input('email', '')));
        $password = (string) $request->input('password', '');
        $businessName = trim((string) $request->input('businessName', ''));
        $businessType = strtoupper(trim((string) $request->input('businessType', 'GENERAL')));
        $themeKey = strtoupper(trim((string) $request->input('themeKey', '')));
        $currencySymbol = trim((string) $request->input('currencySymbol', 'Rs.')) ?: 'Rs.';
        $deviceId = (string) ($request->input('deviceId', '') ?: $request->header('X-Device-Id', ''));
        $otpCode = trim((string) $request->input('otpCode', ''));

        if ($name === '' || $email === '' || strlen($password) < 6 || $businessName === '') {
            return response()->json([
                'success' => false,
                'message' => 'Name, valid email, password (min 6 chars), and business name are required.',
            ], 422);
        }

        if (!filter_var($email, FILTER_VALIDATE_EMAIL)) {
            return response()->json([
                'success' => false,
                'message' => 'Please enter a valid email address.',
            ], 422);
        }

        $existingUser = DB::table('app_users')->where('email', $email)->first();
        if ($existingUser && $this->smtpOtp->isUserEmailVerified($existingUser)) {
            return response()->json([
                'success' => false,
                'message' => 'An account with this email already exists. Please sign in.',
            ], 409);
        }

        $presets = config('sync.business_presets', []);
        $preset = $presets[$businessType] ?? $presets['GENERAL'];
        $themes = config('sync.themes', []);
        $resolvedTheme = array_key_exists($themeKey, $themes) ? $themeKey : ($preset['default_theme'] ?? 'OCEAN');
        $now = $this->rbac->nowMs();

        // Ensure "Business Owner" role exists (full control of their own business, without global Super Admin access)
        $ownerRoleId = 'role-business-owner';
        if (!DB::table('roles')->where('id', $ownerRoleId)->exists()) {
            DB::table('roles')->insert([
                'id' => $ownerRoleId,
                'name' => 'Business Owner',
                'description' => 'Full control & customization of their own business(es).',
                'permissions_json' => json_encode([
                    'view_dashboard', 'manage_inventory', 'use_pos', 'collect_credit',
                    'return_sales', 'manage_expenses', 'view_reports', 'export_data',
                    'manage_businesses', 'manage_settings', 'manage_team',
                ]),
                'is_system' => false,
                'created_at_ms' => $now,
                'updated_at_ms' => $now,
            ]);
        }

        $prefix = strtoupper(preg_replace('/[^A-Za-z]/', '', $businessName));
        $prefix = substr($prefix !== '' ? $prefix : 'BM', 0, 3);

        $existingBusiness = $existingUser ? $this->findPrimaryBusinessForUser($existingUser) : null;
        $userId = $existingUser ? (string) $existingUser->id : (string) Str::uuid();
        $businessId = $existingBusiness ? (string) $existingBusiness->id : (string) Str::uuid();

        $otpEnabled = $this->smtpOtp->isOtpEnabled();

        // When OTP is enabled and user submitted a code, validate the code before marking verified
        if ($otpEnabled && $otpCode !== '') {
            $verification = $this->smtpOtp->verifyAndConsumeOtp($email, $otpCode);
            if (!$verification['ok']) {
                return response()->json([
                    'success' => false,
                    'otpRequired' => true,
                    'email' => $email,
                    'businessName' => $businessName,
                    'message' => $verification['message'],
                ], 422);
            }
        }

        $shouldMarkVerified = !$otpEnabled || $otpCode !== '';

        DB::transaction(function () use (
            $existingBusiness, $existingUser,
            $businessId, $businessName, $businessType, $resolvedTheme, $currencySymbol,
            $preset, $prefix, $userId, $name, $email, $password, $ownerRoleId, $now, $shouldMarkVerified
        ) {
            $bizData = [
                'owner_user_id' => $userId,
                'name' => $businessName,
                'tagline' => (string) ($preset['tagline'] ?? 'Business Management'),
                'phone' => '',
                'email' => $email,
                'address' => '',
                'tax_id' => '',
                'invoice_prefix' => $prefix,
                'theme_key' => $resolvedTheme,
                'business_type' => $businessType,
                'currency_symbol' => substr($currencySymbol, 0, 12),
                'track_expiry' => (bool) ($preset['track_expiry'] ?? false),
                'track_batch' => (bool) ($preset['track_batch'] ?? false),
                'batch_field_label' => (string) ($preset['batch_field_label'] ?? 'Batch / Lot'),
                'pack_size_label' => (string) ($preset['pack_size_label'] ?? 'Pack / Size'),
                'product_categories_json' => json_encode($preset['product_categories'] ?? ['General', 'Other']),
                'expense_categories_json' => json_encode($preset['expense_categories'] ?? ['Stock Purchase', 'Rent', 'Utilities', 'Other']),
                'payment_methods_json' => json_encode($preset['payment_methods'] ?? ['Cash', 'Bank Transfer']),
                'pricing_tier_labels_json' => json_encode($preset['pricing_tier_labels'] ?? ['MRP' => 'MRP', 'DISTRIBUTOR' => 'Distributor', 'WHOLESALER' => 'Wholesaler', 'RETAIL' => 'Retail']),
                'default_tax_rate' => 0.0,
                'invoice_footer' => 'Thank you for your business!',
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
                'is_deleted' => false,
            ];

            if (\Illuminate\Support\Facades\Schema::hasColumn('businesses', 'pricing_tiers_json')) {
                // Dynamic pricing tiers (Round 18): seed the new
                // business with the preset's four tiers and the
                // default step percentages, in historical order.
                $seedLabels = $preset['pricing_tier_labels'] ?? ['MRP' => 'MRP', 'DISTRIBUTOR' => 'Distributor', 'WHOLESALER' => 'Wholesaler', 'RETAIL' => 'Retail'];
                $seedTiers = [];
                foreach (\App\Services\PricingTierService::LEGACY_ORDER as $tierId) {
                    $seedTiers[] = [
                        'id' => $tierId,
                        'name' => (string) ($seedLabels[$tierId] ?? \App\Services\PricingTierService::DEFAULT_LABELS[$tierId] ?? $tierId),
                        'step' => \App\Services\PricingTierService::DEFAULT_STEPS[$tierId] ?? 0.0,
                    ];
                }
                $bizData['pricing_tiers_json'] = \App\Services\PricingTierService::encodeTierList($seedTiers);
            }

            if ($existingBusiness) {
                DB::table('businesses')->where('id', $businessId)->update($bizData);
            } else {
                DB::table('businesses')->insert(array_merge($bizData, [
                    'id' => $businessId,
                    'created_at_ms' => $now,
                ]));
            }

            $userData = [
                'name' => $name,
                'email' => $email,
                'password_hash' => Hash::make($password),
                'role_id' => $ownerRoleId,
                'business_ids_json' => json_encode([$businessId]),
                'is_active' => true,
                'is_email_verified' => $shouldMarkVerified,
                'email_verified_at_ms' => $shouldMarkVerified ? $now : null,
                'updated_at_ms' => $now,
            ];

            if ($existingUser) {
                DB::table('app_users')->where('id', $userId)->update($userData);
            } else {
                DB::table('app_users')->insert(array_merge($userData, [
                    'id' => $userId,
                    'last_login_ms' => $shouldMarkVerified ? $now : 0,
                    'created_at_ms' => $now,
                ]));
            }
        });

        // If OTP is required and not submitted yet, send OTP email while keeping the unverified business saved
        if ($otpEnabled && $otpCode === '') {
            try {
                $sent = $this->smtpOtp->sendRegistrationOtp($email, $name, $businessName, $resolvedTheme);
                return response()->json([
                    'success' => true,
                    'otpRequired' => true,
                    'email' => $sent['email'],
                    'businessName' => $businessName,
                    'expiresInSeconds' => $sent['expiresInSeconds'],
                    'message' => "A 6-digit verification code has been sent to {$sent['email']}.",
                ], 200);
            } catch (\Throwable $e) {
                return response()->json([
                    'success' => true,
                    'otpRequired' => true,
                    'email' => $email,
                    'businessName' => $businessName,
                    'expiresInSeconds' => 600,
                    'message' => 'Your business was saved as pending verification, but we could not send the OTP email (' . $e->getMessage() . '). You can tap Resend Code or ask the administrator to verify your email.',
                ], 200);
            }
        }

        $user = DB::table('app_users')->where('id', $userId)->first();
        $token = $this->rbac->issueToken($userId, $deviceId);
        $userPayload = $this->rbac->formatUserPayload($user);

        $this->audit->record(
            $this->audit->actorFromApiUser($userPayload, $request),
            'REGISTER',
            'business',
            $businessId,
            $businessName,
            $businessId,
            $businessName,
            null,
            ['name' => $businessName, 'business_type' => $businessType, 'owner_email' => $email],
            "Registered new business '{$businessName}' and owner account ({$email})"
        );

        return response()->json([
            'success' => true,
            'message' => "Welcome! {$businessName} is ready.",
            'token' => $token,
            'user' => $userPayload,
            'businessId' => $businessId,
            'serverTime' => $this->rbac->nowMs(),
        ], 201);
    }

    public function me(Request $request): JsonResponse
    {
        $auth = $this->rbac->authenticateApiRequest($request);
        if (!$auth || $auth['type'] !== 'user' || !$auth['user']) {
            return response()->json([
                'success' => false,
                'message' => 'Session expired or revoked. Please sign in again.',
            ], 401);
        }

        return response()->json([
            'success' => true,
            'user' => $auth['user'],
            'serverTime' => $this->rbac->nowMs(),
        ]);
    }

    public function logout(Request $request): JsonResponse
    {
        $token = trim((string) $request->bearerToken());
        if ($token !== '') {
            DB::table('app_user_tokens')->where('token_hash', hash('sha256', $token))->delete();
        }

        return response()->json([
            'success' => true,
            'message' => 'Signed out successfully.',
        ]);
    }
}
