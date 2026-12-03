@extends('admin.layout')
@section('title', 'Review Purchase Import')

@section('content')
@php
    $totalItems = $items->count();
    $approvedItems = $items->where('status', 'APPROVED')->count();
    $pendingItems = $totalItems - $approvedItems;
    $totalValue = $items->sum('value');
    $pendingValue = $items->where('status', 'PENDING')->sum('value');
    $statusBadge = $import->status === 'COMPLETED' ? 'badge-green' : ($import->status === 'PARTIAL' ? 'badge-blue' : 'badge-amber');
@endphp

<div class="toolbar" style="justify-content:space-between;">
    <div>
        <a href="{{ route('admin.imports') }}" class="btn btn-sm">&larr; All Imports</a>
    </div>
    <div style="display:flex; gap:8px; flex-wrap:wrap;">
        <button type="button" class="btn" onclick="openImportItemModal()">+ Add Line</button>
        @if($pendingItems > 0)
            <form method="POST" action="{{ route('admin.imports.approve_all', $import->id) }}" style="display:inline;"
                  data-confirm-title="Approve All Lines"
                  data-confirm-item="{{ $pendingItems }} pending line(s)"
                  data-confirm-message="Every pending line will create stock, a Stock Purchase expense and a vendor payable entry. This cannot be undone from the draft."
                  data-confirm-btn="Approve All">
                @csrf
                <button type="submit" class="btn btn-primary">Approve All ({{ $pendingItems }})</button>
            </form>
        @endif
        <form method="POST" action="{{ route('admin.imports.delete', $import->id) }}" style="display:inline;"
              data-confirm-title="Delete Draft Import"
              data-confirm-item="{{ $import->vendor_name !== '' ? $import->vendor_name : 'Draft Import' }}"
              data-confirm-message="This deletes the draft and its pending lines only. No stock, expenses or vendor balances are affected. Approved lines stay as recorded."
              data-confirm-btn="Delete Draft">
            @csrf
            @method('DELETE')
            <button type="submit" class="btn btn-sm btn-danger">Delete Draft</button>
        </form>
    </div>
</div>

<div class="card" style="margin-bottom:16px;">
    <div style="display:flex; gap:18px; flex-wrap:wrap; align-items:flex-start;">
        <div style="flex:1; min-width:220px;">
            <div style="font-size:12px; color:var(--muted); text-transform:uppercase; font-weight:700;">Vendor</div>
            <div style="font-size:17px; font-weight:700;">{{ $import->vendor_name !== '' ? $import->vendor_name : 'No Vendor' }}</div>
            <div style="font-size:12.5px; color:var(--muted);">
                {{ $bizMap[$import->business_id]->name ?? 'Business' }}
                @if($import->source_label) · {{ $import->source_label }} @endif
            </div>
            <div style="font-size:12.5px; color:var(--muted);">
                Created {{ \Carbon\Carbon::createFromTimestampMs($import->created_at_ms)->format('d M Y, h:i A') }} by {{ $import->performed_by_name }}
            </div>
        </div>
        <div>
            <div style="font-size:12px; color:var(--muted); text-transform:uppercase; font-weight:700;">Status</div>
            <span class="badge {{ $statusBadge }}">{{ $import->status }}</span>
            <div style="font-size:12.5px; color:var(--muted); margin-top:4px;">{{ $approvedItems }} / {{ $totalItems }} lines approved</div>
        </div>
        <div>
            <div style="font-size:12px; color:var(--muted); text-transform:uppercase; font-weight:700;">Total Value</div>
            <div class="num" style="font-weight:700;">Rs. {{ number_format((float) $totalValue, 0) }}</div>
            <div style="font-size:12.5px; color:var(--muted);">Pending: Rs. {{ number_format((float) $pendingValue, 0) }}</div>
        </div>
        @if($vendorBalance !== null)
            <div>
                <div style="font-size:12px; color:var(--muted); text-transform:uppercase; font-weight:700;">Vendor Balance Now</div>
                <div class="num" style="font-weight:700; color:{{ $vendorBalance < 0 ? 'var(--danger)' : 'var(--text)' }};">Rs. {{ number_format($vendorBalance, 0) }}</div>
                <div style="font-size:12.5px; color:var(--muted);">{{ $vendorBalance < 0 ? 'Payable due to vendor' : 'Advance with vendor' }}</div>
            </div>
        @endif
    </div>
    <p style="font-size:12.5px; color:var(--muted); margin:12px 0 0;">
        Approving a line creates the product (or adds stock to the matching product + batch), logs a Stock Purchase expense settled via the vendor account,
        and increases the vendor payable by that line's value. The supplier policy text is internal product info only and is never printed on customer invoices.
    </p>
