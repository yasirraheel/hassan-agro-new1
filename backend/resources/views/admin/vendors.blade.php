@extends('admin.layout')
@section('title', 'Vendors, Accounts & Stock Returns')

@section('content')
<div class="grid-4">
    <div class="card">
        <div class="kpi-label">Advance With Vendors</div>
        <div class="kpi-val" style="color:var(--success);">Rs. {{ number_format($totalAdvance, 2) }}</div>
        <div class="kpi-sub">Prepaid balance available for stock purchases</div>
    </div>
    <div class="card">
        <div class="kpi-label">Payable Due to Vendors</div>
        <div class="kpi-val" style="color:var(--danger);">Rs. {{ number_format($totalPayable, 2) }}</div>
        <div class="kpi-sub">Outstanding balance owed to suppliers</div>
    </div>
    <div class="card">
        <div class="kpi-label">Pending Return Approval</div>
        <div class="kpi-val" style="color:var(--warn);">Rs. {{ number_format($pendingReturnTotal, 2) }}</div>
        <div class="kpi-sub">{{ $pendingReturnCount }} requests · {{ number_format($pendingReturnUnits) }} units awaiting company approval</div>
    </div>
    <div class="card">
        <div class="kpi-label">Approved Return Refunds</div>
        <div class="kpi-val" style="color:var(--primary);">Rs. {{ number_format($approvedReturnTotal, 2) }}</div>
        <div class="kpi-sub">Settled via vendor credit or direct refund</div>
    </div>
</div>

{{-- Sub-tabs --}}
<div style="display:flex; align-items:center; justify-content:space-between; gap:12px; flex-wrap:wrap; margin-bottom:16px;">
    <div class="period-bar">
        <a href="{{ route('admin.vendors', ['tab' => 'vendors', 'business_id' => $selectedBizId ?: null]) }}"
           class="period-pill {{ $tab === 'vendors' ? 'active' : '' }}">
            Vendor Accounts ({{ $vendors->count() }})
        </a>
        <a href="{{ route('admin.vendors', ['tab' => 'returns', 'business_id' => $selectedBizId ?: null]) }}"
           class="period-pill {{ $tab === 'returns' ? 'active' : '' }}">
            Stock Returns &amp; Approvals
            @if($pendingReturnCount > 0)
                <span class="badge badge-amber" style="margin-left:6px; padding:1px 7px; font-size:11px;">
                    {{ $pendingReturnCount }} Pending
                </span>
            @endif
        </a>
    </div>

    <div style="display:flex; gap:8px; flex-wrap:wrap;">
        <button type="button" class="btn" onclick="openReturnModal()">Return Stock</button>
        <button type="button" class="btn btn-primary" onclick="openVendorModal()">+ Add Vendor</button>
    </div>
</div>

