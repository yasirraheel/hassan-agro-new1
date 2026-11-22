@extends('admin.layout')

@section('title', 'Activity Log & Deleted Records')

@section('content')
@php
    $actionBadgeClass = function (string $action): string {
        return match (strtoupper($action)) {
            'CREATE', 'REGISTER', 'APPROVE' => 'badge-green',
            'UPDATE', 'STOCK_ADJUST' => 'badge-blue',
            'DELETE', 'REVOKE', 'REJECT', 'BUSINESS_RESET' => 'badge-red',
            'RESTORE', 'VERIFY', 'BUSINESS_RESTORE' => 'badge-primary',
            'RETURN', 'TOGGLE' => 'badge-amber',
            'PAYMENT' => 'badge-green',
            default => 'badge-gray',
        };
    };

    $entityLabels = [
        'business' => 'Business',
        'product' => 'Product',
        'vendor' => 'Vendor Account',
        'vendor_transaction' => 'Vendor Ledger',
        'stock_return' => 'Stock Return',
        'customer' => 'Customer',
        'invoice' => 'Invoice / Sale',
        'expense' => 'Expense',
        'user' => 'Staff / User',
        'role' => 'Role',
        'auth' => 'Auth / Login',
    ];
@endphp

<div class="grid-4">
    <div class="card">
        <div class="kpi-label">Total Logged Actions</div>
        <div class="kpi-val">{{ number_format($totalLoggedCount) }}</div>
        <div class="kpi-sub">Every create, edit, sale, and delete</div>
    </div>
    <div class="card">
        <div class="kpi-label">Edits Tracked</div>
        <div class="kpi-val" style="color:var(--info);">{{ number_format($editsCount) }}</div>
        <div class="kpi-sub">With field-by-field before/after history</div>
    </div>
    <div class="card">
        <div class="kpi-label">Deletions Recorded</div>
        <div class="kpi-val" style="color:var(--danger);">{{ number_format($deletionsCount) }}</div>
        <div class="kpi-sub">Tracked by user name, email, and role</div>
    </div>
    <div class="card">
        <div class="kpi-label">Recoverable Deleted Items</div>
        <div class="kpi-val" style="color:var(--warn);">{{ number_format($recoverableDeletedCount) }}</div>
        <div class="kpi-sub">Soft-deleted items ready for 1-click restore</div>
    </div>
</div>

{{-- Segmented Module Tabs --}}
<div style="display:flex; align-items:center; justify-content:space-between; gap:12px; flex-wrap:wrap; margin-bottom:16px;">
    <div class="period-bar">
        <a href="{{ route('admin.audit', ['tab' => 'logs', 'business_id' => $selectedBizId ?: null]) }}"
           class="period-pill {{ $tab === 'logs' ? 'active' : '' }}">
            📋 Activity Log (All History)
        </a>
        <a href="{{ route('admin.audit', ['tab' => 'deleted', 'business_id' => $selectedBizId ?: null]) }}"
           class="period-pill {{ $tab === 'deleted' ? 'active' : '' }}">
            ♻️ Deleted Records (Recycle Bin)
            @if($recoverableDeletedCount > 0)
                <span class="badge {{ $tab === 'deleted' ? 'badge-amber' : 'badge-red' }}" style="margin-left:6px; padding:1px 7px; font-size:11px;">
                    {{ $recoverableDeletedCount }}
                </span>
            @endif
        </a>
    </div>

    @if($tab === 'logs')
        <a href="{{ route('admin.audit.export', request()->query()) }}" class="btn btn-sm">
            ⬇️ Export Filtered CSV
        </a>
    @endif
</div>

