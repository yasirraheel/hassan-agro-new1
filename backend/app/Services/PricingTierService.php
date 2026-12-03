<?php

namespace App\Services;

/**
 * Dynamic pricing tiers (Round 18).
 *
 * A business's pricing tiers are a per-business LIST stored in
 * businesses.pricing_tiers_json:
 *   [{"id":"RETAIL","name":"Retail","step":12}, ...]
 *
 * - "id" is the stable identity stored on customers.pricing_tier and
 *   invoices.pricing_tier and used as the key of a product's price
 *   map (products.tier_prices_json). The four historical tiers keep
 *   their legacy ids (MRP / DISTRIBUTOR / WHOLESALER / RETAIL);
 *   user-created tiers get generated ids ("T" + random hex). A
 *   rename changes only "name" - links never break.
 * - "step" is the tier's markup percent over the cost + owner-margin
 *   floor (suggested price = floor x (1 + step/100)) - exactly the
 *   semantics the old fixed step fields always had.
 * - List order is the display order everywhere. The FIRST tier is
 *   the POS fallback when no customer is picked; the seeded order
 *   (Retail, Wholesaler, Distributor, MRP) keeps Retail first, so
 *   existing businesses see no behaviour change until they edit.
 *
 * When pricing_tiers_json is empty (a database that has not run the
 * Round 18 migration yet, or a row written by an older build), the
 * list is derived from the legacy label/step fields, so every reader
 * keeps working. Writers (app Customize, panel business form) store
 * the list AND keep the legacy label/step fields mirrored for the
 * legacy ids still present, so older builds stay consistent.
 *
 * Deleting a tier (decided rule, identical in app and panel): the
 * delete is allowed; customers assigned to the deleted tier are
 * reassigned to the first remaining tier, and the tier's prices are
 * dropped from every product's price map (a deleted legacy tier's
 * legacy price column is zeroed). A business must always keep at
 * least one tier - deleting the last one is refused.
 */
class PricingTierService
{
    /** Historical tier order: the order the app has always listed them. */
    public const LEGACY_ORDER = ['RETAIL', 'WHOLESALER', 'DISTRIBUTOR', 'MRP'];

    public const LEGACY_PRICE_COLUMNS = [
        'MRP' => 'mrp_price',
        'DISTRIBUTOR' => 'distributor_price',
        'WHOLESALER' => 'wholesaler_price',
        'RETAIL' => 'retail_price',
    ];

    public const LEGACY_STEP_KEYS = [
        'DISTRIBUTOR' => 'distributorStep',
        'WHOLESALER' => 'wholesalerStep',
        'RETAIL' => 'retailStep',
        'MRP' => 'mrpStep',
    ];

    public const DEFAULT_LABELS = [
        'MRP' => 'MRP',
        'DISTRIBUTOR' => 'Distributor',
        'WHOLESALER' => 'Wholesaler',
        'RETAIL' => 'Retail',
    ];

    public const DEFAULT_STEPS = [
        'DISTRIBUTOR' => 0.0,
        'WHOLESALER' => 5.0,
        'RETAIL' => 12.0,
        'MRP' => 20.0,
    ];

    public static function isLegacyTierId(string $id): bool
    {
        return in_array(strtoupper($id), self::LEGACY_ORDER, true);
    }

    public static function newTierId(): string
    {
        return 'T' . strtoupper(substr(bin2hex(random_bytes(5)), 0, 10));
    }

