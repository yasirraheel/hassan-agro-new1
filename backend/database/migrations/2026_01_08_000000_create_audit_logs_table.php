<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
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
    }

    public function down(): void
    {
        Schema::dropIfExists('audit_logs');
    }
};
