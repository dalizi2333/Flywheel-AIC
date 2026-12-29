# Run each locked classpath serially in a fresh development profile. No mod or shader downloads here.
[CmdletBinding()]
param(
    [ValidateSet('Vanilla','Base','Shaders','Jei','Rei','Emi')]
    [string[]] $Clients = @('Vanilla','Base','Shaders','Jei','Rei','Emi'),
    [string] $Gradle = "$PSScriptRoot/../../../gradlew.bat",
    [string[]] $GradleArgs = @(),
    [string] $ShaderFixture = "$PSScriptRoot/../../run/shaders",
    [switch] $SkipAudits
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../../..").Path
$Gradle = (Resolve-Path -LiteralPath $Gradle).Path
$id = [guid]::NewGuid().ToString('N').Substring(0,12)
$base = "$root/neoforge/run/s3/$id"
$tasks = @()
if (!$SkipAudits) { $tasks += 'test','testCompat' }
foreach ($client in $Clients) {
    $name = if ($client -eq 'Base') { 'client' } else { 'client' + $client.Substring(0,1).ToUpperInvariant() + $client.Substring(1).ToLowerInvariant() }
    $tasks += $name
    $dir = "$base/$name"
    $null = New-Item -Path "$dir/config" -ItemType Directory
    @('onboardAccessibility:false','pauseOnLostFocus:false','renderDistance:5','simulationDistance:5',
        'enableVsync:false','maxFps:60','guiScale:2','tutorialStep:none','soundCategory_master:0.0',
        'bobView:false','showAutosaveIndicator:false','inactivityFpsLimit:"minimized"') |
        Set-Content -Encoding ascii "$dir/options.txt"
    'earlyWindowControl = false' | Set-Content -Encoding ascii "$dir/config/fml.toml"
    # Keep loader diagnostics in latest.log without blocking the unattended creative inventory check.
    'showLoadWarnings = false' | Set-Content -Encoding ascii "$dir/config/neoforge-client.toml"
    if ($client -eq 'Shaders') {
        $pack = 'ComplementaryUnbound_r5.8.1.zip'
        $jar = 'colorwheel-neoforge-1.3.2+mc26.1.2.jar'
        $null = New-Item -Path "$dir/mods","$dir/shaderpacks" -ItemType Directory
        Copy-Item -LiteralPath "$ShaderFixture/mods/$jar" -Destination "$dir/mods"
        Copy-Item -LiteralPath "$ShaderFixture/shaderpacks/$pack" -Destination "$dir/shaderpacks"
        Get-FileHash -LiteralPath "$dir/mods/$jar","$dir/shaderpacks/$pack" | ForEach-Object { Write-Host "S3_INPUT $($_.Hash) $($_.Path)" }
        'RP_MODE=3' | Set-Content -Encoding ascii "$dir/shaderpacks/$pack.txt"
        @('enableShaders=true',"shaderPack=$pack") | Set-Content -Encoding ascii "$dir/config/iris.properties"
    } else {
        'enableShaders=false' | Set-Content -Encoding ascii "$dir/config/iris.properties"
    }
}
$null = New-Item -Path $base -ItemType Directory -Force
Write-Host "S3 run: $base"
Push-Location $root
try {
    foreach ($name in $tasks) {
        $task = ':flywheel-neoforge:run' + $name.Substring(0,1).ToUpperInvariant() + $name.Substring(1)
        $log = "$base/$name.log"
        Write-Host "Running $task"
        & $Gradle @GradleArgs "-Ps3Check=$id" $task *> $log
        if ($LASTEXITCODE) {
            Get-Content -LiteralPath $log -Tail 36
            throw "$task failed"
        }
        $check = @(if ($name.StartsWith('test')) { 'Running mixin audit','Active backend: flywheel:','Stopping client' } else { "S3_CLIENT_PASS $name frames=40 reloaded=true" })
        if ($name -eq 'clientShaders') {
            $check += @('Bound Iris defaults before GL validation', 'GPU item probe composited hand OIT',
                'GPU item probe drew deferred Iris hand with labPBR in FIRST_PERSON_LEFT_HAND',
                'GPU item probe drew deferred Iris hand with labPBR in FIRST_PERSON_RIGHT_HAND')
        }
        foreach ($marker in $check) {
            if (!(Select-String -LiteralPath $log -SimpleMatch $marker -Quiet)) { throw "$task missing $marker" }
        }
        if (Select-String -LiteralPath $log -Pattern 'Active backend: flywheel:off|Resource reload failed|Mixin apply failed|GL_INVALID_|Failed to compile shader|Failed to load shaderpack' -Quiet) {
            throw "Inspect $log for renderer or audit errors"
        }
        Get-Content -LiteralPath $log | Select-String 'S3_(CLIENT_PASS|MOD|STAGE)|Running mixin audit|Active backend:'
    }
    Write-Host "S3_COMPAT_PASS tasks=$($tasks.Count)"
} finally { Pop-Location }
