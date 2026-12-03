<?php

namespace App\Services;

use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;

class BusinessResetService
{
    private bool $tablesEnsured = false;

    /**
     * Operational tables cleared during a full business soft-reset.
     * Order is deterministic and covers every operational module.
     */
    private const OPERATIONAL_TABLES = [
        'products',
        'invoices',
        'customers',
        'expenses',
        'vendors',
        'vendor_transactions',
        'stock_returns',
        'purchase_imports',
        'purchase_import_items',
    ];

    public function __construct(
        private readonly AuditLogService $audit,
        private readonly VendorLedgerService $vendorLedger
    ) {
    }

    public function nowMs(): int
    {
        return (int) round(microtime(true) * 1000);
    }

    /**
     * Self-healing table creation so soft-reset snapshots work immediately
     * even before php artisan migrate is executed on a live host.
     */
    public function ensureTablesExist(): void
    {
        if ($this->tablesEnsured) {
            return;
        }

        $this->audit->ensureTablesExist();
        $this->vendorLedger->ensureTablesExist();

        if (!Schema::hasTable('business_reset_snapshots')) {
            Schema::create('business_reset_snapshots', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('business_name', 200);
                $table->string('status', 32)->default('ACTIVE_SNAPSHOT')->index();
                $table->string('reason', 500)->default('');
                $table->string('source', 32)->default('ADMIN_PANEL');
                $table->text('counts_json')->nullable();
                $table->longText('affected_ids_json')->nullable();
                $table->string('reset_by_id', 64)->default('');
                $table->string('reset_by_name', 150)->default('');
                $table->string('reset_by_email', 191)->default('');
                $table->string('reset_by_role', 100)->default('');
                $table->bigInteger('reset_at_ms')->default(0)->index();
                $table->string('restored_by_id', 64)->default('');
                $table->string('restored_by_name', 150)->default('');
                $table->string('restored_by_email', 191)->default('');
                $table->bigInteger('restored_at_ms')->default(0);
            });
        }

