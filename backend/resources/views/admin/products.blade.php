@extends('admin.layout')
@section('title', 'Inventory & Stock')

@section('content')
<div class="toolbar" style="justify-content:space-between;">
    <form method="GET" action="{{ route('admin.products') }}" style="display:flex; gap:8px; flex-wrap:wrap; align-items:center; flex:1;">
        <input class="input" name="q" value="{{ $search }}" placeholder="Search product, company, SKU, batch, admin..." style="max-width:300px;">
        <select name="filter" onchange="this.form.submit()" style="width:auto;">
            <option value="all" {{ $filter === 'all' ? 'selected' : '' }}>All Stock</option>
            <option value="low" {{ $filter === 'low' ? 'selected' : '' }}>Low Stock</option>
            <option value="expiring" {{ $filter === 'expiring' ? 'selected' : '' }}>Expiring ≤ 30d</option>
            <option value="expired" {{ $filter === 'expired' ? 'selected' : '' }}>Expired</option>
        </select>
        <button type="submit" class="btn">Filter</button>
    </form>
    <div style="display:flex; gap:8px; flex-wrap:wrap;">
        <a href="{{ route('admin.products.export') }}" class="btn">Export CSV</a>
        <button type="button" class="btn" onclick="openModal('importModal')">Import CSV</button>
        <button type="button" class="btn btn-primary" onclick="openProductModal()">+ Add Product</button>
    </div>
</div>

<div class="card">
    <div class="table-wrap">
        <table>
            <thead>
                <tr>
                    <th>Product &amp; Batch</th>
                    <th>Category</th>
                    <th>Expiry</th>
                    <th>Stock &amp; Cost Value</th>
                    <th>4-Tier Prices</th>
                    <th>Last Updated By</th>
                    <th style="text-align:right;">Actions</th>
                </tr>
            </thead>
            <tbody>
                @forelse($products as $p)
                    @php
                        $expDate = $p->expiry_date_millis > 0 ? \Carbon\Carbon::createFromTimestampMs($p->expiry_date_millis)->format('Y-m-d') : '';
                        $expLabel = $p->expiry_date_millis > 0 ? \Carbon\Carbon::createFromTimestampMs($p->expiry_date_millis)->format('d M Y') : '—';
                        $isExpired = $p->expiry_date_millis > 0 && $p->expiry_date_millis < $nowMs;
                        $isSoon = !$isExpired && $p->expiry_date_millis > 0 && $p->expiry_date_millis <= $thirtyDaysMs;
                        $isLow = $p->stock_qty <= $p->low_stock_threshold;
                        $stockValue = max(0, (int) $p->stock_qty) * (float) ($p->purchase_price ?? 0);
                        $pJson = (array) $p;
                        $pJson['expiry_date'] = $expDate;
                    @endphp
                    <tr>
                        <td>
                            <strong>{{ $p->name }}</strong>
                            @if(!empty($p->is_draft))<span class="badge badge-amber" style="margin-left:4px;">Draft</span>@endif
                            @if($p->pack_size)<span class="badge badge-gray" style="margin-left:4px;">{{ $p->pack_size }}</span>@endif
                            <div style="font-size:12px; color:var(--muted);">
                                {{ $bizMap[$p->business_id]->name ?? 'Business' }}
                                @if(!empty($p->company ?? '')) · {{ $p->company }} @elseif($p->brand) · {{ $p->brand }} @endif
                                @if($p->batch_number) · {{ $p->batch_number }} @endif
                                @if($p->barcode) · SKU: {{ $p->barcode }} @endif
                            </div>
                            @if(!empty($p->policy ?? ''))
                                <div style="font-size:11.5px; color:var(--muted);">Policy (internal): {{ $p->policy }}</div>
                            @endif
                        </td>
                        <td><span class="badge badge-blue">{{ $p->category }}</span></td>
                        <td class="num">
                            <div>{{ $expLabel }}</div>
                            @if($isExpired)<span class="badge badge-red">EXPIRED</span>
                            @elseif($isSoon)<span class="badge badge-amber">≤ 30 DAYS</span>
                            @else<span class="badge badge-green">VALID</span>@endif
                        </td>
                        <td>
                            <div style="display:flex; align-items:center; gap:6px;">
                                <form method="POST" action="{{ route('admin.products.stock', $p->id) }}">@csrf<input type="hidden" name="delta" value="-1"><button type="submit" class="btn btn-sm" title="Decrease by 1">−</button></form>
                                <strong class="num" style="min-width:34px; text-align:center; color:{{ $isLow ? 'var(--danger)' : 'var(--text)' }};">{{ $p->stock_qty }}</strong>
                                <button type="button" class="btn btn-sm" onclick='openRestockModal(@json($pJson))' title="Restock & record stock purchase cost">+ Restock</button>
                            </div>
                            <div style="font-size:11.5px; color:var(--muted); margin-top:3px;" class="num">
                                Cost: {{ number_format((float)$p->purchase_price, 0) }}/u · Asset: <strong>Rs. {{ number_format($stockValue, 0) }}</strong>
                            </div>
                        </td>
                        <td style="font-size:12px; line-height:1.5;" class="num">
                            <div><strong>Retail:</strong> {{ number_format($p->retail_price, 0) }} · <strong>MRP:</strong> {{ number_format($p->mrp_price, 0) }}</div>
                            <div style="color:var(--muted);"><strong>Whls:</strong> {{ number_format($p->wholesaler_price, 0) }} · <strong>Dist:</strong> {{ number_format($p->distributor_price, 0) }}</div>
                        </td>
                        <td>
                            @if(!empty($p->performed_by_name))
                                <span class="badge badge-primary">{{ $p->performed_by_name }}</span>
                            @else
                                <span style="color:var(--muted); font-size:12px;">—</span>
                            @endif
                        </td>
                        <td style="text-align:right; white-space:nowrap;">
                            <button type="button" class="btn btn-sm" onclick='openProductModal(@json($pJson))'>Edit</button>
                            <form method="POST" action="{{ route('admin.products.delete', $p->id) }}" style="display:inline;"
                                  data-confirm-title="Delete Product"
                                  data-confirm-item="{{ $p->name }}"
                                  data-confirm-message="This product will be removed from inventory and synced to connected phones. Existing invoices remain intact."
                                  data-confirm-btn="Delete Product">
                                @csrf
                                @method('DELETE')
                                <button type="submit" class="btn btn-sm btn-danger">Delete</button>
                            </form>
                        </td>
                    </tr>
                @empty
                    <tr><td colspan="7" style="text-align:center; color:var(--muted); padding:28px;">No inventory items found.</td></tr>
                @endforelse
            </tbody>
        </table>
    </div>