@if($tab === 'vendors')
    <div class="toolbar" style="justify-content:space-between;">
        <form method="GET" action="{{ route('admin.vendors') }}" style="display:flex; gap:8px; flex:1; max-width:440px;">
            <input type="hidden" name="tab" value="vendors">
            @if($selectedBizId !== '')
                <input type="hidden" name="business_id" value="{{ $selectedBizId }}">
            @endif
            <input class="input" name="q" value="{{ $search }}" placeholder="Search vendor name, company, phone...">
            <button type="submit" class="btn">Search</button>
        </form>
    </div>

    <div class="card">
        <div class="table-wrap">
            <table>
                <thead>
                    <tr>
                        <th>Vendor / Company</th>
                        <th>Business</th>
                        <th style="text-align:right;">Opening Balance</th>
                        <th style="text-align:right;">Live Account Balance</th>
                        <th style="text-align:right;">Pending Returns</th>
                        <th style="text-align:right;">Actions</th>
                    </tr>
                </thead>
                <tbody>
                    @forelse($vendors as $v)
                        @php
                            $vTxs = ($transactionsByVendor[$v->id] ?? collect())->values();
                        @endphp
                        <tr>
                            <td>
                                <strong>{{ $v->name }}</strong>
                                <div style="font-size:12px; color:var(--muted);">
                                    {{ $v->company_name ?: 'Direct Supplier' }}
                                    @if(!empty($v->phone)) · {{ $v->phone }} @endif
                                </div>
                                @if(!empty($v->opening_proof_path))
                                    <a href="{{ $v->opening_proof_path }}" target="_blank" style="font-size:11px; color:var(--primary); text-decoration:underline;">
                                        Opening Proof
                                    </a>
                                @endif
                            </td>
                            <td><span class="badge badge-gray">{{ $bizMap[$v->business_id]->name ?? '-' }}</span></td>
                            <td class="num" style="text-align:right;">
                                @if($v->opening_balance > 0)
                                    <span style="color:var(--success);">+Rs. {{ number_format($v->opening_balance, 2) }}</span>
                                @elseif($v->opening_balance < 0)
                                    <span style="color:var(--danger);">-Rs. {{ number_format(abs($v->opening_balance), 2) }}</span>
                                @else
                                    <span style="color:var(--muted);">Rs. 0.00</span>
                                @endif
                            </td>
                            <td class="num" style="text-align:right;">
                                @if($v->live_balance > 0)
                                    <span class="badge badge-green">Advance: Rs. {{ number_format($v->live_balance, 2) }}</span>
                                @elseif($v->live_balance < 0)
                                    <span class="badge badge-red">Payable: Rs. {{ number_format(abs($v->live_balance), 2) }}</span>
                                @else
                                    <span class="badge badge-gray">Settled (Rs. 0)</span>
                                @endif
                            </td>
                            <td class="num" style="text-align:right;">
                                @if($v->pending_returns > 0)
                                    <span class="badge badge-amber">Pending: Rs. {{ number_format($v->pending_returns, 2) }}</span>
                                @else
                                    <span style="color:var(--muted); font-size:12px;">None</span>
                                @endif
                            </td>
                            <td style="text-align:right; white-space:nowrap;">
                                <button type="button" class="btn btn-sm btn-primary"
                                        onclick='openPaymentModal(@json($v))'>+ Payment</button>
                                <button type="button" class="btn btn-sm"
                                        onclick='openLedgerModal(@json($v), @json($vTxs))'>Ledger ({{ $vTxs->count() }})</button>
                                <button type="button" class="btn btn-sm"
                                        onclick='openVendorModal(@json($v))'>Edit</button>
                                <button type="button" class="btn btn-sm btn-danger"
                                        onclick='openVendorDeleteModal(@json($v))'>Delete</button>
                            </td>
                        </tr>
                    @empty
                        <tr>
                            <td colspan="6" style="text-align:center; padding:28px; color:var(--muted);">
                                No vendor accounts yet. Click "+ Add Vendor" above or add one from the Android app.
                            </td>
                        </tr>
                    @endforelse
                </tbody>
            </table>
        </div>
    </div>