</div>

<div class="card">
    <div class="table-wrap">
        <table>
            <thead>
                <tr>
                    <th>Product &amp; Batch</th>
                    <th>Brand / Company</th>
                    <th>Qty</th>
                    <th>Value</th>
                    <th>Cost / Unit</th>
                    <th>Policy (Internal)</th>
                    <th>Status</th>
                    <th style="text-align:right;">Actions</th>
                </tr>
            </thead>
            <tbody>
                @forelse($items as $item)
                    @php $itemJson = (array) $item; @endphp
                    <tr>
                        <td>
                            <strong>{{ $item->product_name }}</strong>
                            @if($item->pack_size)<span class="badge badge-gray" style="margin-left:4px;">{{ $item->pack_size }}</span>@endif
                            @if($item->batch_number)
                                <div style="font-size:12px; color:var(--muted);">Batch: {{ $item->batch_number }}</div>
                            @endif
                        </td>
                        <td style="font-size:12.5px;">
                            {{ $item->brand }}
                            @if($item->brand && $item->company) · @endif
                            {{ $item->company }}
                        </td>
                        <td class="num">{{ $item->quantity }}</td>
                        <td class="num">Rs. {{ number_format((float) $item->value, 0) }}</td>
                        <td class="num">Rs. {{ number_format((float) $item->cost_per_unit, 2) }}</td>
                        <td style="font-size:12px; color:var(--muted); max-width:220px;">{{ $item->policy }}</td>
                        <td>
                            @if($item->status === 'APPROVED')
                                <span class="badge badge-green">APPROVED</span>
                                <div style="font-size:11.5px; color:var(--muted); margin-top:3px;">
                                    by {{ $item->approved_by_name }} · {{ $item->approved_at_ms > 0 ? \Carbon\Carbon::createFromTimestampMs($item->approved_at_ms)->format('d M Y') : '' }}
                                </div>
                            @else
                                <span class="badge badge-amber">PENDING</span>
                            @endif
                        </td>
                        <td style="text-align:right; white-space:nowrap;">
                            @if($item->status === 'PENDING')
                                <form method="POST" action="{{ route('admin.imports.items.approve', $item->id) }}" style="display:inline;">
                                    @csrf
                                    <button type="submit" class="btn btn-sm btn-primary">Approve</button>
                                </form>
                                <button type="button" class="btn btn-sm" onclick='openImportItemModal(@json($itemJson))'>Edit</button>
                                <form method="POST" action="{{ route('admin.imports.items.delete', $item->id) }}" style="display:inline;"
                                      data-confirm-title="Remove Draft Line"
                                      data-confirm-item="{{ $item->product_name }}"
                                      data-confirm-message="This removes the line from the draft only. No stock, expense or balance is affected."
                                      data-confirm-btn="Remove Line">
                                    @csrf
                                    @method('DELETE')
                                    <button type="submit" class="btn btn-sm btn-danger">Delete</button>
                                </form>
                            @else
                                <span style="font-size:12px; color:var(--muted);">Recorded</span>
                            @endif
                        </td>
                    </tr>
                @empty
                    <tr><td colspan="8" style="text-align:center; color:var(--muted); padding:28px;">This draft has no lines. Use “+ Add Line” to add one manually.</td></tr>
                @endforelse
            </tbody>
        </table>
    </div>
</div>