    /**
     * The business's tier list: the stored dynamic list when present,
     * otherwise derived from the legacy label/step fields (with the
     * industry preset's labels as the base, like every other reader).
     *
     * @param  object|array|null  $business  Row with pricing_tiers_json /
     *                                       pricing_tier_labels_json /
     *                                       pricing_rules_json / business_type.
     * @return array<int, array{id: string, name: string, step: float}>
     */
    public static function resolveTiers($business): array
    {
        if ($business === null) {
            return self::defaultTiers();
        }
        $get = static function (string $key) use ($business) {
            if (is_array($business)) {
                return $business[$key] ?? null;
            }
            return $business->{$key} ?? null;
        };

        $stored = self::decodeTierList($get('pricing_tiers_json'));
        if ($stored !== []) {
            return $stored;
        }

        $presets = config('sync.business_presets', []);
        $preset = $presets[strtoupper((string) ($get('business_type') ?? 'GENERAL'))]
            ?? $presets['GENERAL']
            ?? [];
        $labels = self::DEFAULT_LABELS;
        foreach (($preset['pricing_tier_labels'] ?? []) as $key => $label) {
            $labels[strtoupper((string) $key)] = (string) $label;
        }
        $storedLabels = !empty($get('pricing_tier_labels_json'))
            ? json_decode((string) $get('pricing_tier_labels_json'), true)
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
        $rules = !empty($get('pricing_rules_json'))
            ? json_decode((string) $get('pricing_rules_json'), true)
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
            $tiers[] = ['id' => $id, 'name' => $labels[$id] ?? $id, 'step' => $steps[$id] ?? 0.0];
        }
        return $tiers;
    }

    /**
     * @return array<int, array{id: string, name: string, step: float}>
     */
    public static function defaultTiers(): array
    {
        $tiers = [];
        foreach (self::LEGACY_ORDER as $id) {
            $tiers[] = [
                'id' => $id,
                'name' => self::DEFAULT_LABELS[$id] ?? $id,
                'step' => self::DEFAULT_STEPS[$id] ?? 0.0,
            ];
        }
        return $tiers;
    }

    /**
     * Decode + sanitize a stored tier list. Invalid entries are
     * dropped, ids are deduplicated, names fall back to the id.
     *
     * @return array<int, array{id: string, name: string, step: float}>
     */
    public static function decodeTierList($json): array
    {
        if (is_array($json)) {
            $raw = $json;
        } elseif (is_string($json) && trim($json) !== '') {
            $raw = json_decode($json, true);
        } else {
            return [];
        }
        if (!is_array($raw)) {
            return [];
        }
        $tiers = [];
        $seen = [];
        foreach ($raw as $entry) {
            if (!is_array($entry)) {
                continue;
            }
            $id = strtoupper(trim((string) ($entry['id'] ?? '')));
            if ($id === '' || isset($seen[$id])) {
                continue;
            }
            $seen[$id] = true;
            $name = trim((string) ($entry['name'] ?? ''));
            $tiers[] = [
                'id' => $id,
                'name' => $name !== '' ? $name : $id,
                'step' => max(0.0, (float) ($entry['step'] ?? 0)),
            ];
        }
        return $tiers;
    }

    /**
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     */
    public static function encodeTierList(array $tiers): string
    {
        $out = [];
        foreach ($tiers as $tier) {
            $out[] = [
                'id' => (string) $tier['id'],
                'name' => (string) $tier['name'],
                'step' => (float) $tier['step'],
            ];
        }
        return json_encode($out) ?: '[]';
    }

    /**
     * Display name for a tier id within a business's list. Unknown
     * ids (a tier deleted after an invoice was written, or a legacy
     * value on an old record) fall back to the legacy label, then to
     * the raw id, so historical documents always print something
     * sensible.
     *
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     */
    public static function tierName(array $tiers, string $tierId): string
    {
        $needle = strtoupper(trim($tierId));
        foreach ($tiers as $tier) {
            if (strtoupper((string) $tier['id']) === $needle) {
                return (string) $tier['name'];
            }
        }
        return self::DEFAULT_LABELS[$needle] ?? ($tierId !== '' ? $tierId : 'Retail');
    }

    /**
     * The id a stored tier reference resolves to inside the list:
     * itself when present, otherwise the first tier (the fallback).
     *
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     */
    public static function resolveTierId(array $tiers, string $tierId): string
    {
        $needle = strtoupper(trim($tierId));
        foreach ($tiers as $tier) {
            if (strtoupper((string) $tier['id']) === $needle) {
                return (string) $tier['id'];
            }
        }
        return (string) ($tiers[0]['id'] ?? 'RETAIL');
    }

    /**
     * A product's price map from its four legacy columns.
     *
     * @param  object|array  $product
     * @return array<string, float>
     */
    public static function legacyPriceMap($product): array
    {
        $get = static function (string $key) use ($product) {
            if (is_array($product)) {
                return $product[$key] ?? null;
            }
            return $product->{$key} ?? null;
        };
        $map = [];
        foreach (self::LEGACY_PRICE_COLUMNS as $tierId => $column) {
            $map[$tierId] = (float) ($get($column) ?? 0);
        }
        return $map;
    }

    /**
     * A product's effective price map: the stored tier_prices_json
     * merged over the legacy columns (stored values win; legacy
     * columns fill any legacy tier the map does not carry).
     *
     * @param  object|array  $product
     * @return array<string, float>
     */
    public static function effectivePriceMap($product): array
    {
        $get = static function (string $key) use ($product) {
            if (is_array($product)) {
                return $product[$key] ?? null;
            }
            return $product->{$key} ?? null;
        };
        $map = self::legacyPriceMap($product);
        $stored = $get('tier_prices_json');
        if (is_string($stored) && trim($stored) !== '') {
            $decoded = json_decode($stored, true);
            if (is_array($decoded)) {
                foreach ($decoded as $tierId => $price) {
                    $map[strtoupper((string) $tierId)] = (float) $price;
                }
            }
        } elseif (is_array($stored)) {
            foreach ($stored as $tierId => $price) {
                $map[strtoupper((string) $tierId)] = (float) $price;
            }
        }
        return $map;
    }

    /**
     * The price a product sells at for a tier: its mapped price,
     * falling back to the first tier's mapped price, then to the
     * legacy retail column (the historical default).
     *
     * @param  object|array  $product
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     */
    public static function priceForTier($product, string $tierId, array $tiers): float
    {
        $map = self::effectivePriceMap($product);
        $needle = strtoupper(trim($tierId));
        if (isset($map[$needle])) {
            return (float) $map[$needle];
        }
        $firstId = strtoupper((string) ($tiers[0]['id'] ?? 'RETAIL'));
        if (isset($map[$firstId])) {
            return (float) $map[$firstId];
        }
        return (float) (is_array($product) ? ($product['retail_price'] ?? 0) : ($product->retail_price ?? 0));
    }

    /**
     * Round 19: how far a stored price may sit from the live
     * suggestion and still count as calculator-made (Auto). Whole
     * rupees only: suggestions are whole rupees (Round 9), and older
     * stored prices can carry a sub-rupee rounding artifact (the
     * pre-Round-9 calculator stored 1102.50 where today's suggestion
     * is 1103), so a difference of one rupee or less is rounding,
     * never a deliberate user price.
     */
    public const CUSTOM_TOLERANCE = 1.0;

    /**
     * The business's owner margin (mode + value) from its pricing
     * rules, with the historical defaults.
     *
     * @param  object|array|null  $business
     * @return array{0: string, 1: float}
     */
    public static function businessMargin($business): array
    {
        $mode = 'PERCENT';
        $value = 5.0;
        $raw = null;
        if (is_array($business)) {
            $raw = $business['pricing_rules_json'] ?? null;
        } elseif (is_object($business)) {
            $raw = $business->pricing_rules_json ?? null;
        }
        if (is_string($raw) && trim($raw) !== '') {
            $decoded = json_decode($raw, true);
            if (is_array($decoded)) {
                if (!empty($decoded['ownerMarginMode'])) {
                    $mode = strtoupper((string) $decoded['ownerMarginMode']);
                }
                if (isset($decoded['ownerMarginValue'])) {
                    $value = max(0.0, (float) $decoded['ownerMarginValue']);
                }
            }
        }
        return [$mode, $value];
    }

    /**
     * Live calculator suggestions for one product in its business:
     * the product's CURRENT purchase cost run through the business's
     * CURRENT margin settings and CURRENT tier steps.
     *
     * @param  object|array  $product
     * @param  object|array|null  $business
     * @param  array<int, array{id: string, name: string, step: float}>|null  $tiers
     * @return array<string, float>
     */
    public static function suggestionsFor($product, $business, ?array $tiers = null): array
    {
        $tiers = $tiers ?? self::resolveTiers($business);
        [$mode, $value] = self::businessMargin($business);
        $cost = is_array($product)
            ? (float) ($product['purchase_price'] ?? 0)
            : (float) ($product->purchase_price ?? 0);
        return self::suggestedPrices($cost, $mode, $value, $tiers);
    }

    /**
     * The product's RECORDED per-tier Custom flags from
     * products.tier_price_custom_json (Round 19): a map of
     * tierId => true holding ONLY the Custom tiers. Returns null
     * when nothing was ever recorded (column missing, blank or
     * invalid) - callers then fall back to inference
     * (see inferCustomFlags). Both the object form written by
     * current builds ({"RETAIL": true}) and a plain list of tier
     * ids (["RETAIL"]) are accepted on read.
     *
     * @param  object|array  $product
     * @return array<string, bool>|null
     */
    public static function decodeCustomFlags($product): ?array
    {
        $raw = null;
        if (is_array($product)) {
            $raw = $product['tier_price_custom_json'] ?? null;
        } elseif (is_object($product)) {
            $raw = $product->tier_price_custom_json ?? null;
        }
        if (is_array($raw)) {
            $decoded = $raw;
        } elseif (is_string($raw) && trim($raw) !== '') {
            $decoded = json_decode($raw, true);
        } else {
            return null;
        }
        if (!is_array($decoded)) {
            return null;
        }
        $flags = [];
        foreach ($decoded as $key => $value) {
            if (is_int($key)) {
                // List form: the value is the tier id.
                $id = strtoupper(trim((string) $value));
                if ($id !== '') {
                    $flags[$id] = true;
                }
            } elseif ($value) {
                $id = strtoupper(trim((string) $key));
                if ($id !== '') {
                    $flags[$id] = true;
                }
            }
        }
        return $flags;
    }

    /**
     * Encode Custom flags for storage: a JSON object holding only
     * the Custom tiers ({} when none are Custom - which still marks
     * the product as "flags recorded", distinct from never
     * recorded).
     *
     * @param  array<string, bool>  $flags
     */
    public static function encodeCustomFlags(array $flags): string
    {
        $out = [];
        foreach ($flags as $tierId => $isCustom) {
            if ($isCustom) {
                $out[strtoupper((string) $tierId)] = true;
            }
        }
        return json_encode($out) ?: '{}';
    }

    /**
     * Inference for products whose Custom flags were never recorded
     * (everything saved before Round 19): a tier whose stored price
     * is set and differs from the LIVE suggestion (current cost,
     * current business margin, current tier step) by more than the
     * rounding tolerance was typed by the user - Custom. Anything
     * else (matching the suggestion, or no stored price) followed
     * the calculator - Auto.
     *
     * @param  object|array  $product
     * @param  object|array|null  $business
     * @return array<string, bool>
     */
    public static function inferCustomFlags($product, $business): array
    {
        $tiers = self::resolveTiers($business);
        $stored = self::effectivePriceMap($product);
        $suggested = self::suggestionsFor($product, $business, $tiers);
        $flags = [];
        foreach ($tiers as $tier) {
            $id = (string) $tier['id'];
            $price = (float) ($stored[$id] ?? 0);
            $flags[$id] = $price > 0
                && abs($price - (float) ($suggested[$id] ?? 0)) > self::CUSTOM_TOLERANCE;
        }
        return $flags;
    }

    /**
     * The product's effective per-tier Custom flags: the recorded
     * ones when they exist, the inference otherwise.
     *
     * @param  object|array  $product
     * @param  object|array|null  $business
     * @return array<string, bool>
     */
    public static function customFlags($product, $business): array
    {
        return self::decodeCustomFlags($product) ?? self::inferCustomFlags($product, $business);
    }

    /**
     * THE effective-price resolver (Round 19), used by every read
     * that displays or sells at a tier price:
     *   - Custom tier: the stored price, exactly as the user set it.
     *     It never moves when steps or margins change.
     *   - Auto tier: the LIVE suggestion from the product's current
     *     cost, the business's current margin and the tier's current
     *     step - so editing a step %, or adding a tier, reprices
     *     every Auto product the next time any screen loads, with no
     *     product edit and no Recalculate press.
     *   - A tier with no suggestion (no cost recorded) falls back to
     *     the stored price, so cost-less products keep the prices
     *     they have always shown.
     * The map covers the business's CURRENT tier list only.
     *
     * @param  object|array  $product
     * @param  object|array|null  $business
     * @return array<string, float>
     */
    public static function resolvedPriceMap($product, $business): array
    {
        $tiers = self::resolveTiers($business);
        $stored = self::effectivePriceMap($product);
        $suggested = self::suggestionsFor($product, $business, $tiers);
        $flags = self::customFlags($product, $business);
        $out = [];
        foreach ($tiers as $tier) {
            $id = (string) $tier['id'];
            $storedPrice = (float) ($stored[$id] ?? 0);
            if (!empty($flags[$id]) && $storedPrice > 0) {
                $out[$id] = $storedPrice;
                continue;
            }
            $suggestion = (float) ($suggested[$id] ?? 0);
            $out[$id] = $suggestion > 0 ? $suggestion : $storedPrice;
        }
        return $out;
    }

    /**
     * The resolved selling price for one tier: the resolver's value,
     * falling back to the first tier's resolved price, then to the
     * legacy retail column - the same fallback shape priceForTier
     * has always had, now over resolved prices.
     *
     * @param  object|array  $product
     * @param  object|array|null  $business
     */
    public static function priceForTierResolved($product, $business, string $tierId): float
    {
        $tiers = self::resolveTiers($business);
        $resolved = self::resolvedPriceMap($product, $business);
        $needle = strtoupper(trim($tierId));
        if (array_key_exists($needle, $resolved)) {
            return (float) $resolved[$needle];
        }
        $firstId = strtoupper((string) ($tiers[0]['id'] ?? 'RETAIL'));
        if (array_key_exists($firstId, $resolved)) {
            return (float) $resolved[$firstId];
        }
        return (float) (is_array($product) ? ($product['retail_price'] ?? 0) : ($product->retail_price ?? 0));
    }

    /**
     * Suggested selling prices for every tier: floor = cost with the
     * owner margin applied (PERCENT or FLAT), each tier's suggestion
     * = floor x (1 + step/100), whole rupees - the exact semantics
     * the old fixed four-tier calculator always had.
     *
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     * @return array<string, float>
     */
    public static function suggestedPrices(float $purchasePrice, string $marginMode, float $marginValue, array $tiers): array
    {
        $cost = max(0.0, $purchasePrice);
        $margin = max(0.0, $marginValue);
        $floor = strtoupper($marginMode) === 'FLAT'
            ? $cost + $margin
            : $cost * (1.0 + $margin / 100.0);
        $out = [];
        foreach ($tiers as $tier) {
            $out[(string) $tier['id']] = round($floor * (1.0 + max(0.0, (float) $tier['step']) / 100.0));
        }
        return $out;
    }

    /**
     * The product form's price resolution, generalized from the old
     * fixed chain: each tier takes its typed value first, then the
     * calculator suggestion, then the PREVIOUS tier's resolved price
     * in list order; the last tier resolves first and the first tier
     * falls back to it. With the seeded order this reproduces the
     * historical chain exactly (MRP typed/suggested, Retail falls
     * back to MRP, Wholesaler to Retail, Distributor to Wholesaler).
     *
     * @param  array<string, mixed>  $typed
     * @param  array<string, float>  $suggested
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     * @return array<string, float>
     */
    public static function resolveFormPrices(array $typed, array $suggested, array $tiers): array
    {
        $ids = array_map(static fn ($t) => (string) $t['id'], $tiers);
        if ($ids === []) {
            return [];
        }
        $resolved = [];
        $lastId = $ids[count($ids) - 1];
        $valueFor = static function (string $id) use ($typed, $suggested) {
            $typedValue = isset($typed[$id]) ? (float) $typed[$id] : 0.0;
            if ($typedValue > 0) {
                return $typedValue;
            }
            return (float) ($suggested[$id] ?? 0.0);
        };
        $resolved[$lastId] = $valueFor($lastId);
        $previousId = $lastId;
        foreach ($ids as $id) {
            if ($id === $lastId) {
                continue;
            }
            $value = $valueFor($id);
            if ($value <= 0) {
                $value = (float) ($resolved[$previousId] ?? 0.0);
            }
            $resolved[$id] = $value;
            $previousId = $id;
        }
        $out = [];
        foreach ($ids as $id) {
            $out[$id] = round((float) ($resolved[$id] ?? 0.0));
        }
        return $out;
    }

    /**
     * Legacy mirrors for a tier list: the label map and the step
     * values for the legacy ids still present, so the old fields
     * never contradict the dynamic list for older readers.
     *
     * @param  array<int, array{id: string, name: string, step: float}>  $tiers
     * @return array{labels: array<string, string>, steps: array<string, float>}
     */
    public static function legacyMirrors(array $tiers): array
    {
        $labels = [];
        $steps = [];
        foreach ($tiers as $tier) {
            $id = strtoupper((string) $tier['id']);
            if (!self::isLegacyTierId($id)) {
                continue;
            }
            $labels[$id] = (string) $tier['name'];
            $steps[self::LEGACY_STEP_KEYS[$id]] = (float) $tier['step'];
        }
        return ['labels' => $labels, 'steps' => $steps];
    }
}
