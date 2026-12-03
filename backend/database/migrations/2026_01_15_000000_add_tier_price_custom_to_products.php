<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/**
 * Per-tier Auto / Custom price flags (Round 19).
 *
 * Until now a product's per-tier selling prices were frozen numbers
 * in products.tier_prices_json: the product form's calculator wrote
 * its suggestions into storage on every save, so when a business
 * later changed a tier's step % (or added a new tier), nothing moved
 * until someone opened every product and pressed Recalculate.
 *
 * Prices are now resolved at READ time (PricingTierService::
 * resolvedPriceMap): a tier marked Custom keeps its stored price
 * forever; a tier marked Auto always shows the live suggestion from
 * the product's current cost, the business's current margin and the
 * tier's current step. This migration adds the flag storage:
 *
 *   products.tier_price_custom_json - JSON object {tierId: true}
 *     holding ONLY the Custom tiers of that product. "{}" means
 *     "flags recorded, every tier is Auto"; NULL means "never
 *     recorded" (every row that predates this migration starts
 *     NULL and is backfilled below).
 *
 * Backfill inference (idempotent - only rows whose new column is
 * still NULL are touched, so re-running changes nothing): for each
 * product and each tier of its business, compare the stored price
 * with the live suggestion computed from the product's cost, the
 * business's margin rules and the tier's step. A stored price that
 * is set and differs from the suggestion by more than one rupee
 * was typed by the user - Custom. Anything else (equal to the
 * suggestion within the one-rupee rounding tolerance, or no stored
 * price) followed the calculator - Auto. The tolerance exists
 * because suggestions are whole rupees (Round 9) while older
 * stored prices can carry a sub-rupee artifact (1102.50 stored
 * where today's suggestion is 1103): that is rounding, not a
 * deliberate user price.
 *
 * The inference logic is inlined here on purpose, like the Round 18
 * migration: a migration must keep meaning the same thing even if
 * the service class evolves later.
 */
