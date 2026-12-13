param(
    [string]$ProjectRoot = (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)),
    [string]$BuildStatus = "UNKNOWN",
    [string]$UnitStatus = "UNKNOWN",
    [string]$InstrStatus = "BLOCKED",
    [string]$DeviceModel = "None",
    [string]$AndroidVersion = "N/A",
    [string]$DurationSec = "0"
)

$reportDir = Join-Path $ProjectRoot "reports\automation"
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null

$unitXmls = Get-ChildItem -Path $ProjectRoot -Recurse -Filter "TEST-*.xml" -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match "\\test-results\\testDebugUnitTest\\" }
$instrXmls = Get-ChildItem -Path $ProjectRoot -Recurse -Filter "TEST-*.xml" -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match "\\androidTest-results\\connected\\" }

function Parse-TestXmls($files) {
    $total = 0; $failed = 0; $skipped = 0; $time = 0.0; $cases = @()
    foreach ($f in $files) {
        try {
            [xml]$doc = Get-Content $f.FullName -Raw
            foreach ($suite in @($doc.testsuite)) {
                if ($null -eq $suite) { continue }
                $total += [int]$suite.tests
                $failed += ([int]$suite.failures + [int]$suite.errors)
                $skipped += [int]$suite.skipped
                $time += [double]$suite.time
                foreach ($tc in @($suite.testcase)) {
                    if ($null -eq $tc) { continue }
                    $status = "PASS"
                    $errMsg = ""
                    if ($tc.failure) { $status = "FAIL"; $errMsg = ($tc.failure.message | Out-String).Trim() }
                    elseif ($tc.error) { $status = "FAIL"; $errMsg = ($tc.error.message | Out-String).Trim() }
                    elseif ($tc.skipped) { $status = "SKIPPED" }
                    $cases += [PSCustomObject]@{
                        Suite = $tc.classname
                        Name = $tc.name
                        Status = $status
                        Time = $tc.time
                        Error = $errMsg
                    }
                }
            }
        } catch {}
    }
    return @{ Total = $total; Failed = $failed; Skipped = $skipped; Passed = ($total - $failed - $skipped); Time = [math]::Round($time, 2); Cases = $cases }
}

$unit = Parse-TestXmls $unitXmls
$instr = Parse-TestXmls $instrXmls

$grandTotal = $unit.Total + $instr.Total
$grandPassed = $unit.Passed + $instr.Passed
$grandFailed = $unit.Failed + $instr.Failed
$grandSkipped = $unit.Skipped + $instr.Skipped
$passPct = if ($grandTotal -gt 0) { [math]::Round(($grandPassed / $grandTotal) * 100, 1) } else { 0 }
$timestamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"

$caseRows = ""
foreach ($c in ($unit.Cases + $instr.Cases)) {
    $badgeClass = switch ($c.Status) { "PASS" { "pass" } "FAIL" { "fail" } default { "skip" } }
    $safeErr = [System.Net.WebUtility]::HtmlEncode($c.Error)
    $safeSuite = [System.Net.WebUtility]::HtmlEncode($c.Suite)
    $safeName = [System.Net.WebUtility]::HtmlEncode($c.Name)
    $caseRows += "<tr><td>$safeSuite</td><td>$safeName</td><td><span class='badge $badgeClass'>$($c.Status)</span></td><td>$($c.Time)s</td><td>$safeErr</td></tr>`n"
}

$logFile = Join-Path $reportDir "automation-log.txt"
$crashSummary = "No logcat captured."
if (Test-Path $logFile) {
    $hits = Select-String -Path $logFile -Pattern "FATAL EXCEPTION|AndroidRuntime|ANR in" -ErrorAction SilentlyContinue
    if ($hits) { $crashSummary = ($hits | ForEach-Object { $_.Line }) -join "`n" }
    else { $crashSummary = "0 FATAL EXCEPTION / AndroidRuntime / ANR events detected in logcat." }
}
$safeCrash = [System.Net.WebUtility]::HtmlEncode($crashSummary)

$html = @"
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>My Remote — Android Automation Test Report</title>
<style>
  body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #0f172a; color: #e2e8f0; margin: 0; padding: 24px; }
  .container { max-width: 1120px; margin: 0 auto; }
  h1 { color: #38bdf8; margin-bottom: 4px; }
  .sub { color: #94a3b8; margin-bottom: 24px; font-size: 14px; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; margin-bottom: 24px; }
  .card { background: #1e293b; border: 1px solid #334155; border-radius: 10px; padding: 14px; }
  .label { font-size: 12px; color: #94a3b8; text-transform: uppercase; }
  .val { font-size: 22px; font-weight: 700; margin-top: 4px; }
  .pass { color: #4ade80; } .fail { color: #f87171; } .warn { color: #fbbf24; }
  table { width: 100%; border-collapse: collapse; background: #1e293b; border-radius: 10px; overflow: hidden; margin-bottom: 24px; }
  th, td { padding: 10px 12px; border-bottom: 1px solid #334155; text-align: left; font-size: 13px; }
  th { background: #0b1324; color: #94a3b8; font-weight: 600; }
  .badge { padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; }
  .badge.pass { background: rgba(74,222,128,0.15); color: #4ade80; }
  .badge.fail { background: rgba(248,113,113,0.15); color: #f87171; }
  .badge.skip { background: rgba(251,191,36,0.15); color: #fbbf24; }
  pre { background: #0b1324; border: 1px solid #334155; border-radius: 8px; padding: 12px; overflow-x: auto; font-size: 12px; }
</style>
</head>
<body>
<div class="container">
  <h1>My Remote — Android Automation Report</h1>
  <div class="sub">Package: <code>com.universalremote.app</code> • Variant: <code>debug</code> • Generated: $timestamp • Duration: ${DurationSec}s</div>

  <div class="grid">
    <div class="card"><div class="label">Debug Build</div><div class="val">$BuildStatus</div></div>
    <div class="card"><div class="label">Unit Tests</div><div class="val">$UnitStatus ($($unit.Passed)/$($unit.Total))</div></div>
    <div class="card"><div class="label">UI / Instrumentation</div><div class="val">$InstrStatus ($($instr.Passed)/$($instr.Total))</div></div>
    <div class="card"><div class="label">Pass Rate</div><div class="val pass">${passPct}%</div></div>
    <div class="card"><div class="label">Device</div><div class="val" style="font-size:15px">$DeviceModel (Android $AndroidVersion)</div></div>
  </div>

  <h2>Test Cases ($grandTotal total • $grandPassed passed • $grandFailed failed • $grandSkipped skipped)</h2>
  <table>
    <thead><tr><th>Suite</th><th>Test</th><th>Status</th><th>Time</th><th>Error</th></tr></thead>
    <tbody>
      $caseRows
    </tbody>
  </table>

  <h2>Logcat Crash &amp; ANR Scan</h2>
  <pre>$safeCrash</pre>
</div>
</body>
</html>
"@

$outPath = Join-Path $reportDir "index.html"
Set-Content -Path $outPath -Value $html -Encoding UTF8
Write-Host "HTML report generated at $outPath"
