#Requires -Version 7.4
# Run packaged mods and a separate, throwaway scenario mod on a fresh loopback server.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string[]] $Mods,
    [string[]] $Sources = @(),
    [string[]] $ClientMods = @(),
    [string] $Gradle,
    [string[]] $GradleArgs = @(),
    [ValidateSet('baseline', 'flywheel', 'host')][string] $Mode = 'flywheel',
    [ValidatePattern('^[a-zA-Z0-9_.-]+$')][string] $HostProperty,
    [ValidateRange(640,3840)][int] $Width = 854,
    [ValidateRange(360,2160)][int] $Height = 480,
    [ValidatePattern('^[a-z]{2,3}_[a-z]{2,3}$')][string] $Language = 'en_us',
    [switch] $SecondViewer,
    [switch] $WorldActors,
    # Optionally require a specific texture namespace for each equipment or body layer.
    [ValidatePattern('^[a-z0-9_.-]+:[a-z0-9_./-]+(@[a-z0-9_.-]+)?$')][string[]] $CheckWorld = @(),
    [switch] $ActorPalette,
    [switch] $ActorSolve,
    [switch] $ActorAuto,
    [switch] $ActorStudy,
    [switch] $WorldTiming,
    [switch] $SeparateLayers,
    [switch] $StudyFrozen,
    [switch] $ProtectedActors,
    [switch] $SessionIndirect,
    [switch] $SessionSolve,
    [switch] $SessionRig,
    [switch] $SessionCrowd,
    [switch] $SessionJoints,
    [switch] $LabMaterials,
    [switch] $RigReference,
    [switch] $SessionPbr,
    [string] $PgBin,
    [switch] $ExactReturn,
    [switch] $LegacyActors,
    [switch] $YsmMaid,
    [ValidateRange(512,16384)][int] $ViewerAHeapMiB = 1450,
    [string] $ViewerAConfig,
    [string] $HandPack,
    [switch] $HandReverse,
    [switch] $HandLive,
    [switch] $HandAtlas,
    [string] $ShaderPack,
    [string[]] $PackOptions = @(),
    [string] $LocalAvatar,
    [ValidatePattern('^[a-z0-9_.-]+:[a-z0-9_/.-]+$')][string] $ExpectedBackend = 'colorwheel:indirect',
    [string] $ClientConfig,
    [string] $ServerConfig
)
$ErrorActionPreference = 'Stop'
if ($StudyFrozen) { $ActorStudy = $true }
if ($LabMaterials -and (!$ProtectedActors -or $LegacyActors)) {
    throw 'Use -LabMaterials with the protected FWS2 fixtures'
}
if ($SeparateLayers -and !$ActorStudy) { throw 'Use -SeparateLayers for an actor study' }
if ($ActorAuto) {
    if (!$ShaderPack -or $ActorSolve -or $StudyFrozen -or $SeparateLayers) { throw 'Use -ActorAuto for shader verification without any overrides' }
    $ActorPalette = $true
}
if ($ActorStudy -or $ActorSolve) { $ActorPalette = $true }
if ($ActorPalette) { $WorldActors = $true }
if ($SessionPbr) {
    if (!$ShaderPack -or $LegacyActors -or $ExpectedBackend -ne 'colorwheel:indirect' -or $PackOptions) {
        throw 'Use -SessionPbr with Photon v1.4, Colorwheel, FWS2 and no custom pack options'
    }
    $PackOptions = @('NORMAL_MAPPING=true','SPECULAR_MAPPING=true','TEXTURE_FORMAT=TEXTURE_FORMAT_LAB',
        'HARDCODED_SSS=false','SSS_INTENSITY=1.00','ENTITY_SHADOWS=true')
    $Sources += "$PSScriptRoot/session-pbr"
    $SessionIndirect = $true
}
if ($RigReference) {
    $SessionRig = $true
    $Sources += @("$PSScriptRoot/indirect/SolveProbe.java", "$PSScriptRoot/indirect/SolveProbeMixin.java")
}
if ($SessionJoints) {
    if ($LegacyActors) { throw 'Session joints need the lab FWS2 fixture' }
    if (!$SessionRig) { $SessionCrowd = $true }
}
if ($SessionCrowd) {
    if (!$ShaderPack -or $SessionRig -or $ExpectedBackend -ne 'colorwheel:indirect') {
        throw 'Use -SessionCrowd with Colorwheel and without a forced hierarchy'
    }
    $SessionSolve = $true
}
if ($SessionRig) { $SessionSolve = $true }
if ($SessionSolve) { $SessionIndirect = $true }
if ($SessionIndirect -and !$ProtectedActors) { throw 'Use -SessionIndirect with the private two-viewer scene' }
if ($SessionIndirect -and $Mode -ne 'flywheel') { throw 'Session indirect verification needs the Flywheel world path' }
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Use a clean environment to avoid contacting a configured database'
}
if (($HandReverse -or $HandLive -or $HandAtlas) -and !$HandPack) { throw 'Hand timing options require -HandPack' }
if ($HandAtlas -and $HandLive) { throw 'Choose either atlas or live frame timing' }
if ($PackOptions -and !$ShaderPack) { throw 'Pack options require a shader ZIP' }
if ($LocalAvatar) {
    if ($ProtectedActors -or $SecondViewer -or $HandPack) { throw 'Use a separate local lighting run' }
    $LocalAvatar = (Resolve-Path -LiteralPath $LocalAvatar).Path
    if (!(Test-Path -LiteralPath "$LocalAvatar/ysm.json")) { throw 'Specify a local plaintext avatar' }
    $Sources += "$PSScriptRoot/lighting"
}
if (!$Sources -and !$ProtectedActors) { throw 'Supply scenario sources or select -ProtectedActors' }
if (($ExactReturn -or $LegacyActors -or $YsmMaid) -and !$ProtectedActors) { throw 'These options require the protected actor tracking test' }
if ($PgBin) {
    if (!$ProtectedActors -or $ServerConfig) { throw 'Use -PgBin only for the isolated protected actors scene' }
    $PgBin = (Resolve-Path -LiteralPath $PgBin).Path
}
if ($ProtectedActors) {
    if (!$SecondViewer -or $HandPack -or $HostProperty) { throw 'Use two viewers with the actor hosts' }
    $Sources += "$PSScriptRoot/skins"
}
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
if ($LocalAvatar -and $ShaderPack -and $Mode -eq 'flywheel' -and $ExpectedBackend -eq 'colorwheel:indirect' -and !$CheckWorld) {
    $CheckWorld = @('minecraft:player')
}
if ($CheckWorld) {
    if ($WorldActors -or $Mode -ne 'flywheel' -or !$ShaderPack -or $ExpectedBackend -ne 'colorwheel:indirect') {
        throw 'Use -CheckWorld with the automatic Colorwheel path, a shader pack and no forced backend'
    }
    $Sources += "$PSScriptRoot/world"
}
if ($WorldTiming) {
    if ($Mode -ne 'flywheel' -or $HostProperty -or $SecondViewer -or !$ShaderPack -or
            $ExpectedBackend -ne 'colorwheel:indirect' -or $CheckWorld -or $WorldActors -or $ActorAuto) {
        throw 'Use -WorldTiming for a single Colorwheel viewer with a timing scene, without draw queries or overrides'
    }
    $Sources += "$PSScriptRoot/study"
}
if ($WorldActors) {
    if ($Mode -ne 'flywheel' -or $HostProperty -or $SecondViewer) { throw 'Use one isolated indirect scene' }
    $Sources += $(if ($ActorStudy) { "$PSScriptRoot/study" } else { "$PSScriptRoot/indirect" })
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
if ($LocalAvatar) {
    @('[[mixins]]', 'config="actor.lighting.mixins.json"') | Add-Content "$classes/META-INF/neoforge.mods.toml" -Encoding ascii
    @{
        required = $true
        minVersion = '0.8'
        package = 'dev.engine_room.flywheel.actorcheck.mixin'
        compatibilityLevel = 'JAVA_25'
        client = @('ShaderDrawMixin', 'FixedViewMixin')
        injectors = @{ defaultRequire = 1 }
    } | ConvertTo-Json | Set-Content "$classes/actor.lighting.mixins.json" -Encoding ascii
}
if ($WorldActors -or $CheckWorld -or $WorldTiming) {
    @('[[mixins]]', 'config="actor.indirect.mixins.json"') | Add-Content "$classes/META-INF/neoforge.mods.toml" -Encoding ascii
    @{
        required = $true
        minVersion = '0.8'
        package = 'dev.engine_room.flywheel.actorcheck.mixin'
        compatibilityLevel = 'JAVA_25'
        client = @(if ($CheckWorld) {
            @('WorldHostMixin','WorldCommandMixin')
        } elseif ($WorldTiming) {
            @('StudyWorldMixin','StudyCommandsMixin','StudyEngineMixin','StudyEntityMixin',
              'StudyFeaturesMixin','StudyGeometryMixin','StudyPaletteMixin','StudySkinMixin','StudySkinMeshMixin')
        } elseif ($ActorStudy) {
            $studyMixins = @('StudyWorldMixin','StudyPaletteMixin','StudyDirectMixin','StudyCommandsMixin',
              'StudyEngineMixin','StudyEntityMixin','StudyFeaturesMixin','StudyGeometryMixin','StudySolverMixin')
            if ($StudyFrozen -and $ActorSolve -and $ShaderPack) { $studyMixins += 'DokiStudyCapture' }
            $studyMixins
        } elseif ($ActorSolve) { @('IndirectDrawMixin','ActorPhaseMixin','SolveProbeMixin') }
          else { @('IndirectDrawMixin','ActorPhaseMixin') })
        injectors = @{ defaultRequire = 1 }
    } | ConvertTo-Json | Set-Content "$classes/actor.indirect.mixins.json" -Encoding ascii
}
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
if ($ProtectedActors) {
    $installedInputs = @{}
    foreach ($file in ($Mods + $ClientMods)) {
        $installedInputs[(Split-Path $file -Leaf)] = (Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash
    }
    $null = New-Item "$base/protected-actors" -ItemType File
    $formatArgs = @()
    if ($LegacyActors) { $formatArgs += '--legacy' }
    # Use the same three-band bell and opaque jade scabbard in every solver A/B run.
    if ($SessionJoints) { $formatArgs += '--lab-joints' }
    elseif (($SessionPbr -or $SessionSolve -or $LabMaterials) -and !$LegacyActors) { $formatArgs += '--lab-steps' }
    & node "$PSScriptRoot/../../../../tools/skin-service/make-actors.mjs" "$base/Server/test-input" @formatArgs
    if ($LASTEXITCODE) { throw 'Cannot generate server-only actor fixtures' }
    @('[[mixins]]', 'config="actor.traffic.mixins.json"') | Add-Content "$classes/META-INF/neoforge.mods.toml" -Encoding ascii
    @{
        required = $true
        minVersion = '0.8'
        package = 'dev.engine_room.flywheel.actorcheck.mixin'
        compatibilityLevel = 'JAVA_25'
        client = @(
            'SkinTrafficMixin'
            if ($CheckWorld -and $SessionIndirect) { 'StandGlowMixin' }
            if ($SessionSolve) { 'MixedPaletteMixin'; 'SessionRigMixin' }
            if ($RigReference) { 'SolveProbeMixin' }
            if ($SessionPbr) { 'SessionDrawMixin' }
        )
        injectors = @{ defaultRequire = 1 }
    } | ConvertTo-Json | Set-Content "$classes/actor.traffic.mixins.json" -Encoding ascii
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
    if ($LegacyActors) { $launch.args = @('-Dactor.legacy=true') + $launch.args }
    if ($YsmMaid) { $launch.args = @('-Dactor.ysmMaid=true') + $launch.args }
    if ($ExactReturn) { $launch.args = @('-Dactor.exactReturn=true') + $launch.args }
    if ($CheckWorld) { $launch.args = @('-Dactor.checkWorld=true') + $launch.args }
    if ($WorldTiming) { $launch.args = @('-Dactor.timing=true') + $launch.args }
    if ($WorldActors -and $role -ne 'Server') {
        $launch.args = @('-Ddoki.verifyIndirect=true') + $launch.args
        if (!$ActorAuto) {
            $launch.args = @('-Dflywheel.actor.indirect=true', "-Dflywheel.actor.palette=$([bool]$ActorPalette)",
                "-Dflywheel.actor.compute=$([bool]$ActorSolve)") + $launch.args
        }
        if ($StudyFrozen) { $launch.args = @('-Dactor.study.frozen=true') + $launch.args }
        if ($ActorAuto -and $ActorStudy) { $launch.args = @('-Dactor.study.adaptive=true') + $launch.args }
        if ($SeparateLayers) { $launch.args = @('-Ddokimobs.aic.shareLayers=false') + $launch.args }
        if ($ActorSolve -and (!$ActorStudy -or $StudyFrozen)) {
            $launch.args = @('-Ddoki.verifyHierarchy=true') + $launch.args
        }
    }
    if ($SessionSolve) { $launch.args = @('-Dactor.sessionSolve=true') + $launch.args }
    if ($SessionCrowd) { $launch.args = @('-Dactor.sessionCrowd=true') + $launch.args }
    if ($SessionJoints) { $launch.args = @('-Dactor.sessionJoints=true') + $launch.args }
    if ($ProtectedActors -and $role -ne 'Server') {
        if ($SessionSolve -and !$SessionCrowd) {
            $launch.args = @("-Ddoki.verifyHierarchy=$([bool]$RigReference)", "-Dactor.sessionRig=$([bool]$SessionRig)",
                "-Ddokimobs.aic.skinCompute=$([bool]$SessionRig)") + $launch.args
        }
        if ($SessionPbr) { $launch.args = @('-Dactor.sessionPbr=true') + $launch.args }
        if ($SessionIndirect) {
            $launch.args = @('-Dactor.sessionIndirect=true') + $launch.args
            if (!$SessionCrowd) { $launch.args = @("-Dflywheel.actor.compute=$([bool]$SessionSolve)") + $launch.args }
            if (!$ShaderPack) { $launch.args = @('-Dflywheel.actor.indirect=true') + $launch.args }
        } elseif ($ShaderPack -and $ExpectedBackend -ne 'flywheel:off') {
            # Keep the opt-out comparison separate from the automatic missing-Colorwheel fallback.
            $launch.args = @('-Dflywheel.actor.indirect=false') + $launch.args
        }
        Copy-Item -LiteralPath "$PSScriptRoot/../protected/writes.jfc" -Destination $dir
    }
    if ($HandAtlas -and $role -ne 'Server') { $launch.args = @('-Dhand.atlas=true') + $launch.args }
    if ($HandLive -and $role -ne 'Server') { $launch.args = @('-Dhand.live=true') + $launch.args }
    if ($HandReverse -and $role -ne 'Server') { $launch.args = @('-Dhand.reverse=true') + $launch.args }
    if ($SecondViewer) { $launch.args = @('-Dactor.paired=true') + $launch.args }
    if ($role -ne 'Server' -and $Mode -eq 'host' -and $HostProperty) {
        $launch.args = @("-D$HostProperty=true") + $launch.args
    }
    if ($role -ne 'Server' -and $ShaderPack) {
        # Without Colorwheel, verify automatic fallback rather than forcing it.
        if ($Mode -eq 'host' -and $ExpectedBackend -ne 'flywheel:off') {
            $launch.args = @('-Dflywheel.actor.indirect=false') + $launch.args
        }
        $launch.args = @("-Dactor.expectedBackend=$ExpectedBackend") + $launch.args
        if ($LocalAvatar -and ('RP_MODE=3' -in $PackOptions -or
                ('NORMAL_MAPPING=true' -in $PackOptions -and 'SPECULAR_MAPPING=true' -in $PackOptions))) {
            $launch.args = @('-Dactor.expectMaps=true') + $launch.args
        }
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
        if ($HandLive -or $ActorStudy -or $WorldTiming) {
            $options = @($options | Where-Object { $_ -notmatch '^(maxFps|enableVsync):' }) + @('maxFps:260','enableVsync:false')
        }
        ($options + @("lang:$Language", "overrideWidth:$Width", "overrideHeight:$Height")) |
            Set-Content -LiteralPath "$dir/options.txt" -Encoding ascii
        if ($ClientMods) { Copy-Item -LiteralPath $ClientMods -Destination "$dir/mods" }
        if ($ClientConfig) { Copy-Item -LiteralPath $ClientConfig -Destination "$dir/config" }
        if ($role -eq 'ViewerA' -and $ViewerAConfig) {
            Copy-Item -LiteralPath $ViewerAConfig -Recurse -Destination "$dir/config"
        }
        if ($LocalAvatar) {
            $null = New-Item "$dir/config/yes_steve_model/custom" -ItemType Directory -Force
            Copy-Item -LiteralPath $LocalAvatar -Destination "$dir/config/yes_steve_model/custom/light_probe" -Recurse
        }
        if ($ShaderPack) {
            $null = New-Item -Path "$dir/shaderpacks" -ItemType Directory -Force
            Copy-Item -LiteralPath $ShaderPack -Destination "$dir/shaderpacks/actor.zip"
            if ($PackOptions) { $PackOptions | Set-Content -Encoding ascii "$dir/shaderpacks/actor.zip.txt" }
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
            if ($body -match 'ACTOR_FAIL|Couldn''t connect to server|java\.lang\.OutOfMemoryError|Encountered an unexpected exception|Failed to load mods|ModLoadingException: Loading errors|Game crashed! Crash report saved') {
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
$serverEnv = @{}
$pgData = $null
try {
    if ($PgBin) {
        # Disposable local writer for the same scenario as SQLite. No inherited settings or client credentials.
        $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
        try {
            $listener.Start()
            $dbPort = $listener.LocalEndpoint.Port
        } finally { $listener.Stop() }
        if ($dbPort -eq $port) { throw 'Game and database port collision' }
        $serverEnv = @{
            FW_PG_HOST = '127.0.0.1'; FW_PG_PORT = "$dbPort"; FW_PG_DATABASE = 'postgres'
            FW_PG_USER = 'actor_probe'; FW_PG_PASSWORD = [guid]::NewGuid().ToString('N'); FW_PG_INIT = 'true'
        }
        $pgData = "$base/Server/actor-pg"
        $pw = "$base/Server/pg-$([guid]::NewGuid().ToString('N')).tmp"
        try {
            Set-Content -LiteralPath $pw -Value $serverEnv.FW_PG_PASSWORD -Encoding ascii
            & "$PgBin/initdb.exe" -D $pgData -U actor_probe --no-locale --no-sync -E UTF8 --auth=scram-sha-256 "--pwfile=$pw"
            if ($LASTEXITCODE) { throw 'Cannot initialize disposable database' }
        } finally { Remove-Item -LiteralPath $pw -ErrorAction SilentlyContinue }
        $ctl = Start-Process -FilePath "$PgBin/pg_ctl.exe" -WindowStyle Hidden -PassThru `
            -ArgumentList @('-D',"`"$pgData`"",'-l',"`"$base/Server/postgres.log`"",'-o',"`"-h 127.0.0.1 -p $dbPort`"",'-w','start') `
            -RedirectStandardOutput "$base/Server/pg-start.log" -RedirectStandardError "$base/Server/pg-start.err"
        if (!$ctl.WaitForExit(75000) -or $ctl.ExitCode) { throw 'Cannot start disposable database' }
    }
    $script:launched.Server = Start-ViewerProbeProcess Server -Isolate -Variables $serverEnv
    Wait-ActorMilestone Server 'Done \('
    if ($ProtectedActors) {
        $database = if ($PgBin) { 'POSTGRESQL' } else { 'SQLITE' }
        Wait-ActorMilestone Server "Flywheel-AIC asset service started \($database,"
        Write-Host "ACTOR_DATABASE $database"
    }
    $script:launched.ViewerA = Start-ViewerProbeProcess ViewerA -Isolate -HeapMiB $ViewerAHeapMiB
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
        $lines | Where-Object { $_ -match 'ACTOR_|AIC_SCENE|DOKI_AIC|DOKI_WORLD|BLADE_|MAID_|HAND_TIMING_|HAND_FIXTURE_|HAND_ATLAS_|HAND_FRAME_PASS|SUBMISSION_PASS' }
        if ($CheckWorld -and $role -eq 'ViewerA') {
            foreach ($target in $CheckWorld) {
                $entity, $namespace = $target -split '@', 2
                if ($ProtectedActors -and !$namespace) { $namespace = 'flywheel' }
                foreach ($shadow in 'false','true') {
                    $prefix = 'ACTOR_WORLD backend=colorwheel:indirect entity=' + [regex]::Escape($entity) + " shadow=$shadow "
                    $match = $prefix + $(if ($namespace) { 'texture=' + [regex]::Escape($namespace) + ' ' } else { '' }) + '.*samples=[1-9]'
                    if (!($lines -match $match)) { throw "No visible Colorwheel commands for $target shadow=$shadow" }
                    if ($YsmMaid -and $entity -eq 'touhou_little_maid:maid' -and
                            !($lines -match ($prefix + 'texture=ysm_aic .*samples=[1-9]'))) {
                        throw "No visible local YSM maid before the session override, shadow=$shadow"
                    }
                }
            }
        } elseif ($WorldTiming -and $role -eq 'ViewerA') {
            foreach ($route in 'direct','world') {
                if (@($lines -match "ACTOR_STUDY .* mode=$route n=160 ").Count -ne 4) { throw "Missing $route timings" }
            }
            if (!($lines -match 'ACTOR_TIMING_PASS')) { throw 'World comparison did not finish' }
        } elseif ($ActorStudy -and $role -eq 'ViewerA') {
            $blocks = if ($ActorAuto) { 6 } elseif ($ActorSolve) { 16 } else { 12 }
            if ($ActorAuto -and !($lines -match 'ACTOR_PACK_RETURN_PASS')) { throw 'Missing shader toggle check' }
            if (!($lines -match 'ACTOR_STUDY_PASS') -or @($lines -match 'ACTOR_STUDY actors=').Count -ne $blocks) { throw 'Incomplete study' }
        } elseif ($WorldActors -and $role -eq 'ViewerA') {
            $expected = if ($ShaderPack) { $ExpectedBackend } else { 'flywheel:indirect' }
            if (!($lines -match "ACTOR_MDI backend=$expected shadow=false .*samples=[1-9]")) { throw 'No visible indirect actor samples' }
            if ($ShaderPack -and !($lines -match "ACTOR_MDI backend=$expected shadow=true .*samples=[1-9]")) { throw 'No indirect shadow samples' }
            $wolves = if ($ActorPalette) { 'commands=1 instances=2' } else { 'commands=55 instances=110' }
            $wolves += ' max=2 indices=11352 samples=[1-9]'
            if (!($lines -match "ACTOR_MDI backend=$expected shadow=false $wolves")) { throw 'Missing shared wolves' }
            if ($ShaderPack -and !($lines -match "ACTOR_MDI backend=$expected shadow=true $wolves")) { throw 'Missing shared wolf shadows' }
            if ($ActorSolve) {
                if (!($lines -match 'ACTOR_SOLVE_PASS shadow=false')) { throw 'Missing main hierarchy comparison' }
                if ($ShaderPack -and !($lines -match 'ACTOR_SOLVE_PASS shadow=true')) { throw 'Missing shadow hierarchy comparison' }
            }
        }
    }
    if ($ProtectedActors) {
        & "$PSScriptRoot/Test-ActorTraffic.ps1" -RunDirectory $base -BellCount $(if ($SessionCrowd) { 4 } else { 2 })
        $clients = @("$base/ViewerA", "$base/ViewerB")
        foreach ($client in $clients) {
            $viewer = Split-Path $client -Leaf
            $clientLog = "$client/$viewer.log"
            if (!(Select-String -LiteralPath $clientLog -SimpleMatch 'ACTOR_SESSION_EMPTY')) {
                throw "Missing logout check in $client"
            }
            if ($SessionSolve -and !(Select-String -LiteralPath $clientLog -SimpleMatch "ACTOR_MIXED_PASS viewer=$viewer ")) {
                throw "Missing mixed palette verification in $client"
            }
            if ($RigReference) {
                foreach ($phase in @('false') + $(if ($ShaderPack) { @('true') } else { @() })) {
                    if ($phase -and !(Select-String -LiteralPath $clientLog -SimpleMatch "ACTOR_SOLVE_PASS shadow=$phase ")) {
                        throw "Missing CPU and GPU hierarchy comparison in $client (shadow=$phase)"
                    }
                }
            }
            if ($SessionPbr) {
                $steps = @(Select-String -LiteralPath $clientLog -Pattern 'ACTOR_MAPS_PASS stage=(\d+) ' |
                    ForEach-Object { $_.Matches[0].Groups[1].Value })
                $expected = if ($viewer -eq 'ViewerA') { '1,7,8,10,11,13' } else { '' }
                if (($steps -join ',') -ne $expected) { throw "Unexpected session map checks in $client" }
            }
        }
        $java = (Get-Content "$base/ViewerA/launch.json" -Raw | ConvertFrom-Json).java
        & $java "$PSScriptRoot/../protected/WriteAudit.java" "$base/ViewerA/ViewerA.jfr" "$base/ViewerB/ViewerB.jfr"
        if ($LASTEXITCODE) { throw 'Client file write audit failed' }
        foreach ($asset in 'bell','courier','jade') {
            & "$PSScriptRoot/../protected/Inspect-Clients.ps1" -Clients $clients -Asset "$base/Server/test-input/$asset.fwskin" -InstalledModHashes $installedInputs
        }
    }
    Write-Host "ACTOR_RUN_PASS mode=$Mode test=$test"
} finally {
    foreach ($process in $script:launched.Values) {
        if (!$process.HasExited) { $process.Kill($true); $process.WaitForExit() }
        $process.Dispose()
    }
    if ($pgData -and (Test-Path -LiteralPath "$pgData/postmaster.pid")) {
        & "$PgBin/pg_ctl.exe" -D $pgData -m fast -w stop
        if ($LASTEXITCODE) { throw 'Cannot stop disposable database' }
    }
}
