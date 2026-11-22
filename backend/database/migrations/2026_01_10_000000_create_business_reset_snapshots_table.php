<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        if (!Schema::hasTable('business_reset_snapshots')) {
            Schema::create('business_reset_snapshots', function (Blueprint $table) {
                $table->string('id', 64)->primary();
                $table->string('business_id', 64)->index();
                $table->string('business_name', 200);
                $table->string('status', 32)->default('ACTIVE_SNAPSHOT')->index(); // ACTIVE_SNAPSHOT | RESTORED
                $table->string('reason', 500)->default('');
                $table->string('source', 32)->default('ADMIN_PANEL'); // ADMIN_PANEL | ANDROID_APP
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
    }

    public function down(): void
    {
        Schema::dropIfExists('business_reset_snapshots');
    }
};
