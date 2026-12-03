<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

/**
 * Dynamic pricing tiers (Round 18).
 *
 * Until now every business had exactly four pricing tiers (MRP,
 * Distributor, Wholesaler, Retail): fixed ids, editable display names
 * (businesses.pricing_tier_labels_json), editable step percentages
 * (businesses.pricing_rules_json) and four fixed price columns on
 * products. Businesses name their buyer levels differently (Dealer,
 * Field Officer, Sales Officer, FO...) and need as many or as few
 * levels as their trade uses, so tiers are now a per-business LIST:
 *
 *   businesses.pricing_tiers_json - JSON array, in chain order:
 *       [{"id":"RETAIL","name":"Retail","step":12}, ...]
 *     - "id" is the stable tier identity. The four historical tiers
 *       keep their legacy ids (MRP / DISTRIBUTOR / WHOLESALER /
 *       RETAIL) so every existing customer.pricing_tier value and
 *       invoice.pricing_tier value keeps pointing at the same tier;
 *       renaming a tier only changes "name", never the id.
 *     - "step" is the tier's markup percent over the cost + owner
 *       margin floor, exactly the semantics the old per-tier step
 *       fields had (suggested price = floor x (1 + step/100)).
 *     - List order is the display order everywhere; the FIRST tier
 *       is the POS fallback tier when no customer is picked (today
 *       that is Retail, and the seeded order below keeps Retail
 *       first, so nothing changes for existing businesses).
 *
 *   products.tier_prices_json - JSON object {tierId: price} holding
 *     the product's price for every tier of its business. The four
 *     legacy price columns stay in place and are kept mirrored for
 *     the four legacy tier ids on every save, so older app builds
 *     keep working during the transition.
 *
 * Backfill (idempotent - only rows whose new column is still empty
 * are touched, so re-running this migration changes nothing):
 *   - Each business gets its tier list derived from its CURRENT
 *     custom labels and CURRENT step percentages, in the historical
 *     order Retail, Wholesaler, Distributor, MRP.
 *   - Each product gets its tier price map from its four legacy
 *     price columns, keyed by the legacy tier ids.
 */
return new class extends Migration
{
    /** Historical tier order: the order the app has always listed them. */
    private const LEGACY_ORDER = ['RETAIL', 'WHOLESALER', 'DISTRIBUTOR', 'MRP'];

    private const DEFAULT_LABELS = [
        'MRP' => 'MRP',
        'DISTRIBUTOR' => 'Distributor',
        'WHOLESALER' => 'Wholesaler',
        'RETAIL' => 'Retail',
    ];

    private const DEFAULT_STEPS = [
        'DISTRIBUTOR' => 0.0,
        'WHOLESALER' => 5.0,
        'RETAIL' => 12.0,
        'MRP' => 20.0,
    ];

    private const LEGACY_PRICE_COLUMNS = [
        'MRP' => 'mrp_price',
        'DISTRIBUTOR' => 'distributor_price',
        'WHOLESALER' => 'wholesaler_price',
        'RETAIL' => 'retail_price',
    ];

    public function up(): void
    {
        if (Schema::hasTable('businesses') && !Schema::hasColumn('businesses', 'pricing_tiers_json')) {
            Schema::table('businesses', function (Blueprint $table) {
                $table->text('pricing_tiers_json')->nullable();
            });
        }
        if (Schema::hasTable('products') && !Schema::hasColumn('products', 'tier_prices_json')) {
            Schema::table('products', function (Blueprint $table) {
                $table->text('tier_prices_json')->nullable();
            });
        }

        if (Schema::hasTable('businesses') && Schema::hasColumn('businesses', 'pricing_tiers_json')) {
            $this->backfillBusinesses();
        }
        if (Schema::hasTable('products') && Schema::hasColumn('products', 'tier_prices_json')) {
            $this->backfillProducts();
        }
    }

    public function down(): void
    {
        if (Schema::hasTable('products') && Schema::hasColumn('products', 'tier_prices_json')) {
            Schema::table('products', function (Blueprint $table) {
                $table->dropColumn('tier_prices_json');
            });
        }
        if (Schema::hasTable('businesses') && Schema::hasColumn('businesses', 'pricing_tiers_json')) {
            Schema::table('businesses', function (Blueprint $table) {
                $table->dropColumn('pricing_tiers_json');
            });
        }
    }

    private function backfillBusinesses(): void
    {
        $presets = config('sync.business_presets', []);
        DB::table('businesses')->orderBy('id')->chunkById(200, function ($businesses) use ($presets) {
            foreach ($businesses as $biz) {
                $existing = trim((string) ($biz->pricing_tiers_json ?? ''));
                if ($existing !== '') {
                    continue; // Idempotent: never overwrite a stored list.
                }
                $preset = $presets[strtoupper((string) ($biz->business_type ?? 'GENERAL'))]
                    ?? $presets['GENERAL']
                    ?? [];
                $labels = self::DEFAULT_LABELS;
                foreach (($preset['pricing_tier_labels'] ?? []) as $key => $label) {
                    $labels[strtoupper((string) $key)] = (string) $label;
                }
                $storedLabels = !empty($biz->pricing_tier_labels_json)
                    ? json_decode((string) $biz->pricing_tier_labels_json, true)
                    : null;
                if (is_array($storedLabels)) {
                    foreach ($storedLabels as $key => $label) {
                        $label = trim((string) $label);
                        if ($label !== '') {
                            $labels[strtoupper((string) $key)] = $label;
                        }
                    }
                }
                $steps = self::DEFAULT_STEPS;
                $rules = !empty($biz->pricing_rules_json)
                    ? json_decode((string) $biz->pricing_rules_json, true)
                    : null;
                if (is_array($rules)) {
                    $steps['DISTRIBUTOR'] = max(0.0, (float) ($rules['distributorStep'] ?? $steps['DISTRIBUTOR']));
                    $steps['WHOLESALER'] = max(0.0, (float) ($rules['wholesalerStep'] ?? $steps['WHOLESALER']));
                    $steps['RETAIL'] = max(0.0, (float) ($rules['retailStep'] ?? $steps['RETAIL']));
                    $steps['MRP'] = max(0.0, (float) ($rules['mrpStep'] ?? $steps['MRP']));
                }
                $tiers = [];
                foreach (self::LEGACY_ORDER as $id) {
                    $tiers[] = [
                        'id' => $id,
                        'name' => $labels[$id] ?? $id,
                        'step' => $steps[$id] ?? 0.0,
                    ];
                }
                DB::table('businesses')->where('id', $biz->id)->update([
                    'pricing_tiers_json' => json_encode($tiers),
                ]);
            }
        });
    }

    private function backfillProducts(): void
    {
        DB::table('products')->orderBy('id')->chunkById(500, function ($products) {
            foreach ($products as $product) {
                $existing = trim((string) ($product->tier_prices_json ?? ''));
                if ($existing !== '') {
                    continue; // Idempotent: never overwrite a stored map.
                }
                $map = [];
                foreach (self::LEGACY_PRICE_COLUMNS as $tierId => $column) {
                    $map[$tierId] = (float) ($product->{$column} ?? 0);
                }
                DB::table('products')->where('id', $product->id)->update([
                    'tier_prices_json' => json_encode($map),
                ]);
            }
        });
    }
};