@else
    {{-- Stock Returns Tab --}}
    <div class="toolbar" style="justify-content:space-between; flex-wrap:wrap; gap:10px;">
        <div class="period-bar">
            @foreach(['ALL' => 'All', 'PENDING' => 'Pending Approval', 'APPROVED' => 'Approved', 'REJECTED' => 'Rejected'] as $stKey => $stLabel)
                <a href="{{ route('admin.vendors', ['tab' => 'returns', 'status' => $stKey, 'business_id' => $selectedBizId ?: null, 'q' => $search ?: null]) }}"
                   class="period-pill {{ $returnStatus === $stKey ? 'active' : '' }}">
                    {{ $stLabel }}
                </a>
            @endforeach
        </div>
        <form method="GET" action="{{ route('admin.vendors') }}" style="display:flex; gap:8px; min-width:260px;">
            <input type="hidden" name="tab" value="returns">
            <input type="hidden" name="status" value="{{ $returnStatus }}">
            @if($selectedBizId !== '')
                <input type="hidden" name="business_id" value="{{ $selectedBizId }}">
            @endif
            <input class="input" name="q" value="{{ $search }}" placeholder="Search product, vendor, reason...">
            <button type="submit" class="btn">Search</button>
        </form>
    </div>

    <div class="card">
        <div class="table-wrap">
            <table>
                <thead>
                    <tr>
                        <th>Date &amp; Product</th>
                        <th>Vendor / Business</th>
                        <th style="text-align:right;">Qty &amp; Rate</th>
                        <th style="text-align:right;">Deduction &amp; Cargo</th>
                        <th style="text-align:right;">Net Refund</th>
                        <th>Status &amp; Audit</th>
                        <th style="text-align:right;">Actions</th>
                    </tr>
                </thead>
                <tbody>
                    @forelse($stockReturns as $sr)
                        @php
                            $st = strtoupper((string) $sr->status);
                            $stBadge = match ($st) {
                                'APPROVED' => 'badge-green',
                                'REJECTED' => 'badge-red',
                                default => 'badge-amber',
                            };
                            $dtStr = $sr->created_at_ms > 0
                                ? \Carbon\Carbon::createFromTimestampMs((int) $sr->created_at_ms)->format('d M Y, h:i A')
                                : '-';
                        @endphp
                        <tr>
                            <td>
                                <strong>{{ $sr->product_name }}</strong>
                                <div style="font-size:12px; color:var(--muted);">{{ $dtStr }}</div>
                                @if(!empty($sr->reason))
                                    <div style="font-size:12px; color:var(--muted);">Reason: {{ $sr->reason }}</div>
                                @endif
                                <div style="display:flex; gap:8px; margin-top:3px;">
                                    @if(!empty($sr->proof_path))
                                        <a href="{{ $sr->proof_path }}" target="_blank" style="font-size:11px; color:var(--primary); text-decoration:underline;">Dispatch Proof</a>
                                    @endif
                                    @if(!empty($sr->settlement_proof_path))
                                        <a href="{{ $sr->settlement_proof_path }}" target="_blank" style="font-size:11px; color:var(--success); text-decoration:underline;">Settlement Proof</a>
                                    @endif
                                </div>
                            </td>
                            <td>
                                <div>{{ $sr->vendor_name ?: 'No vendor linked' }}</div>
                                <span class="badge badge-gray">{{ $bizMap[$sr->business_id]->name ?? '-' }}</span>
                            </td>
                            <td class="num" style="text-align:right;">
                                <strong>{{ number_format((int) $sr->quantity) }} units</strong>
                                <div style="font-size:12px; color:var(--muted);">@ Rs. {{ number_format((float) $sr->unit_rate, 2) }}</div>
                                <div style="font-size:11px; color:var(--muted);">Gross: Rs. {{ number_format((float) $sr->gross_amount, 2) }}</div>
                            </td>
                            <td class="num" style="text-align:right; font-size:12px;">
                                <div>Cut ({{ number_format((float) $sr->deduction_percent, 1) }}%): -Rs. {{ number_format((float) $sr->deduction_amount, 2) }}</div>
                                <div>Cargo: -Rs. {{ number_format((float) $sr->cargo_charges, 2) }}</div>
                            </td>
                            <td class="num" style="text-align:right;">
                                <strong style="color:var(--primary); font-size:14px;">Rs. {{ number_format((float) $sr->net_refund_amount, 2) }}</strong>
                                @if($st === 'APPROVED')
                                    <div style="font-size:11px; color:var(--success);">
                                        {{ $sr->settlement_mode === 'VENDOR_CREDIT' ? 'Credited to Vendor' : ('Refund: ' . ($sr->refund_payment_method ?: 'Cash')) }}
                                    </div>
                                @endif
                            </td>
                            <td style="font-size:12px;">
                                <span class="badge {{ $stBadge }}">{{ $st }}</span>
                                <div style="color:var(--muted); margin-top:4px;">By: {{ $sr->performed_by_name ?: '-' }}</div>
                                @if(!empty($sr->approved_by_name))
                                    <div style="color:var(--muted);">{{ $st === 'REJECTED' ? 'Rejected' : 'Approved' }} by: {{ $sr->approved_by_name }}</div>
                                @endif
                            </td>
                            <td style="text-align:right; white-space:nowrap;">
                                @if($st === 'PENDING')
                                    <button type="button" class="btn btn-sm btn-primary"
                                            onclick='openApproveModal(@json($sr))'>Approve</button>
                                    <button type="button" class="btn btn-sm btn-danger"
                                            onclick='openRejectModal(@json($sr))'>Reject</button>
                                @else
                                    <span style="font-size:12px; color:var(--muted);">Closed</span>
                                @endif
                            </td>
                        </tr>
                    @empty
                        <tr>
                            <td colspan="7" style="text-align:center; padding:28px; color:var(--muted);">
                                No stock returns found for this filter.
                            </td>
                        </tr>
                    @endforelse
                </tbody>
            </table>
        </div>
    </div>
