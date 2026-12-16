# Creates the local "GitLab" for the demo: a bare git remote with the sample service on main.
# Agents clone from and push to it exactly as they would with a real GitLab URL.
# Re-running it resets the remote (all feature branches are removed).
$ErrorActionPreference = 'Stop'
$home_ = Resolve-Path (Join-Path $PSScriptRoot '..')
$src = Join-Path $home_ 'samples\demo-orders-service'
$remote = Join-Path $home_ 'samples\remotes\demo-orders-service.git'
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("aidlc-init-" + [guid]::NewGuid().ToString('N').Substring(0, 8))

if (Test-Path $remote) { Remove-Item -Recurse -Force $remote }
New-Item -ItemType Directory -Force (Split-Path $remote) | Out-Null
# Plain init + symbolic-ref instead of --initial-branch, which needs git 2.28+.
git init --quiet --bare $remote
if ($LASTEXITCODE -ne 0) { throw 'git init failed' }
git --git-dir=$remote symbolic-ref HEAD refs/heads/main

git clone --quiet $remote (Join-Path $tmp 'repo')
$repo = Join-Path $tmp 'repo'
Get-ChildItem -Force $src | Where-Object { $_.Name -ne 'target' } | Copy-Item -Destination $repo -Recurse -Force
Push-Location $repo
try {
    git symbolic-ref HEAD refs/heads/main
    git add -A
    git -c user.name="AIDLC Demo" -c user.email="aidlc-demo@example.local" commit --quiet -m "Initial orders service"
    git push --quiet origin main
    if ($LASTEXITCODE -ne 0) { throw 'git push failed' }
} finally {
    Pop-Location
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
Write-Host "Sample remote ready: $remote (branch main)"