@if($tab === 'logs')
    {{-- Filter Bar for Activity Log --}}
    <div class="card" style="margin-bottom:16px;">
        <form method="GET" action="{{ route('admin.audit') }}" class="toolbar" style="margin-bottom:0;">
            <input type="hidden" name="tab" value="logs">
            @if($selectedBizId !== '')
                <input type="hidden" name="business_id" value="{{ $selectedBizId }}">
            @endif

            <div style="flex:1; min-width:210px;">
                <input type="text" name="q" value="{{ $search }}" class="input"
                       placeholder="Search user name, email, role, item, or summary...">
            </div>

            <div style="width:155px;">
                <select name="action" class="input">
                    <option value="ALL" {{ $actionFilter === 'ALL' ? 'selected' : '' }}>All Actions</option>
                    @foreach(['CREATE', 'UPDATE', 'DELETE', 'RESTORE', 'BUSINESS_RESET', 'BUSINESS_RESTORE', 'PAYMENT', 'RETURN', 'APPROVE', 'REJECT', 'STOCK_ADJUST', 'VERIFY', 'TOGGLE', 'LOGIN', 'REGISTER', 'REVOKE'] as $act)
                        <option value="{{ $act }}" {{ $actionFilter === $act ? 'selected' : '' }}>{{ $act }}</option>
                    @endforeach
                </select>
            </div>

            <div style="width:155px;">
                <select name="entity_type" class="input">
                    <option value="all" {{ $entityFilter === 'all' ? 'selected' : '' }}>All Modules</option>
                    @foreach($entityLabels as $ek => $el)
                        <option value="{{ $ek }}" {{ $entityFilter === $ek ? 'selected' : '' }}>{{ $el }}</option>
                    @endforeach
                </select>
            </div>

            <div style="width:145px;">
                <select name="source" class="input">
                    <option value="ALL" {{ $sourceFilter === 'ALL' ? 'selected' : '' }}>All Sources</option>
                    <option value="ANDROID_APP" {{ $sourceFilter === 'ANDROID_APP' ? 'selected' : '' }}>Android App</option>
                    <option value="ADMIN_PANEL" {{ $sourceFilter === 'ADMIN_PANEL' ? 'selected' : '' }}>Admin Panel</option>
                </select>
            </div>

            <div style="width:140px;">
                <input type="date" name="date_from" value="{{ $dateFrom }}" class="input" title="From Date">
            </div>
            <div style="width:140px;">
                <input type="date" name="date_to" value="{{ $dateTo }}" class="input" title="To Date">
            </div>

            <button type="submit" class="btn btn-primary">Filter</button>
            @if($search !== '' || $actionFilter !== 'ALL' || $entityFilter !== 'all' || $sourceFilter !== 'ALL' || $dateFrom !== '' || $dateTo !== '')
                <a href="{{ route('admin.audit', ['tab' => 'logs', 'business_id' => $selectedBizId ?: null]) }}" class="btn">Reset</a>
            @endif
        </form>
    </div>

    {{-- Activity Log Table --}}
    <div class="card">
        <div class="card-header">
            <h2 class="card-title">Complete Partner &amp; Staff Audit Trail</h2>
            <span style="font-size:12px; color:var(--muted);">
                Showing {{ $logs->count() }} of {{ number_format($logs->total()) }} recorded entries
            </span>
        </div>

        <div class="table-wrap">
            <table>
                <thead>
                <tr>
                    <th>Date &amp; Time</th>
                    <th>Performed By (User / Email / Role)</th>
                    <th>Action</th>
                    <th>Module &amp; Record</th>
                    <th>Details &amp; Changes</th>
                    <th style="text-align:right;">History / Action</th>
                </tr>
                </thead>
                <tbody>
                @forelse($logs as $log)
                    @php
                        $dt = $log->created_at_ms > 0
                            ? \Carbon\Carbon::createFromTimestampMs((int) $log->created_at_ms)->format('d M Y, h:i A')
                            : '-';
                        $changes = !empty($log->changes_json) ? (json_decode((string) $log->changes_json, true) ?: []) : [];
                        $oldVals = !empty($log->old_values_json) ? (json_decode((string) $log->old_values_json, true) ?: null) : null;
                        $newVals = !empty($log->new_values_json) ? (json_decode((string) $log->new_values_json, true) ?: null) : null;
                        $lookupKey = strtolower((string) $log->entity_type) . ':' . (string) $log->entity_id;
                        $canRestoreInline = strtoupper((string) $log->action) === 'DELETE' && !empty($softDeletedMap[$lookupKey]);
                        $modalPayload = [
                            'id' => $log->id,
                            'datetime' => $dt,
                            'action' => (string) $log->action,
                            'entityType' => $entityLabels[$log->entity_type] ?? ucfirst((string) $log->entity_type),
                            'entityLabel' => (string) $log->entity_label,
                            'businessName' => (string) ($log->business_name ?: 'System'),
                            'actorName' => (string) ($log->actor_name ?: 'Unknown'),
                            'actorEmail' => (string) ($log->actor_email ?: ''),
                            'actorRole' => (string) ($log->actor_role ?: ''),
                            'source' => (string) $log->source,
                            'deviceId' => (string) ($log->device_id ?: ''),
                            'ipAddress' => (string) ($log->ip_address ?: ''),
                            'summary' => (string) $log->summary,
                            'changes' => $changes,
                            'oldValues' => $oldVals,
                            'newValues' => $newVals,
                        ];
                    @endphp
                    <tr>
                        <td class="num" style="font-size:12.5px; color:var(--muted);">{{ $dt }}</td>
                        <td>
                            <div style="font-weight:700;">{{ $log->actor_name ?: 'Unknown User' }}</div>
                            @if($log->actor_email)
                                <div style="font-size:12px; color:var(--muted);">{{ $log->actor_email }}</div>
                            @endif
                            <div style="display:flex; gap:5px; flex-wrap:wrap; margin-top:4px;">
                                @if($log->actor_role)
                                    <span class="badge badge-primary" style="font-size:10.5px; padding:2px 7px;">{{ $log->actor_role }}</span>
                                @endif
                                <span class="badge {{ $log->source === 'ANDROID_APP' ? 'badge-blue' : 'badge-gray' }}" style="font-size:10.5px; padding:2px 7px;">
                                    {{ $log->source === 'ANDROID_APP' ? 'Android App' : 'Admin Panel' }}
                                </span>
                            </div>
                        </td>
                        <td>
                            <span class="badge {{ $actionBadgeClass((string) $log->action) }}">
                                {{ $log->action }}
                            </span>
                        </td>
                        <td>
                            <div style="font-weight:700;">{{ $log->entity_label ?: $log->entity_id }}</div>
                            <div style="font-size:12px; color:var(--muted);">
                                {{ $entityLabels[$log->entity_type] ?? ucfirst((string) $log->entity_type) }}
                                @if($log->business_name)
                                    · {{ $log->business_name }}
                                @endif
                            </div>
                        </td>
                        <td style="max-width:340px;">
                            <div style="font-size:13px;">{{ $log->summary }}</div>
                            @if(!empty($changes))
                                <div style="margin-top:5px; display:flex; flex-direction:column; gap:2px;">
                                    @foreach(array_slice($changes, 0, 2) as $ch)
                                        <div style="font-size:11.5px; color:var(--muted);">
                                            <strong>{{ $ch['label'] ?? $ch['field'] }}:</strong>
                                            <span style="text-decoration:line-through; color:var(--danger);">{{ $ch['old'] !== '' ? $ch['old'] : '(empty)' }}</span>
                                            &rarr;
                                            <span style="color:var(--success); font-weight:600;">{{ $ch['new'] !== '' ? $ch['new'] : '(empty)' }}</span>
                                        </div>
                                    @endforeach
                                    @if(count($changes) > 2)
                                        <div style="font-size:11px; color:var(--primary); font-weight:600;">
                                            +{{ count($changes) - 2 }} more changed field(s)
                                        </div>
                                    @endif
                                </div>
                            @endif
                        </td>
                        <td style="text-align:right; white-space:nowrap;">
                            <div style="display:inline-flex; gap:6px; align-items:center;">
                                <button type="button"
                                        class="btn btn-sm"
                                        data-audit="{{ json_encode($modalPayload) }}"
                                        onclick="openAuditDetailModal(this)">
                                    🔍 Details
                                </button>
                                @if($canRestoreInline)
                                    <form method="POST"
                                          action="{{ route('admin.audit.restore', ['entityType' => $log->entity_type, 'id' => $log->entity_id]) }}"
                                          data-confirm-title="Restore Deleted Record"
                                          data-confirm-item="{{ $log->entity_label }}"
                                          data-confirm-message="Restore this soft-deleted {{ $log->entity_type }} back into active records? It will automatically reappear on synced Android devices."
                                          data-confirm-btn="Restore Now"
                                          data-confirm-variant="warn"
                                          data-confirm-icon="♻️">
                                        @csrf
                                        <button type="submit" class="btn btn-sm btn-primary">♻️ Restore</button>
                                    </form>
                                @endif
                            </div>
                        </td>
                    </tr>
                @empty
                    <tr>
                        <td colspan="6" style="text-align:center; padding:32px; color:var(--muted);">
                            No activity logs match your current filters yet. All actions from Android apps and the Admin Panel will appear here automatically.
                        </td>
                    </tr>
                @endforelse
                </tbody>
            </table>
        </div>

        @if($logs->hasPages())
            <div style="display:flex; justify-content:space-between; align-items:center; gap:10px; margin-top:16px; flex-wrap:wrap;">
                <div style="font-size:12.5px; color:var(--muted);">
                    Page {{ $logs->currentPage() }} of {{ $logs->lastPage() }}
                </div>
                <div style="display:flex; gap:8px;">
                    @if($logs->onFirstPage())
                        <span class="btn btn-sm" style="opacity:0.45; pointer-events:none;">Previous</span>
                    @else
                        <a href="{{ $logs->previousPageUrl() }}" class="btn btn-sm">Previous</a>
                    @endif
                    @if($logs->hasMorePages())
                        <a href="{{ $logs->nextPageUrl() }}" class="btn btn-sm btn-primary">Next</a>
                    @else
                        <span class="btn btn-sm" style="opacity:0.45; pointer-events:none;">Next</span>
                    @endif
                </div>
            </div>
        @endif
    </div>