@endif

{{-- Create / Edit Vendor Modal --}}
<div class="modal-backdrop" id="vendorModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title" id="vendorModalTitle">Create Vendor Account</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('vendorModal')">✕</button>
        </div>
        <form id="vendorForm" method="POST" action="{{ route('admin.vendors.store') }}" enctype="multipart/form-data">
            @csrf
            <input type="hidden" name="_method" id="vendorMethod" value="POST">
            <div class="form-grid">
                <div class="field form-full">
                    <label>Business *</label>
                    <select name="business_id" id="v_biz" required>
                        @foreach($businesses as $b)
                            <option value="{{ $b->id }}" {{ $selectedBizId === $b->id ? 'selected' : '' }}>{{ $b->name }}</option>
                        @endforeach
                    </select>
                </div>
                <div class="field">
                    <label>Vendor / Supplier Name *</label>
                    <input class="input" name="name" id="v_name" required placeholder="e.g. Engro Fertilizers Dealer">
                </div>
                <div class="field">
                    <label>Company / Brand</label>
                    <input class="input" name="company_name" id="v_company" placeholder="e.g. Engro Corp">
                </div>
                <div class="field">
                    <label>Phone / WhatsApp</label>
                    <input class="input" name="phone" id="v_phone" placeholder="+92 300 0000000">
                </div>
                <div class="field">
                    <label>Email</label>
                    <input class="input" type="email" name="email" id="v_email" placeholder="vendor@company.com">
                </div>
                <div class="field">
                    <label>Opening Balance Type</label>
                    <select name="opening_type" id="v_open_type">
                        <option value="advance">Advance With Vendor (+)</option>
                        <option value="payable">Payable Due to Vendor (-)</option>
                    </select>
                </div>
                <div class="field">
                    <label>Opening Balance Amount (Rs.)</label>
                    <input class="input" type="number" step="0.01" min="0" name="opening_amount" id="v_open_amt" value="0">
                </div>
                <div class="field form-full">
                    <label>Proof of Opening Payment (Image / PDF, optional)</label>
                    <input class="input" type="file" name="opening_proof" accept="image/*,.pdf">
                </div>
                <div class="field form-full">
                    <label>Address</label>
                    <input class="input" name="address" id="v_addr" placeholder="Office / Depot / City">
                </div>
                <div class="field form-full">
                    <label>Notes</label>
                    <input class="input" name="notes" id="v_notes" placeholder="Payment terms, account number, etc.">
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('vendorModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Save Vendor</button>
            </div>
        </form>
    </div>
</div>

{{-- Record Vendor Payment Modal --}}
<div class="modal-backdrop" id="paymentModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title" id="payModalTitle">Add Vendor Payment / Advance</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('paymentModal')">✕</button>
        </div>
        <form id="paymentForm" method="POST" action="" enctype="multipart/form-data">
            @csrf
            <div class="form-grid">
                <div class="field">
                    <label>Payment Amount (Rs.) *</label>
                    <input class="input" type="number" step="0.01" min="1" name="amount" required placeholder="e.g. 150000">
                </div>
                <div class="field">
                    <label>Payment Method *</label>
                    <select name="payment_method" required>
                        <option value="Bank Transfer">Bank Transfer</option>
                        <option value="Cash">Cash</option>
                        <option value="Cheque">Cheque</option>
                        <option value="JazzCash / EasyPaisa">JazzCash / EasyPaisa</option>
                    </select>
                </div>
                <div class="field form-full">
                    <label>Proof of Payment Slip / Receipt (Image / PDF)</label>
                    <input class="input" type="file" name="proof" accept="image/*,.pdf">
                </div>
                <div class="field form-full">
                    <label>Notes / Reference No.</label>
                    <input class="input" name="notes" placeholder="Bank slip #, cheque #, or remarks">
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('paymentModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Record Payment</button>
            </div>
        </form>
    </div>
</div>

{{-- Vendor Delete Choice Modal: vendor only, or vendor + its products.
     Ledger, invoices and expenses are financial history and are never deleted. --}}
<div class="modal-backdrop" id="vendorDeleteModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title">Delete Vendor?</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('vendorDeleteModal')">✕</button>
        </div>
        <form id="vendorDeleteForm" method="POST" action="">
            @csrf
            @method('DELETE')
            <p style="margin:0 0 8px;"><strong id="vdVendorName"></strong></p>
            <p id="vdBalanceWarning" style="display:none; margin:0 0 8px; color:var(--danger); font-weight:600;"></p>
            <p style="margin:0 0 6px; color:var(--muted); font-size:13px;">
                <strong>Delete Vendor Only:</strong> the vendor is archived. Its products stay in stock,
                and its ledger, invoices and expenses stay as history.
            </p>
            <p style="margin:0; color:var(--muted); font-size:13px;">
                <strong>Delete Vendor &amp; Products:</strong> the vendor and all products linked to it are
                archived. Ledger, invoices and expenses still stay as history. Nothing is permanently erased.
            </p>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px; flex-wrap:wrap;">
                <button type="button" class="btn" onclick="closeModal('vendorDeleteModal')">Cancel</button>
                <button type="submit" class="btn btn-primary" name="delete_scope" value="vendor_only">Delete Vendor Only</button>
                <button type="submit" class="btn btn-danger" name="delete_scope" value="vendor_and_products">Delete Vendor &amp; Products</button>
            </div>
        </form>
    </div>
</div>

{{-- Vendor Ledger Modal --}}
<div class="modal-backdrop" id="ledgerModal">
    <div class="modal" style="max-width:780px;">
        <div class="card-header">
            <div>
                <h2 class="card-title" id="ledgerTitle">Vendor Ledger</h2>
                <div id="ledgerSummary" style="font-size:12px; color:var(--muted); margin-top:2px;"></div>
            </div>
            <button type="button" class="btn btn-sm" onclick="closeModal('ledgerModal')">✕</button>
        </div>
        <div class="table-wrap" style="max-height:420px; overflow-y:auto;">
            <table>
                <thead>
                    <tr>
                        <th>Date</th>
                        <th>Type &amp; Reference</th>
                        <th>Method / Proof</th>
                        <th style="text-align:right;">Balance Impact</th>
                    </tr>
                </thead>
                <tbody id="ledgerRows"></tbody>
            </table>
        </div>
    </div>
</div>

{{-- Create Stock Return Modal --}}
<div class="modal-backdrop" id="returnModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title">Return Stock to Supplier</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('returnModal')">✕</button>
        </div>
        <form method="POST" action="{{ route('admin.stock_returns.store') }}" enctype="multipart/form-data">
            @csrf
            <div class="form-grid">
                <div class="field form-full">
                    <label>Product to Return *</label>
                    <select name="product_id" id="ret_product" required onchange="onReturnProductChange()">
                        <option value="">-- Select Product --</option>
                        @foreach($products as $p)
                            <option value="{{ $p->id }}"
                                    data-stock="{{ (int) $p->stock_qty }}"
                                    data-rate="{{ (float) $p->purchase_price }}"
                                    data-vendor="{{ $p->vendor_id }}">
                                {{ $p->name }} (In Stock: {{ (int) $p->stock_qty }} · Rate: Rs. {{ number_format((float) $p->purchase_price, 0) }})
                            </option>
                        @endforeach
                    </select>
                </div>
                <div class="field form-full">
                    <label>Vendor / Supplier</label>
                    <select name="vendor_id" id="ret_vendor">
                        <option value="">-- Optional / Unlinked Supplier --</option>
                        @foreach($vendors as $v)
                            <option value="{{ $v->id }}">{{ $v->name }} {{ $v->company_name ? '(' . $v->company_name . ')' : '' }}</option>
                        @endforeach
                    </select>
                </div>
                <div class="field">
                    <label>Return Quantity *</label>
                    <input class="input" type="number" min="1" name="quantity" id="ret_qty" required value="1" oninput="updateReturnPreview()">
                </div>
                <div class="field">
                    <label>Return Rate / Unit (Rs.) *</label>
                    <input class="input" type="number" step="0.01" min="0.01" name="unit_rate" id="ret_rate" required value="0" oninput="updateReturnPreview()">
                </div>
                <div class="field">
                    <label>Company Deduction (%)</label>
                    <input class="input" type="number" step="0.1" min="0" max="100" name="deduction_percent" id="ret_pct" value="0" oninput="updateReturnPreview()">
                </div>
                <div class="field">
                    <label>Cargo / Freight Charges (Rs.)</label>
                    <input class="input" type="number" step="0.01" min="0" name="cargo_charges" id="ret_cargo" value="0" oninput="updateReturnPreview()">
                </div>
                <div class="field form-full" style="background:var(--surface-soft); border:1px solid var(--border); padding:10px 12px; border-radius:11px; font-size:13px;">
                    <div>Gross Return: <strong id="prev_gross">Rs. 0.00</strong></div>
                    <div>Deduction Cut: <strong id="prev_deduct" style="color:var(--danger);">-Rs. 0.00</strong> · Cargo: <strong id="prev_cargo" style="color:var(--danger);">-Rs. 0.00</strong></div>
                    <div style="margin-top:4px; font-size:15px;">Expected Net Refund (Pending Approval): <strong id="prev_net" style="color:var(--primary);">Rs. 0.00</strong></div>
                </div>
                <div class="field form-full">
                    <label>Reason</label>
                    <input class="input" name="reason" placeholder="e.g. Unsold seasonal stock, near expiry, damaged batch">
                </div>
                <div class="field form-full">
                    <label>Dispatch Bilty / Return Challan Proof (optional)</label>
                    <input class="input" type="file" name="proof" accept="image/*,.pdf">
                </div>
                <div class="field form-full">
                    <label>Notes</label>
                    <input class="input" name="notes" placeholder="Transporter name, bilty #, or remarks">
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('returnModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Submit Return</button>
            </div>
        </form>
    </div>
</div>

{{-- Approve Stock Return Modal --}}
<div class="modal-backdrop" id="approveModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title">Approve &amp; Settle Stock Return</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('approveModal')">✕</button>
        </div>
        <form id="approveForm" method="POST" action="" enctype="multipart/form-data">
            @csrf
            <div id="approveSummary" style="margin-bottom:14px; padding:10px 12px; border-radius:11px; background:var(--surface-soft); border:1px solid var(--border); font-size:13px;"></div>
            <div class="form-grid">
                <div class="field form-full">
                    <label>How Did the Company Settle This Refund? *</label>
                    <select name="settlement_mode" id="app_mode" required onchange="toggleRefundMethod()">
                        <option value="VENDOR_CREDIT">Credit Vendor Account Balance (+Net Refund)</option>
                        <option value="DIRECT_REFUND">Refund Received Directly (Cash / Bank Transfer)</option>
                    </select>
                </div>
                <div class="field form-full" id="app_method_wrap" style="display:none;">
                    <label>Refund Payment Method</label>
                    <select name="refund_payment_method">
                        <option value="Bank Transfer">Bank Transfer</option>
                        <option value="Cash">Cash</option>
                        <option value="Cheque">Cheque</option>
                        <option value="JazzCash / EasyPaisa">JazzCash / EasyPaisa</option>
                    </select>
                </div>
                <div class="field form-full">
                    <label>Credit Note / Refund Proof (Image / PDF, optional)</label>
                    <input class="input" type="file" name="settlement_proof" accept="image/*,.pdf">
                </div>
                <div class="field form-full">
                    <label>Settlement Notes</label>
                    <input class="input" name="settlement_notes" placeholder="Credit note #, bank ref #, or remarks">
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('approveModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Confirm Approval</button>
            </div>
        </form>
    </div>
</div>

{{-- Reject Stock Return Modal --}}
<div class="modal-backdrop" id="rejectModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title">Reject Return &amp; Restore Stock</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('rejectModal')">✕</button>
        </div>
        <form id="rejectForm" method="POST" action="">
            @csrf
            <div id="rejectSummary" style="margin-bottom:14px; font-size:13px; color:var(--muted);"></div>
            <div class="field">
                <label>Rejection Reason</label>
                <input class="input" name="reason" placeholder="e.g. Company refused return; stock returned to warehouse">
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('rejectModal')">Cancel</button>
                <button type="submit" class="btn btn-danger">Reject &amp; Restore Stock</button>
            </div>
        </form>
    </div>
</div>
@endsection

@push('scripts')
<script>
const vendorStoreUrl = "{{ route('admin.vendors.store') }}";
const vendorBaseUrl = "{{ url('/admin/vendors') }}";
const returnBaseUrl = "{{ url('/admin/stock-returns') }}";

function openVendorModal(v = null) {
    const form = document.getElementById('vendorForm');
    const method = document.getElementById('vendorMethod');
    if (v) {
        document.getElementById('vendorModalTitle').textContent = 'Edit Vendor Account';
        form.action = vendorBaseUrl + '/' + v.id;
        method.value = 'PUT';
        document.getElementById('v_biz').value = v.business_id || '';
        document.getElementById('v_name').value = v.name || '';
        document.getElementById('v_company').value = v.company_name || '';
        document.getElementById('v_phone').value = v.phone || '';
        document.getElementById('v_email').value = v.email || '';
        const openVal = parseFloat(v.opening_balance || 0);
        document.getElementById('v_open_type').value = openVal < 0 ? 'payable' : 'advance';
        document.getElementById('v_open_amt').value = Math.abs(openVal);
        document.getElementById('v_addr').value = v.address || '';
        document.getElementById('v_notes').value = v.notes || '';
    } else {
        document.getElementById('vendorModalTitle').textContent = 'Create Vendor Account';
        form.action = vendorStoreUrl;
        method.value = 'POST';
        form.reset();
    }
    openModal('vendorModal');
}

function openVendorDeleteModal(v) {
    document.getElementById('vdVendorName').textContent = v.name || 'Vendor';
    const form = document.getElementById('vendorDeleteForm');
    form.action = vendorBaseUrl + '/' + v.id;
    const bal = parseFloat(v.live_balance || 0);
    const warn = document.getElementById('vdBalanceWarning');
    if (bal < -0.01) {
        warn.textContent = 'Warning: Payable outstanding to this vendor: Rs. ' + Math.abs(bal).toFixed(2);
        warn.style.display = 'block';
    } else if (bal > 0.01) {
        warn.textContent = 'Warning: Advance held with this vendor: Rs. ' + bal.toFixed(2);
        warn.style.display = 'block';
    } else {
        warn.style.display = 'none';
    }
    openModal('vendorDeleteModal');
}

function openPaymentModal(v) {
    document.getElementById('payModalTitle').textContent = 'Add Payment for ' + (v.name || 'Vendor');
    const form = document.getElementById('paymentForm');
    form.action = vendorBaseUrl + '/' + v.id + '/payment';
    form.reset();
    openModal('paymentModal');
}

function escapeHtml(str) {
    return String(str || '').replace(/[&<>"']/g, s => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[s]));
}

function openLedgerModal(v, txs) {
    document.getElementById('ledgerTitle').textContent = 'Ledger: ' + (v.name || 'Vendor');
    const bal = parseFloat(v.live_balance || 0);
    const balLabel = bal > 0 ? ('Advance: Rs. ' + bal.toFixed(2)) : (bal < 0 ? ('Payable: Rs. ' + Math.abs(bal).toFixed(2)) : 'Settled (Rs. 0.00)');
    document.getElementById('ledgerSummary').textContent = 'Opening: Rs. ' + parseFloat(v.opening_balance || 0).toFixed(2) + ' · Live Balance: ' + balLabel;

    const tbody = document.getElementById('ledgerRows');
    if (!txs || txs.length === 0) {
        tbody.innerHTML = '<tr><td colspan="4" style="text-align:center; padding:24px; color:var(--muted);">No ledger entries recorded yet.</td></tr>';
    } else {
        tbody.innerHTML = txs.map(t => {
            const dt = t.transaction_date_millis ? new Date(Number(t.transaction_date_millis)).toLocaleString() : '-';
            const signed = parseFloat(t.signed_amount || 0);
            const amt = parseFloat(t.amount || 0);
            let impactHtml = '<span class="badge badge-gray">Rs. ' + amt.toFixed(2) + ' (Direct)</span>';
            if (signed > 0) {
                impactHtml = '<strong style="color:var(--success);">+Rs. ' + signed.toFixed(2) + '</strong>';
            } else if (signed < 0) {
                impactHtml = '<strong style="color:var(--danger);">-Rs. ' + Math.abs(signed).toFixed(2) + '</strong>';
            }
            const proofLink = t.proof_path ? ' · <a href="' + escapeHtml(t.proof_path) + '" target="_blank" style="color:var(--primary); text-decoration:underline;">Proof</a>' : '';
            return '<tr>' +
                '<td style="font-size:12px;">' + escapeHtml(dt) + '</td>' +
                '<td><strong>' + escapeHtml(t.type) + '</strong><div style="font-size:12px; color:var(--muted);">' + escapeHtml(t.reference_label || t.notes || '') + '</div></td>' +
                '<td style="font-size:12px;">' + escapeHtml(t.payment_method || '-') + proofLink + '</td>' +
                '<td class="num" style="text-align:right;">' + impactHtml + '</td>' +
                '</tr>';
        }).join('');
    }
    openModal('ledgerModal');
}

function openReturnModal() {
    openModal('returnModal');
    updateReturnPreview();
}

function onReturnProductChange() {
    const sel = document.getElementById('ret_product');
    const opt = sel.options[sel.selectedIndex];
    if (!opt || !opt.value) return;
    const rate = parseFloat(opt.getAttribute('data-rate') || '0');
    const stock = parseInt(opt.getAttribute('data-stock') || '1', 10);
    const vendorId = opt.getAttribute('data-vendor') || '';
    document.getElementById('ret_rate').value = rate > 0 ? rate : 0;
    document.getElementById('ret_qty').max = Math.max(1, stock);
    if (vendorId) {
        document.getElementById('ret_vendor').value = vendorId;
    }
    updateReturnPreview();
}

function updateReturnPreview() {
    const qty = Math.max(0, parseInt(document.getElementById('ret_qty').value || '0', 10));
    const rate = Math.max(0, parseFloat(document.getElementById('ret_rate').value || '0'));
    const pct = Math.min(100, Math.max(0, parseFloat(document.getElementById('ret_pct').value || '0')));
    const cargo = Math.max(0, parseFloat(document.getElementById('ret_cargo').value || '0'));
    const gross = qty * rate;
    const deduct = gross * (pct / 100);
    const net = Math.max(0, gross - deduct - cargo);
    document.getElementById('prev_gross').textContent = 'Rs. ' + gross.toFixed(2);
    document.getElementById('prev_deduct').textContent = '-Rs. ' + deduct.toFixed(2);
    document.getElementById('prev_cargo').textContent = '-Rs. ' + cargo.toFixed(2);
    document.getElementById('prev_net').textContent = 'Rs. ' + net.toFixed(2);
}

function openApproveModal(sr) {
    const form = document.getElementById('approveForm');
    form.action = returnBaseUrl + '/' + sr.id + '/approve';
    form.reset();
    const hasVendor = Boolean(sr.vendor_id && String(sr.vendor_id).trim() !== '');
    const modeSel = document.getElementById('app_mode');
    modeSel.options[0].disabled = !hasVendor;
    modeSel.value = hasVendor ? 'VENDOR_CREDIT' : 'DIRECT_REFUND';
    toggleRefundMethod();
    document.getElementById('approveSummary').innerHTML =
        '<strong>' + escapeHtml(sr.product_name) + '</strong> (' + Number(sr.quantity) + ' units)<br>' +
        'Net Refund: <strong>Rs. ' + parseFloat(sr.net_refund_amount || 0).toFixed(2) + '</strong>' +
        (hasVendor ? (' · Vendor: ' + escapeHtml(sr.vendor_name)) : ' · Unlinked Supplier');
    openModal('approveModal');
}

function toggleRefundMethod() {
    const mode = document.getElementById('app_mode').value;
    document.getElementById('app_method_wrap').style.display = (mode === 'DIRECT_REFUND') ? 'block' : 'none';
}

function openRejectModal(sr) {
    const form = document.getElementById('rejectForm');
    form.action = returnBaseUrl + '/' + sr.id + '/reject';
    form.reset();
    document.getElementById('rejectSummary').textContent =
        'Rejecting this return will immediately restore ' + Number(sr.quantity) + ' units back into stock for "' + (sr.product_name || '') + '".';
    openModal('rejectModal');
}
</script>
@endpush
