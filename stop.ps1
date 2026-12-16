<#
.SYNOPSIS
  Stops the AIDLC software factory POC started with .\start.ps1: the API on :8080, the UI on :4200
  and any UAT apps the deploy agent started (deployments\<KEY>\uat.pid).
#>
$ErrorActionPreference = 'Continue'
$root = $PSScriptRoot

function Stop-Port($port, $label) {
    $owners = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique
    if (-not $owners) { Write-Host "$label (:$port) is not running"; return }
    foreach ($id in $owners) {
        Stop-Process -Id $id -Force -ErrorAction SilentlyContinue
        Write-Host "Stopped $label (:$port, pid $id)"
    }
}

Stop-Port 8080 'Workflow Manager API'
Stop-Port 4200 'UI'

$deployments = Join-Path $root 'deployments'
if (Test-Path $deployments) {
    foreach ($pidFile in Get-ChildItem $deployments -Recurse -Filter uat.pid -File) {
        $uatId = [int](Get-Content $pidFile.FullName -Raw).Trim()
        $process = Get-Process -Id $uatId -ErrorAction SilentlyContinue
        if ($process -and $process.ProcessName -eq 'java') {
            Stop-Process -Id $uatId -Force
            Write-Host "Stopped UAT app for $($pidFile.Directory.Name) (pid $uatId)"
        }
    }
}
