param(
    [ValidateSet("standard", "advanced")]
    [string]$Channel = "standard",
    [int]$Port = 8088
)

$ErrorActionPreference = "Stop"
$apkPath = if ($Channel -eq "advanced") {
    "D:\ZENO\app\build\outputs\apk\advanced\debug\app-advanced-debug.apk"
} else {
    "D:\ZENO\app\build\outputs\apk\standard\debug\app-standard-debug.apk"
}

if (-not (Test-Path $apkPath)) {
    Write-Error "APK not found at $apkPath. Build it first."
}

$gradleText = Get-Content "D:\ZENO\app\build.gradle.kts" -Raw
$versionCode = if ($gradleText -match 'versionCode\s*=\s*(\d+)') { [int]$Matches[1] } else { 1 }
$versionName = if ($gradleText -match 'versionName\s*=\s*"([^"]+)"') { $Matches[1] } else { "0.1.0" }

$ip = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
    $_.InterfaceAlias -notmatch "Loopback|vEthernet" -and $_.IPAddress -notmatch "^169\.254"
} | Select-Object -First 1).IPAddress
if (-not $ip) { $ip = "localhost" }

$apkFileName = Split-Path $apkPath -Leaf
$serveDir = "D:\ZENO\docs\update-server"
New-Item -ItemType Directory -Force -Path $serveDir | Out-Null
Copy-Item $apkPath (Join-Path $serveDir $apkFileName) -Force

$manifest = @{
    versionCode  = $versionCode
    versionName  = $versionName
    channel      = $Channel
    apkUrl       = "http://${ip}:${Port}/${apkFileName}"
    releaseNotes = "ZENO v${versionName} (${Channel} build) served from your PC."
    publishedAt  = (Get-Date -Format "yyyy-MM-dd")
} | ConvertTo-Json -Depth 3

Set-Content -Path (Join-Path $serveDir "version.json") -Value $manifest -Encoding UTF8

Write-Host ""
Write-Host "ZENO Update Server ready!" -ForegroundColor Cyan
Write-Host "Paste this URL into ZENO -> Settings -> App Updates:" -ForegroundColor Yellow
Write-Host "  http://${ip}:${Port}/version.json" -ForegroundColor Green
Write-Host "Serving v${versionName} (code ${versionCode}, ${Channel}) from $serveDir"
Write-Host "Press Ctrl+C to stop."
Write-Host ""

python -m http.server $Port --directory $serveDir
