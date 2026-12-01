# PreTradeRiskEngine — verification entry (portable; Windows)
# Pure: gradlew check. presentationLayer on → javadoc sync（demo-presentation-switch.md）

. "$PSScriptRoot\env.ps1"
Set-Location (Split-Path $PSScriptRoot -Parent)

$eosHooks = Join-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) 'EngineeringOS\eos-minimal\hooks'
if (-not (Test-Path -LiteralPath $eosHooks)) {
    $eosHooks = Join-Path (Split-Path $PSScriptRoot -Parent) '..\EngineeringOS\eos-minimal\hooks'
}

$demoPresentationOn = $false
$profileScript = Join-Path $eosHooks 'Get-EosDemoProfile.ps1'
if (Test-Path -LiteralPath $profileScript) {
    . $profileScript
    $eosProfile = Get-EosDemoProfile -ProjectRoot (Get-Location)
    $demoPresentationOn = Test-EosDemoPresentationEnabled -Profile $eosProfile
}

$gen = Join-Path $eosHooks 'generate-service-links.ps1'
if ($demoPresentationOn -and (Test-Path -LiteralPath $gen)) {
    & $gen -ProjectRoot (Get-Location) -Quiet
}

$gradlew = if (Test-Path '.\gradlew.bat') { '.\gradlew.bat' } elseif (Test-Path '.\gradlew') { '.\gradlew' } else { $null }
if (-not $gradlew) { Write-Error 'gradlew not found' }

& $gradlew check
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

if ($demoPresentationOn) {
    Write-Host 'aggregateJavadoc + syncDemoStaticToClasspath (demoPresentation=on)...' -ForegroundColor Cyan
    & $gradlew aggregateJavadoc syncDemoStaticToClasspath --no-daemon
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    $sync = Join-Path $eosHooks 'sync-demo-static-artifacts.ps1'
    if (Test-Path -LiteralPath $sync) {
        & $sync -ProjectRoot (Get-Location) -Quiet
    }
} else {
    Write-Host 'demoPresentation=off — skip javadoc/static sync' -ForegroundColor DarkYellow
}

Write-Host 'PreTradeRiskEngine check OK' -ForegroundColor Green