@else
    {{-- Dedicated Soft-Deleted Records (Recycle Bin) Tab --}}
    <div class="card" style="margin-bottom:16px;">
        <form method="GET" action="{{ route('admin.audit') }}" class="toolbar" style="margin-bottom:0;">
            <input type="hidden" name="tab" value="deleted">
            @if($selectedBizId !== '')
                <input type="hidden" name="business_id" value="{{ $selectedBizId }}">
            @endif

            <div style="flex:1; min-width:220px;">
                <input type="text" name="q" value="{{ $search }}" class="input"
                       placeholder="Search deleted item name, business, or user who deleted it...">
            </div>

            <div style="width:170px;">
                <select name="entity_type" class="input">
                    <option value="all" {{ $entityFilter === 'all' ? 'selected' : '' }}>All Record Types</option>
                    <option value="business" {{ $entityFilter === 'business' ? 'selected' : '' }}>Businesses</option>
                    <option value="product" {{ $entityFilter === 'product' ? 'selected' : '' }}>Products / Stock</option>
                    <option value="customer" {{ $entityFilter === 'customer' ? 'selected' : '' }}>Customers</option>
                    <option value="invoice" {{ $entityFilter === 'invoice' ? 'selected' : '' }}>Invoices / Sales</option>
                    <option value="expense" {{ $entityFilter === 'expense' ? 'selected' : '' }}>Expenses</option>
                </select>
            </div>

            <button type="submit" class="btn btn-primary">Filter</button>
            @if($search !== '' || $entityFilter !== 'all')
                <a href="{{ route('admin.audit', ['tab' => 'deleted', 'business_id' => $selectedBizId ?: null]) }}" class="btn">Reset</a>
            @endif
        </form>
    </div>

    <div class="card">
        <div class="card-header">
            <div>
                <h2 class="card-title">Deleted Records (Soft-Delete Recovery Vault)</h2>
                <div style="font-size:12.5px; color:var(--muted); margin-top:3px;">
                    Nothing is permanently erased. Review exactly who deleted each record and restore it back to the Admin Panel and Android apps in one click.
                </div>
            </div>
            <span class="badge badge-red">{{ $deletedRecords->count() }} Deleted Item(s)</span>
        </div>

        <div class="table-wrap">
            <table>
                <thead>
                <tr>
                    <th>Deleted Record &amp; Business</th>
                    <th>Module</th>
                    <th>Saved Info</th>
                    <th>Deleted By (Name / Email / Role)</th>
                    <th>Deleted At</th>
                    <th style="text-align:right;">Recovery</th>
                </tr>
                </thead>
                <tbody>
                @forelse($deletedRecords as $item)
                    @php
                        $delDt = $item->deleted_at_ms > 0
                            ? \Carbon\Carbon::createFromTimestampMs((int) $item->deleted_at_ms)->format('d M Y, h:i A')
                            : '-';
                    @endphp
                    <tr>
                        <td>
                            <div style="font-weight:700;">{{ $item->label }}</div>
                            <div style="font-size:12px; color:var(--muted);">{{ $item->business_name }}</div>
                        </td>
                        <td>
                            <span class="badge badge-red">{{ $entityLabels[$item->entity_type] ?? ucfirst($item->entity_type) }}</span>
                        </td>
                        <td style="font-size:12.5px; color:var(--muted); max-width:290px;">
                            {{ $item->details }}
                        </td>
                        <td>
                            <div style="font-weight:700;">{{ $item->deleted_by_name }}</div>
                            @if($item->deleted_by_email)
                                <div style="font-size:12px; color:var(--muted);">{{ $item->deleted_by_email }}</div>
                            @endif
                            <div style="display:flex; gap:5px; flex-wrap:wrap; margin-top:4px;">
                                @if($item->deleted_by_role)
                                    <span class="badge badge-primary" style="font-size:10.5px; padding:2px 7px;">{{ $item->deleted_by_role }}</span>
                                @endif
                                <span class="badge {{ $item->deleted_source === 'ANDROID_APP' ? 'badge-blue' : 'badge-gray' }}" style="font-size:10.5px; padding:2px 7px;">
                                    {{ $item->deleted_source === 'ANDROID_APP' ? 'Android App' : ($item->deleted_source === 'ADMIN_PANEL' ? 'Admin Panel' : 'Synced') }}
                                </span>
                            </div>
                        </td>
                        <td class="num" style="font-size:12.5px; color:var(--muted);">{{ $delDt }}</td>
                        <td style="text-align:right; white-space:nowrap;">
                            <form method="POST"
                                  action="{{ route('admin.audit.restore', ['entityType' => $item->entity_type, 'id' => $item->entity_id]) }}"
                                  data-confirm-title="Restore Deleted Record"
                                  data-confirm-item="{{ $item->label }}"
                                  data-confirm-message="Restore this {{ $item->entity_type }} back to active status? It will also sync back to all Android devices."
                                  data-confirm-btn="Restore Now"
                                  data-confirm-variant="warn"
                                  data-confirm-icon="♻️">
                                @csrf
                                <button type="submit" class="btn btn-sm btn-primary">♻️ Restore</button>
                            </form>
                        </td>
                    </tr>
                @empty
                    <tr>
                        <td colspan="6" style="text-align:center; padding:34px; color:var(--muted);">
                            No soft-deleted records found. Any deleted Business, Product, Customer, Invoice, or Expense will be safely held here for recovery.
                        </td>
                    </tr>
                @endforelse
                </tbody>
            </table>
        </div>
    </div>
