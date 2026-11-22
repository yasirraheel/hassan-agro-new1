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
    }

    public function down(): void
    {
        Schema::dropIfExists('stock_returns');
        Schema::dropIfExists('vendor_transactions');
        Schema::dropIfExists('vendors');
        if (Schema::hasTable('products')) {
            Schema::table('products', function (Blueprint $table) {
                if (Schema::hasColumn('products', 'vendor_id')) {
                    $table->dropColumn('vendor_id');
                }
                if (Schema::hasColumn('products', 'vendor_name')) {
                    $table->dropColumn('vendor_name');
                }
            });
        }
    }
};
