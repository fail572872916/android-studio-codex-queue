param(
    [string]$IdeHome = $env:ANDROID_STUDIO_HOME,
    [switch]$Headless
)
$ErrorActionPreference = 'Stop'
$python = Get-Command py, python3, python -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $python) { throw 'Python 3 is required. Install Python 3, then rerun build.ps1.' }
$buildArgs = @((Join-Path $PSScriptRoot 'build.py'))
if ($IdeHome) { $buildArgs += @('--ide-home', $IdeHome) }
if ($Headless) { $buildArgs += '--headless' }
if ($python.Name -eq 'py.exe' -or $python.Name -eq 'py') { $buildArgs = @('-3') + $buildArgs }
& $python.Source @buildArgs
if ($LASTEXITCODE -ne 0) { throw 'Plugin build failed; see output above.' }
