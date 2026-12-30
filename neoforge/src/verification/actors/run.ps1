#Requires -Version 7.4
# Run packaged mods and a separate, throwaway scenario mod on a fresh loopback server.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string[]] $Mods,
    [Parameter(Mandatory)][string[]] $Sources,
    [string[]] $ClientMods = @(),
    [string] $Gradle,
    [string[]] $GradleArgs = @(),
    [ValidateSet('baseline', 'flywheel', 'host')][string] $Mode = 'flywheel',
    [ValidatePattern('^[a-zA-Z0-9_.-]+$')][string] $HostProperty,
    [ValidateRange(640,3840)][int] $Width = 854,
    [ValidateRange(360,2160)][int] $Height = 480,
    [ValidatePattern('^[a-z]{2,3}_[a-z]{2,3}$')][string] $Language = 'en_us',
    [switch] $SecondViewer,
    [string] $ViewerAConfig,
    [string] $HandPack,
    [switch] $HandReverse,
    [switch] $HandLive,
    [switch] $HandAtlas,
    [string] $ShaderPack,
    [ValidatePattern('^[a-z0-9_.-]+:[a-z0-9_/.-]+$')][string] $ExpectedBackend = 'colorwheel:indirect',
    [string] $ClientConfig,
    [string] $ServerConfig
)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Use a clean environment to avoid contacting a configured database'
}
if (($HandReverse -or $HandLive -or $HandAtlas) -and !$HandPack) { throw 'Hand timing options require -HandPack' }
if ($HandAtlas -and $HandLive) { throw 'Choose either atlas or live frame timing' }
if ($HandPack) {
    $HandPack = (Resolve-Path -LiteralPath $HandPack).Path
    if ($ShaderPack -or $Mode -ne 'flywheel' -or $SecondViewer -or
        !(Select-String -LiteralPath "$HandPack/FWPROBE.txt" -SimpleMatch 'fwprobe:gear')) {
        throw 'Use the TaCZ gear pack with one viewer in flywheel mode without a shader pack'
    }
}
if ($ShaderPack) {
    if (!$ClientMods -or $Mode -eq 'baseline' -or $HostProperty) {
        throw 'Supply client shaders and a Flywheel-AIC host without a forced host property'
    }
    $ShaderPack = (Resolve-Path -LiteralPath $ShaderPack).Path
    if ([IO.Path]::GetExtension($ShaderPack) -ne '.zip') { throw 'Supply a shader ZIP' }
    $Sources += "$PSScriptRoot/shaders"
}
$Sources = @($Sources | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$Mods = @($Mods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$ClientMods = @($ClientMods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
if (@(($Mods + $ClientMods) | ForEach-Object { Split-Path $_ -Leaf } | Group-Object | Where-Object Count -gt 1)) {
    throw 'Duplicate mod filename'
}
. "$PSScriptRoot/../s2c/prepare.ps1"
$actorRoles = @('Server','ViewerA')
if ($SecondViewer) { $actorRoles += 'ViewerB' }
$testId = 'aic_actor_check'
$classes = "$base/probe"
$null = New-Item -Path "$classes/META-INF" -ItemType Directory
@"
modLoader="javafml"
loaderVersion="[4,)"
license="CC0-1.0"
[[mods]]
modId="$testId"
version="1.0.0"
"@ | Set-Content "$classes/META-INF/neoforge.mods.toml" -Encoding ascii
if ($HandAtlas) {
    @('[[mixins]]', 'config="actor.atlas.mixins.json"') | Add-Content "$classes/META-INF/neoforge.mods.toml" -Encoding ascii
    @{
        required = $true
        minVersion = '0.8'
        package = 'dev.engine_room.flywheel.actorcheck.mixin'
        compatibilityLevel = 'JAVA_25'
        client = @('GuiItemAtlasMixin')
        injectors = @{ defaultRequire = 1 }
    } | ConvertTo-Json | Set-Content "$classes/actor.atlas.mixins.json" -Encoding ascii
}
foreach ($role in $actorRoles) {
    $dir = "$base/$role"
    $launch = Get-Content "$dir/launch.json" -Raw | ConvertFrom-Json
    $entries = (Get-Content "$dir/classpath.txt")[1].Trim('"') -split ';'
    $runtime = @($entries | Where-Object {
        $_ -match '\.jar$' -and $_ -notmatch '/(flywheel[^/]*|postgresql|sqlite-jdbc|ysm|tacz)-[^/]+\.jar$'
    })
    if (!$runtime -or $runtime.Count -eq $entries.Count) { throw 'Unexpected development classpath' }
    @('-cp',('"' + ($runtime -join ';') + '"')) | Set-Content -Encoding utf8 "$dir/classpath.txt"
    $launch.args = @("-Dactor.mode=$Mode", "-Dactor.role=$role") +
        @($launch.args | Where-Object { $_ -notmatch '^-Dfml\.modFolders=' })
    if ($HandAtlas -and $role -ne 'Server') { $launch.args = @('-Dhand.atlas=true') + $launch.args }
    if ($HandLive -and $role -ne 'Server') { $launch.args = @('-Dhand.live=true') + $launch.args }
    if ($HandReverse -and $role -ne 'Server') { $launch.args = @('-Dhand.reverse=true') + $launch.args }
    if ($SecondViewer) { $launch.args = @('-Dactor.paired=true') + $launch.args }
    if ($role -ne 'Server' -and $Mode -eq 'host' -and $HostProperty) {
        $launch.args = @("-D$HostProperty=true") + $launch.args
    }
    if ($role -ne 'Server' -and $ShaderPack) {
        $launch.args = @("-Dactor.expectedBackend=$ExpectedBackend") + $launch.args
    }
    $launch | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$dir/launch.json"
    $null = New-Item "$dir/config","$dir/mods" -ItemType Directory -Force
    Copy-Item -LiteralPath $Mods -Destination "$dir/mods"
    if ($HandPack) {
        $null = New-Item -Path "$dir/tacz" -ItemType Directory -Force
        Copy-Item -LiteralPath $HandPack -Destination "$dir/tacz/fwprobe" -Recurse
    }
    if ($role -ne 'Server') {
        $options = @(Get-Content -LiteralPath "$dir/options.txt" | Where-Object { $_ -notmatch '^(lang|overrideWidth|overrideHeight):' })
        if ($HandLive) {
            $options = @($options | Where-Object { $_ -notmatch '^(maxFps|enableVsync):' }) + @('maxFps:260','enableVsync:false')
        }
        ($options + @("lang:$Language", "overrideWidth:$Width", "overrideHeight:$Height")) |
            Set-Content -LiteralPath "$dir/options.txt" -Encoding ascii
        if ($ClientMods) { Copy-Item -LiteralPath $ClientMods -Destination "$dir/mods" }
        if ($ClientConfig) { Copy-Item -LiteralPath $ClientConfig -Destination "$dir/config" }
        if ($role -eq 'ViewerA' -and $ViewerAConfig) {
            Copy-Item -LiteralPath $ViewerAConfig -Recurse -Destination "$dir/config"
        }
        if ($ShaderPack) {
            $null = New-Item -Path "$dir/shaderpacks" -ItemType Directory -Force
            Copy-Item -LiteralPath $ShaderPack -Destination "$dir/shaderpacks/actor.zip"
            @('enableShaders=true', 'shaderPack=actor.zip') | Set-Content -Encoding ascii "$dir/config/iris.properties"
        }
        'showLoadWarnings = false' | Set-Content -Encoding ascii "$dir/config/neoforge-client.toml"
        $cp = ($runtime + $Mods + $ClientMods) -join ';'
        @('-cp',('"' + $cp.Replace('\','/') + '"')) | Set-Content -Encoding utf8 "$base/compile.txt"
    } elseif ($ServerConfig) { Copy-Item -LiteralPath $ServerConfig -Destination "$dir/config" }
}
$files = @(Get-ChildItem -LiteralPath (@("$PSScriptRoot/java") + $Sources) -File -Filter '*.java' | ForEach-Object FullName)
if ($HandPack) {
    $timers = "$PSScriptRoot/../../protectedProbe/java/dev/engine_room/flywheel/protectedprobe"
    $files += @("$timers/DrawTiming.java", "$timers/PairedFrames.java")
}
& javac -proc:none -encoding UTF-8 "@$base/compile.txt" -d $classes @files
if ($LASTEXITCODE) { throw "Could not compile $testId" }
& jar --create --file "$base/$testId.jar" -C $classes .
if ($LASTEXITCODE) { throw "Could not package $testId" }
foreach ($role in $actorRoles) { Copy-Item -LiteralPath "$base/$testId.jar" -Destination "$base/$role/mods" }

$script:launched = @{}
function Wait-ActorMilestone([string] $Role, [string] $Pattern) {
    $end = (Get-Date).AddMinutes(4)
    do {
        foreach ($entry in $script:launched.GetEnumerator()) {
            $log = "$base/$($entry.Key)/$($entry.Key).log"
            $body = if (Test-Path $log) { Get-Content $log -Raw }
            if ($body -match 'ACTOR_FAIL|Encountered an unexpected exception|Failed to load mods|ModLoadingException: Loading errors|Game crashed! Crash report saved') {
                throw "See $log"
            }
            if ($entry.Key -eq $Role -and $body -match $Pattern) { return }
            if ($entry.Value.HasExited -and $body -notmatch 'ACTOR_(CLIENT|SERVER)_PASS') {
                throw "Early exit. See $log"
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $end)
    throw "Timed out waiting for $Role $Pattern"
}
try {
    $script:launched.Server = Start-ViewerProbeProcess Server -Isolate
    Wait-ActorMilestone Server 'Done \('
    $script:launched.ViewerA = Start-ViewerProbeProcess ViewerA -Isolate
    if ($SecondViewer) { $script:launched.ViewerB = Start-ViewerProbeProcess ViewerB -Isolate }
    Wait-ActorMilestone ViewerA 'ACTOR_CLIENT_PASS'
    if ($SecondViewer) { Wait-ActorMilestone ViewerB 'ACTOR_CLIENT_PASS' }
    Wait-ActorMilestone Server 'ACTOR_SERVER_PASS'
    foreach ($process in $script:launched.Values) {
        if (!$process.WaitForExit(60000) -or $process.ExitCode) { throw 'Scenario failed to shut down cleanly' }
    }
    foreach ($role in $actorRoles) {
        $lines = Get-Content "$base/$role/$role.log"
        if ($lines -match 'ACTOR_FAIL|Encountered an unexpected exception') { throw "See $role.log" }
        $lines | Where-Object { $_ -match 'ACTOR_|AIC_SCENE|DOKI_AIC|BLADE_|MAID_|HAND_TIMING_|HAND_FIXTURE_|HAND_ATLAS_|HAND_FRAME_PASS|SUBMISSION_PASS' }
    }
    Write-Host "ACTOR_RUN_PASS mode=$Mode test=$test"
} finally {
    foreach ($process in $script:launched.Values) {
        if (!$process.HasExited) { $process.Kill($true); $process.WaitForExit() }
        $process.Dispose()
    }
}
