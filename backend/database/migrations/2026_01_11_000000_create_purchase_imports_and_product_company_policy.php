<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        if (Schema::hasTable('products')) {
            Schema::table('products', function (Blueprint $table) {
                if (!Schema::hasColumn('products', 'company')) {
                    $table->string('company', 200)->default('');
                }
                if (!Schema::hasColumn('products', 'policy')) {
                    // Internal supplier policy text from purchase invoices.
                    // Never rendered on customer-facing invoices.
                    $table->string('policy', 255)->default('');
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
    }

    public function down(): void
    {
        Schema::dropIfExists('purchase_import_items');
        Schema::dropIfExists('purchase_imports');
        if (Schema::hasTable('products')) {
            Schema::table('products', function (Blueprint $table) {
                if (Schema::hasColumn('products', 'policy')) {
                    $table->dropColumn('policy');
                }
                if (Schema::hasColumn('products', 'company')) {
                    $table->dropColumn('company');
                }
            });
        }
    }
};
