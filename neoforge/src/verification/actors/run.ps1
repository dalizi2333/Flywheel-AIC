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
    [string] $ClientConfig,
    [string] $ServerConfig
)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Use a clean environment to avoid contacting a configured database'
}
$Sources = @($Sources | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$Mods = @($Mods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$ClientMods = @($ClientMods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
if (@(($Mods + $ClientMods) | ForEach-Object { Split-Path $_ -Leaf } | Group-Object | Where-Object Count -gt 1)) {
    throw 'Duplicate mod filename'
}
. "$PSScriptRoot/../s2c/prepare.ps1"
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
foreach ($role in 'Server','ViewerA') {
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
    if ($role -eq 'ViewerA' -and $Mode -eq 'host' -and $HostProperty) {
        $launch.args = @("-D$HostProperty=true") + $launch.args
    }
    $launch | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 "$dir/launch.json"
    $null = New-Item "$dir/config","$dir/mods" -ItemType Directory -Force
    Copy-Item -LiteralPath $Mods -Destination "$dir/mods"
    if ($role -eq 'ViewerA') {
        if ($ClientMods) { Copy-Item -LiteralPath $ClientMods -Destination "$dir/mods" }
        if ($ClientConfig) { Copy-Item -LiteralPath $ClientConfig -Destination "$dir/config" }
        'showLoadWarnings = false' | Set-Content -Encoding ascii "$dir/config/neoforge-client.toml"
        $cp = ($runtime + $Mods + $ClientMods) -join ';'
        @('-cp',('"' + $cp.Replace('\','/') + '"')) | Set-Content -Encoding utf8 "$base/compile.txt"
    } elseif ($ServerConfig) { Copy-Item -LiteralPath $ServerConfig -Destination "$dir/config" }
}
$files = @(Get-ChildItem -LiteralPath (@("$PSScriptRoot/java") + $Sources) -File -Filter '*.java' | ForEach-Object FullName)
& javac -proc:none -encoding UTF-8 "@$base/compile.txt" -d $classes @files
if ($LASTEXITCODE) { throw "Could not compile $testId" }
& jar --create --file "$base/$testId.jar" -C $classes .
if ($LASTEXITCODE) { throw "Could not package $testId" }
foreach ($role in 'Server','ViewerA') { Copy-Item -LiteralPath "$base/$testId.jar" -Destination "$base/$role/mods" }

$script:launched = @{}
function Wait-ActorMilestone([string] $Role, [string] $Pattern) {
    $end = (Get-Date).AddMinutes(4)
    do {
        foreach ($entry in $script:launched.GetEnumerator()) {
            $log = "$base/$($entry.Key)/$($entry.Key).log"
            $body = if (Test-Path $log) { Get-Content $log -Raw }
            if ($body -match 'ACTOR_FAIL|Encountered an unexpected exception|Failed to load mods') {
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
    Wait-ActorMilestone ViewerA 'ACTOR_CLIENT_PASS'
    Wait-ActorMilestone Server 'ACTOR_SERVER_PASS'
    foreach ($process in $script:launched.Values) {
        if (!$process.WaitForExit(60000) -or $process.ExitCode) { throw 'Scenario failed to shut down cleanly' }
    }
    foreach ($role in 'Server','ViewerA') {
        $lines = Get-Content "$base/$role/$role.log"
        if ($lines -match 'ACTOR_FAIL|Encountered an unexpected exception') { throw "See $role.log" }
        $lines | Where-Object { $_ -match 'ACTOR_|AIC_SCENE|DOKI_AIC|BLADE_|MAID_' }
    }
    Write-Host "ACTOR_RUN_PASS mode=$Mode test=$test"
} finally {
    foreach ($process in $script:launched.Values) {
        if (!$process.HasExited) { $process.Kill($true); $process.WaitForExit() }
        $process.Dispose()
    }
}
