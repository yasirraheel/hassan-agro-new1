@extends('admin.layout')
@section('title', 'Purchase Imports')

@section('content')
<div class="card" style="margin-bottom:16px;">
    <div class="card-header">
        <h2 class="card-title">Import Supplier CSV (Draft)</h2>
    </div>
    <p style="font-size:13px; color:var(--muted); margin:0 0 12px;">
        Upload a supplier invoice CSV with columns: Product Name, Pack Size, Brand, Company, Batch, Quantity, Value, Policy, Vendor.
        The upload only creates a <strong>draft</strong>: no stock, no expenses and no vendor balance changes happen until you review the draft and approve its lines.
        Cost per unit is calculated automatically as Value &divide; Quantity. There is no sale price in the import.
    </p>
    <form method="POST" action="{{ route('admin.imports.store') }}" enctype="multipart/form-data" style="display:flex; gap:10px; flex-wrap:wrap; align-items:flex-end;">
        @csrf
        <div class="field" style="min-width:220px;">
            <label>Business *</label>
            <select name="business_id" required>
                @foreach($businesses as $b)
                    <option value="{{ $b->id }}" {{ $selectedBizId === $b->id ? 'selected' : '' }}>{{ $b->name }}</option>
                @endforeach
            </select>
        </div>
        <div class="field" style="flex:1; min-width:240px;">
            <label>CSV File *</label>
            <input class="input" type="file" name="csv_file" accept=".csv,text/csv" required>
        </div>
        <button type="submit" class="btn btn-primary">Upload &amp; Create Draft</button>
    </form>
</div>

<div class="toolbar" style="justify-content:space-between;">
    <div style="display:flex; gap:8px; flex-wrap:wrap;">
        <a href="{{ route('admin.imports') }}" class="btn {{ $statusFilter === 'all' ? 'btn-primary' : '' }}">All</a>
        <a href="{{ route('admin.imports', ['status' => 'DRAFT']) }}" class="btn {{ $statusFilter === 'DRAFT' ? 'btn-primary' : '' }}">Drafts</a>
        <a href="{{ route('admin.imports', ['status' => 'PARTIAL']) }}" class="btn {{ $statusFilter === 'PARTIAL' ? 'btn-primary' : '' }}">Partial</a>
        <a href="{{ route('admin.imports', ['status' => 'COMPLETED']) }}" class="btn {{ $statusFilter === 'COMPLETED' ? 'btn-primary' : '' }}">Completed</a>
    </div>
</div>

<div class="card">
    <div class="table-wrap">
        <table>
            <thead>
                <tr>
                    <th>Vendor &amp; Source</th>
                    <th>Business</th>
                    <th>Status</th>
                    <th>Lines</th>
                    <th>Total Value</th>
                    <th>Pending Value</th>
                    <th>Created</th>
                    <th style="text-align:right;">Actions</th>
                </tr>
            </thead>
            <tbody>
                @forelse($imports as $imp)
                    @php
                        $st = $stats[$imp->id] ?? null;
                        $totalItems = (int) ($st->total_items ?? 0);
                        $approvedItems = (int) ($st->approved_items ?? 0);
                        $statusBadge = $imp->status === 'COMPLETED' ? 'badge-green' : ($imp->status === 'PARTIAL' ? 'badge-blue' : 'badge-amber');
                    @endphp
                    <tr>
                        <td>
                            <strong>{{ $imp->vendor_name !== '' ? $imp->vendor_name : 'No Vendor' }}</strong>
                            <div style="font-size:12px; color:var(--muted);">{{ $imp->source_label !== '' ? $imp->source_label : 'Manual / App Import' }}</div>
                        </td>
                        <td>{{ $bizMap[$imp->business_id]->name ?? 'Business' }}</td>
                        <td><span class="badge {{ $statusBadge }}">{{ $imp->status }}</span></td>
                        <td class="num">{{ $approvedItems }} / {{ $totalItems }} approved</td>
                        <td class="num">Rs. {{ number_format((float) ($st->total_value ?? 0), 0) }}</td>
                        <td class="num">Rs. {{ number_format((float) ($st->pending_value ?? 0), 0) }}</td>
                        <td>
                            <div>{{ \Carbon\Carbon::createFromTimestampMs($imp->created_at_ms)->format('d M Y') }}</div>
                            <div style="font-size:12px; color:var(--muted);">{{ $imp->performed_by_name }}</div>
                        </td>
                        <td style="text-align:right; white-space:nowrap;">
                            <a href="{{ route('admin.imports.show', $imp->id) }}" class="btn btn-sm">Review</a>
                            <form method="POST" action="{{ route('admin.imports.delete', $imp->id) }}" style="display:inline;"
                                  data-confirm-title="Delete Draft Import"
                                  data-confirm-item="{{ $imp->vendor_name !== '' ? $imp->vendor_name : 'Draft Import' }}"
                                  data-confirm-message="This deletes the draft and its pending lines only. No stock, expenses or vendor balances are affected. Approved lines stay as recorded."
                                  data-confirm-btn="Delete Draft">
                                @csrf
                                @method('DELETE')
                                <button type="submit" class="btn btn-sm btn-danger">Delete</button>
                            </form>
                        </td>
                    </tr>
                @empty
                    <tr><td colspan="8" style="text-align:center; color:var(--muted); padding:28px;">No purchase imports yet. Upload a supplier CSV above to create the first draft.</td></tr>
                @endforelse
            </tbody>
        </table>
    </div>
</div>
@endsection
