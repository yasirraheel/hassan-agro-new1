@php
    // One shared favicon for every admin view (included by the layout and the login page).
    // If a real favicon file is ever placed at public/favicon.ico it is used automatically;
    // until then the fallback is the Business Manager initial "B" on the panel's brand
    // gradient tile (blue to green, same as the sidebar brand badge).
    $faviconFile = public_path('favicon.ico');
    $hasFaviconFile = is_file($faviconFile) && filesize($faviconFile) > 0;
    $faviconSvg = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">'
        . '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
        . '<stop offset="0" stop-color="#00A1E4"/><stop offset="1" stop-color="#04E762"/>'
        . '</linearGradient></defs>'
        . '<rect width="64" height="64" rx="14" fill="url(#g)"/>'
        . '<text x="32" y="45" font-family="Trebuchet MS, Arial, sans-serif" font-size="36" font-weight="bold" fill="#ffffff" text-anchor="middle">B</text>'
        . '</svg>';
@endphp
@if($hasFaviconFile)
    <link rel="icon" href="{{ asset('favicon.ico') }}?v={{ filemtime($faviconFile) }}">
@else
    <link rel="icon" type="image/svg+xml" href="data:image/svg+xml,{{ rawurlencode($faviconSvg) }}">
@endif