@endif

{{-- Before vs After Change History Modal --}}
<div class="modal-backdrop no-print" id="auditDetailModal" role="dialog" aria-modal="true" aria-labelledby="auditModalTitle">
    <div class="modal" style="max-width:760px;">
        <div class="card-header" style="margin-bottom:12px;">
            <div>
                <h3 class="card-title" id="auditModalTitle" style="font-size:17px;">Activity Details</h3>
                <div id="auditModalSub" style="font-size:12.5px; color:var(--muted); margin-top:2px;"></div>
            </div>
            <button type="button" class="btn btn-sm" onclick="closeModal('auditDetailModal')">Close</button>
        </div>

        <div id="auditActorCard" style="background:var(--surface-soft); border:1px solid var(--border); border-radius:11px; padding:12px 14px; margin-bottom:14px; font-size:13px;"></div>

        <div id="auditSummaryBox" style="margin-bottom:14px; font-size:13.5px; font-weight:600;"></div>

        <div id="auditChangesSection" style="display:none; margin-bottom:14px;">
            <div style="font-size:12px; font-weight:700; text-transform:uppercase; color:var(--muted); margin-bottom:6px;">
                Field-by-Field Edit History (Before vs After)
            </div>
            <div class="table-wrap" style="border:1px solid var(--border); border-radius:10px;">
                <table>
                    <thead>
                    <tr>
                        <th>Field</th>
                        <th>Previous Value</th>
                        <th>New Value</th>
                    </tr>
                    </thead>
                    <tbody id="auditChangesBody"></tbody>
                </table>
            </div>
        </div>

        <div id="auditSnapshotSection" style="display:none;">
            <div id="auditSnapshotHeading" style="font-size:12px; font-weight:700; text-transform:uppercase; color:var(--muted); margin-bottom:6px;">
                Recorded Data Snapshot
            </div>
            <div class="table-wrap" style="border:1px solid var(--border); border-radius:10px; max-height:300px; overflow-y:auto;">
                <table>
                    <thead>
                    <tr>
                        <th style="width:38%;">Field</th>
                        <th>Recorded Value</th>
                    </tr>
                    </thead>
                    <tbody id="auditSnapshotBody"></tbody>
                </table>
            </div>
        </div>
    </div>
