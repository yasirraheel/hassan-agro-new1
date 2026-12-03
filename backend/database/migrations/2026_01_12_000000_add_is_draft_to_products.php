<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

/**
 * Draft products for CSV purchase imports: an imported line materializes
 * as a product row flagged is_draft inside the Products list. It is not
 * sellable and its stock is unavailable until the line is completed
 * (product form save or Imports approval), which posts the Stock Purchase
 * expense and the vendor payable exactly once.
 *
 * PurchaseImportService::ensureTablesExist() self-heals the same column,
 * so the feature also works on hosts where this migration has not run.
 */
return new class extends Migration
{
    public function up(): void
    {
        if (Schema::hasTable('products') && !Schema::hasColumn('products', 'is_draft')) {
            Schema::table('products', function (Blueprint $table) {
                $table->boolean('is_draft')->default(false);
            });
        }
    }

    public function down(): void
    {
        if (Schema::hasTable('products') && Schema::hasColumn('products', 'is_draft')) {
            Schema::table('products', function (Blueprint $table) {
                $table->dropColumn('is_draft');
            });
        }
    }
};
