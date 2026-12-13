param(
    [string]$ProjectRoot = (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)),
    [switch]$BootEmulator
)

$ErrorActionPreference = "Continue"
$reportDir = Join-Path $ProjectRoot "reports\android-compatibility"
$screenDir = Join-Path $reportDir "screenshots"
New-Item -ItemType Directory -Force -Path $screenDir | Out-Null

$sdkDir = "C:\Users\tamil\AppData\Local\Android\sdk"
if (Test-Path (Join-Path $ProjectRoot "local.properties")) {
    $line = Get-Content (Join-Path $ProjectRoot "local.properties") | Where-Object { $_ -match "^sdk\.dir=" } | Select-Object -First 1
    if ($line) {
        $sdkDir = ($line -replace "^sdk\.dir=", "") -replace "\\\\", "\" -replace "\\:", ":"
    }
}
$emulatorExe = Join-Path $sdkDir "emulator\emulator.exe"

Push-Location $ProjectRoot
Write-Host "[1/4] Building debug APK and androidTest APK..."
& .\gradlew.bat assembleDebug assembleDebugAndroidTest
$buildOk = ($LASTEXITCODE -eq 0)
$buildStatus = if ($buildOk) { "PASS" } else { "FAIL" }

$apkPath = Join-Path $ProjectRoot "app\build\outputs\apk\debug\app-debug.apk"
$testApkPath = Join-Path $ProjectRoot "app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk"

# Discover connected devices
function Get-ConnectedTargets {
    $targets = @()
    $lines = & adb devices | Select-Object -Skip 1
    foreach ($l in $lines) {
        if ($l -match "^(\S+)\s+device\s*$") {
            $serial = $Matches[1]
            $api = (& adb -s $serial shell getprop ro.build.version.sdk).Trim()
            $rel = (& adb -s $serial shell getprop ro.build.version.release).Trim()
            $model = (& adb -s $serial shell getprop ro.product.model).Trim()
            $targets += [PSCustomObject]@{ Serial = $serial; Api = [int]$api; Release = $rel; Model = $model; IsEmulator = ($serial -like "emulator-*") }
        }
    }
    return $targets
}

$bootedProc = $null
if ($BootEmulator -and (Test-Path $emulatorExe)) {
    $existing = Get-ConnectedTargets | Where-Object { $_.IsEmulator }
    if (-not $existing) {
        $avds = & $emulatorExe -list-avds
        $firstAvd = $avds | Select-Object -First 1
        if ($firstAvd) {
            Write-Host "[2/4] Booting emulator AVD: $firstAvd..."
            $bootedProc = Start-Process -FilePath $emulatorExe -ArgumentList "-avd", $firstAvd, "-no-snapshot-load", "-no-audio", "-gpu", "swiftshader_indirect" -PassThru
            $deadline = (Get-Date).AddSeconds(120)
            while ((Get-Date) -lt $deadline) {
                Start-Sleep -Seconds 4
                $emu = Get-ConnectedTargets | Where-Object { $_.IsEmulator } | Select-Object -First 1
                if ($emu) {
                    $bootCompleted = (& adb -s $emu.Serial shell getprop sys.boot_completed).Trim()
                    if ($bootCompleted -eq "1") { break }
                }
            }
        }
    }
}

$connected = Get-ConnectedTargets
$matrixApis = @(
    @{ Api = 26; Name = "Android 8.0 (Oreo - minSdk)" },
    @{ Api = 29; Name = "Android 10 (Q)" },
    @{ Api = 31; Name = "Android 12 (S)" },
    @{ Api = 33; Name = "Android 13 (Tiramisu)" },
    @{ Api = 34; Name = "Android 14 (UpsideDownCake)" },
    @{ Api = 35; Name = "Android 15 (VanillaIceCream)" },
    @{ Api = 36; Name = "Android 16 (Baklava)" }
)

$results = @()
Write-Host "[3/4] Running compatibility checks across targets..."

