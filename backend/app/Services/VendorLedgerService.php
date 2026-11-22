<?php

namespace App\Services;

use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Str;

class VendorLedgerService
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
     * Self-healing table creation so Vendor Accounts & Stock Returns work immediately
     * even before php artisan migrate is executed on a live host.
     */
    public function ensureTablesExist(): void
    {
        if ($this->tablesEnsured) {
            return;
        }

        if (Schema::hasTable('products')) {
            Schema::table('products', function (Blueprint $table) {
                if (!Schema::hasColumn('products', 'vendor_id')) {
                    $table->string('vendor_id', 64)->default('')->index();
                }
                if (!Schema::hasColumn('products', 'vendor_name')) {
                    $table->string('vendor_name', 200)->default('');
                }
            });
        }

        if (!Schema::hasTable('vendors')) {
            Schema::create('vendors', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('name', 200);
                $table->string('company_name', 200)->default('');
                $table->string('phone', 64)->default('');
                $table->string('email', 191)->default('');
                $table->text('address')->nullable();
                $table->decimal('opening_balance', 15, 2)->default(0);
                $table->string('opening_proof_path', 500)->nullable();
                $table->text('notes')->nullable();
                $table->string('performed_by_id', 64)->default('');
                $table->string('performed_by_name', 150)->default('');
                $table->bigInteger('created_at_ms')->default(0);
                $table->bigInteger('updated_at_ms')->default(0);
                $table->bigInteger('server_modified_at_ms')->default(0)->index();
                $table->boolean('is_deleted')->default(false)->index();
            });
        }

        if (!Schema::hasTable('vendor_transactions')) {
            Schema::create('vendor_transactions', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('vendor_id', 64)->index();
                $table->string('vendor_name', 200)->default('');
                $table->string('type', 40)->default('VENDOR_PAYMENT')->index();
                $table->decimal('amount', 15, 2)->default(0);
                $table->decimal('signed_amount', 15, 2)->default(0);
                $table->string('payment_method', 80)->default('Cash');
                $table->string('reference_id', 64)->default('')->index();
                $table->string('reference_label', 255)->default('');
                $table->text('notes')->nullable();
                $table->string('proof_path', 500)->nullable();
                $table->string('performed_by_id', 64)->default('');
                $table->string('performed_by_name', 150)->default('');
                $table->bigInteger('transaction_date_millis')->default(0)->index();
                $table->bigInteger('updated_at_ms')->default(0);
                $table->bigInteger('server_modified_at_ms')->default(0)->index();
                $table->boolean('is_deleted')->default(false)->index();
            });
        }

        if (!Schema::hasTable('stock_returns')) {
            Schema::create('stock_returns', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('product_id', 64)->index();
                $table->string('product_name', 200);
                $table->string('vendor_id', 64)->default('')->index();
                $table->string('vendor_name', 200)->default('');
                $table->integer('quantity')->default(0);
                $table->decimal('unit_rate', 15, 2)->default(0);
                $table->decimal('gross_amount', 15, 2)->default(0);
                $table->decimal('deduction_percent', 6, 2)->default(0);
                $table->decimal('deduction_amount', 15, 2)->default(0);
                $table->decimal('cargo_charges', 15, 2)->default(0);
                $table->decimal('net_refund_amount', 15, 2)->default(0);
                $table->string('status', 32)->default('PENDING')->index();
                $table->string('settlement_mode', 32)->default('NONE');
                $table->string('refund_payment_method', 80)->default('');
                $table->string('reason', 255)->default('');
                $table->text('notes')->nullable();
                $table->string('proof_path', 500)->nullable();
                $table->string('settlement_proof_path', 500)->nullable();
                $table->string('performed_by_id', 64)->default('');
                $table->string('performed_by_name', 150)->default('');
                $table->string('approved_by_id', 64)->default('');
                $table->string('approved_by_name', 150)->default('');
                $table->bigInteger('approved_at_ms')->default(0);
                $table->bigInteger('created_at_ms')->default(0);
                $table->bigInteger('updated_at_ms')->default(0);
                $table->bigInteger('server_modified_at_ms')->default(0)->index();
                $table->boolean('is_deleted')->default(false)->index();
            });
        }

        $this->tablesEnsured = true;
    }

    /**
     * Deterministic stock return breakdown matching Android VendorLedgerMath.
     *
     * @return array{gross: float, deduction_percent: float, deduction_amount: float, cargo_charges: float, net_refund: float}
     */
    public function calculateStockReturn(int $quantity, float $unitRate, float $deductionPercent, float $cargoCharges): array
    {
        $qty = max(0, $quantity);
        $rate = max(0.0, $unitRate);
        $gross = round($qty * $rate, 2);
        $pct = max(0.0, min(100.0, $deductionPercent));
        $deduction = round($gross * ($pct / 100.0), 2);
        $cargo = max(0.0, $cargoCharges);
        $net = round(max(0.0, $gross - $deduction - $cargo), 2);

        return [
            'gross' => $gross,
            'deduction_percent' => $pct,
            'deduction_amount' => $deduction,
            'cargo_charges' => $cargo,
            'net_refund' => $net,
        ];
    }

    /**
     * Computes live balance for every active vendor (+ = advance with vendor, - = payable due).
     *
     * @return array<string, float>
     */
    public function computeVendorBalanceMap(?string $businessId = null): array
    {
        $this->ensureTablesExist();
        $vendors = DB::table('vendors')
            ->where('is_deleted', false)
            ->when($businessId && $businessId !== '', fn ($q) => $q->where('business_id', $businessId))
            ->get(['id', 'opening_balance']);

        $txSums = DB::table('vendor_transactions')
            ->select('vendor_id', DB::raw('COALESCE(SUM(signed_amount), 0) as total_signed'))
            ->where('is_deleted', false)
            ->when($businessId && $businessId !== '', fn ($q) => $q->where('business_id', $businessId))
            ->groupBy('vendor_id')
            ->pluck('total_signed', 'vendor_id')
            ->all();

        $map = [];
        foreach ($vendors as $v) {
            $opening = (float) $v->opening_balance;
            $delta = (float) ($txSums[$v->id] ?? 0.0);
            $map[(string) $v->id] = round($opening + $delta, 2);
        }
        return $map;
    }

    /**
     * Computes pending stock return amounts per vendor.
     *
     * @return array<string, float>
     */
    public function computePendingReturnMap(?string $businessId = null): array
    {
        $this->ensureTablesExist();
        $rows = DB::table('stock_returns')
            ->select('vendor_id', DB::raw('COALESCE(SUM(net_refund_amount), 0) as pending_total'))
            ->where('is_deleted', false)
            ->where('status', 'PENDING')
            ->when($businessId && $businessId !== '', fn ($q) => $q->where('business_id', $businessId))
            ->groupBy('vendor_id')
            ->pluck('pending_total', 'vendor_id')
            ->all();

        $map = [];
        foreach ($rows as $vid => $amt) {
            $map[(string) $vid] = round((float) $amt, 2);
        }
        return $map;
    }

    /**
     * Approves a PENDING stock return inside a DB transaction with duplicate protection.
     *
     * @return array{ok: bool, message: string}
     */
    public function approveStockReturn(
        string $returnId,
        string $settlementMode,
        string $refundPaymentMethod,
        string $settlementNotes,
        ?string $settlementProofPath,
        array $actor
    ): array {
        $this->ensureTablesExist();

        return DB::transaction(function () use (
            $returnId, $settlementMode, $refundPaymentMethod, $settlementNotes, $settlementProofPath, $actor
        ) {
            $existing = DB::table('stock_returns')->where('id', $returnId)->where('is_deleted', false)->first();
            if (!$existing) {
                return ['ok' => false, 'message' => 'Stock return record not found.'];
            }
            if (strtoupper((string) $existing->status) !== 'PENDING') {
                return ['ok' => false, 'message' => 'This stock return is already ' . strtolower((string) $existing->status) . '.'];
            }

            $mode = strtoupper($settlementMode) === 'VENDOR_CREDIT' ? 'VENDOR_CREDIT' : 'DIRECT_REFUND';
            if ($mode === 'VENDOR_CREDIT' && trim((string) $existing->vendor_id) === '') {
                return ['ok' => false, 'message' => 'No vendor is linked to this return. Choose Direct Refund Received instead.'];
            }

            $now = $this->nowMs();
            $resolvedMethod = $mode === 'VENDOR_CREDIT'
                ? 'Vendor Account Credit'
                : (trim($refundPaymentMethod) !== '' ? trim($refundPaymentMethod) : 'Cash');

            $combinedNotes = trim((string) ($existing->notes ?? ''));
            if (trim($settlementNotes) !== '') {
                $combinedNotes = ($combinedNotes !== '' ? $combinedNotes . ' | ' : '') . 'Settlement: ' . trim($settlementNotes);
            }

            $update = [
                'status' => 'APPROVED',
                'settlement_mode' => $mode,
                'refund_payment_method' => $resolvedMethod,
                'notes' => $combinedNotes,
                'settlement_proof_path' => $settlementProofPath ?: $existing->settlement_proof_path,
                'approved_by_id' => (string) ($actor['id'] ?? ''),
                'approved_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'approved_at_ms' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ];
            DB::table('stock_returns')->where('id', $returnId)->update($update);
            $after = DB::table('stock_returns')->where('id', $returnId)->first();

            $netAmt = (float) $existing->net_refund_amount;
            if (trim((string) $existing->vendor_id) !== '' && $netAmt > 0.0) {
                $txType = $mode === 'VENDOR_CREDIT' ? 'STOCK_RETURN_CREDIT' : 'STOCK_RETURN_REFUND';
                $already = DB::table('vendor_transactions')
                    ->where('reference_id', $existing->id)
                    ->where('type', $txType)
                    ->where('is_deleted', false)
                    ->first();

                if (!$already) {
                    $txId = (string) Str::uuid();
                    $txRow = [
                        'id' => $txId,
                        'business_id' => (string) $existing->business_id,
                        'vendor_id' => (string) $existing->vendor_id,
                        'vendor_name' => (string) $existing->vendor_name,
                        'type' => $txType,
                        'amount' => $netAmt,
                        'signed_amount' => $mode === 'VENDOR_CREDIT' ? $netAmt : 0.0,
                        'payment_method' => $resolvedMethod,
                        'reference_id' => (string) $existing->id,
                        'reference_label' => "Return: {$existing->product_name} ({$existing->quantity} units)",
                        'notes' => trim($settlementNotes) !== '' ? trim($settlementNotes) : ((string) $existing->reason ?: 'Approved stock return'),
                        'proof_path' => $settlementProofPath ?: $existing->proof_path,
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
                        (string) $existing->business_id,
                        null,
                        null,
                        $txRow,
                        $mode === 'VENDOR_CREDIT'
                            ? "Credited +" . number_format($netAmt, 0) . " to vendor {$existing->vendor_name} from approved stock return"
                            : "Logged direct refund of " . number_format($netAmt, 0) . " from {$existing->vendor_name} ({$resolvedMethod})"
                    );
                }
            }

            $this->audit->record(
                $actor,
                'APPROVE',
                'stock_return',
                $returnId,
                "{$existing->product_name} ({$existing->quantity} units)",
                (string) $existing->business_id,
                null,
                $existing,
                $after,
                "Approved stock return for {$existing->product_name} ({$existing->quantity} units, Net: " . number_format($netAmt, 0) . ", {$mode})"
            );

            return [
                'ok' => true,
                'message' => $mode === 'VENDOR_CREDIT'
                    ? "Return approved & +" . number_format($netAmt, 0) . " credited to {$existing->vendor_name}."
                    : "Return approved & " . number_format($netAmt, 0) . " direct refund recorded.",
            ];
        });
    }

    /**
     * Rejects a PENDING stock return and restores the returned units back to product stock.
     *
     * @return array{ok: bool, message: string}
     */
    public function rejectStockReturn(string $returnId, string $reason, array $actor): array
    {
        $this->ensureTablesExist();

        return DB::transaction(function () use ($returnId, $reason, $actor) {
            $existing = DB::table('stock_returns')->where('id', $returnId)->where('is_deleted', false)->first();
            if (!$existing) {
                return ['ok' => false, 'message' => 'Stock return record not found.'];
            }
            if (strtoupper((string) $existing->status) !== 'PENDING') {
                return ['ok' => false, 'message' => 'Only pending returns can be rejected.'];
            }

            $now = $this->nowMs();
            $combinedNotes = trim((string) ($existing->notes ?? ''));
            if (trim($reason) !== '') {
                $combinedNotes = ($combinedNotes !== '' ? $combinedNotes . ' | ' : '') . 'Rejected: ' . trim($reason);
            }

            DB::table('stock_returns')->where('id', $returnId)->update([
                'status' => 'REJECTED',
                'settlement_mode' => 'NONE',
                'notes' => $combinedNotes,
                'approved_by_id' => (string) ($actor['id'] ?? ''),
                'approved_by_name' => (string) ($actor['name'] ?? 'Admin'),
                'approved_at_ms' => $now,
                'updated_at_ms' => $now,
                'server_modified_at_ms' => $now,
            ]);
            $after = DB::table('stock_returns')->where('id', $returnId)->first();

            // Restore units back into product stock
            $product = DB::table('products')->where('id', $existing->product_id)->first();
            if ($product) {
                $newQty = (int) $product->stock_qty + (int) $existing->quantity;
                DB::table('products')->where('id', $product->id)->update([
                    'stock_qty' => $newQty,
                    'performed_by_id' => (string) ($actor['id'] ?? ''),
                    'performed_by_name' => (string) ($actor['name'] ?? 'Admin'),
                    'updated_at_ms' => $now,
                    'server_modified_at_ms' => $now,
                ]);
            }

            $this->audit->record(
                $actor,
                'REJECT',
                'stock_return',
                $returnId,
                "{$existing->product_name} ({$existing->quantity} units)",
                (string) $existing->business_id,
                null,
                $existing,
                $after,
                "Rejected stock return for {$existing->product_name} & restored {$existing->quantity} units back to stock"
            );

            return [
                'ok' => true,
                'message' => "Return rejected & {$existing->quantity} units restored to {$existing->product_name}.",
            ];
        });
    }
}