return new class extends Migration
{
    /** Historical tier order (see the Round 18 migration). */
    private const LEGACY_ORDER = ['RETAIL', 'WHOLESALER', 'DISTRIBUTOR', 'MRP'];

    private const LEGACY_PRICE_COLUMNS = [
        'MRP' => 'mrp_price',
        'DISTRIBUTOR' => 'distributor_price',
        'WHOLESALER' => 'wholesaler_price',
        'RETAIL' => 'retail_price',
    ];

    private const LEGACY_STEP_KEYS = [
        'DISTRIBUTOR' => 'distributorStep',
        'WHOLESALER' => 'wholesalerStep',
        'RETAIL' => 'retailStep',
        'MRP' => 'mrpStep',
    ];

    private const DEFAULT_STEPS = [
        'DISTRIBUTOR' => 0.0,
        'WHOLESALER' => 5.0,
        'RETAIL' => 12.0,
        'MRP' => 20.0,
    ];

    /** One rupee: the rounding tolerance of the inference. */
    private const TOLERANCE = 1.0;

    public function up(): void
    {
        if (Schema::hasTable('products') && !Schema::hasColumn('products', 'tier_price_custom_json')) {
            Schema::table('products', function (Blueprint $table) {
                $table->text('tier_price_custom_json')->nullable();
            });
        }

        if (Schema::hasTable('products') && Schema::hasColumn('products', 'tier_price_custom_json')) {
            $this->backfillProducts();
        }
    }

    public function down(): void
    {
        if (Schema::hasTable('products') && Schema::hasColumn('products', 'tier_price_custom_json')) {
            Schema::table('products', function (Blueprint $table) {
                $table->dropColumn('tier_price_custom_json');
            });
        }
    }

    private function backfillProducts(): void
    {
        $businesses = [];
        if (Schema::hasTable('businesses')) {
            foreach (DB::table('businesses')->get() as $biz) {
                $businesses[(string) $biz->id] = $biz;
            }
        }

        DB::table('products')->orderBy('id')->chunkById(500, function ($products) use ($businesses) {
            foreach ($products as $product) {
                if (($product->tier_price_custom_json ?? null) !== null) {
                    continue; // Idempotent: never overwrite recorded flags.
                }
                $biz = $businesses[(string) ($product->business_id ?? '')] ?? null;
                $flags = $this->inferFlags($product, $biz);
                DB::table('products')->where('id', $product->id)->update([
                    'tier_price_custom_json' => json_encode((object) $flags),
                ]);
            }
        });
    }

    /**
     * The product's business tier list: the stored dynamic list
     * when present, otherwise the four legacy tiers with steps from
     * the pricing rules - the same resolution PricingTierService
     * performs, reduced to what the inference needs (ids + steps).
     *
     * @return array<int, array{id: string, step: float}>
     */
    private function tiersFor(?object $biz): array
    {
        if ($biz !== null && !empty($biz->pricing_tiers_json)) {
            $decoded = json_decode((string) $biz->pricing_tiers_json, true);
            if (is_array($decoded) && $decoded !== []) {
                $tiers = [];
                $seen = [];
                foreach ($decoded as $entry) {
                    if (!is_array($entry)) {
                        continue;
                    }
                    $id = strtoupper(trim((string) ($entry['id'] ?? '')));
                    if ($id === '' || isset($seen[$id])) {
                        continue;
                    }
                    $seen[$id] = true;
                    $tiers[] = ['id' => $id, 'step' => max(0.0, (float) ($entry['step'] ?? 0))];
                }
                if ($tiers !== []) {
                    return $tiers;
                }
            }
        }
        $steps = self::DEFAULT_STEPS;
        $rules = ($biz !== null && !empty($biz->pricing_rules_json))
            ? json_decode((string) $biz->pricing_rules_json, true)
            : null;
        if (is_array($rules)) {
            foreach (self::LEGACY_STEP_KEYS as $tierId => $ruleKey) {
                if (isset($rules[$ruleKey])) {
                    $steps[$tierId] = max(0.0, (float) $rules[$ruleKey]);
                }
            }
        }
        $tiers = [];
        foreach (self::LEGACY_ORDER as $id) {
            $tiers[] = ['id' => $id, 'step' => $steps[$id] ?? 0.0];
        }
        return $tiers;
    }

    /**
     * @return array{0: string, 1: float} margin mode + value
     */
    private function marginFor(?object $biz): array
    {
        $mode = 'PERCENT';
        $value = 5.0;
        $rules = ($biz !== null && !empty($biz->pricing_rules_json))
            ? json_decode((string) $biz->pricing_rules_json, true)
            : null;
        if (is_array($rules)) {
            if (!empty($rules['ownerMarginMode'])) {
                $mode = strtoupper((string) $rules['ownerMarginMode']);
            }
            if (isset($rules['ownerMarginValue'])) {
                $value = max(0.0, (float) $rules['ownerMarginValue']);
            }
        }
        return [$mode, $value];
    }

    /**
     * The inference itself. Returns a map holding only the Custom
     * tiers ({tierId: true}); an empty map means "recorded, all
     * Auto" and is written as {} via the (object) cast on write.
     *
     * @return array<string, bool>
     */
    private function inferFlags(object $product, ?object $biz): array
    {
        $tiers = $this->tiersFor($biz);
        [$mode, $margin] = $this->marginFor($biz);

        // Effective stored prices: the tier map merged over the
        // legacy columns (stored values win).
        $stored = [];
        foreach (self::LEGACY_PRICE_COLUMNS as $tierId => $column) {
            $stored[$tierId] = (float) ($product->{$column} ?? 0);
        }
        if (!empty($product->tier_prices_json)) {
            $decoded = json_decode((string) $product->tier_prices_json, true);
            if (is_array($decoded)) {
                foreach ($decoded as $tierId => $price) {
                    $stored[strtoupper((string) $tierId)] = (float) $price;
                }
            }
        }

        $cost = max(0.0, (float) ($product->purchase_price ?? 0));
        $floor = $mode === 'FLAT' ? $cost + $margin : $cost * (1.0 + $margin / 100.0);

        $flags = [];
        foreach ($tiers as $tier) {
            $price = (float) ($stored[$tier['id']] ?? 0);
            if ($price <= 0) {
                continue;
            }
            $suggestion = round($floor * (1.0 + max(0.0, $tier['step']) / 100.0));
            if (abs($price - $suggestion) > self::TOLERANCE) {
                $flags[$tier['id']] = true;
            }
        }
        return $flags;
    }
};
