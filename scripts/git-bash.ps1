# Runs one of the .sh scripts with the Bash that comes with Git for Windows, so there is only one version of each
# script to maintain. Plain "bash" is not used because on Windows it usually means WSL.
param([Parameter(Mandatory)][string]$Script, [string[]]$Arguments = @())
$git = Get-Command git -ErrorAction SilentlyContinue
if (-not $git) { Write-Error 'Git for Windows is not installed. See the README.'; exit 1 }
$root = Split-Path $git.Source
while ($root -and -not (Test-Path "$root\bin\bash.exe")) { $root = Split-Path $root }
if (-not $root) { Write-Error 'Could not find bash.exe next to Git.'; exit 1 }
& "$root\bin\bash.exe" "$PSScriptRoot/$Script" @Arguments
exit $LASTEXITCODE