foreach ($entry in $matrixApis) {
    $apiNum = $entry.Api
    $match = $connected | Where-Object { $_.Api -eq $apiNum } | Select-Object -First 1
    if (-not $match) {
        $results += [PSCustomObject]@{
            Api = $apiNum
            Label = $entry.Name
            Device = "Unavailable (No system image / device)"
            Install = "BLOCKED"
            Launch = "BLOCKED"
            UiTests = "BLOCKED"
            Hardware = "N/A"
            Crashes = "N/A"
            Screenshot = ""
            Overall = "BLOCKED"
        }
        continue
    }

    $s = $match.Serial
    & adb -s $s logcat -c | Out-Null
    & adb -s $s shell input keyevent KEYCODE_WAKEUP | Out-Null
    & adb -s $s shell wm dismiss-keyguard | Out-Null

    # Install APK
    $instOut = & adb -s $s install -r $apkPath 2>&1
    $instStatus = if ($LASTEXITCODE -eq 0) { "PASS" } elseif ($instOut -match "INSTALL_FAILED_USER_RESTRICTED") { "BLOCKED" } else { "FAIL" }

    # Launch app
    $launchStatus = "BLOCKED"
    $uiStatus = "NOT TESTED"
    $crashStatus = "0 crashes"
    $shotRel = ""
    if ($instStatus -eq "PASS") {
        & adb -s $s shell am start -W -n com.universalremote.app/.MainActivity | Out-Null
        Start-Sleep -Seconds 3
        $top = (& adb -s $s shell dumpsys activity activities | Select-String "com.universalremote.app")
        $launchStatus = if ($top) { "PASS" } else { "FAIL" }

        $shotFile = "api_${apiNum}_${s}.png"
        $shotFull = Join-Path $screenDir $shotFile
        cmd /c "adb -s $s exec-out screencap -p > `"$shotFull`""
        if ((Test-Path $shotFull) -and ((Get-Item $shotFull).Length -gt 0)) {
            $shotRel = "screenshots/$shotFile"
        }

        # Check hardware features
        $features = & adb -s $s shell pm list features
        $hasIr = if ($features -match "android.hardware.consumerir") { "IR: Yes" } else { "IR: No" }
        $hasBt = if ($features -match "android.hardware.bluetooth") { "BT: Yes" } else { "BT: No" }
        $hasWifi = if ($features -match "android.hardware.wifi") { "Wi-Fi: Yes" } else { "Wi-Fi: No" }
        $hwSummary = "$hasIr, $hasBt, $hasWifi"

        # Install & run androidTest APK if permitted
        $testInstOut = & adb -s $s install -r $testApkPath 2>&1
        if ($LASTEXITCODE -eq 0) {
            $instrOut = & adb -s $s shell am instrument -w -r -e class com.universalremote.app.MyRemoteUiAutomationTest com.universalremote.app.test/androidx.test.runner.AndroidJUnitRunner 2>&1
            $instrText = $instrOut | Out-String
            if ($instrText -match "OK \(") { $uiStatus = "PASS" }
            elseif ($instrText -match "FAILURES!!!") { $uiStatus = "FAIL" }
            else { $uiStatus = "FAIL" }
        } elseif ($testInstOut -match "INSTALL_FAILED_USER_RESTRICTED") {
            $uiStatus = "BLOCKED (USB install prompt)"
        } else {
            $uiStatus = "FAIL (Test APK install)"
        }

        $logPath = Join-Path $reportDir "logcat_api_${apiNum}.txt"
        cmd /c "adb -s $s logcat -d > `"$logPath`""
        $crashHits = Select-String -Path $logPath -Pattern "FATAL EXCEPTION|AndroidRuntime.*com\.universalremote|ANR in com\.universalremote" -ErrorAction SilentlyContinue
        if ($crashHits) {
            $crashStatus = "FAIL ($($crashHits.Count) crash/ANR lines)"
        }
    } else {
        $hwSummary = "N/A"
    }

    $overall = if ($instStatus -eq "PASS" -and $launchStatus -eq "PASS" -and $uiStatus -eq "PASS" -and $crashStatus -eq "0 crashes") {
        "PASS"
    } elseif ($instStatus -eq "FAIL" -or $launchStatus -eq "FAIL" -or $uiStatus -eq "FAIL" -or $crashStatus -like "FAIL*") {
        "FAIL"
    } else {
        "BLOCKED"
    }

    $results += [PSCustomObject]@{
        Api = $apiNum
        Label = $entry.Name
        Device = "$($match.Model) ($s)"
        Install = $instStatus
        Launch = $launchStatus
        UiTests = $uiStatus
        Hardware = $hwSummary
        Crashes = $crashStatus
        Screenshot = $shotRel
        Overall = $overall
    }
}

if ($bootedProc) {
    Write-Host "Stopping temporary emulator..."
    & adb -s ($connected | Where-Object { $_.IsEmulator } | Select-Object -First 1).Serial emu kill | Out-Null
}