</div>

{{-- Import CSV (upload only - drafts land in the Products list above) --}}
<div class="modal-backdrop" id="importModal">
    <div class="modal" style="max-width:460px;">
        <div class="card-header">
            <h2 class="card-title">Import CSV</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('importModal')">✕</button>
        </div>
        <form method="POST" action="{{ route('admin.imports.store') }}" enctype="multipart/form-data">
            @csrf
            <div class="form-grid">
                <div class="field form-full">
                    <label>Business *</label>
                    <select name="business_id" required>
                        @foreach($businesses as $b)
                            <option value="{{ $b->id }}" {{ ($selectedBizId ?: ($businesses->first()->id ?? '')) === $b->id ? 'selected' : '' }}>{{ $b->name }}</option>
                        @endforeach
                    </select>
                </div>
                <div class="field form-full">
                    <label>CSV File *</label>
                    <input type="file" name="csv_file" required accept=".csv,text/csv">
                </div>
            </div>
            <div style="font-size:12.5px; color:var(--muted); margin-top:10px;">
                Expected columns: Product Name, Pack Size, Brand, Company, Batch, Quantity, Value, Policy, Vendor.
                Rows are grouped by vendor and arrive as <strong>Draft</strong> products in the list above.
                Open a draft, complete the product form and save it to activate it - that is when its expense and vendor payable are posted.
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('importModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Upload CSV</button>
            </div>
        </form>
    </div>
</div>

{{-- Add / Edit Product - same fields and behavior as the app product editor --}}
<div class="modal-backdrop" id="productModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title" id="prodModalTitle">Add Product</h2>
            <button type="button" class="btn btn-sm" onclick="closeProductModal()">✕</button>
        </div>
        <form id="prodForm" method="POST" action="{{ route('admin.products.store') }}" enctype="multipart/form-data">
            @csrf
            <input type="hidden" name="_method" id="prodMethod" value="POST">
            <div class="form-grid">
                <div class="field form-full">
                    <label>Business *</label>
                    <select name="business_id" id="prod_biz" required>
                        @foreach($businesses as $b)
                            <option value="{{ $b->id }}" {{ $selectedBizId === $b->id ? 'selected' : '' }}>{{ $b->name }}</option>
                        @endforeach
                    </select>
                </div>
                <div class="field form-full">
                    <label>Product Name *</label>
                    <input class="input" name="name" id="prod_name" required placeholder="Enter item name">
                </div>
                <div class="field">
                    <label>Company</label>
                    <input class="input" name="company" id="prod_company">
                </div>
                <div class="field">
                    <label id="prod_pack_label">Unit / Size</label>
                    <input class="input" name="pack_size" id="prod_pack">
                </div>
                <div class="field form-full">
                    <label>Policy</label>
                    <input class="input" name="policy" id="prod_policy">
                    <div style="font-size:11.5px; color:var(--muted); margin-top:3px;">Internal only - never printed on customer invoices</div>
                </div>
                <div class="field form-full">
                    <label>Supplier / Vendor Account (Optional)</label>
                    <select name="vendor_id" id="prod_vendor" onchange="onVendorChanged()">
                        <option value="">No Vendor</option>
                    </select>
                    <div style="display:flex; gap:8px; margin-top:8px;">
                        <input class="input" id="prod_quick_vendor_name" placeholder="Quick add vendor by name" style="flex:1;">
                        <button type="button" class="btn btn-sm" onclick="quickAddVendor()" style="white-space:nowrap;">+ Add Vendor</button>
                    </div>
                    <div id="prod_quick_vendor_msg" style="font-size:12px; margin-top:4px;"></div>
                </div>
                <div class="field">
                    <label>Category *</label>
                    <select name="category" id="prod_cat" required></select>
                </div>
                <div class="field">
                    <label>Barcode / SKU</label>
                    <input class="input" name="barcode" id="prod_barcode">
                </div>
                <div class="field" id="prod_batch_wrap">
                    <label id="prod_batch_label">Batch / Lot</label>
                    <input class="input" name="batch_number" id="prod_batch">
                </div>
                <div class="field" id="prod_exp_wrap">
                    <label>Expiry Date</label>
                    <input class="input" type="date" name="expiry_date" id="prod_exp" value="{{ now()->addYear()->format('Y-m-d') }}">
                </div>
                <div class="field">
                    <label>Stock Qty</label>
                    <input class="input" type="number" min="0" name="stock_qty" id="prod_stock" required value="0" oninput="updateStockPurchaseSummary()">
                </div>
                <div class="field">
                    <label>Low Stock Alert</label>
                    <input class="input" type="number" min="0" name="low_stock_threshold" id="prod_low" required value="10">
                </div>
                <div class="field form-full">
                    <label>Purchase / Cost Price per Unit (<span class="prod-cur">Rs.</span>)</label>
                    <input class="input" type="number" step="0.01" min="0" name="purchase_price" id="prod_cost" value="0" oninput="autoCalcTierPrices(false); updateStockPurchaseSummary();">
                </div>

                {{-- Stock Purchase Accounting (shows when stock is being added at a cost) --}}
                <div class="field form-full" id="stockAccountingBox" style="display:none; background:var(--surface-soft); border:1px solid var(--border); border-radius:11px; padding:12px 14px;">
                    <div style="display:flex; justify-content:space-between; align-items:center; gap:10px; flex-wrap:wrap; margin-bottom:8px;">
                        <span style="font-size:12px; font-weight:700; color:var(--muted); text-transform:uppercase;">Total Stock Purchase Cost</span>
                        <strong id="prod_total_cost_preview" class="num" style="font-size:16px; color:var(--primary);">Rs. 0</strong>
                    </div>
                    <div id="prod_added_units_line" style="font-size:12px; color:var(--muted); margin-bottom:8px;"></div>
                    <div style="display:flex; gap:12px; align-items:center; flex-wrap:wrap;">
                        <label style="display:flex; align-items:center; gap:7px; margin:0; cursor:pointer; font-size:13px; color:var(--text);">
                            <input type="checkbox" name="record_stock_expense" id="prod_record_expense" value="1" checked onchange="updateStockPurchaseSummary()">
                            <span>Log as <strong>Stock Purchase</strong> ledger spend</span>
                        </label>
                        <span id="prod_pay_method_wrap">
                            <select name="purchase_payment_method" id="prod_pay_method" style="width:auto; padding:6px 10px; font-size:12.5px;"></select>
                        </span>
                    </div>

                    {{-- Vendor Settlement (shows when a vendor is linked) --}}
                    <div id="vendorSettlementBox" style="display:none; margin-top:12px; border-top:1px solid var(--border); padding-top:12px;">
                        <div style="display:flex; justify-content:space-between; align-items:center; gap:10px; flex-wrap:wrap; margin-bottom:8px;">
                            <span style="font-size:13px; font-weight:700;">Vendor Settlement: <span id="prod_settle_vendor_name"></span></span>
                            <span style="font-size:12.5px; color:var(--muted);">Current Balance: <strong class="num" id="prod_settle_balance">Rs. 0</strong></span>
                        </div>
                        <div class="field" style="margin-bottom:8px;">
                            <label>Settlement</label>
                            <select name="vendor_settlement_mode" id="prod_settle_mode" onchange="updateStockPurchaseSummary()">
                                <option value="VENDOR_ACCOUNT">Deduct From Vendor Balance</option>
                                <option value="DIRECT_PAYMENT">Direct Cash / Bank Payment</option>
                                <option value="NONE">No Vendor Account</option>
                            </select>
                        </div>
                        <div id="prod_settle_summary" style="font-size:12.5px; color:var(--muted); margin-bottom:8px;"></div>
                        <div class="field" style="margin-bottom:0;">
                            <label>Purchase / Payment Proof (Optional)</label>
                            <input type="file" name="purchase_proof" id="prod_proof" accept=".jpg,.jpeg,.png,.webp,.pdf">
                        </div>
                    </div>
                </div>

                {{-- Smart Cost & Margin Calculator (no tax here: tax applies once, at POS checkout) --}}
                <div class="field form-full" style="border-top:1px solid var(--border); border-bottom:1px solid var(--border); padding:12px 0;">
                    <div style="display:flex; justify-content:space-between; align-items:center; gap:10px; flex-wrap:wrap; margin-bottom:10px;">
                        <span style="font-size:13.5px; font-weight:700; color:var(--primary);">Smart Cost &amp; Margin Calculator</span>
                        <button type="button" class="btn btn-sm" onclick="autoCalcTierPrices(true)" style="white-space:nowrap;">Recalculate</button>
                    </div>
                    <div style="display:flex; gap:8px; flex-wrap:wrap; align-items:flex-end;">
                        <div class="field" style="flex:0 0 170px; margin:0;">
                            <label>Margin Mode</label>
                            <select name="margin_mode" id="prod_margin_mode" onchange="autoCalcTierPrices(false)">
                                <option value="PERCENT">Profit %</option>
                                <option value="FLAT">Flat Amount</option>
                            </select>
                        </div>
                        <div class="field" style="flex:1; min-width:150px; margin:0;">
                            <label id="prod_margin_value_label">Min Margin (%)</label>
                            <input class="input" type="number" step="0.01" min="0" name="margin_value" id="prod_margin_value" oninput="autoCalcTierPrices(false)">
                        </div>
                    </div>
                    <div id="prod_calc_summary" class="num" style="font-size:12.5px; color:var(--primary); margin-top:8px;"></div>
                    <div id="prod_margin_hint" style="font-size:12px; color:var(--muted); margin-top:2px;"></div>
                </div>

                <div class="field form-full" style="margin-bottom:-6px;">
                    <span style="font-size:13.5px; font-weight:700; color:var(--primary);">Selling Prices (<span class="prod-cur">Rs.</span>) (Auto-filled &amp; Editable)</span>
                </div>
                <div class="field">
                    <label id="prod_lbl_mrp">MRP</label>
                    <input class="input" type="number" step="0.01" min="0" name="mrp_price" id="prod_mrp" value="0" oninput="markTierManual('mrp')">
                    <div class="num" id="prod_hint_mrp" style="font-size:11.5px; color:var(--muted); margin-top:3px;"></div>
                </div>
                <div class="field">
                    <label id="prod_lbl_dist">Distributor</label>
                    <input class="input" type="number" step="0.01" min="0" name="distributor_price" id="prod_dist" value="0" oninput="markTierManual('dist')">
                    <div class="num" id="prod_hint_dist" style="font-size:11.5px; color:var(--muted); margin-top:3px;"></div>
                </div>
                <div class="field">
                    <label id="prod_lbl_whole">Wholesaler</label>
                    <input class="input" type="number" step="0.01" min="0" name="wholesaler_price" id="prod_whole" value="0" oninput="markTierManual('whole')">
                    <div class="num" id="prod_hint_whole" style="font-size:11.5px; color:var(--muted); margin-top:3px;"></div>
                </div>
                <div class="field">
                    <label id="prod_lbl_retail">Retail</label>
                    <input class="input" type="number" step="0.01" min="0" name="retail_price" id="prod_retail" value="0" oninput="markTierManual('retail')">
                    <div class="num" id="prod_hint_retail" style="font-size:11.5px; color:var(--muted); margin-top:3px;"></div>
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeProductModal()">Cancel</button>
                <button type="submit" class="btn btn-primary" id="prod_save_btn">Save Product</button>
            </div>
        </form>
    </div>
</div>

{{-- Restock Modal with Stock Purchase Accounting --}}
<div class="modal-backdrop" id="restockModal">
    <div class="modal" style="max-width:460px;">
        <div class="card-header">
            <h2 class="card-title">Restock Inventory</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('restockModal')">✕</button>
        </div>
        <form id="restockForm" method="POST" action="">
            @csrf
            <div style="margin-bottom:12px;">
                <strong id="restockProdName" style="font-size:15px;"></strong>
                <div id="restockCurrentQty" style="font-size:12.5px; color:var(--muted);"></div>
            </div>
            <div class="form-grid">
                <div class="field">
                    <label>Quantity to Add *</label>
                    <input class="input" type="number" min="1" name="delta" id="restock_qty" value="10" required oninput="updateRestockTotal()">
                </div>
                <div class="field">
                    <label>Unit Purchase Cost *</label>
                    <input class="input" type="number" step="0.01" min="0" name="unit_cost" id="restock_cost" value="0" required oninput="updateRestockTotal()">
                </div>
                <div class="field form-full" style="background:var(--surface-soft); border:1px solid var(--border); border-radius:11px; padding:12px;">
                    <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:8px;">
                        <span style="font-size:12px; font-weight:700; color:var(--muted);">TOTAL RESTOCK COST</span>
                        <strong id="restock_total_preview" class="num" style="font-size:16px; color:var(--primary);">Rs. 0</strong>
                    </div>
                    <label style="display:flex; align-items:center; gap:7px; margin:0 0 8px; cursor:pointer; font-size:13px; color:var(--text);">
                        <input type="checkbox" name="record_stock_expense" id="restock_record_exp" value="1" checked>
                        <span>Record as <strong>Stock Purchase</strong> spend in Expenses</span>
                    </label>
                    <select name="purchase_payment_method" id="restock_pay_method">
                        <option value="Cash">Cash</option>
                        <option value="Bank Transfer">Bank Transfer</option>
                        <option value="JazzCash / EasyPaisa">JazzCash / EasyPaisa</option>
                        <option value="Cheque">Cheque</option>
                    </select>
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:16px;">
                <button type="button" class="btn" onclick="closeModal('restockModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Confirm Restock</button>
            </div>
        </form>
    </div>
</div>
@endsection

@push('scripts')
@php
    $presets = config('sync.business_presets', []);
    $bizFormData = [];
    foreach ($businesses as $b) {
        $preset = $presets[$b->business_type] ?? $presets['GENERAL'] ?? [];
        $decodeList = function ($json, $fallback) {
            $decoded = !empty($json) ? json_decode((string) $json, true) : null;
            return is_array($decoded) && count($decoded) > 0 ? array_values($decoded) : $fallback;
        };
        $rules = !empty($b->pricing_rules_json) ? json_decode((string) $b->pricing_rules_json, true) : null;
        $tierLabels = !empty($b->pricing_tier_labels_json) ? json_decode((string) $b->pricing_tier_labels_json, true) : null;
        $bizFormData[$b->id] = [
            'categories' => $decodeList($b->product_categories_json ?? '', $preset['product_categories'] ?? ['General', 'Other']),
            'paymentMethods' => $decodeList($b->payment_methods_json ?? '', $preset['payment_methods'] ?? ['Cash', 'Bank Transfer']),
            'tierLabels' => is_array($tierLabels) ? $tierLabels : ($preset['pricing_tier_labels'] ?? ['MRP' => 'MRP', 'DISTRIBUTOR' => 'Distributor', 'WHOLESALER' => 'Wholesaler', 'RETAIL' => 'Retail']),
            'pricingRules' => is_array($rules) ? $rules : [
                'ownerMarginMode' => 'PERCENT',
                'ownerMarginValue' => 5,
                'distributorStep' => 0,
                'wholesalerStep' => 5,
                'retailStep' => 12,
                'mrpStep' => 20,
            ],
            'trackBatch' => (bool) ($b->track_batch ?? false),
            'trackExpiry' => (bool) ($b->track_expiry ?? false),
            'batchFieldLabel' => (string) ($b->batch_field_label ?: ($preset['batch_field_label'] ?? 'Batch / Lot')),
            'packSizeLabel' => (string) ($b->pack_size_label ?: ($preset['pack_size_label'] ?? 'Unit / Size')),
            'currency' => (string) (($b->currency_symbol ?? '') !== '' ? $b->currency_symbol : 'Rs.'),
            'vendors' => $bizVendors[$b->id] ?? [],
        ];
    }
    $initialBizId = $selectedBizId ?: ($businesses->first()->id ?? '');
@endphp
<script>
const prodStoreUrl = "{{ route('admin.products.store') }}";
const prodBaseUrl = "{{ url('/admin/products') }}";
const quickVendorUrl = "{{ route('admin.products.quick_vendor') }}";
const bizFormData = @json($bizFormData);
let manualTiers = { mrp: false, dist: false, whole: false, retail: false };
let editingOriginalQty = 0;

function bizData() {
    const bizId = document.getElementById('prod_biz').value;
    return bizFormData[bizId] || { categories: ['General'], paymentMethods: ['Cash'], tierLabels: {}, pricingRules: {}, trackBatch: false, trackExpiry: false, batchFieldLabel: 'Batch / Lot', packSizeLabel: 'Unit / Size', currency: 'Rs.', vendors: [] };
}

function fmtNum(v) {
    return (Math.round(v * 100) / 100).toLocaleString(undefined, { maximumFractionDigits: 2 });
}

function markTierManual(key) {
    manualTiers[key] = true;
    updateTierHints();
}

function getCalcRules() {
    const r = bizData().pricingRules || {};
    const modeEl = document.getElementById('prod_margin_mode');
    const valEl = document.getElementById('prod_margin_value');
    return {
        mode: (modeEl && modeEl.value ? modeEl.value : String(r.ownerMarginMode || 'PERCENT')).toUpperCase(),
        margin: Math.max(0, parseFloat(valEl && valEl.value !== '' ? valEl.value : (r.ownerMarginValue ?? 5)) || 0),
        dist: Math.max(0, parseFloat(r.distributorStep ?? 0) || 0),
        whole: Math.max(0, parseFloat(r.wholesalerStep ?? 5) || 0),
        retail: Math.max(0, parseFloat(r.retailStep ?? 12) || 0),
        mrp: Math.max(0, parseFloat(r.mrpStep ?? 20) || 0),
    };
}

function computeSuggestion() {
    const cost = Math.max(0, parseFloat(document.getElementById('prod_cost').value) || 0);
    const r = getCalcRules();
    const landed = cost;
    const baseFloor = r.mode === 'FLAT' ? (landed + r.margin) : (landed * (1 + r.margin / 100));
    const round2 = (v) => Math.round(v * 100) / 100;
    return {
        landed: round2(landed),
        baseFloor: round2(baseFloor),
        dist: round2(baseFloor * (1 + r.dist / 100)),
        whole: round2(baseFloor * (1 + r.whole / 100)),
        retail: round2(baseFloor * (1 + r.retail / 100)),
        mrp: round2(baseFloor * (1 + r.mrp / 100)),
        rules: r,
    };
}

function updateTierHints() {
    const r = getCalcRules();
    const map = { mrp: r.mrp, dist: r.dist, whole: r.whole, retail: r.retail };
    Object.keys(map).forEach(function (key) {
        const el = document.getElementById('prod_hint_' + key);
        if (el) el.textContent = manualTiers[key] ? 'Custom' : 'Auto (+' + map[key] + '%)';
    });
}

function updateMarginHint() {
    const s = computeSuggestion();
    const r = s.rules;
    const cur = bizData().currency;
    const hint = document.getElementById('prod_margin_hint');
    if (hint) {
        const baseTxt = r.mode === 'FLAT' ? `+${r.margin} flat` : `+${r.margin}%`;
        hint.textContent = `Settings Steps: Dist +${r.dist}% • Whls +${r.whole}% • Retail +${r.retail}% • MRP +${r.mrp}% (margin ${baseTxt})`;
    }
    const summary = document.getElementById('prod_calc_summary');
    if (summary) {
        const cost = Math.max(0, parseFloat(document.getElementById('prod_cost').value) || 0);
        summary.textContent = cost > 0
            ? `Landed Cost: ${cur} ${fmtNum(s.landed)} • Base Floor: ${cur} ${fmtNum(s.baseFloor)}`
            : 'Enter Purchase Cost to auto-fill all 4 tiers using the margin above.';
    }
    const mvLabel = document.getElementById('prod_margin_value_label');
    if (mvLabel) mvLabel.textContent = r.mode === 'FLAT' ? `Min Profit (${bizData().currency})` : 'Min Margin (%)';
}

function autoCalcTierPrices(forceAll = false) {
    updateMarginHint();
    updateTierHints();
    const cost = parseFloat(document.getElementById('prod_cost').value) || 0;
    if (cost <= 0) {
        if (forceAll) {
            ['prod_mrp', 'prod_dist', 'prod_whole', 'prod_retail'].forEach(function (id) { document.getElementById(id).value = ''; });
        }
        return;
    }
    const s = computeSuggestion();
    if (forceAll || !manualTiers.dist) { document.getElementById('prod_dist').value = s.dist; if (forceAll) manualTiers.dist = false; }
    if (forceAll || !manualTiers.whole) { document.getElementById('prod_whole').value = s.whole; if (forceAll) manualTiers.whole = false; }
    if (forceAll || !manualTiers.retail) { document.getElementById('prod_retail').value = s.retail; if (forceAll) manualTiers.retail = false; }
    if (forceAll || !manualTiers.mrp) { document.getElementById('prod_mrp').value = s.mrp; if (forceAll) manualTiers.mrp = false; }
    updateTierHints();
}

function rebuildSelect(sel, values, selectedValue, valueKey, labelKey) {
    const current = selectedValue !== undefined ? selectedValue : sel.value;
    sel.innerHTML = '';
    values.forEach(function (v) {
        const opt = document.createElement('option');
        opt.value = valueKey ? v[valueKey] : v;
        opt.textContent = labelKey ? v[labelKey] : v;
        sel.appendChild(opt);
    });
    if (current !== undefined && current !== null && current !== '') {
        const has = Array.prototype.some.call(sel.options, function (o) { return o.value === String(current); });
        if (has) sel.value = String(current);
    }
    sel.dispatchEvent(new Event('change', { bubbles: true }));
}

function selectedVendor() {
    const id = document.getElementById('prod_vendor').value;
    if (!id) return null;
    return (bizData().vendors || []).find(function (v) { return String(v.id) === String(id); }) || null;
}

function applyBusinessFormData() {
    const d = bizData();
    // Labels from the business customization (same source as the app editor)
    document.getElementById('prod_pack_label').textContent = d.packSizeLabel || 'Unit / Size';
    document.getElementById('prod_batch_label').textContent = d.batchFieldLabel || 'Batch / Lot';
    const labels = d.tierLabels || {};
    document.getElementById('prod_lbl_mrp').textContent = labels.MRP || 'MRP';
    document.getElementById('prod_lbl_dist').textContent = labels.DISTRIBUTOR || 'Distributor';
    document.getElementById('prod_lbl_whole').textContent = labels.WHOLESALER || 'Wholesaler';
    document.getElementById('prod_lbl_retail').textContent = labels.RETAIL || 'Retail';
    document.querySelectorAll('.prod-cur').forEach(function (el) { el.textContent = d.currency || 'Rs.'; });
    // Batch / expiry fields exist only when the business tracks them (app parity)
    document.getElementById('prod_batch_wrap').style.display = d.trackBatch ? '' : 'none';
    document.getElementById('prod_exp_wrap').style.display = d.trackExpiry ? '' : 'none';
    // Selects rebuilt for this business
    rebuildSelect(document.getElementById('prod_cat'), d.categories || ['General'], undefined);
    rebuildSelect(document.getElementById('prod_pay_method'), d.paymentMethods || ['Cash'], undefined);
    const vendorSel = document.getElementById('prod_vendor');
    const prevVendor = vendorSel.value;
    vendorSel.innerHTML = '';
    const noneOpt = document.createElement('option');
    noneOpt.value = '';
    noneOpt.textContent = 'No Vendor';
    vendorSel.appendChild(noneOpt);
    (d.vendors || []).forEach(function (v) {
        const opt = document.createElement('option');
        opt.value = v.id;
        opt.textContent = v.name;
        vendorSel.appendChild(opt);
    });
    const hasPrev = Array.prototype.some.call(vendorSel.options, function (o) { return o.value === prevVendor; });
    vendorSel.value = hasPrev ? prevVendor : '';
    vendorSel.dispatchEvent(new Event('change', { bubbles: true }));
    // Margin calculator starts from the business pricing rules, like the app
    const r = d.pricingRules || {};
    document.getElementById('prod_margin_mode').value = String(r.ownerMarginMode || 'PERCENT').toUpperCase();
    document.getElementById('prod_margin_mode').dispatchEvent(new Event('change', { bubbles: true }));
    document.getElementById('prod_margin_value').value = (r.ownerMarginValue ?? 5);
    autoCalcTierPrices(false);
    updateStockPurchaseSummary();
}

function onVendorChanged() {
    const vendor = selectedVendor();
    if (vendor) {
        document.getElementById('prod_settle_mode').value = 'VENDOR_ACCOUNT';
        document.getElementById('prod_settle_mode').dispatchEvent(new Event('change', { bubbles: true }));
    }
    updateStockPurchaseSummary();
}

function updateStockPurchaseSummary() {
    const qty = Math.max(0, parseInt(document.getElementById('prod_stock').value, 10) || 0);
    const cost = Math.max(0, parseFloat(document.getElementById('prod_cost').value) || 0);
    const addedQty = Math.max(0, qty - editingOriginalQty);
    const total = addedQty * cost;
    const cur = bizData().currency;
    const box = document.getElementById('stockAccountingBox');
    const show = addedQty > 0 && cost > 0;
    if (box) box.style.display = show ? '' : 'none';
    if (!show) return;

    document.getElementById('prod_total_cost_preview').textContent = cur + ' ' + fmtNum(total);
    document.getElementById('prod_added_units_line').textContent = `${addedQty} units × ${cur} ${fmtNum(cost)} • Adds to Stock Asset Value`;

    const vendor = selectedVendor();
    const settleBox = document.getElementById('vendorSettlementBox');
    const mode = document.getElementById('prod_settle_mode').value;
    if (vendor) {
        settleBox.style.display = '';
        document.getElementById('prod_settle_vendor_name').textContent = vendor.name;
        document.getElementById('prod_settle_balance').textContent = cur + ' ' + fmtNum(vendor.balance || 0);
        const summary = document.getElementById('prod_settle_summary');
        if (mode === 'VENDOR_ACCOUNT') {
            const after = Math.round(((vendor.balance || 0) - total) * 100) / 100;
            let afterText;
            if (after > 0.01) afterText = `Remaining Advance: +${cur} ${fmtNum(after)}`;
            else if (after < -0.01) afterText = `Payable Due to Vendor: ${cur} ${fmtNum(Math.abs(after))}`;
            else afterText = `Vendor Account Settled (${cur} 0)`;
            summary.textContent = `Deducts ${cur} ${fmtNum(total)} from ${vendor.name} balance. ${afterText}`;
        } else if (mode === 'DIRECT_PAYMENT') {
            summary.textContent = `Logs purchase & immediate payment in ${vendor.name} history. Net vendor balance stays unchanged.`;
        } else {
            summary.textContent = '';
        }
    } else {
        settleBox.style.display = 'none';
    }

    // Payment method choices show only when logging the spend and the
    // settlement is not going through the vendor account (app parity).
    const record = document.getElementById('prod_record_expense').checked;
    const payWrap = document.getElementById('prod_pay_method_wrap');
    payWrap.style.display = (record && !(vendor && mode === 'VENDOR_ACCOUNT')) ? '' : 'none';
}

function quickAddVendor() {
    const nameInput = document.getElementById('prod_quick_vendor_name');
    const msg = document.getElementById('prod_quick_vendor_msg');
    const name = nameInput.value.trim();
    if (!name) {
        msg.style.color = 'var(--danger)';
        msg.textContent = 'Enter the vendor name first.';
        return;
    }
    const bizId = document.getElementById('prod_biz').value;
    const token = document.querySelector('#prodForm input[name="_token"]').value;
    const body = new FormData();
    body.append('business_id', bizId);
    body.append('name', name);
    msg.style.color = 'var(--muted)';
    msg.textContent = 'Adding vendor...';
    fetch(quickVendorUrl, {
        method: 'POST',
        headers: { 'X-CSRF-TOKEN': token, 'Accept': 'application/json' },
        body: body
    }).then(function (resp) { return resp.json(); }).then(function (data) {
        if (!data || !data.ok || !data.vendor) throw new Error('bad response');
        const d = bizData();
        d.vendors = d.vendors || [];
        d.vendors.push(data.vendor);
        bizFormData[bizId] = d;
        const vendorSel = document.getElementById('prod_vendor');
        const opt = document.createElement('option');
        opt.value = data.vendor.id;
        opt.textContent = data.vendor.name;
        vendorSel.appendChild(opt);
        vendorSel.value = data.vendor.id;
        vendorSel.dispatchEvent(new Event('change', { bubbles: true }));
        nameInput.value = '';
        msg.style.color = 'var(--primary)';
        msg.textContent = `Vendor "${data.vendor.name}" added and selected.`;
        onVendorChanged();
    }).catch(function () {
        msg.style.color = 'var(--danger)';
        msg.textContent = 'Could not add the vendor. Please try again or use the Vendors page.';
    });
}

document.getElementById('prod_biz')?.addEventListener('change', () => applyBusinessFormData());

function openProductModal(p = null) {
    const form = document.getElementById('prodForm');
    const method = document.getElementById('prodMethod');
    if (p) {
        document.getElementById('prodModalTitle').textContent = 'Edit Product';
        document.getElementById('prod_save_btn').textContent = 'Update Product';
        form.action = prodBaseUrl + '/' + p.id;
        method.value = 'PUT';
        document.getElementById('prod_biz').value = p.business_id;
        applyBusinessFormData();
        document.getElementById('prod_name').value = p.name || '';
        // One Company field: the stored Company wins, a legacy stored
        // Brand fills it when Company is empty (nothing is lost).
        document.getElementById('prod_company').value = p.company || p.brand || '';
        document.getElementById('prod_policy').value = p.policy || '';
        document.getElementById('prod_pack').value = p.pack_size || '';
        const catSel = document.getElementById('prod_cat');
        if (p.category && !Array.prototype.some.call(catSel.options, function (o) { return o.value === p.category; })) {
            const extra = document.createElement('option');
            extra.value = p.category;
            extra.textContent = p.category;
            catSel.appendChild(extra);
        }
        catSel.value = p.category || catSel.value;
        catSel.dispatchEvent(new Event('change', { bubbles: true }));
        const vendorSel = document.getElementById('prod_vendor');
        vendorSel.value = p.vendor_id || '';
        vendorSel.dispatchEvent(new Event('change', { bubbles: true }));
        document.getElementById('prod_settle_mode').value = p.vendor_id ? 'VENDOR_ACCOUNT' : 'NONE';
        // No stored expiry (e.g. a CSV draft): the app editor always opens
        // with a date (default today + 1 year), never a blank field.
        document.getElementById('prod_exp').value = p.expiry_date || "{{ now()->addYear()->format('Y-m-d') }}";
        document.getElementById('prod_barcode').value = p.barcode || '';
        document.getElementById('prod_batch').value = p.batch_number || '';
        document.getElementById('prod_stock').value = p.stock_qty ?? 0;
        document.getElementById('prod_low').value = p.low_stock_threshold ?? 10;
        document.getElementById('prod_cost').value = p.purchase_price ?? 0;
        document.getElementById('prod_mrp').value = p.mrp_price ?? 0;
        document.getElementById('prod_dist').value = p.distributor_price ?? 0;
        document.getElementById('prod_whole').value = p.wholesaler_price ?? 0;
        document.getElementById('prod_retail').value = p.retail_price ?? 0;
        document.getElementById('prod_record_expense').checked = false;
        editingOriginalQty = parseInt(p.stock_qty ?? 0, 10) || 0;
        manualTiers = {
            mrp: parseFloat(p.mrp_price ?? 0) > 0,
            dist: parseFloat(p.distributor_price ?? 0) > 0,
            whole: parseFloat(p.wholesaler_price ?? 0) > 0,
            retail: parseFloat(p.retail_price ?? 0) > 0
        };
    } else {
        document.getElementById('prodModalTitle').textContent = 'Add Product';
        document.getElementById('prod_save_btn').textContent = 'Save Product';
        form.action = prodStoreUrl;
        method.value = 'POST';
        form.reset();
        editingOriginalQty = 0;
        applyBusinessFormData();
        document.getElementById('prod_cat').value = (bizData().categories || ['General'])[0];
        document.getElementById('prod_cat').dispatchEvent(new Event('change', { bubbles: true }));
        document.getElementById('prod_exp').value = "{{ now()->addYear()->format('Y-m-d') }}";
        document.getElementById('prod_low').value = '10';
        document.getElementById('prod_record_expense').checked = true;
        manualTiers = { mrp: false, dist: false, whole: false, retail: false };
    }
    autoCalcTierPrices(false);
    updateStockPurchaseSummary();
    // Unsaved-work tracking starts clean on every open; whether the form
    // was opened on a draft decides what closing without Save does.
    prodFormDirty = false;
    prodEditingDraft = !!(p && p.is_draft);
    openModal('productModal');
}

// Unsaved work becomes a DRAFT, never vanishes (same rule as the app):
// closing the Add Product form with meaningful input submits it with
// save_as_draft, which stores a draft product and posts nothing. The
// panel form validates a product name on every save path, so a name is
// required for the auto-draft; an untouched form, or an edit of an
// ACTIVE product, closes silently as before.
let prodFormDirty = false;
let prodEditingDraft = false;
document.getElementById('prodForm')?.addEventListener('input', function () { prodFormDirty = true; });
document.getElementById('prodForm')?.addEventListener('change', function () { prodFormDirty = true; });

function closeProductModal() {
    const form = document.getElementById('prodForm');
    const name = (document.getElementById('prod_name')?.value || '').trim();
    const isCreate = (document.getElementById('prodMethod')?.value || 'POST') === 'POST';
    if (form && prodFormDirty && name !== '' && (isCreate || prodEditingDraft)) {
        let flag = form.querySelector('input[name="save_as_draft"]');
        if (!flag) {
            flag = document.createElement('input');
            flag.type = 'hidden';
            flag.name = 'save_as_draft';
            form.appendChild(flag);
        }
        flag.value = '1';
        // requestSubmit (not form.submit) so the layout's submit handler
        // still syncs the custom dropdowns into the real selects first.
        form.requestSubmit();
        return;
    }
    closeModal('productModal');
}

function updateRestockTotal() {
    const qty = Math.max(0, parseInt(document.getElementById('restock_qty').value, 10) || 0);
    const cost = Math.max(0, parseFloat(document.getElementById('restock_cost').value) || 0);
    document.getElementById('restock_total_preview').textContent = 'Rs. ' + (qty * cost).toLocaleString(undefined, { maximumFractionDigits: 2 });
}

function openRestockModal(p) {
    document.getElementById('restockForm').action = prodBaseUrl + '/' + p.id + '/stock';
    document.getElementById('restockProdName').textContent = p.name || 'Product';
    document.getElementById('restockCurrentQty').textContent = `Current stock: ${p.stock_qty ?? 0} units`;
    document.getElementById('restock_qty').value = 10;
    document.getElementById('restock_cost').value = p.purchase_price ?? 0;
    document.getElementById('restock_record_exp').checked = true;
    updateRestockTotal();
    openModal('restockModal');
}

document.addEventListener('DOMContentLoaded', function () { applyBusinessFormData(); });
</script>
@endpush