</div>
@endsection

@push('scripts')
<script>
    function escapeHtml(str) {
        return String(str ?? '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function openAuditDetailModal(btn) {
        let data;
        try {
            data = JSON.parse(btn.getAttribute('data-audit') || '{}');
        } catch (e) {
            return;
        }

        document.getElementById('auditModalTitle').textContent =
            (data.action || 'ACTION') + ' · ' + (data.entityLabel || data.entityType || 'Record');
        document.getElementById('auditModalSub').textContent =
            (data.entityType || '') + ' | Business: ' + (data.businessName || 'System') + ' | ' + (data.datetime || '');

        let actorHtml = '<div style="display:grid; grid-template-columns:repeat(auto-fit, minmax(170px, 1fr)); gap:8px;">';
        actorHtml += '<div><div style="font-size:11px; color:var(--muted); font-weight:700;">USER NAME</div><div style="font-weight:700;">' + escapeHtml(data.actorName || 'Unknown') + '</div></div>';
        actorHtml += '<div><div style="font-size:11px; color:var(--muted); font-weight:700;">EMAIL</div><div>' + escapeHtml(data.actorEmail || 'N/A') + '</div></div>';
        actorHtml += '<div><div style="font-size:11px; color:var(--muted); font-weight:700;">ROLE</div><div>' + escapeHtml(data.actorRole || 'N/A') + '</div></div>';
        actorHtml += '<div><div style="font-size:11px; color:var(--muted); font-weight:700;">SOURCE / IP</div><div>' + escapeHtml(data.source || '') + (data.ipAddress ? ' (' + escapeHtml(data.ipAddress) + ')' : '') + '</div></div>';
        if (data.deviceId) {
            actorHtml += '<div><div style="font-size:11px; color:var(--muted); font-weight:700;">DEVICE ID</div><div><code>' + escapeHtml(data.deviceId) + '</code></div></div>';
        }
        actorHtml += '</div>';
        document.getElementById('auditActorCard').innerHTML = actorHtml;

        document.getElementById('auditSummaryBox').textContent = data.summary || '';

        const changesSec = document.getElementById('auditChangesSection');
        const changesBody = document.getElementById('auditChangesBody');
        changesBody.innerHTML = '';
        if (Array.isArray(data.changes) && data.changes.length > 0) {
            data.changes.forEach(function(ch) {
                const tr = document.createElement('tr');
                tr.innerHTML =
                    '<td style="font-weight:700;">' + escapeHtml(ch.label || ch.field) + '</td>' +
                    '<td style="color:var(--danger); background:var(--danger-bg);">' + escapeHtml(ch.old !== '' ? ch.old : '(empty)') + '</td>' +
                    '<td style="color:var(--success); background:var(--success-bg); font-weight:600;">' + escapeHtml(ch.new !== '' ? ch.new : '(empty)') + '</td>';
                changesBody.appendChild(tr);
            });
            changesSec.style.display = 'block';
        } else {
            changesSec.style.display = 'none';
        }

        const snapSec = document.getElementById('auditSnapshotSection');
        const snapBody = document.getElementById('auditSnapshotBody');
        const snapHeading = document.getElementById('auditSnapshotHeading');
        snapBody.innerHTML = '';
        const snapshotObj = (data.action === 'DELETE' && data.oldValues) ? data.oldValues : (data.newValues || data.oldValues);
        if (snapshotObj && typeof snapshotObj === 'object' && Object.keys(snapshotObj).length > 0) {
            snapHeading.textContent = data.action === 'DELETE' ? 'Snapshot Before Deletion' : 'Recorded Data Snapshot';
            Object.keys(snapshotObj).forEach(function(k) {
                const val = snapshotObj[k];
                if (val === '' || val === null || val === undefined) return;
                const tr = document.createElement('tr');
                const label = k.replace(/_/g, ' ').replace(/\b\w/g, function(c) { return c.toUpperCase(); });
                tr.innerHTML = '<td style="font-weight:600; color:var(--muted);">' + escapeHtml(label) + '</td><td>' + escapeHtml(val) + '</td>';
                snapBody.appendChild(tr);
            });
            snapSec.style.display = snapBody.children.length > 0 ? 'block' : 'none';
        } else {
            snapSec.style.display = 'none';
        }

        openModal('auditDetailModal');
    }

    document.getElementById('auditDetailModal')?.addEventListener('click', function(e) {
        if (e.target === this) closeModal('auditDetailModal');
    });
</script>
@endpush
