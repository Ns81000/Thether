# Run locally on an isolated Windows PC with Tether idle and no active phone.
# Counters cover both the service and the owner-session helper(s).
$ErrorActionPreference='Stop'
$exe=Join-Path $env:ProgramFiles 'Tether\Tether.exe'
function Get-TetherSample {
  $p=@(Get-CimInstance Win32_Process -Filter "Name='Tether.exe'" | Where-Object ExecutablePath -eq $exe)
  if ($p.Count -lt 2) {throw 'Start service and owner session. Run elevated and close management.'}
  $ids=@($p.ProcessId | Sort-Object)
  $stats=@(Get-CimInstance Win32_PerfRawData_PerfProc_Process | Where-Object { $ids -contains $_.IDProcess })
  if ($stats.Count -ne $ids.Count) {throw 'Process counters incomplete'}
  [PSCustomObject]@{
    Ids=($ids -join ',')
    PrivateWorkingSetBytes=($stats | Measure-Object WorkingSetPrivate -Sum).Sum
    Handles=($p | Measure-Object HandleCount -Sum).Sum
    CpuTicks=($p | Measure-Object KernelModeTime -Sum).Sum + ($p | Measure-Object UserModeTime -Sum).Sum
  }
}
$timer=[Diagnostics.Stopwatch]::StartNew()
$first=Get-TetherSample
$first
1..10 | ForEach-Object {
  Start-Sleep 60
  $last=Get-TetherSample
  if ($first.Ids -ne $last.Ids) {throw 'Process set changed during sampling'}
  $last
  if ($_ -eq 10) {
    $seconds=$timer.Elapsed.TotalSeconds
    [PSCustomObject]@{Seconds=$seconds; MeanCpuPercentAllCores=100*($last.CpuTicks-$first.CpuTicks)/1e7/$seconds/[Environment]::ProcessorCount}
  }
}