{{-- Add / Edit Draft Line Modal --}}
<div class="modal-backdrop" id="importItemModal">
    <div class="modal">
        <div class="card-header">
            <h2 class="card-title" id="importItemModalTitle">Add Line</h2>
            <button type="button" class="btn btn-sm" onclick="closeModal('importItemModal')">✕</button>
        </div>
        <form id="importItemForm" method="POST" action="{{ route('admin.imports.items.store', $import->id) }}">
            @csrf
            <input type="hidden" name="_method" id="importItemMethod" value="POST">
            <div class="form-grid">
                <div class="field form-full">
                    <label>Product Name *</label>
                    <input class="input" name="product_name" id="ii_name" required>
                </div>
                <div class="field">
                    <label>Pack Size</label>
                    <input class="input" name="pack_size" id="ii_pack" placeholder="e.g. 160-Gms.">
                </div>
                <div class="field">
                    <label>Batch</label>
                    <input class="input" name="batch_number" id="ii_batch">
                </div>
                <div class="field">
                    <label>Brand</label>
                    <input class="input" name="brand" id="ii_brand">
                </div>
                <div class="field">
                    <label>Company</label>
                    <input class="input" name="company" id="ii_company">
                </div>
                <div class="field">
                    <label>Quantity *</label>
                    <input class="input" type="number" min="1" name="quantity" id="ii_qty" required value="1" oninput="updateImportItemCost()">
                </div>
                <div class="field">
                    <label>Value (Total) *</label>
                    <input class="input" type="number" step="0.01" min="0" name="value" id="ii_value" required value="0" oninput="updateImportItemCost()">
                </div>
                <div class="field form-full">
                    <label>Cost Per Unit (Auto)</label>
                    <input class="input" id="ii_cost" readonly value="Rs. 0.00" style="background:var(--surface-soft);">
                </div>
                <div class="field form-full">
                    <label>Policy (Internal Only, Never on Customer Invoices)</label>
                    <input class="input" name="policy" id="ii_policy">
                </div>
            </div>
            <div style="display:flex; justify-content:flex-end; gap:10px; margin-top:18px;">
                <button type="button" class="btn" onclick="closeModal('importItemModal')">Cancel</button>
                <button type="submit" class="btn btn-primary">Save Line</button>
            </div>
        </form>
    </div>
</div>
@endsection

@push('scripts')
<script>
const importItemStoreUrl = "{{ route('admin.imports.items.store', $import->id) }}";
const importItemBaseUrl = "{{ url('/admin/import-items') }}";

function updateImportItemCost() {
    const qty = parseInt(document.getElementById('ii_qty').value, 10) || 0;
    const val = parseFloat(document.getElementById('ii_value').value) || 0;
    const cost = qty > 0 ? (val / qty) : 0;
    document.getElementById('ii_cost').value = 'Rs. ' + cost.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function openImportItemModal(item = null) {
    const form = document.getElementById('importItemForm');
    const method = document.getElementById('importItemMethod');
    if (item) {
        document.getElementById('importItemModalTitle').textContent = 'Edit Line';
        form.action = importItemBaseUrl + '/' + item.id;
        method.value = 'PUT';
        document.getElementById('ii_name').value = item.product_name || '';
        document.getElementById('ii_pack').value = item.pack_size || '';
        document.getElementById('ii_batch').value = item.batch_number || '';
        document.getElementById('ii_brand').value = item.brand || '';
        document.getElementById('ii_company').value = item.company || '';
        document.getElementById('ii_qty').value = item.quantity ?? 1;
        document.getElementById('ii_value').value = item.value ?? 0;
        document.getElementById('ii_policy').value = item.policy || '';
    } else {
        document.getElementById('importItemModalTitle').textContent = 'Add Line';
        form.action = importItemStoreUrl;
        method.value = 'POST';
        form.reset();
        document.getElementById('ii_qty').value = 1;
        document.getElementById('ii_value').value = 0;
    }
    updateImportItemCost();
    openModal('importItemModal');
}
</script>
@endpush