Write-Host "[4/4] Generating HTML report..."
$rowsHtml = ""
foreach ($r in $results) {
    $cls = switch ($r.Overall) { "PASS" { "pass" } "FAIL" { "fail" } default { "warn" } }
    $shotHtml = if ($r.Screenshot) { "<a href='$($r.Screenshot)' target='_blank'>View</a>" } else { "-" }
    $rowsHtml += "<tr><td>API $($r.Api)</td><td>$($r.Label)</td><td>$($r.Device)</td><td>$($r.Install)</td><td>$($r.Launch)</td><td>$($r.UiTests)</td><td>$($r.Hardware)</td><td>$($r.Crashes)</td><td>$shotHtml</td><td><span class='badge $cls'>$($r.Overall)</span></td></tr>`n"
}

$now = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
$html = @"
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>My Remote — Android Version Compatibility Report</title>
<style>
  body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #0f172a; color: #e2e8f0; margin: 0; padding: 24px; }
  .container { max-width: 1200px; margin: 0 auto; }
  h1 { color: #38bdf8; margin-bottom: 4px; }
  .sub { color: #94a3b8; margin-bottom: 20px; font-size: 14px; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; margin-bottom: 24px; }
  .card { background: #1e293b; border: 1px solid #334155; border-radius: 10px; padding: 14px; }
  .label { font-size: 12px; color: #94a3b8; text-transform: uppercase; }
  .val { font-size: 20px; font-weight: 700; margin-top: 4px; }
  table { width: 100%; border-collapse: collapse; background: #1e293b; border-radius: 10px; overflow: hidden; margin-bottom: 24px; }
  th, td { padding: 10px 12px; border-bottom: 1px solid #334155; text-align: left; font-size: 13px; }
  th { background: #0b1324; color: #94a3b8; }
  .badge { padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; }
  .badge.pass { background: rgba(74,222,128,0.15); color: #4ade80; }
  .badge.fail { background: rgba(248,113,113,0.15); color: #f87171; }
  .badge.warn { background: rgba(251,191,36,0.15); color: #fbbf24; }
  a { color: #38bdf8; }
</style>
</head>
<body>
<div class="container">
  <h1>My Remote — Android Version Compatibility Report</h1>
  <div class="sub">Package: <code>com.universalremote.app</code> • Generated: $now</div>

  <div class="grid">
    <div class="card"><div class="label">minSdk</div><div class="val">API 26 (Android 8.0)</div></div>
    <div class="card"><div class="label">targetSdk / compileSdk</div><div class="val">API 35 (Android 15)</div></div>
    <div class="card"><div class="label">Debug Build</div><div class="val">$buildStatus</div></div>
    <div class="card"><div class="label">AGP / Kotlin / JDK</div><div class="val" style="font-size:15px">8.7.3 / 2.0.21 / 17</div></div>
  </div>

  <h2>Android API Compatibility Matrix</h2>
  <table>
    <thead><tr><th>API</th><th>Android Version</th><th>Target</th><th>Install</th><th>Launch</th><th>UI Tests</th><th>Hardware</th><th>Crashes</th><th>Screen</th><th>Overall</th></tr></thead>
    <tbody>
      $rowsHtml
    </tbody>
  </table>

  <h2>Compatibility Fixes Applied</h2>
  <ul>
    <li><strong>Bluetooth HID (API 26–27 safety):</strong> Guarded <code>BluetoothHidDevice</code> proxy teardown and HID command dispatch in <code>BluetoothRemoteAdapter.kt</code> with <code>Build.VERSION.SDK_INT &gt;= Build.VERSION_CODES.P</code> so Android 8.0/8.1 devices fail gracefully instead of hitting API 28+ class issues.</li>
    <li><strong>Compose AutoMirrored Icons:</strong> Replaced deprecated <code>Icons.Rounded.Input</code>, <code>KeyboardArrowLeft</code>, and <code>KeyboardArrowRight</code> in <code>UniversalRemoteScreen.kt</code> with <code>Icons.AutoMirrored.Rounded.*</code>.</li>
    <li><strong>Predictive Back (Android 13–16):</strong> Enabled <code>android:enableOnBackInvokedCallback="true"</code> in <code>AndroidManifest.xml</code>.</li>
    <li><strong>Permissions Separation:</strong> <code>NEARBY_WIFI_DEVICES</code> (API 33+) and <code>BLUETOOTH_SCAN</code>/<code>BLUETOOTH_CONNECT</code> (API 31+) are requested at runtime only when those features are invoked.</li>
  </ul>
</div>
</body>
</html>
"@

$outHtml = Join-Path $reportDir "index.html"
Set-Content -Path $outHtml -Value $html -Encoding UTF8
Write-Host "Compatibility report written to $outHtml"
Pop-Location
