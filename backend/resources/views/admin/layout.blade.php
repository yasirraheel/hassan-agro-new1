@php
    $themePrimary     = $activeTheme['primary']      ?? '#0D47A1';
    $themeAccent      = $activeTheme['accent']       ?? '#1565C0';
    $themeSoft        = $activeTheme['soft']         ?? '#E3F2FD';
    $themeDarkPrimary = $activeTheme['dark_primary'] ?? '#60A5FA';
    $themeDarkAccent  = $activeTheme['dark_accent']  ?? '#3B82F6';
    $themeDarkSoft    = $activeTheme['dark_soft']    ?? 'rgba(96, 165, 250, 0.16)';
@endphp
<!DOCTYPE html>
<html lang="en" data-theme="light">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>@yield('title', 'Admin Panel') - Business Manager</title>
    @include('admin.partials.favicon')
    <script>
        (function() {
            try {
                var saved = localStorage.getItem('bm_admin_theme') || 'auto';
                var resolved = saved === 'auto'
                    ? (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
                    : saved;
                document.documentElement.setAttribute('data-theme', resolved);
                document.documentElement.setAttribute('data-theme-pref', saved);
            } catch (e) {}
        })();
    </script>
    <style>
        :root {
            --bg: #f2fdf4;
            --surface: #fdfffd;
            --surface-elevated: #fdfffd;
            --surface-soft: #eafbf0;
            --th-bg: #fdfffd;
            --row-border: #f7d774;
            --row-hover: #f2fdf4;
            --input-bg: #fdfffd;
            --input-border: #04e762;
            --primary: #00a1e4;
            --primary-mid: #007bb0;
            --primary-soft: #d9f1fd;
            --primary-on: #ffffff;
            --border: #f7d774;
            --text: #053523;
            --ink2: #07492e;
            --muted: #5f7a68;
            --success: #038c3f;
            --success-bg: #dff7e8;
            --success-border: rgba(4, 231, 98, 0.45);
            --danger: #b4005f;
            --danger-bg: #fbdcec;
            --danger-border: rgba(220, 0, 115, 0.4);
            --danger-solid: #dc0073;
            --warn: #8a6100;
            --warn-bg: #fdefc3;
            --warn-border: rgba(245, 183, 0, 0.55);
            --info: #007bb0;
            --info-bg: #d9f1fd;
            --gray-bg: #eafbf0;
            --gray-text: #47624f;
            --bar-track: #eafbf0;
            --backdrop: rgba(2, 24, 14, 0.55);
            --radius: 16px;
            --shadow: 0 1.5px 6px rgba(5, 53, 35, 0.06);
            --modal-shadow: 0 24px 60px rgba(2, 24, 14, 0.28);
            color-scheme: light;
        }
        [data-theme="dark"] {
            --bg: #02180e;
            --surface: #053523;
            --surface-elevated: #07492e;
            --surface-soft: #07492e;
            --th-bg: #053523;
            --row-border: #8a6d1f;
            --row-hover: #07492e;
            --input-bg: #02180e;
            --input-border: #0b6e42;
            --primary: #33b5ec;
            --primary-mid: #00a1e4;
            --primary-soft: rgba(51, 181, 236, 0.16);
            --primary-on: #02180e;
            --border: #8a6d1f;
            --text: #f2fdf4;
            --ink2: #d8f3e2;
            --muted: #bfe9cf;
            --success: #2be37f;
            --success-bg: rgba(4, 231, 98, 0.15);
            --success-border: rgba(4, 231, 98, 0.4);
            --danger: #f06ba8;
            --danger-bg: rgba(220, 0, 115, 0.18);
            --danger-border: rgba(240, 107, 168, 0.45);
            --danger-solid: #dc0073;
            --warn: #f5b700;
            --warn-bg: rgba(245, 183, 0, 0.16);
            --warn-border: rgba(245, 183, 0, 0.4);
            --info: #33b5ec;
            --info-bg: rgba(51, 181, 236, 0.16);
            --gray-bg: #07492e;
            --gray-text: #bfe9cf;
            --bar-track: #07492e;
            --backdrop: rgba(0, 0, 0, 0.7);
            --shadow: 0 2px 10px rgba(0, 0, 0, 0.35);
            --modal-shadow: 0 24px 64px rgba(0, 0, 0, 0.65);
            color-scheme: dark;
        }
        * { box-sizing: border-box; }
        body {
            margin: 0;
            font-family: Tahoma, "Segoe UI", sans-serif;
            background: var(--bg);
            color: var(--text);
            line-height: 1.45;
            transition: background 0.18s ease, color 0.18s ease;
        }
        h1, h2, h3, h4, .page-title, .card-title, .brand-title, .confirm-title {
            font-family: "Trebuchet MS", Tahoma, sans-serif;
        }
        a { color: inherit; text-decoration: none; }
        code {
            background: var(--surface-soft);
            color: var(--primary-mid);
            padding: 2px 6px;
            border-radius: 6px;
            font-size: 12px;
        }
        .shell { display: flex; min-height: 100vh; }
        .sidebar {
            width: 250px;
            background: var(--surface);
            color: var(--text);
            border-right: 1px solid var(--border);
            padding: 18px 12px;
            display: flex;
            flex-direction: column;
            gap: 4px;
            position: sticky;
            top: 0;
            height: 100vh;
            flex-shrink: 0;
            overflow-y: auto;
        }
        [data-theme="dark"] .sidebar {
            background: #053523;
            border-right-color: rgba(255, 255, 255, 0.08);
        }
        .brand {
            display: flex;
            align-items: center;
            gap: 10px;
            padding: 6px 10px 16px;
            border-bottom: 1px solid var(--border);
            margin-bottom: 8px;
        }
        [data-theme="dark"] .brand { border-bottom-color: rgba(255, 255, 255, 0.1); }
        .brand-badge {
            width: 38px;
            height: 38px;
            border-radius: 11px;
            background: linear-gradient(135deg, #00a1e4, #04e762);
            display: grid;
            place-items: center;
            font-weight: 800;
            font-size: 15px;
            color: #fff;
            flex-shrink: 0;
        }
        .brand-title { font-weight: 700; font-size: 15px; line-height: 1.2; color: var(--text); }
        .brand-sub { font-size: 11px; color: var(--muted); }
        .nav-section {
            font-size: 10.5px;
            font-weight: 700;
            text-transform: uppercase;
            letter-spacing: 0.7px;
            color: var(--muted);
            padding: 12px 12px 5px;
        }
        .nav-link {
            display: flex;
            align-items: center;
            gap: 10px;
            padding: 9px 12px;
            border-radius: 12px;
            font-size: 13.5px;
            font-weight: 600;
            color: var(--ink2);
            transition: background 0.15s, color 0.15s;
        }
        .nav-link svg { width: 18px; height: 18px; flex-shrink: 0; }
        .nav-link:hover { background: var(--surface-soft); color: var(--text); }
        [data-theme="dark"] .nav-link:hover { background: rgba(255, 255, 255, 0.08); color: #fff; }
        .nav-link.active { background: #04e762; color: #053523; font-weight: 700; }
        .sidebar-footer {
            margin-top: auto;
            padding-top: 12px;
            border-top: 1px solid var(--border);
        }
        [data-theme="dark"] .sidebar-footer { border-top-color: rgba(255, 255, 255, 0.1); }
        .foot-name { font-size: 12px; font-weight: 700; color: var(--text); padding: 0 8px; }
        .foot-sub { font-size: 11px; color: var(--muted); padding: 0 8px 8px; overflow: hidden; text-overflow: ellipsis; }
        .signout-btn {
            width: 100%;
            background: var(--surface-soft);
            color: var(--text);
            border: 1px solid var(--border);
        }
        .signout-btn:hover { background: var(--surface-soft); filter: brightness(0.97); }
        .main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
        .topbar {
            background: var(--surface);
            border-bottom: 1px solid var(--border);
            padding: 12px 24px;
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 12px;
            flex-wrap: wrap;
            position: sticky;
            top: 0;
            z-index: 20;
        }
        .topbar-left { display: flex; align-items: center; gap: 12px; }
        .page-title { font-size: 18px; font-weight: 700; margin: 0; color: var(--text); }
        .content { padding: 22px 24px 40px; max-width: 1400px; width: 100%; margin: 0 auto; }
        .grid-4 { display: grid; grid-template-columns: repeat(auto-fit, minmax(215px, 1fr)); gap: 14px; margin-bottom: 18px; }
        .grid-3 { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 14px; margin-bottom: 18px; }
        .grid-2 { display: grid; grid-template-columns: repeat(auto-fit, minmax(360px, 1fr)); gap: 16px; margin-bottom: 20px; }
        .card {
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: var(--radius);
            padding: 20px;
            box-shadow: var(--shadow);
        }
        /* Mizan KPI accent bar: sits inside the card padding, above the label */
        .card:has(> .kpi-label)::before {
            content: "";
            display: block;
            height: 4px;
            border-radius: 4px;
            background: #00a1e4;
            margin-bottom: 10px;
        }
        .grid-4 > .card:nth-child(4n+2):has(> .kpi-label)::before,
        .grid-3 > .card:nth-child(4n+2):has(> .kpi-label)::before,
        .grid-2 > .card:nth-child(4n+2):has(> .kpi-label)::before { background: #04e762; }
        .grid-4 > .card:nth-child(4n+3):has(> .kpi-label)::before,
        .grid-3 > .card:nth-child(4n+3):has(> .kpi-label)::before,
        .grid-2 > .card:nth-child(4n+3):has(> .kpi-label)::before { background: #f5b700; }
        .grid-4 > .card:nth-child(4n):has(> .kpi-label)::before,
        .grid-3 > .card:nth-child(4n):has(> .kpi-label)::before,
        .grid-2 > .card:nth-child(4n):has(> .kpi-label)::before { background: #dc0073; }
        .kpi-label { font-size: 10.5px; font-weight: 700; color: var(--muted); text-transform: uppercase; letter-spacing: 0.6px; }
        .kpi-val { font-size: 22px; font-weight: 800; margin-top: 4px; font-variant-numeric: tabular-nums; color: var(--text); }
        .kpi-sub { font-size: 12px; color: var(--muted); margin-top: 4px; line-height: 1.5; }
        .card-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 14px; flex-wrap: wrap; }
        .card-title { font-size: 15px; font-weight: 700; margin: 0; color: var(--text); }

        /* Theme Mode Switcher */
        .theme-switcher {
            display: inline-flex;
            align-items: center;
            gap: 2px;
            padding: 3px;
            border-radius: 10px;
            background: var(--surface-soft);
            border: 1px solid var(--border);
        }
        .theme-btn {
            border: none;
            background: transparent;
            color: var(--muted);
            padding: 5px 9px;
            border-radius: 7px;
            font-size: 12px;
            font-weight: 700;
            cursor: pointer;
            transition: background 0.15s, color 0.15s;
        }
        .theme-btn:hover { color: var(--text); }
        .theme-btn.active {
            background: var(--surface);
            color: var(--primary-mid);
            box-shadow: 0 1px 3px rgba(5, 53, 35, 0.18);
        }

        /* Period Filter Pills */
        .period-bar {
            display: inline-flex;
            align-items: center;
            gap: 6px;
            flex-wrap: wrap;
            padding: 4px;
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 12px;
        }
        .period-pill {
            display: inline-flex;
            align-items: center;
            padding: 6px 13px;
            border-radius: 8px;
            font-size: 12.5px;
            font-weight: 700;
            color: var(--muted);
            transition: background 0.15s, color 0.15s;
        }
        .period-pill:hover { background: var(--surface-soft); color: var(--text); }
        .period-pill.active {
            background: #04e762;
            color: #053523;
        }

        /* P&L Summary Banner */
        .pl-hero {
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: var(--radius);
            padding: 18px 20px;
            margin-bottom: 18px;
            box-shadow: var(--shadow);
        }
        .pl-formula {
            display: flex;
            flex-wrap: wrap;
            gap: 10px;
            align-items: center;
            padding: 12px 14px;
            background: var(--surface-soft);
            border: 1px solid var(--border);
            border-radius: 11px;
            margin-top: 14px;
            font-size: 12.5px;
        }
        .pl-chip {
            display: inline-flex;
            align-items: center;
            gap: 6px;
            padding: 4px 10px;
            border-radius: 8px;
            background: var(--surface);
            border: 1px solid var(--border);
            font-weight: 700;
        }

        .btn {
            display: inline-flex;
            align-items: center;
            justify-content: center;
            gap: 6px;
            padding: 9px 16px;
            border-radius: 12px;
            border: 1px solid var(--border);
            background: var(--surface);
            color: var(--text);
            font-size: 13.5px;
            font-weight: 700;
            cursor: pointer;
            white-space: nowrap;
            transition: background 0.14s, border-color 0.14s, transform 0.1s;
        }
        .btn:hover { background: var(--surface-soft); }
        .btn:active { transform: scale(0.98); }
        .btn-primary { background: #00a1e4; color: #fff; border-color: #00a1e4; }
        .btn-primary:hover { background: #007bb0; border-color: #007bb0; color: #fff; }
        [data-theme="dark"] .btn-primary { background: #33b5ec; border-color: #33b5ec; color: #02180e; }
        [data-theme="dark"] .btn-primary:hover { background: #00a1e4; border-color: #00a1e4; color: #02180e; }
        .btn-danger { background: var(--danger-bg); color: var(--danger); border-color: var(--danger-border); }
        .btn-danger:hover { background: var(--danger-solid); color: #fff; border-color: var(--danger-solid); }
        .btn-danger-solid { background: var(--danger-solid); color: #fff; border-color: var(--danger-solid); }
        .btn-danger-solid:hover { filter: brightness(0.92); color: #fff; }
        .btn-sm { padding: 6px 11px; font-size: 12.5px; border-radius: 10px; }
        .input, select, textarea {
            width: 100%;
            padding: 11px 13px;
            border: 1.5px solid var(--input-border);
            border-radius: 11px;
            font-size: 14px;
            background: var(--input-bg);
            color: var(--text);
            font-family: inherit;
        }
        .input:focus, select:focus, textarea:focus { outline: none; border-color: #00a1e4; box-shadow: 0 0 0 3px rgba(0, 161, 228, 0.22); }
        [data-theme="dark"] .input:focus, [data-theme="dark"] select:focus, [data-theme="dark"] textarea:focus { border-color: #33b5ec; }
        .toolbar { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin-bottom: 16px; }
        .table-wrap { overflow-x: auto; }
        table { width: 100%; border-collapse: collapse; font-size: 13.5px; }
        th, td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--row-border); vertical-align: middle; color: var(--text); }
        th { font-size: 11px; text-transform: uppercase; letter-spacing: 0.6px; color: var(--muted); background: var(--th-bg); font-weight: 700; white-space: nowrap; }
        tr:hover td { background: var(--row-hover); }
        .num { font-variant-numeric: tabular-nums; white-space: nowrap; }
        .badge {
            display: inline-block;
            padding: 3px 9px;
            border-radius: 999px;
            font-size: 11.5px;
            font-weight: 700;
            white-space: nowrap;
        }
        .badge-green { background: var(--success-bg); color: var(--success); }
        .badge-primary { background: var(--primary-soft); color: var(--primary-mid); }
        .badge-red { background: var(--danger-bg); color: var(--danger); }
        .badge-amber { background: var(--warn-bg); color: var(--warn); }
        .badge-blue { background: var(--info-bg); color: var(--info); }
        .badge-gray { background: var(--gray-bg); color: var(--gray-text); }
        .alert { padding: 12px 15px; border-radius: 12px; margin-bottom: 16px; font-size: 13.5px; font-weight: 600; }
        .alert-success { background: var(--success-bg); color: var(--success); border: 1px solid var(--success-border); }
        .alert-error { background: var(--danger-bg); color: var(--danger); border: 1px solid var(--danger-border); }

        .modal-backdrop {
            display: none;
            position: fixed;
            inset: 0;
            background: var(--backdrop);
            backdrop-filter: blur(4px);
            z-index: 60;
            align-items: center;
            justify-content: center;
            padding: 16px;
        }
        .modal-backdrop.open { display: flex; animation: bmFadeIn 0.16s ease; }
        .modal {
            background: var(--surface-elevated);
            border: 1px solid var(--border);
            color: var(--text);
            border-radius: 16px;
            width: 100%;
            max-width: 680px;
            max-height: 90vh;
            overflow-y: auto;
            padding: 20px 22px;
            box-shadow: var(--modal-shadow);
            animation: bmScaleIn 0.18s cubic-bezier(0.16, 1, 0.3, 1);
        }

        /* Custom Themed Confirmation Dialog */
        .confirm-modal {
            max-width: 430px;
            padding: 24px;
            text-align: left;
        }
        .confirm-icon-wrap {
            width: 48px;
            height: 48px;
            border-radius: 14px;
            display: grid;
            place-items: center;
            font-size: 22px;
            margin-bottom: 14px;
            background: var(--danger-bg);
            color: var(--danger);
            border: 1px solid var(--danger-border);
        }
        .confirm-icon-wrap.warn {
            background: var(--warn-bg);
            color: var(--warn);
            border-color: rgba(245, 158, 11, 0.35);
        }
        .confirm-title {
            margin: 0 0 6px;
            font-size: 17px;
            font-weight: 800;
            color: var(--text);
        }
        .confirm-item-pill {
            display: inline-block;
            margin: 4px 0 10px;
            padding: 5px 11px;
            border-radius: 9px;
            background: var(--surface-soft);
            border: 1px solid var(--border);
            font-size: 13px;
            font-weight: 700;
            color: var(--text);
        }
        .confirm-body {
            margin: 0 0 20px;
            font-size: 13.5px;
            color: var(--muted);
            line-height: 1.5;
        }
        .confirm-actions {
            display: flex;
            justify-content: flex-end;
            gap: 10px;
        }

        /* Custom Toast Notification */
        .bm-toast {
            position: fixed;
            top: 22px;
            right: 22px;
            z-index: 90;
            padding: 11px 16px;
            border-radius: 12px;
            background: var(--surface-elevated);
            color: var(--text);
            border: 1px solid var(--border);
            box-shadow: var(--modal-shadow);
            font-size: 13px;
            font-weight: 700;
            display: none;
            align-items: center;
            gap: 8px;
        }
        .bm-toast.show { display: inline-flex; animation: bmScaleIn 0.16s ease; }

        @keyframes bmFadeIn { from { opacity: 0; } to { opacity: 1; } }
        @keyframes bmScaleIn { from { opacity: 0; transform: scale(0.95) translateY(6px); } to { opacity: 1; transform: scale(1) translateY(0); } }

        .form-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 14px; }
        .form-full { grid-column: 1 / -1; }
        .field label { display: block; font-size: 12.5px; font-weight: 700; color: var(--ink2); margin-bottom: 6px; }
        .check-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }
        .check-item {
            display: flex; align-items: center; gap: 8px; padding: 9px 11px;
            border: 1px solid var(--border); border-radius: 11px; font-size: 12.5px; cursor: pointer;
            background: var(--surface);
            color: var(--text);
        }
        .swatch { display: inline-block; width: 14px; height: 14px; border-radius: 50%; vertical-align: middle; margin-right: 4px; border: 1px solid rgba(255,255,255,0.2); }
        .menu-btn { display: none; }
        @media (max-width: 860px) {
            .sidebar { position: fixed; left: -270px; z-index: 50; transition: left 0.2s; }
            .sidebar.open { left: 0; box-shadow: 0 0 60px rgba(2, 24, 14, 0.35); }
            .menu-btn { display: inline-flex; }
            .content { padding: 16px; }
            .topbar { padding: 12px 16px; }
            .form-grid { grid-template-columns: 1fr; }
            .grid-2 { grid-template-columns: 1fr; }
        }
        @media print {
            .sidebar, .topbar, .no-print, .modal-backdrop, .bm-toast, .cs-panel, .dp-panel { display: none !important; }
            body { background: #fff !important; color: #111827 !important; }
            .card { box-shadow: none; border: 1px solid #e5e7eb; background: #fff !important; color: #111827 !important; }
        }

        /* Custom dropdowns and calendar picker (Mizan system): native selects and
           date/month inputs stay in the form, hidden, and still submit. */
        .cs-native { display: none !important; }
        .cs-wrap { position: relative; display: inline-block; max-width: 100%; vertical-align: middle; }
        .field .cs-wrap { display: block; width: 100%; }
        .cs-btn { width: 100%; min-height: 46px; display: flex; align-items: center; gap: 8px; background: var(--input-bg); border: 1.5px solid var(--input-border); border-radius: 11px; padding: 11px 13px; font: inherit; font-size: 14px; color: var(--text); cursor: pointer; text-align: left; transition: border-color .2s, box-shadow .2s; }
        .cs-btn:hover { border-color: var(--success); }
        .cs-wrap.open .cs-btn { border-color: #04e762; box-shadow: 0 0 0 3px rgba(4, 231, 98, .25); outline: none; }
        .cs-btn .cs-label { flex: 1; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .cs-btn .cs-chev { flex: none; color: var(--success); transition: transform .18s; }
        .cs-wrap.open .cs-chev { transform: rotate(180deg); }
        .cs-panel { position: fixed; z-index: 320; background: var(--surface); border: 1.5px solid var(--input-border); border-radius: 12px; box-shadow: var(--modal-shadow); padding: 5px; max-height: 264px; overflow: auto; animation: bmScaleIn .15s ease-out; }
        .cs-opt { display: flex; align-items: center; gap: 8px; padding: 9px 11px; border-radius: 8px; font-size: 14px; color: var(--text); cursor: pointer; white-space: nowrap; }
        .cs-opt:hover { background: var(--surface-soft); }
        .cs-opt.selected { font-weight: 700; color: var(--success); }
        .cs-opt .cs-check { margin-left: auto; color: var(--success); flex: none; }
        .dp-wrap { position: relative; }
        .dp-native { display: none !important; }
        .dp-btn { width: 100%; min-height: 46px; display: flex; align-items: center; gap: 10px; background: var(--input-bg); border: 1.5px solid var(--input-border); border-radius: 11px; padding: 11px 13px; font: inherit; font-size: 14px; color: var(--text); cursor: pointer; text-align: left; transition: border-color .2s, box-shadow .2s; }
        .dp-btn svg { color: var(--success); flex: none; }
        .dp-btn:hover { border-color: var(--success); }
        .dp-btn:focus { outline: none; border-color: #04e762; box-shadow: 0 0 0 3px rgba(4, 231, 98, .25); }
        .dp-label.empty { color: var(--muted); }
        .dp-panel { position: fixed; z-index: 330; width: 302px; max-width: calc(100vw - 12px); background: var(--surface); border: 1.5px solid var(--input-border); border-radius: 16px; box-shadow: var(--modal-shadow); padding: 14px; animation: bmScaleIn .15s ease-out; }
        .dp-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
        .dp-title { font-family: "Trebuchet MS", Tahoma, sans-serif; font-weight: 800; font-size: 15.5px; color: var(--text); }
        .dp-nav { width: 34px; height: 34px; border-radius: 10px; border: 1.5px solid var(--input-border); background: var(--surface); color: var(--text); display: grid; place-items: center; cursor: pointer; transition: border-color .15s, background .15s; }
        .dp-nav:hover { border-color: var(--success); background: rgba(4, 231, 98, .12); }
        .dp-week, .dp-grid { display: grid; grid-template-columns: repeat(7, 1fr); gap: 2px; }
        .dp-week span { text-align: center; font-size: 11px; font-weight: 800; letter-spacing: .05em; color: var(--muted); padding: 4px 0; }
        .dp-day { height: 38px; border: 0; background: none; border-radius: 50%; font: inherit; font-size: 13.5px; color: var(--text); cursor: pointer; display: grid; place-items: center; transition: background .12s; }
        .dp-day:hover { background: rgba(4, 231, 98, .18); }
        .dp-day.dim { color: var(--muted); opacity: .5; }
        .dp-day.today { box-shadow: inset 0 0 0 2px var(--primary); }
        .dp-day.sel { background: #04e762; color: #053523; font-weight: 800; }
        .dp-day:disabled { opacity: .28; cursor: default; background: none; box-shadow: none; }
        .dp-foot { display: flex; justify-content: space-between; margin-top: 10px; border-top: 1px solid var(--border); padding-top: 10px; }
        .dp-foot button { background: none; border: 0; font: inherit; font-size: 13px; font-weight: 800; cursor: pointer; color: var(--primary-mid); padding: 2px 4px; }
        .dp-foot .dp-clear { color: var(--danger-solid); }
        .dp-months { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; }
        .dp-mon { padding: 10px 0; border: 0; background: none; border-radius: 10px; font: inherit; font-size: 13.5px; color: var(--text); cursor: pointer; text-align: center; transition: background .12s; }
        .dp-mon:hover { background: rgba(4, 231, 98, .18); }
        .dp-mon.today { box-shadow: inset 0 0 0 2px var(--primary); }
        .dp-mon.sel { background: #04e762; color: #053523; font-weight: 800; }

        /* Custom file picker (Mizan system): the native file input stays in
           its form, hidden, and still submits exactly as before; only the
           styled button and the chosen file name are visible. */
        .fp-native { display: none !important; }
        .fp-wrap { display: flex; align-items: center; gap: 10px; max-width: 100%; }
        .fp-btn { flex: none; display: inline-flex; align-items: center; gap: 8px; min-height: 46px; background: var(--input-bg); border: 1.5px solid var(--input-border); border-radius: 11px; padding: 11px 16px; font: inherit; font-size: 14px; font-weight: 700; color: var(--text); cursor: pointer; transition: border-color .2s, box-shadow .2s; }
        .fp-btn svg { color: var(--success); flex: none; }
        .fp-btn:hover { border-color: var(--success); }
        .fp-btn:focus { outline: none; border-color: #04e762; box-shadow: 0 0 0 3px rgba(4, 231, 98, .25); }
        .fp-name { flex: 1; min-width: 0; font-size: 13.5px; color: var(--text); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .fp-name.empty { color: var(--muted); }
    </style>
</head>
<body>
<div class="shell">
    <aside class="sidebar" id="sidebar">
        <div class="brand">
            <div class="brand-badge">BM</div>
            <div>
                <div class="brand-title">Business Manager</div>
                <div class="brand-sub">Multi-Business Admin</div>
            </div>
        </div>

        <div class="nav-section">Operations</div>
        <a href="{{ route('admin.dashboard') }}" class="nav-link {{ request()->routeIs('admin.dashboard') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg>Dashboard &amp; P&amp;L</a>
        <a href="{{ route('admin.businesses') }}" class="nav-link {{ request()->routeIs('admin.businesses*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 21V5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v16"/><path d="M16 9h3a1 1 0 0 1 1 1v11"/><path d="M2 21h20"/><path d="M8 7h2m-2 4h2m-2 4h2m4-8h0m0 4h0m0 4h0"/></svg>Businesses &amp; Themes</a>
        <a href="{{ route('admin.products') }}" class="nav-link {{ request()->routeIs('admin.products*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 8l-9-5-9 5v8l9 5 9-5V8z"/><path d="M3 8l9 5 9-5"/><path d="M12 13v8"/></svg>Inventory &amp; Stock</a>
        <a href="{{ route('admin.invoices') }}" class="nav-link {{ request()->routeIs('admin.invoices*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 3h14v18l-2.3-1.6-2.4 1.6-2.3-1.6L9.6 21l-2.3-1.6L5 21V3z"/><path d="M9 8h6M9 12h6"/></svg>POS Sales &amp; Invoices</a>
        <a href="{{ route('admin.customers') }}" class="nav-link {{ request()->routeIs('admin.customers*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="9" cy="8" r="3.5"/><path d="M3 20c.6-3.2 2.9-5 6-5s5.4 1.8 6 5"/><path d="M16 5.4a3.5 3.5 0 0 1 0 5.9M20.5 20c-.3-2.5-1.5-4.2-3.3-5.1"/></svg>Customers &amp; Udhaar</a>
        <a href="{{ route('admin.vendors') }}" class="nav-link {{ request()->routeIs('admin.vendors*') || request()->routeIs('admin.stock_returns*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 21V10l6 4v-4l6 4V6h6v15"/><path d="M2 21h20"/></svg>Vendors &amp; Returns</a>
        <a href="{{ route('admin.imports') }}" class="nav-link {{ request()->routeIs('admin.imports*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v10m0 0l-4-4m4 4l4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/><path d="M4 12H2m20 0h-2"/></svg>Purchase Imports</a>
        <a href="{{ route('admin.expenses') }}" class="nav-link {{ request()->routeIs('admin.expenses*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="6" width="19" height="12" rx="2"/><circle cx="12" cy="12" r="2.6"/><path d="M6 9.5h.01M18 14.5h.01"/></svg>Expenses</a>
        <a href="{{ route('admin.reports') }}" class="nav-link {{ request()->routeIs('admin.reports*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 20v-6M11 20V5M17 20v-9"/><path d="M3 20h18"/></svg>Monthly P&amp;L Reports</a>

        <div class="nav-section">Access Control &amp; Audit</div>
        <a href="{{ route('admin.audit') }}" class="nav-link {{ request()->routeIs('admin.audit*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l7 2.6v5.2c0 4.6-3 7.7-7 9.2-4-1.5-7-4.6-7-9.2V5.6L12 3z"/><path d="M9 11.5l2.2 2.2 4.3-4.2"/></svg>Activity Log &amp; Deleted</a>
        <a href="{{ route('admin.users') }}" class="nav-link {{ request()->routeIs('admin.users*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="10" cy="8" r="3.5"/><path d="M4 20c.6-3.2 2.9-5 6-5 1.5 0 2.8.4 3.8 1.2"/><path d="M18.5 8v6M15.5 11h6"/></svg>Admins &amp; Staff</a>
        <a href="{{ route('admin.roles') }}" class="nav-link {{ request()->routeIs('admin.roles*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/><circle cx="12" cy="15.5" r="1.4"/></svg>Roles &amp; Permissions</a>
        <a href="{{ route('admin.settings') }}" class="nav-link {{ request()->routeIs('admin.settings*') ? 'active' : '' }}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 7h8M19 7h0M5 17h2M13 17h6"/><circle cx="16" cy="7" r="2.2"/><circle cx="10" cy="17" r="2.2"/></svg>Sync Settings</a>

        <div class="sidebar-footer">
            <div class="foot-name">{{ session('bm_admin_name', 'Admin') }}</div>
            <div class="foot-sub">
                {{ session('bm_admin_email') }} · {{ session('bm_admin_role', 'Super Admin') }}
            </div>
            <form method="POST" action="{{ route('admin.logout') }}">
                @csrf
                <button type="submit" class="btn signout-btn">
                    Sign Out
                </button>
            </form>
        </div>
    </aside>

    <div class="main">
        <header class="topbar">
            <div class="topbar-left">
                <button type="button" class="btn btn-sm menu-btn" onclick="document.getElementById('sidebar').classList.toggle('open')" aria-label="Menu"><svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg></button>
                <h1 class="page-title">@yield('title', 'Dashboard')</h1>
            </div>

            <div style="display:flex; align-items:center; gap:10px; flex-wrap:wrap;">
                <div class="theme-switcher" role="group" aria-label="Appearance mode">
                    <button type="button" class="theme-btn" data-theme-set="light" onclick="setAdminTheme('light')" title="Light Mode">Light</button>
                    <button type="button" class="theme-btn" data-theme-set="dark" onclick="setAdminTheme('dark')" title="Dark Mode">Dark</button>
                    <button type="button" class="theme-btn" data-theme-set="auto" onclick="setAdminTheme('auto')" title="System Auto">Auto</button>
                </div>

                @if(isset($businesses))
                    <form method="GET" action="{{ url()->current() }}" style="display:flex; align-items:center; gap:6px;">
                        <select name="business_id" onchange="this.form.submit()" style="width:auto; min-width:185px; padding:7px 10px; font-weight:600;">
                            <option value="">All Businesses ({{ $businesses->count() }})</option>
                            @foreach($businesses as $b)
                                <option value="{{ $b->id }}" {{ ($selectedBizId ?? '') === $b->id ? 'selected' : '' }}>
                                    {{ $b->name }}
                                </option>
                            @endforeach
                        </select>
                    </form>
                @endif
                <span class="badge badge-primary">● Cloud Sync Active</span>
            </div>
        </header>

        <main class="content">
            @if(session('success'))
                <div class="alert alert-success">{{ session('success') }}</div>
            @endif
            @if(session('error'))
                <div class="alert alert-error">{{ session('error') }}</div>
            @endif
            @if($errors->any())
                <div class="alert alert-error">{{ $errors->first() }}</div>
            @endif

            @yield('content')
        </main>
    </div>
</div>

{{-- Global Custom Themed Confirmation Dialog (replaces all native browser confirm() dialogs) --}}
<div class="modal-backdrop no-print" id="bmConfirmModal" role="dialog" aria-modal="true" aria-labelledby="bmConfirmTitle">
    <div class="modal confirm-modal">
        <div class="confirm-icon-wrap" id="bmConfirmIconWrap">
            <span id="bmConfirmIcon">⚠️</span>
        </div>
        <h3 class="confirm-title" id="bmConfirmTitle">Confirm Action</h3>
        <div class="confirm-item-pill" id="bmConfirmItem" style="display:none;"></div>
        <p class="confirm-body" id="bmConfirmMessage">Are you sure you want to proceed?</p>
        <div class="confirm-actions">
            <button type="button" class="btn" id="bmConfirmCancel">Cancel</button>
            <button type="button" class="btn btn-danger-solid" id="bmConfirmOk">Confirm</button>
        </div>
    </div>
</div>

<div class="bm-toast no-print" id="bmToast"></div>

<script>
    function openModal(id) { document.getElementById(id)?.classList.add('open'); }
    function closeModal(id) { document.getElementById(id)?.classList.remove('open'); }

    // Theme Mode Controller (Light / Dark / Auto)
    function applyAdminTheme(pref) {
        const resolved = pref === 'auto'
            ? (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
            : pref;
        document.documentElement.setAttribute('data-theme', resolved);
        document.documentElement.setAttribute('data-theme-pref', pref);
        document.querySelectorAll('.theme-btn').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.themeSet === pref);
        });
    }
    function setAdminTheme(pref) {
        try { localStorage.setItem('bm_admin_theme', pref); } catch (e) {}
        applyAdminTheme(pref);
    }
    (function initThemeSwitcher() {
        const pref = document.documentElement.getAttribute('data-theme-pref') || 'auto';
        applyAdminTheme(pref);
        if (window.matchMedia) {
            window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
                if ((localStorage.getItem('bm_admin_theme') || 'auto') === 'auto') {
                    applyAdminTheme('auto');
                }
            });
        }
    })();

    // Custom Toast Notification
    let bmToastTimer = null;
    function showToast(msg) {
        const el = document.getElementById('bmToast');
        if (!el) return;
        el.textContent = '✓ ' + msg;
        el.classList.add('show');
        clearTimeout(bmToastTimer);
        bmToastTimer = setTimeout(() => el.classList.remove('show'), 2600);
    }

    // Global Custom Confirmation Dialog (intercepts any form with data-confirm-message)
    let pendingConfirmForm = null;
    const confirmBackdrop = document.getElementById('bmConfirmModal');
    const confirmTitleEl = document.getElementById('bmConfirmTitle');
    const confirmItemEl = document.getElementById('bmConfirmItem');
    const confirmMsgEl = document.getElementById('bmConfirmMessage');
    const confirmOkBtn = document.getElementById('bmConfirmOk');
    const confirmCancelBtn = document.getElementById('bmConfirmCancel');
    const confirmIconWrap = document.getElementById('bmConfirmIconWrap');
    const confirmIconEl = document.getElementById('bmConfirmIcon');

    function closeConfirmModal() {
        pendingConfirmForm = null;
        confirmBackdrop?.classList.remove('open');
    }

    function openConfirmModal(opts, onConfirm) {
        confirmTitleEl.textContent = opts.title || 'Confirm Action';
        confirmMsgEl.textContent = opts.message || 'Are you sure you want to continue?';
        confirmOkBtn.textContent = opts.confirmText || 'Delete';
        if (opts.itemName) {
            confirmItemEl.textContent = opts.itemName;
            confirmItemEl.style.display = 'inline-block';
        } else {
            confirmItemEl.style.display = 'none';
        }
        const isWarn = opts.variant === 'warn';
        confirmIconWrap.classList.toggle('warn', isWarn);
        confirmIconEl.textContent = opts.icon || (isWarn ? '↩️' : '🗑️');
        confirmOkBtn.className = isWarn ? 'btn btn-primary' : 'btn btn-danger-solid';
        pendingConfirmForm = onConfirm;
        confirmBackdrop.classList.add('open');
        setTimeout(() => confirmCancelBtn?.focus(), 40);
    }

    confirmCancelBtn?.addEventListener('click', closeConfirmModal);
    confirmBackdrop?.addEventListener('click', function(e) {
        if (e.target === confirmBackdrop) closeConfirmModal();
    });
    confirmOkBtn?.addEventListener('click', function() {
        const fn = pendingConfirmForm;
        closeConfirmModal();
        if (typeof fn === 'function') fn();
    });

    document.addEventListener('submit', function(e) {
        const form = e.target;
        if (!(form instanceof HTMLFormElement)) return;
        if (!form.dataset.confirmMessage || form.dataset.confirmed === '1') return;
        e.preventDefault();
        openConfirmModal({
            title: form.dataset.confirmTitle || 'Confirm Deletion',
            itemName: form.dataset.confirmItem || '',
            message: form.dataset.confirmMessage,
            confirmText: form.dataset.confirmBtn || 'Delete',
            variant: form.dataset.confirmVariant || 'danger',
            icon: form.dataset.confirmIcon || ''
        }, function() {
            form.dataset.confirmed = '1';
            form.submit();
        });
    });

    document.addEventListener('keydown', function(e) {
        if (e.key === 'Escape') {
            closeConfirmModal();
            document.querySelectorAll('.modal-backdrop.open').forEach(el => el.classList.remove('open'));
        }
    });
</script>
<script>
/* Custom dropdowns + calendar picker (Mizan system), shared by every admin view.
   Native selects and date/month inputs stay in their forms, hidden, and still
   submit exactly as before; these scripts only drive their visible controls. */
window.__bmSyncFns = window.__bmSyncFns || [];
function bmSyncControls() { window.__bmSyncFns.forEach(function (fn) { try { fn(); } catch (e) {} }); }
if (typeof openModal === 'function') {
    var __bmOpenModal = openModal;
    openModal = function (id) { __bmOpenModal(id); bmSyncControls(); };
}
document.addEventListener('change', function () { setTimeout(bmSyncControls, 0); });
document.addEventListener('submit', function (e) {
    var form = e.target;
    if (!form || !form.querySelectorAll) return;
    var bad = null;
    form.querySelectorAll('.cs-native, .dp-native, .fp-native').forEach(function (ctl) {
        if (!bad && ctl.required && !ctl.value) bad = ctl;
    });
    if (bad) {
        e.preventDefault();
        bmRevealControl(bad);
    }
}, true);
var __bmInvalidAt = 0;
document.addEventListener('invalid', function (e) {
    var ctl = e.target;
    if (!ctl || !ctl.classList || (!ctl.classList.contains('cs-native') && !ctl.classList.contains('dp-native') && !ctl.classList.contains('fp-native'))) return;
    e.preventDefault();
    var now = Date.now();
    if (now - __bmInvalidAt < 120) return;
    __bmInvalidAt = now;
    bmRevealControl(ctl);
}, true);
function bmRevealControl(ctl) {
    var wrap = ctl.closest('.cs-wrap, .dp-wrap, .fp-wrap');
    var btn = wrap ? wrap.querySelector('.cs-btn, .dp-btn, .fp-btn') : null;
    if (wrap) wrap.scrollIntoView({ block: 'center' });
    if (btn) { btn.focus(); btn.click(); }
}

/* ---- Custom dropdowns ---- */
(function () {
  var openPanel = null, openWrap = null, openBtn = null, openTime = 0;

  function closePanel() {
    if (openPanel) { openPanel.remove(); openPanel = null; }
    if (openWrap) { openWrap.classList.remove('open'); openWrap = null; openBtn = null; }
  }
  document.addEventListener('click', function (e) {
    if (openPanel && !openPanel.contains(e.target) && openBtn && !openBtn.contains(e.target)) closePanel();
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closePanel(); });
  window.addEventListener('resize', closePanel);
  document.addEventListener('scroll', function (e) {
    if (!openPanel) return;
    if (e.target === openPanel || openPanel.contains(e.target)) return;
    if (Date.now() - openTime < 350) return;
    positionOpenPanel();
  }, true);
  function positionOpenPanel() {
    if (!openPanel || !openBtn) return;
    var r = openBtn.getBoundingClientRect();
    if (r.bottom < 0 || r.top > window.innerHeight) { closePanel(); return; }
    openPanel.style.minWidth = r.width + 'px';
    openPanel.style.left = Math.max(6, Math.min(r.left, window.innerWidth - openPanel.offsetWidth - 6)) + 'px';
    var below = r.bottom + 6, panelH = openPanel.offsetHeight;
    if (below + panelH > window.innerHeight - 6 && r.top - panelH - 6 > 0) {
      openPanel.style.top = (r.top - panelH - 6) + 'px';
    } else {
      openPanel.style.top = below + 'px';
    }
  }

  function enhance(sel) {
    if (sel.dataset.csDone || sel.multiple || sel.closest('template')) return;
    sel.dataset.csDone = '1';
    var wrap = document.createElement('div');
    wrap.className = 'cs-wrap';
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'cs-btn' + (sel.className ? ' ' + sel.className : '');
    btn.setAttribute('aria-haspopup', 'listbox');
    btn.innerHTML = '<span class="cs-label"></span><svg class="cs-chev" width="11" height="7" viewBox="0 0 10 6" fill="none"><path d="M1 1l4 4 4-4" stroke="currentColor" stroke-width="2"/></svg>';
    var label = btn.querySelector('.cs-label');
    function sync() {
      var o = sel.options[sel.selectedIndex];
      label.textContent = o ? o.textContent : '';
    }
    sel.parentNode.insertBefore(wrap, sel);
    wrap.appendChild(sel);
    wrap.appendChild(btn);
    sel.classList.add('cs-native');
    sync();
    window.__bmSyncFns.push(sync);
    sel.addEventListener('change', sync);

    function open() {
      closePanel();
      openWrap = wrap; openBtn = btn;
      wrap.classList.add('open');
      var panel = document.createElement('div');
      panel.className = 'cs-panel';
      panel.setAttribute('role', 'listbox');
      Array.prototype.forEach.call(sel.options, function (opt, idx) {
        var item = document.createElement('div');
        item.className = 'cs-opt' + (idx === sel.selectedIndex ? ' selected' : '');
        item.setAttribute('role', 'option');
        item.innerHTML = '<span></span>' + (idx === sel.selectedIndex ? '<svg class="cs-check" width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>' : '');
        item.querySelector('span').textContent = opt.textContent;
        item.addEventListener('click', function () {
          sel.selectedIndex = idx;
          sel.dispatchEvent(new Event('change', { bubbles: true }));
          sync();
          closePanel();
          btn.focus();
        });
        panel.appendChild(item);
      });
      document.body.appendChild(panel);
      openPanel = panel;
      openTime = Date.now();
      positionOpenPanel();
      var selItem = panel.querySelector('.cs-opt.selected');
      if (selItem) selItem.scrollIntoView({ block: 'nearest' });
    }
    btn.addEventListener('click', function (e) {
      e.preventDefault();
      if (openWrap === wrap) { closePanel(); } else { open(); }
    });
    btn.addEventListener('keydown', function (e) {
      if (e.key === 'ArrowDown' || e.key === 'Enter' || e.key === ' ') {
        if (openWrap !== wrap) { e.preventDefault(); open(); }
      }
    });
  }

  function scan(root) {
    (root || document).querySelectorAll('select').forEach(enhance);
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () { scan(); });
  } else {
    scan();
  }
  new MutationObserver(function (muts) {
    muts.forEach(function (m) {
      m.addedNodes.forEach(function (n) {
        if (n.nodeType !== 1) return;
        if (n.tagName === 'SELECT') enhance(n);
        if (n.querySelectorAll) n.querySelectorAll('select').forEach(enhance);
      });
    });
  }).observe(document.documentElement, { childList: true, subtree: true });
})();

/* ---- Custom calendar picker (dates and months) ---- */
(function () {
  var MONTHS = ['January','February','March','April','May','June','July','August','September','October','November','December'];
  var MON_S = ['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
  var openPanel = null, openInput = null, openBtn = null, viewY = 0, viewM = 0;

  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function toKey(y, m, d) { return y + '-' + pad(m + 1) + '-' + pad(d); }
  function parseVal(v) {
    if (!v) return null;
    var p = v.split('-');
    if (p.length !== 3) return null;
    return { y: +p[0], m: +p[1] - 1, d: +p[2] };
  }
  function parseMonthVal(v) {
    if (!v) return null;
    var p = v.split('-');
    if (p.length !== 2) return null;
    return { y: +p[0], m: +p[1] - 1 };
  }
  function isMonthInput(input) { return input.type === 'month'; }
  function fmtLabel(input) {
    if (isMonthInput(input)) {
      var pm = parseMonthVal(input.value);
      return pm ? (MON_S[pm.m] + ' ' + pm.y) : null;
    }
    var p = parseVal(input.value);
    if (!p) return null;
    return p.d + ' ' + MON_S[p.m] + ' ' + p.y;
  }
  function closePanel() {
    if (openPanel) { openPanel.remove(); openPanel = null; openInput = null; openBtn = null; }
  }
  function position() {
    if (!openPanel || !openBtn) return;
    var r = openBtn.getBoundingClientRect();
    openPanel.style.left = Math.max(6, Math.min(r.left, window.innerWidth - openPanel.offsetWidth - 6)) + 'px';
    var below = r.bottom + 6, h = openPanel.offsetHeight;
    if (below + h > window.innerHeight - 6 && r.top - h - 6 > 0) openPanel.style.top = (r.top - h - 6) + 'px';
    else openPanel.style.top = below + 'px';
  }
  function navSvg(dir) {
    return dir < 0
      ? '<svg width="9" height="14" viewBox="0 0 9 14" fill="none"><path d="M7.5 1L1.5 7l6 6" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></svg>'
      : '<svg width="9" height="14" viewBox="0 0 9 14" fill="none"><path d="M1.5 1l6 6-6 6" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></svg>';
  }
  function render() {
    if (isMonthInput(openInput)) { renderMonths(); return; }
    var sel = parseVal(openInput.value);
    var today = new Date();
    var first = new Date(viewY, viewM, 1);
    var startDay = first.getDay();
    var daysInMonth = new Date(viewY, viewM + 1, 0).getDate();
    var daysInPrev = new Date(viewY, viewM, 0).getDate();
    var minP = parseVal(openInput.min), maxP = parseVal(openInput.max);
    var html = '<div class="dp-head"><button type="button" class="dp-nav" data-nav="-1" aria-label="Previous month">' + navSvg(-1) + '</button>'
      + '<div class="dp-title">' + MONTHS[viewM] + ' ' + viewY + '</div>'
      + '<button type="button" class="dp-nav" data-nav="1" aria-label="Next month">' + navSvg(1) + '</button></div>'
      + '<div class="dp-week"><span>Su</span><span>Mo</span><span>Tu</span><span>We</span><span>Th</span><span>Fr</span><span>Sa</span></div><div class="dp-grid">';
    var cells = [], i, d1, t;
    for (i = startDay - 1; i >= 0; i--) cells.push({ d: daysInPrev - i, off: -1 });
    for (d1 = 1; d1 <= daysInMonth; d1++) cells.push({ d: d1, off: 0 });
    var tail = 7 - (cells.length % 7); if (tail === 7) tail = 0;
    for (t = 1; t <= tail; t++) cells.push({ d: t, off: 1 });
    cells.forEach(function (c) {
      var dt = new Date(viewY, viewM + c.off, c.d);
      var key = toKey(dt.getFullYear(), dt.getMonth(), dt.getDate());
      var cls = 'dp-day' + (c.off !== 0 ? ' dim' : '');
      if (sel && key === toKey(sel.y, sel.m, sel.d)) cls += ' sel';
      if (key === toKey(today.getFullYear(), today.getMonth(), today.getDate())) cls += ' today';
      var dis = '';
      if ((minP && key < toKey(minP.y, minP.m, minP.d)) || (maxP && key > toKey(maxP.y, maxP.m, maxP.d))) dis = ' disabled';
      html += '<button type="button" class="' + cls + '" data-date="' + key + '"' + dis + '>' + c.d + '</button>';
    });
    html += '</div><div class="dp-foot"><button type="button" class="dp-today">Today</button><button type="button" class="dp-clear">Clear</button></div>';
    openPanel.innerHTML = html;
    openPanel.querySelectorAll('.dp-nav').forEach(function (b) {
      b.addEventListener('click', function () {
        viewM += +b.getAttribute('data-nav');
        if (viewM < 0) { viewM = 11; viewY--; }
        if (viewM > 11) { viewM = 0; viewY++; }
        render(); position();
      });
    });
    openPanel.querySelectorAll('.dp-day').forEach(function (b) {
      b.addEventListener('click', function () { pick(b.getAttribute('data-date')); });
    });
    openPanel.querySelector('.dp-today').addEventListener('click', function () {
      var t2 = new Date();
      pick(toKey(t2.getFullYear(), t2.getMonth(), t2.getDate()));
    });
    openPanel.querySelector('.dp-clear').addEventListener('click', function () { pick(''); });
  }
  function renderMonths() {
    var sel = parseMonthVal(openInput.value);
    var today = new Date();
    var html = '<div class="dp-head"><button type="button" class="dp-nav" data-y="-1" aria-label="Previous year">' + navSvg(-1) + '</button>'
      + '<div class="dp-title">' + viewY + '</div>'
      + '<button type="button" class="dp-nav" data-y="1" aria-label="Next year">' + navSvg(1) + '</button></div>'
      + '<div class="dp-months">';
    for (var m = 0; m < 12; m++) {
      var cls = 'dp-mon';
      if (sel && sel.y === viewY && sel.m === m) cls += ' sel';
      if (today.getFullYear() === viewY && today.getMonth() === m) cls += ' today';
      html += '<button type="button" class="' + cls + '" data-m="' + m + '">' + MON_S[m] + '</button>';
    }
    html += '</div><div class="dp-foot"><button type="button" class="dp-today">This month</button><button type="button" class="dp-clear">Clear</button></div>';
    openPanel.innerHTML = html;
    openPanel.querySelectorAll('.dp-nav').forEach(function (b) {
      b.addEventListener('click', function () { viewY += +b.getAttribute('data-y'); renderMonths(); position(); });
    });
    openPanel.querySelectorAll('.dp-mon').forEach(function (b) {
      b.addEventListener('click', function () { pick(viewY + '-' + pad(+b.getAttribute('data-m') + 1)); });
    });
    openPanel.querySelector('.dp-today').addEventListener('click', function () {
      var t = new Date();
      pick(t.getFullYear() + '-' + pad(t.getMonth() + 1));
    });
    openPanel.querySelector('.dp-clear').addEventListener('click', function () { pick(''); });
  }
  function pick(key) {
    if (!openInput) return;
    openInput.value = key;
    openInput.dispatchEvent(new Event('input', { bubbles: true }));
    openInput.dispatchEvent(new Event('change', { bubbles: true }));
    var btn = openBtn;
    closePanel();
    if (btn) btn.focus();
  }
  function open(input, btn) {
    if (openInput === input) { closePanel(); return; }
    closePanel();
    openInput = input; openBtn = btn;
    var base = isMonthInput(input) ? parseMonthVal(input.value) : parseVal(input.value);
    if (!base) { var t = new Date(); base = { y: t.getFullYear(), m: t.getMonth() }; }
    viewY = base.y; viewM = base.m;
    openPanel = document.createElement('div');
    openPanel.className = 'dp-panel';
    document.body.appendChild(openPanel);
    render();
    position();
  }
  function enhance(input) {
    if (input.dataset.dpDone || input.closest('template')) return;
    input.dataset.dpDone = '1';
    var wrap = document.createElement('div');
    wrap.className = 'dp-wrap';
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'dp-btn';
    btn.innerHTML = '<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="5" width="18" height="16" rx="3"/><path d="M3 10h18M8 3v4M16 3v4"/></svg><span class="dp-label"></span>';
    var label = btn.querySelector('.dp-label');
    function sync() {
      var f = fmtLabel(input);
      label.textContent = f || (isMonthInput(input) ? 'Select month' : 'Select date');
      label.classList.toggle('empty', !f);
    }
    input.parentNode.insertBefore(wrap, input);
    wrap.appendChild(input);
    wrap.appendChild(btn);
    input.classList.add('dp-native');
    sync();
    window.__bmSyncFns.push(sync);
    input.addEventListener('change', sync);
    btn.addEventListener('click', function (e) { e.preventDefault(); open(input, btn); });
  }
  function scan(root) {
    (root || document).querySelectorAll('input[type="date"], input[type="month"]').forEach(enhance);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { scan(); });
  else scan();
  new MutationObserver(function (muts) {
    muts.forEach(function (m) {
      m.addedNodes.forEach(function (n) {
        if (n.nodeType !== 1) return;
        if (n.tagName === 'INPUT' && (n.type === 'date' || n.type === 'month')) enhance(n);
        if (n.querySelectorAll) n.querySelectorAll('input[type="date"], input[type="month"]').forEach(enhance);
      });
    });
  }).observe(document.documentElement, { childList: true, subtree: true });
  document.addEventListener('mousedown', function (e) {
    if (openPanel && !openPanel.contains(e.target) && openBtn && !openBtn.contains(e.target)) closePanel();
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closePanel(); });
  window.addEventListener('resize', closePanel);
})();
</script>
<script>
/* Custom file picker (Mizan system), shared by every admin view. The native
   file input stays in its form, hidden, and still submits exactly as before;
   the script only drives the visible button and file name label. Without
   JavaScript the input is never hidden and the form works natively. */
(function () {
  function enhance(input) {
    if (input.dataset.fpDone || input.closest('template')) return;
    input.dataset.fpDone = '1';
    var wrap = document.createElement('div');
    wrap.className = 'fp-wrap';
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'fp-btn';
    btn.innerHTML = '<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 16V4m0 0L7 9m5-5l5 5"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg><span>Choose File</span>';
    var name = document.createElement('span');
    name.className = 'fp-name empty';
    function sync() {
      var files = input.files, txt = '';
      if (files && files.length === 1) txt = files[0].name;
      else if (files && files.length > 1) txt = files.length + ' files selected';
      name.textContent = txt || 'No file chosen';
      name.title = txt || '';
      name.classList.toggle('empty', !txt);
    }
    input.parentNode.insertBefore(wrap, input);
    wrap.appendChild(input);
    wrap.appendChild(btn);
    wrap.appendChild(name);
    input.classList.add('fp-native');
    sync();
    window.__bmSyncFns.push(sync);
    input.addEventListener('change', sync);
    btn.addEventListener('click', function (e) { e.preventDefault(); input.click(); });
  }
  function scan(root) {
    (root || document).querySelectorAll('input[type="file"]').forEach(enhance);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { scan(); });
  else scan();
  new MutationObserver(function (muts) {
    muts.forEach(function (m) {
      m.addedNodes.forEach(function (n) {
        if (n.nodeType !== 1) return;
        if (n.tagName === 'INPUT' && n.type === 'file') enhance(n);
        if (n.querySelectorAll) n.querySelectorAll('input[type="file"]').forEach(enhance);
      });
    });
  }).observe(document.documentElement, { childList: true, subtree: true });
  /* A form reset clears the picked file natively; re-sync the labels. */
  document.addEventListener('reset', function () { setTimeout(bmSyncControls, 0); });
})();
</script>
@stack('scripts')
</body>
</html>