        $this->tablesEnsured = true;
    }

    /**
     * Returns active operational record counts for every business keyed by business_id.
     *
     * @return array<string, array<string, int>>
     */
    public function getActiveCountsByBusiness(): array
    {
        $this->ensureTablesExist();
        $result = [];

        foreach (self::OPERATIONAL_TABLES as $table) {
            if (!Schema::hasTable($table)) {
                continue;
            }
            $rows = DB::table($table)
                ->where('is_deleted', false)
                ->selectRaw('business_id, COUNT(*) as cnt')
                ->groupBy('business_id')
                ->pluck('cnt', 'business_id')
                ->all();

            foreach ($rows as $bizId => $cnt) {
                $key = (string) $bizId;
                if (!isset($result[$key])) {
                    $result[$key] = $this->emptyCounts();
                }
                $result[$key][$table] = (int) $cnt;
            }
        }

        foreach ($result as $bizId => $counts) {
            $total = 0;
            foreach (self::OPERATIONAL_TABLES as $t) {
                $total += (int) ($counts[$t] ?? 0);
            }
            $result[$bizId]['total'] = $total;
        }

        return $result;
    }

    /**
     * @return array<string, int>
     */
    public function emptyCounts(): array
    {
        $c = [];
        foreach (self::OPERATIONAL_TABLES as $t) {
            $c[$t] = 0;
        }
        $c['total'] = 0;
        return $c;
    }

    /**
     * Soft-resets an entire business inside a single DB transaction:
     * - Soft-deletes all active operational records across all 7 tables
     * - Preserves the Business profile, theme, settings, and owner login
     * - Saves a full restore snapshot containing exact affected IDs per table
     * - Bumps server_modified_at_ms so all synced Android devices reflect the reset cleanly
     * - Logs a detailed BUSINESS_RESET entry in AuditLogService
     *
     * @return array{ok: bool, message: string, snapshotId?: string, counts?: array<string, int>, totalCleared?: int, serverTime?: int}
     */
    public function softResetBusiness(
        string $businessId,
        string $reason,
        array $actor,
        string $source = 'ADMIN_PANEL'
    ): array {
        $this->ensureTablesExist();

        return DB::transaction(function () use ($businessId, $reason, $actor, $source) {
            $business = DB::table('businesses')->where('id', $businessId)->where('is_deleted', false)->first();
            if (!$business) {
                return ['ok' => false, 'message' => 'Business not found or already deleted.'];
            }

            $now = $this->nowMs();
            $affectedIds = [];
            $counts = $this->emptyCounts();
            $totalCleared = 0;

            foreach (self::OPERATIONAL_TABLES as $table) {
                if (!Schema::hasTable($table)) {
                    $affectedIds[$table] = [];
                    continue;
                }

                $ids = DB::table($table)
                    ->where('business_id', $businessId)
                    ->where('is_deleted', false)
                    ->pluck('id')
                    ->map(fn ($id) => (string) $id)
                    ->values()
                    ->all();

                $affectedIds[$table] = $ids;
                $cnt = count($ids);
                $counts[$table] = $cnt;
                $totalCleared += $cnt;

                if ($cnt > 0) {
                    $update = [
                        'is_deleted' => true,
                        'updated_at_ms' => $now,
                        'server_modified_at_ms' => $now,
                    ];
                    if (Schema::hasColumn($table, 'performed_by_id')) {
                        $update['performed_by_id'] = (string) ($actor['id'] ?? '');
                    }
                    if (Schema::hasColumn($table, 'performed_by_name')) {
                        $update['performed_by_name'] = (string) ($actor['name'] ?? 'Admin');
                    }

                    foreach (array_chunk($ids, 500) as $chunk) {
                        DB::table($table)
                            ->where('business_id', $businessId)
                            ->whereIn('id', $chunk)
                            ->update($update);
                    }
                }
            }

            $counts['total'] = $totalCleared;

            // Bump business modified timestamp so mobile clients pick up cleanly without touching business profile
            DB::table('businesses')->where('id', $businessId)->update([
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);

            $snapshotId = (string) Str::uuid();
            $cleanReason = trim($reason);
            $snapshotRow = [
                'id' => $snapshotId,
                'business_id' => (string) $business->id,
                'business_name' => (string) $business->name,
                'status' => 'ACTIVE_SNAPSHOT',
                'reason' => $cleanReason,
                'source' => strtoupper($source) === 'ANDROID_APP' ? 'ANDROID_APP' : 'ADMIN_PANEL',
                'counts_json' => json_encode($counts),
                'affected_ids_json' => json_encode($affectedIds),
                'reset_by_id' => (string) ($actor['id'] ?? ''),
                'reset_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'reset_by_email' => (string) ($actor['email'] ?? ''),
                'reset_by_role' => (string) ($actor['role'] ?? ''),
                'reset_at_ms' => $now,
                'restored_by_id' => '',
                'restored_by_name' => '',
                'restored_by_email' => '',
                'restored_at_ms' => 0,
            ];
            DB::table('business_reset_snapshots')->insert($snapshotRow);

            $summaryParts = [];
            if ($counts['products'] > 0) $summaryParts[] = "{$counts['products']} products";
            if ($counts['invoices'] > 0) $summaryParts[] = "{$counts['invoices']} invoices";
            if ($counts['customers'] > 0) $summaryParts[] = "{$counts['customers']} customers";
            if ($counts['expenses'] > 0) $summaryParts[] = "{$counts['expenses']} expenses";
            if ($counts['vendors'] > 0) $summaryParts[] = "{$counts['vendors']} vendors";
            if ($counts['vendor_transactions'] > 0) $summaryParts[] = "{$counts['vendor_transactions']} vendor ledger entries";
            if ($counts['stock_returns'] > 0) $summaryParts[] = "{$counts['stock_returns']} stock returns";
            $breakdown = empty($summaryParts) ? '0 active entries (business was already empty)' : implode(', ', $summaryParts);
            $reasonSuffix = $cleanReason !== '' ? " | Reason: {$cleanReason}" : '';

            $this->audit->record(
                $actor,
                'BUSINESS_RESET',
                'business',
                (string) $business->id,
                (string) $business->name,
                (string) $business->id,
                (string) $business->name,
                ['counts_before_reset' => $counts],
                ['snapshot_id' => $snapshotId, 'status' => 'SOFT_RESET_COMPLETE'],
                "Soft-reset business '{$business->name}' ({$breakdown}). Backup snapshot #{$snapshotId} saved for full restore{$reasonSuffix}"
            );

            return [
                'ok' => true,
                'snapshotId' => $snapshotId,
                'counts' => $counts,
                'totalCleared' => $totalCleared,
                'serverTime' => $now,
                'message' => "Business '{$business->name}' has been soft-reset ({$totalCleared} entries archived). Full restore backup is safely saved for Admin recovery.",
            ];
        });
    }

    /**
     * Restores every exact record soft-deleted by a previous business soft-reset snapshot.
     *
     * @return array{ok: bool, message: string, restoredCount?: int, serverTime?: int}
     */
    public function restoreBusinessSnapshot(string $snapshotId, array $actor): array
    {
        $this->ensureTablesExist();

        return DB::transaction(function () use ($snapshotId, $actor) {
            $snapshot = DB::table('business_reset_snapshots')->where('id', $snapshotId)->first();
            if (!$snapshot) {
                return ['ok' => false, 'message' => 'Business reset backup snapshot not found.'];
            }
            if (strtoupper((string) $snapshot->status) === 'RESTORED') {
                return ['ok' => false, 'message' => 'This business backup snapshot has already been restored.'];
            }

            $businessId = (string) $snapshot->business_id;
            $affectedIds = json_decode((string) $snapshot->affected_ids_json, true);
            if (!is_array($affectedIds)) {
                $affectedIds = [];
            }

            $now = $this->nowMs();
            $restoredCount = 0;

            // Ensure business itself is active
            if (Schema::hasTable('businesses')) {
                DB::table('businesses')->where('id', $businessId)->update([
                    'is_deleted' => false,
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ]);
            }

            foreach (self::OPERATIONAL_TABLES as $table) {
                if (!Schema::hasTable($table)) {
                    continue;
                }
                $ids = $affectedIds[$table] ?? [];
                if (!is_array($ids) || empty($ids)) {
                    continue;
                }

                $update = [
                    'is_deleted' => false,
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ];
                if (Schema::hasColumn($table, 'performed_by_id')) {
                    $update['performed_by_id'] = (string) ($actor['id'] ?? '');
                }
                if (Schema::hasColumn($table, 'performed_by_name')) {
                    $update['performed_by_name'] = (string) ($actor['name'] ?? 'Admin');
                }

                foreach (array_chunk($ids, 500) as $chunk) {
                    $updated = DB::table($table)
                        ->where('business_id', $businessId)
                        ->whereIn('id', $chunk)
                        ->update($update);
                    $restoredCount += (int) $updated;
                }
            }

            DB::table('business_reset_snapshots')->where('id', $snapshotId)->update([
                'status' => 'RESTORED',
                'restored_by_id' => (string) ($actor['id'] ?? ''),
                'restored_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'restored_by_email' => (string) ($actor['email'] ?? ''),
                'restored_at_ms' => $now,
            ]);

            $this->audit->record(
                $actor,
                'BUSINESS_RESTORE',
                'business',
                $businessId,
                (string) $snapshot->business_name,
                $businessId,
                (string) $snapshot->business_name,
                ['snapshot_id' => $snapshotId, 'status' => 'ACTIVE_SNAPSHOT'],
                ['snapshot_id' => $snapshotId, 'status' => 'RESTORED', 'restored_count' => $restoredCount],
                "Restored full business '{$snapshot->business_name}' from reset backup ({$restoredCount} records restored and queued for device sync)"
            );

            return [
                'ok' => true,
                'restoredCount' => $restoredCount,
                'serverTime' => $now,
                'message' => "Full business '{$snapshot->business_name}' restored ({$restoredCount} records recovered). Connected mobile devices will automatically receive the restored data on next sync.",
            ];
        });
    }

    /**
     * Lists reset snapshots for Admin Panel recovery view.
     */
    public function listSnapshots(?string $businessId = null, int $limit = 50): Collection
    {
        $this->ensureTablesExist();
        $query = DB::table('business_reset_snapshots');
        if ($businessId !== null && $businessId !== '') {
            $query->where('business_id', $businessId);
        }
        return $query->orderByDesc('reset_at_ms')->limit($limit)->get()->map(function ($row) {
            $row->counts = json_decode((string) $row->counts_json, true) ?: $this->emptyCounts();
            return $row;
        });
    }
}
