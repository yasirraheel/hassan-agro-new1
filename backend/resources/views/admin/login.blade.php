<!DOCTYPE html>
<html lang="en" data-theme="light">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Admin Login — Business Manager</title>
    @include('admin.partials.favicon')
    <script>
        (function() {
            try {
                var saved = localStorage.getItem('bm_admin_theme') || 'auto';
                var resolved = saved === 'auto'
                    ? (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
                    : saved;
                document.documentElement.setAttribute('data-theme', resolved);
            } catch (e) {}
        })();
    </script>
    <style>
        :root {
            --bg: #f2fdf4;
            --card-bg: #fdfffd;
            --card-border: #f7d774;
            --text: #053523;
            --muted: #5f7a68;
            --label: #07492e;
            --input-bg: #fdfffd;
            --input-border: #04e762;
            --shadow: 0 18px 44px rgba(5, 53, 35, 0.14);
            --err-bg: #fbdcec;
            --err-text: #b4005f;
            --ok-bg: #dff7e8;
            --ok-text: #038c3f;
        }
        [data-theme="dark"] {
            --bg: #02180e;
            --card-bg: #053523;
            --card-border: #8a6d1f;
            --text: #f2fdf4;
            --muted: #bfe9cf;
            --label: #d8f3e2;
            --input-bg: #02180e;
            --input-border: #0b6e42;
            --shadow: 0 18px 44px rgba(0, 0, 0, 0.5);
            --err-bg: rgba(220, 0, 115, 0.18);
            --err-text: #f06ba8;
            --ok-bg: rgba(4, 231, 98, 0.15);
            --ok-text: #2be37f;
            color-scheme: dark;
        }
        * { box-sizing: border-box; }
        body {
            margin: 0;
            min-height: 100vh;
            display: grid;
            place-items: center;
            background: var(--bg);
            font-family: Tahoma, "Segoe UI", sans-serif;
            padding: 16px;
        }
        .card {
            width: 100%;
            max-width: 410px;
            background: var(--card-bg);
            border: 1px solid var(--card-border);
            border-radius: 16px;
            padding: 30px;
            box-shadow: var(--shadow);
        }
        .logo {
            width: 52px;
            height: 52px;
            border-radius: 13px;
            background: linear-gradient(135deg, #00a1e4, #04e762);
            color: #fff;
            display: grid;
            place-items: center;
            font-weight: 800;
            font-size: 20px;
            margin-bottom: 14px;
        }
        h1 { margin: 0 0 4px; font-size: 22px; color: var(--text); font-family: "Trebuchet MS", Tahoma, sans-serif; }
        p { margin: 0 0 20px; font-size: 13.5px; line-height: 1.6; color: var(--muted); }
        label { display: block; font-size: 12.5px; font-weight: 700; color: var(--label); margin-bottom: 6px; }
        input {
            width: 100%;
            padding: 12px 13px;
            border: 1.5px solid var(--input-border);
            background: var(--input-bg);
            color: var(--text);
            border-radius: 11px;
            font-size: 14px;
            font-family: inherit;
            margin-bottom: 14px;
        }
        input:focus { outline: none; border-color: #00a1e4; box-shadow: 0 0 0 3px rgba(0, 161, 228, 0.22); }
        button {
            width: 100%;
            padding: 13px;
            border: none;
            border-radius: 12px;
            background: #04e762;
            color: #053523;
            font-size: 14.5px;
            font-weight: 700;
            font-family: inherit;
            cursor: pointer;
        }
        button:hover { filter: brightness(0.95); }
        .msg { padding: 11px 13px; border-radius: 11px; font-size: 13px; font-weight: 600; margin-bottom: 14px; }
        .err { background: var(--err-bg); color: var(--err-text); }
        .ok { background: var(--ok-bg); color: var(--ok-text); }
    </style>
</head>
<body>
    <div class="card">
        <div class="logo">BM</div>
        <h1>Business Manager Admin</h1>
        <p>Sign in to manage businesses, themes, custom categories, roles, staff accounts, inventory, and sales.</p>

        @if(session('error'))
            <div class="msg err">{{ session('error') }}</div>
        @endif
        @if(session('success'))
            <div class="msg ok">{{ session('success') }}</div>
        @endif

        <form method="POST" action="{{ route('admin.login.submit') }}">
            @csrf
            <label for="email">Admin Email</label>
            <input id="email" type="email" name="email" value="{{ old('email') }}" placeholder="admin@hassanagro.com" required autofocus>

            <label for="password">Password</label>
            <input id="password" type="password" name="password" placeholder="Enter admin password" required>

            <button type="submit">Sign In to Admin Panel</button>
        </form>
    </div>
</body>
</html>
