param(
    [Parameter(Mandatory = $true)][string]$Serial,
    [string]$AdbPath = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new()
$expectedTripText = 'Completado ' + [char]0x00B7 + ' MXN 84.00'

# Seed CleanNavigationTest's offered-amount fixture in the unoptimized app, then install
# the optimized release APK signed with that emulator's debug key. Never publish that copy.
function Invoke-Adb {
    param([string[]]$CommandArgs)
    # adb writes successful transfer progress to stderr; use its exit code for failures.
    $ErrorActionPreference = 'Continue'
    $output = & $AdbPath -s $Serial @CommandArgs 2>&1
    if ($LASTEXITCODE -ne 0) { throw "adb failed: $output" }
    return ($output -join "`n")
}
if ((Invoke-Adb @('shell', 'getprop', 'ro.kernel.qemu')).Trim() -ne '1') {
    throw 'Use an explicitly selected isolated emulator, never the driver phone.'
}
$packageInfo = Invoke-Adb @('shell', 'dumpsys', 'package', 'com.fadetechs.conviene')
if ($packageInfo -match '(?m)^\s*(?:pkgFlags|flags)=\[[^\r\n]*\bDEBUGGABLE\b') {
    throw 'Install the optimized, non-debuggable release APK first.'
}
function Read-Ui {
    $null = Invoke-Adb @('shell', 'uiautomator', 'dump', '--compressed', '/sdcard/conviene-release-ui.xml')
    return [xml](Invoke-Adb @('shell', 'cat', '/sdcard/conviene-release-ui.xml'))
}
function Find-Text {
    param([xml]$Ui, [string]$Text)
    return @($Ui.SelectNodes('//node') | Where-Object { $_.GetAttribute('text') -eq $Text }) | Select-Object -First 1
}
function Wait-Text {
    param([string]$Text)
    for ($attempt = 0; $attempt -lt 10; $attempt++) {
        $node = Find-Text (Read-Ui) $Text
        if ($null -ne $node) { return $node }
        Start-Sleep -Milliseconds 500
    }
    throw "Missing release UI text: $Text"
}
$null = Invoke-Adb @('shell', 'am', 'start', '-S', '-W', '-n', 'com.fadetechs.conviene/.MainActivity')
$null = Wait-Text 'Conviene'
$finances = Wait-Text 'Finanzas'
if ($finances.GetAttribute('bounds') -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') { throw 'Invalid navigation bounds' }
$x = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
$y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
$null = Invoke-Adb @('shell', 'input', 'tap', "$x", "$y")
$null = Wait-Text 'Utilidad estimada'
$size = Invoke-Adb @('shell', 'wm', 'size')
if ($size -notmatch '(\d+)x(\d+)') { throw 'Cannot read emulator size' }
$screenWidth = [int]$Matches[1]; $screenHeight = [int]$Matches[2]
$found = $false
for ($attempt = 0; $attempt -lt 6; $attempt++) {
    if ($null -ne (Find-Text (Read-Ui) $expectedTripText)) { $found = $true; break }
    $null = Invoke-Adb @('shell', 'input', 'swipe', "$([int]($screenWidth / 2))", "$([int]($screenHeight * .75))",
        "$([int]($screenWidth / 2))", "$([int]($screenHeight / 3))", '350')
}
if (!$found) { throw 'The ledger seeded by the unoptimized build was not restored.' }
$null = Invoke-Adb @('shell', 'screencap', '-p', '/sdcard/optimized-release-ledger.png')
$screenshot = Join-Path $PSScriptRoot '..\.bootstrap\android-regression\optimized-release-ledger.png'
$null = Invoke-Adb @('pull', '/sdcard/optimized-release-ledger.png', $screenshot)
Write-Output 'PASS: optimized release opens, is non-debuggable and preserves the previous ledger (MXN 84.00).'
