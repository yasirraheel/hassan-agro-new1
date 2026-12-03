<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * Customer dues snapshot on sales invoices (Round 13).
 *
 * When a sale is created for a saved customer, the app snapshots the
 * customer's outstanding dues at that moment onto the invoice:
 *   previous_dues = outstanding balance immediately before this sale
 *                   (customer opening balance + balance_due of all the
 *                   customer's earlier non-returned invoices - the same
 *                   figure the customer card / ledger shows)
 *   total_dues    = previous_dues + this invoice's unpaid amount
 *                   (its balance_due at creation)
 *
 * The snapshot is historical: later payments or sales never rewrite it,
 * so reprinting an old invoice always shows the dues as of that invoice.
 * Both columns stay NULL for walk-in sales (no saved customer linked)
 * and for invoices created before this feature; NULL means "no dues
 * lines on the document".
 */
return new class extends Migration
{
    public function up(): void
    {
        if (Schema::hasTable('invoices')) {
            Schema::table('invoices', function (Blueprint $table) {
                if (!Schema::hasColumn('invoices', 'previous_dues')) {
                    $table->decimal('previous_dues', 14, 2)->nullable();
                }
                if (!Schema::hasColumn('invoices', 'total_dues')) {
                    $table->decimal('total_dues', 14, 2)->nullable();
                }
            });
        }
    }

    public function down(): void
    {
        if (Schema::hasTable('invoices')) {
            Schema::table('invoices', function (Blueprint $table) {
                if (Schema::hasColumn('invoices', 'total_dues')) {
                    $table->dropColumn('total_dues');
                }
                if (Schema::hasColumn('invoices', 'previous_dues')) {
                    $table->dropColumn('previous_dues');
                }
            });
        }
    }
};
