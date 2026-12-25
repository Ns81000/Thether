# Destructive lifecycle test restricted to a blank GitHub-hosted Windows runner.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:ProgramFiles Tether
if ($env:GITHUB_ACTIONS -ne 'true' -or $env:RUNNER_ENVIRONMENT -ne 'github-hosted' -or
    (Test-Path $dir) -or (Get-Service TetherPC -ErrorAction SilentlyContinue)) {
  throw 'Requires a clean hosted runner'
}
$source = Get-Content -Raw setup.nsi
$nsis = 'C:\Program Files (x86)\NSIS\makensis.exe'
# Only the test copy skips modal prompts and replaces remote provisioning.
$fixture = '{"host":"","pc":"","relay":"","private":"","public":"","auth":"","until":0,"paused":true,"camera":false,"owner":"","account":"","selected":""}'
Set-Content -Encoding ascii fixture.json $fixture
function Invoke-Fixture([string]$setup) {
  $copy = $source.Replace('OutFile "Tether-Setup.exe"','OutFile "Lifecycle.exe"')
  $copy = $copy.Replace('ExecWait ''"$INSTDIR\Tether.exe" setup'' $0', $setup)
  if ($copy.Contains(' setup'' $0')) {throw 'Failed to isolate setup'}
  $copy = $copy -replace '(?m)^ MessageBox MB_ICONSTOP .*$', ' DetailPrint "Setup stopped"'
  $copy = $copy -replace '(?m)^ MessageBox MB_YESNO.*$', ' Goto +2'
  Set-Content -Encoding utf8 Lifecycle.nsi $copy
  & $nsis /V2 Lifecycle.nsi | Out-Host
  if ($LASTEXITCODE) {throw 'Harness build failed'}
  $exitCode=(Start-Process .\Lifecycle.exe -ArgumentList '/S' -PassThru -Wait).ExitCode
  Write-Host "Lifecycle exit $exitCode. Install directory present $(Test-Path $dir)"
  return $exitCode
}
if ((Invoke-Fixture 'StrCpy $0 1') -ne 18) {throw 'Did not reach simulated provisioning failure'}
if ((Get-Service TetherPC -ErrorAction SilentlyContinue) -or (Test-Path $dir)) {throw 'Rollback failed'}
$provision = 'SetOutPath "$INSTDIR\private"
File "/oname=owner.json" fixture.json
SetOutPath "$INSTDIR"' + "`n StrCpy `$0 0"
if ((Invoke-Fixture $provision) -ne 0) {throw 'Install failed'}
$journal = Join-Path $dir 'private\failed-login'
Set-Content -Path $journal -Value 'synthetic retired journal'
$original=(Get-FileHash "$dir\private\owner.json").Hash
if ((Invoke-Fixture 'StrCpy $0 1') -ne 0) {throw 'Upgrade ran provisioning'}
if (Test-Path $journal) {throw 'Retired local history survived upgrade'}
if ((Get-FileHash "$dir\private\owner.json").Hash -ne $original) {throw 'Lost configuration'}
if ((Get-Service TetherPC).Status -ne 'Running') {throw 'Service not running'}
if ($env:MEASURE_IDLE -eq '1') {
  Write-Host 'Idle sampling on a hosted server with synthetic disconnected configuration and session helper'
  $dummy = $fixture | ConvertFrom-Json
  $dummy.host = 'wss://unavailable.invalid'
  $dummy.paused = $false
  $dummy.auth = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
  $dummy.pc = $dummy.auth
  $dummy | ConvertTo-Json | Set-Content -Encoding ascii "$dir\private\owner.json"
  $session = Start-Process "$dir\Tether.exe" -ArgumentList session -PassThru
  try {
    Start-Sleep 5
    $measurements = @(../scripts/measure-pc.ps1)
    $samples = @($measurements | Where-Object { $_.PrivateWorkingSetBytes -gt 0 })
    if ($samples.Count -ne 11 -or $measurements[-1].Seconds -lt 600) {throw 'Incomplete idle sampling'}
    $memory = $samples | Measure-Object PrivateWorkingSetBytes -Minimum -Maximum
    $handles = $samples | Measure-Object Handles -Minimum -Maximum
    [ordered]@{
      seconds = $measurements[-1].Seconds
      cpu = $measurements[-1].MeanCpuPercentAllCores
      low = $memory.Minimum
      high = $memory.Maximum
      minHandles = $handles.Minimum
      maxHandles = $handles.Maximum
    } | ConvertTo-Json -Compress | Tee-Object -FilePath offline.json
  } finally {
    if (!$session.HasExited) { $session.Kill() }
  }
}
Start-Process "$dir\Uninstall.exe" -ArgumentList '/S' -Wait
Start-Sleep 3
if ((Get-Service TetherPC -ErrorAction SilentlyContinue) -or (Test-Path "$dir\private\owner.json")) {throw 'Uninstall failed'}
