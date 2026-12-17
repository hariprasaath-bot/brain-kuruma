# Creates the local "GitLab" for the demo: one bare git remote per sample project
# (samples/<name> -> samples/remotes/<name>.git), each with the project on main.
# Agents clone from and push to them exactly as they would with real GitLab URLs.
# Re-running it resets the remotes (all feature branches are removed).
$ErrorActionPreference = 'Stop'
$home_ = Resolve-Path (Join-Path $PSScriptRoot '..')
$samples = Join-Path $home_ 'samples'

$projects = Get-ChildItem -Directory $samples | Where-Object {
    $_.Name -ne 'remotes' -and ((Test-Path (Join-Path $_.FullName 'pom.xml')) -or (Test-Path (Join-Path $_.FullName 'package.json')))
}
foreach ($project in $projects) {
    $src = $project.FullName
    $remote = Join-Path $samples ('remotes\' + $project.Name + '.git')
    $tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("aidlc-init-" + [guid]::NewGuid().ToString('N').Substring(0, 8))

    if (Test-Path $remote) { Remove-Item -Recurse -Force $remote }
    New-Item -ItemType Directory -Force (Split-Path $remote) | Out-Null
    # Plain init + symbolic-ref instead of --initial-branch, which needs git 2.28+.
    git init --quiet --bare $remote
    if ($LASTEXITCODE -ne 0) { throw 'git init failed' }
    git --git-dir=$remote symbolic-ref HEAD refs/heads/main

    git clone --quiet $remote (Join-Path $tmp 'repo')
    $repo = Join-Path $tmp 'repo'
    Get-ChildItem -Force $src | Where-Object { $_.Name -notin @('target', 'node_modules') } | Copy-Item -Destination $repo -Recurse -Force
    Push-Location $repo
    try {
        git symbolic-ref HEAD refs/heads/main
        git add -A
        git -c user.name="AIDLC Demo" -c user.email="aidlc-demo@example.local" commit --quiet -m "Initial $($project.Name)"
        git push --quiet origin main
        if ($LASTEXITCODE -ne 0) { throw 'git push failed' }
    } finally {
        Pop-Location
        Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
    }
    Write-Host "Sample remote ready: $remote (branch main)"
}
