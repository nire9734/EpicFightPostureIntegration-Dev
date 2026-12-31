[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $Mods,
    [string] $Gradle,
    [switch] $Online,
    [switch] $ProductionCandidate
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$project = Join-Path $repo 'forge-1.20.1'
$modsPath = (Resolve-Path -LiteralPath $Mods).Path
foreach ($jar in 'L_Enders_Cataclysm-3.31.jar', 'lionfishapi-3.0.jar', 'curios-forge-5.14.1+1.20.1.jar') {
    if (!(Test-Path -LiteralPath (Join-Path $modsPath $jar) -PathType Leaf)) {
        throw "Missing local dependency: $jar"
    }
}
if ($env:EFPI_JAVA17_HOME) { $env:JAVA_HOME = $env:EFPI_JAVA17_HOME }
if (!$Gradle) { $Gradle = Join-Path $project 'gradlew.bat' }
$launcher = (Resolve-Path -LiteralPath $Gradle).Path
$runId = 'forge-base-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff')
$run = (New-Item -ItemType Directory -Path (Join-Path $repo ".efpi-local/$runId")).FullName
$sha = git -C $repo rev-parse HEAD
if ($LASTEXITCODE -ne 0) { throw 'Cannot read code SHA' }
$dirty = git -C $repo status --porcelain
@{ head = $sha; dirty = [bool]$dirty; target = 'Forge 1.20.1'; observation = 'base-3.4.1' } |
    ConvertTo-Json | Set-Content -Encoding ascii (Join-Path $run 'run.json')
Write-Host "Local observation: $run"

$gradleArgs = @('--daemon', '--max-workers=2', '--project-cache-dir', (Join-Path $run 'gradle'),
    '-I', (Join-Path $PSScriptRoot 'forge.init.gradle'), "-PefpiBaseRun=$run", "-PefpiBaseMods=$modsPath")
if ($ProductionCandidate) { $gradleArgs += '-PefpiProductionCandidate=true' }
$gradleArgs += 'runClient'
if (!$Online) { $gradleArgs = @('--offline') + $gradleArgs }
Push-Location $project
try {
    & $launcher @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Forge observation exited with $LASTEXITCODE" }
} finally {
    Pop-Location
}
if (!(Test-Path -LiteralPath (Join-Path $run 'capture/inventory.json') -PathType Leaf)) {
    throw 'Forge exited without completing the BASE capture.'
}
