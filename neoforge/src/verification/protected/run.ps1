#Requires -Version 7.4
# Windows, disposable PostgreSQL cluster, dedicated server and isolated clients.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Asset,
    [Parameter(Mandatory)][string] $TaCZJar,
    [string] $HostPack,
    [string] $YsmJar,
    [string] $LegacyYsmJar,
    [string] $LegacyTaCZJar,
    [switch] $Actions,
    [string] $PalJar,
    [string] $BetterCombatJar,
    [string] $ClothJar,
    [switch] $Selector,
    [switch] $Wardrobe,
    [switch] $Workbench,
    [switch] $Parts,
    [switch] $Refit,
    [switch] $Optics,
    [switch] $RequirePbrSamplers,
    [string] $IrisFixture,
    [string] $ColorwheelJar,
    [switch] $PolyShadows,
    [string] $AvatarAsset,
    [string] $ServerSources,
    [string] $PgBin,
    [switch] $Combined,
    [switch] $Submission,
    [switch] $SubmissionReverse,
    [switch] $SharedAvatars,
    [switch] $SplitViews,
    [switch] $HotSwap,
    [switch] $Instances,
    [switch] $Observers,
    [switch] $Tracking,
    [switch] $Cluster,
    [switch] $Handoff,
    [switch] $Tls,
    [ValidateSet('SQLite','Fallback')][string] $LocalStore,
    [switch] $Realms,
    [switch] $Burst,
    [switch] $Retry,
    [switch] $Reuse,
    [ValidateRange(512,16384)][int] $ServerHeapMiB = 1450,
    [ValidateRange(512,16384)][int] $ViewerHeapMiB = 1450,
    [string] $Gradle, [string[]] $GradleArgs = @()
)
$ErrorActionPreference = 'Stop'
$handoffAvatar = $Handoff -and $YsmJar
$avatar = $YsmJar -and !$Combined -and !$handoffAvatar
$restartB = $SharedAvatars -or $SplitViews
$twoAvatars = $SplitViews -or $HotSwap
$threeViewers = $restartB -or $HotSwap
if ($Handoff) {
    if ($Refit -or $Optics -or $Combined) { throw '-Handoff runs with the two-server TaCZ inventory fixture' }
    if ([bool]$YsmJar -ne [bool]$AvatarAsset) { throw 'Use -YsmJar and -AvatarAsset together with -Handoff' }
    $Cluster = $Parts = $true
}
if ($Tls -and !$Cluster) { throw '-Tls requires -Cluster or -Handoff' }
if ($ServerSources) {
    if (!$Combined) { throw '-ServerSources requires the two-adapter -Combined fixture' }
    $ServerSources = (Resolve-Path -LiteralPath $ServerSources).Path
}
if ($Actions) {
    if (!$YsmJar -or !$LocalStore -or $threeViewers -or $Selector -or $Wardrobe -or $Workbench -or $Submission -or
        $SubmissionReverse -or $Parts -or $ServerSources -or $LegacyTaCZJar -or $LegacyYsmJar -or $Handoff) {
        throw '-Actions needs the two-client local database avatar or combined fixture without other modes'
    }
    if (($BetterCombatJar -or $ClothJar) -and !($BetterCombatJar -and $ClothJar -and $PalJar)) {
        throw 'Better Combat requires both -ClothJar and -PalJar'
    }
} elseif ($PalJar -or $BetterCombatJar -or $ClothJar) { throw 'Action dependencies require -Actions' }
if ($SubmissionReverse) { $Submission = $true }
if ($Submission -and (!$Combined -or $Workbench -or $IrisFixture)) { throw '-Submission needs -Combined without the workbench or Iris' }
if ($Workbench -and !$Combined) { throw '-Workbench requires -Combined' }
if ($Parts -and !$Handoff -and !$Workbench -and !($Observers -and $Instances -and !$YsmJar -and !$Tracking -and !$Cluster -and !$Realms -and !$Retry)) {
    throw '-Parts requires -Combined -Workbench or -Instances -Observers'
}
if ($ColorwheelJar -and (!$IrisFixture -or !($Handoff -or ($Combined -and $Workbench) -or ($Parts -and $Observers -and $Instances)))) {
    throw '-ColorwheelJar requires an Iris handoff, combined workbench or gun transfer fixture'
}
if ($PolyShadows -and (!$ColorwheelJar -or !$Instances -or !$Observers -or $Handoff -or $Combined)) {
    throw '-PolyShadows needs the Colorwheel gun transfer fixture with -Instances -Observers'
}
if ($IrisFixture -and !$Parts) { throw '-IrisFixture requires -Parts' }
if (($Refit -or $Optics) -and (!$Parts -or $Workbench)) { throw '-Refit and -Optics require -Parts -Instances -Observers' }
if ($Wardrobe -and ($LegacyYsmJar -or $LegacyTaCZJar -or $threeViewers -or $Cluster -or $Combined -or $Retry -or
        $Refit -or $Optics -or $Selector -or (!$avatar -and !($Instances -and $Observers)))) {
    throw '-Wardrobe requires a two-client avatar or instance and observer fixture'
}
if (($LegacyYsmJar -or $Selector) -and (!$avatar -or $threeViewers)) {
    throw '-LegacyYsmJar and -Selector require the two-client avatar fixture'
}
if ($LegacyYsmJar) {
    $LegacyYsmJar = (Resolve-Path -LiteralPath $LegacyYsmJar).Path
    if ((Get-FileHash $YsmJar).Hash -eq (Get-FileHash $LegacyYsmJar).Hash) { throw 'Expected a distinct legacy YSM jar' }
}
if (($restartB -and $HotSwap) -or ($SharedAvatars -and $SplitViews)) { throw 'Select only one of -SharedAvatars, -SplitViews and -HotSwap' }
if ($threeViewers -and !$avatar) { throw 'Three-viewer tests require the YSM-only fixture with -YsmJar' }
if ($twoAvatars -and !$AvatarAsset) { throw 'Two-avatar tests require -AvatarAsset for the second FWY1' }
$offlineB = if ($SplitViews) { 6 } else { 10 }
$rejoinB = $offlineB + 1
if ($Combined) {
    if (!$YsmJar -or !$AvatarAsset -or !$HostPack) { throw '-Combined requires -YsmJar, -AvatarAsset and -HostPack' }
    if ($Tracking -or $Cluster -or $Realms -or $Burst -or $Retry -or $Reuse) { throw '-Combined runs independently' }
    $Instances = $Observers = $true
}
if ($Combined -or $twoAvatars -or $handoffAvatar) { $AvatarAsset = (Resolve-Path -LiteralPath $AvatarAsset).Path }
elseif ($AvatarAsset) { throw 'Use -AvatarAsset only with -Combined, -Handoff, -SplitViews or -HotSwap' }
if ($YsmJar) { $YsmJar = (Resolve-Path -LiteralPath $YsmJar).Path }
if ($avatar) {
    if ($HostPack -or $Instances -or $Observers -or $Tracking -or $Cluster -or $Realms -or $Burst -or $Retry -or $Reuse) {
        throw 'The YSM avatar fixture runs independently'
    }
} elseif (!$HostPack) { throw '-HostPack is required for TaCZ probes' }
if ($Realms) { $Cluster = $true }
if ($Reuse) {
    if ($Observers -or $Tracking -or $Cluster -or $Burst -or $Retry) { throw '-Reuse requires private inventory instances' }
    $Instances = $true
}
if ($Retry) {
    if ($Tracking -or $Cluster -or $Burst) { throw '-Retry runs with the observer fixture' }
    $Instances = $Observers = $true
}
if ($Burst -and ($Instances -or $Observers -or $Tracking -or $Cluster)) { throw '-Burst runs independently' }
if ($Tracking -and $Cluster) { throw 'Select either -Tracking or -Cluster' }
if ($Tracking -or $Cluster) { $Instances = $Observers = $true }
if ($Observers -and !$Instances) { throw '-Observers requires -Instances' }
$TaCZJar = (Resolve-Path -LiteralPath $TaCZJar).Path
if ($LegacyTaCZJar) {
    if (!$Instances -or !$Observers -or $Tracking -or $Cluster -or $Retry -or $Burst -or $Reuse -or $Parts -or $YsmJar) {
        throw '-LegacyTaCZJar requires the plain -Instances -Observers fixture'
    }
    $LegacyTaCZJar = (Resolve-Path -LiteralPath $LegacyTaCZJar).Path
    if ((Get-FileHash $TaCZJar).Hash -eq (Get-FileHash $LegacyTaCZJar).Hash) { throw 'Expected a distinct legacy TaCZ jar' }
}
if ($LocalStore) {
    if ($threeViewers -or $LegacyYsmJar -or $LegacyTaCZJar -or $Burst -or $Cluster -or $Retry -or $Reuse) {
        throw '-LocalStore requires a single-server, two-viewer YSM, TaCZ or combined fixture'
    }
    if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
        throw 'Run the zero-config viewer test without asset service variables'
    }
}
$pgFixture = !$Burst -and !$LocalStore
if ($pgFixture) {
    if (!$PgBin) { throw '-PgBin is required for database probes' }
    $PgBin = (Resolve-Path -LiteralPath $PgBin).Path
}
$Asset = (Resolve-Path -LiteralPath $Asset).Path
if (($LegacyYsmJar -or $Selector) -and [Text.Encoding]::ASCII.GetString([byte[]](Get-Content -LiteralPath $Asset -AsByteStream -TotalCount 4)) -cne 'FWY2') {
    throw 'Mixed and selector checks require the advanced FWY2 fixture'
}
if ($threeViewers -and [Text.Encoding]::ASCII.GetString([byte[]](Get-Content -LiteralPath $Asset -AsByteStream -TotalCount 4)) -cne 'FWY1') {
    throw 'Three-viewer tests require a FWY1 avatar'
}
if ($env:FW_PG_PASSWORD -or $env:FW_PG_ROOT_CERT) { throw 'Run the isolated probe without database credentials or root certificates' }
if (!$avatar) {
    $HostPack = (Resolve-Path -LiteralPath $HostPack).Path
    if (!(Select-String -LiteralPath "$HostPack/FWPROBE.txt" -SimpleMatch '= 264')) { throw 'Expected the 264-vertex gear' }
}
$GradleArgs += "-PprotectedTaczJar=$TaCZJar"
. "$PSScriptRoot/../s2c/prepare.ps1" -ThirdViewer:$threeViewers

$serverDir = "$base/Server"
$clients = @($viewers | ForEach-Object { "$base/$_" })
$serverAsset = "$serverDir/mare-io.fwskin"
Copy-Item -LiteralPath $Asset -Destination $serverAsset
$material = [Text.Encoding]::ASCII.GetString([byte[]](Get-Content -LiteralPath $serverAsset -AsByteStream -TotalCount 4)) -ceq 'FWS2'
if ($material) { $null = New-Item -ItemType File "$base/item-material" }
if ($LegacyTaCZJar -and !$material) { throw '-LegacyTaCZJar requires FWS2' }
if ($RequirePbrSamplers -and (!$material -or !$IrisFixture)) { throw 'RequirePbrSamplers needs FWS2 and IrisFixture' }
$verified = @{}
$digest = (Get-FileHash -LiteralPath $serverAsset).Hash.ToLowerInvariant()
$length = (Get-Item -LiteralPath $serverAsset).Length
$servers = @($serverDir)
$variant = $null
if ($Cluster) {
    . "$PSScriptRoot/cluster.ps1"
    $servers += $secondDir
}
if ($Combined -or $twoAvatars -or $handoffAvatar) {
    $serverAvatar = if ($twoAvatars) { "$serverDir/second.fwavatar" } else { "$serverDir/mare-io.fwavatar" }
    Copy-Item -LiteralPath $AvatarAsset -Destination $serverAvatar
    if (!$twoAvatars -and [Text.Encoding]::ASCII.GetString([byte[]](Get-Content -LiteralPath $serverAsset -AsByteStream -TotalCount 4)) -cnotin 'FWS1','FWS2') {
        throw 'Expected FWS1 or FWS2 for the gun'
    }
    $avatarDigest = (Get-FileHash -LiteralPath $serverAvatar).Hash.ToLowerInvariant()
    $avatarLength = (Get-Item -LiteralPath $serverAvatar).Length
    if ($twoAvatars -and $avatarDigest -eq $digest) { throw 'Expected two distinct FWY1 assets' }
    $digest | Set-Content -Encoding ascii "$base/hash-x"
    $avatarDigest | Set-Content -Encoding ascii "$base/hash-y"
    $marker = if ($HotSwap) { 'hot-swap' } elseif ($SplitViews) { 'split-views' } elseif ($handoffAvatar) { 'handoff-avatar' } else { 'combined' }
    $null = New-Item -ItemType File "$base/$marker"
    if ($HotSwap) { $port | Set-Content -Encoding ascii "$base/primary.port" }
}
if ($avatar) { $null = New-Item -ItemType File "$base/avatar" }
if ($LegacyTaCZJar) {
    $null = New-Item -ItemType File "$base/mixed-item"
    $digest | Set-Content -Encoding ascii "$base/hash-x"
}
if ($LegacyYsmJar) {
    $null = New-Item -ItemType File "$base/mixed-avatar"
    $digest | Set-Content -Encoding ascii "$base/hash-x"
}
if ($Selector) { $null = New-Item -ItemType File "$base/selector" }
if ($Wardrobe) { $null = New-Item -ItemType File "$base/wardrobe" }
if ($Submission) { $null = New-Item -ItemType File "$base/submission" }
if ($SubmissionReverse) { $null = New-Item -ItemType File "$base/submission-reverse" }
if ($Workbench) { $null = New-Item -ItemType File "$base/workbench" }
if ($Parts) {
    $null = New-Item -ItemType File "$base/parts"
    if ($Refit) { $null = New-Item -ItemType File "$base/refit" }
    if ($Optics) {
        $null = New-Item -ItemType File "$base/optics"
        @('[key]', 'HoldToAim = false', '[render]', 'ScopePipEnable = true', 'ScopePipAllowShaderPacks = true', 'ScopePipRerender = true',
            'ScopePipRerenderInterval = 1', 'ScopePipIsolatePipeline = true') |
            Set-Content -Encoding ascii "$base/ViewerA/config/tacz-client.toml"
    }
    & "$PSScriptRoot/parts.ps1" -HostPack $HostPack -Destination "$base/fixture/fwprobe"
    $HostPack = "$base/fixture/fwprobe"
}
if ($IrisFixture) {
    $iris = (Resolve-Path -LiteralPath $IrisFixture).Path
    $packs = @(Get-ChildItem -LiteralPath "$iris/shaderpacks" -File -Filter '*.zip')
    if ($packs.Count -ne 1 -or $packs[0].Name -cnotmatch '^[A-Za-z0-9._+-]+\.zip$') { throw 'Expected one named shader pack ZIP' }
    $pack = $packs[0].Name
    $pack | Set-Content -Encoding ascii "$base/shaderpack"
    if ($RequirePbrSamplers) { $null = New-Item "$base/require-pbr" -ItemType File }
    $viewer = "$base/ViewerA"
    $null = New-Item -ItemType Directory "$viewer/mods" -Force
    foreach ($prefix in 'iris','sodium-neoforge') {
        $jar = @(Get-ChildItem -LiteralPath "$iris/mods" -File -Filter "$prefix-*.jar")
        if ($jar.Count -ne 1) { throw "Expected one $prefix JAR" }
        Copy-Item -LiteralPath $jar[0].FullName -Destination "$viewer/mods"
    }
    if ($ColorwheelJar) { Copy-Item -LiteralPath $ColorwheelJar -Destination "$viewer/mods/colorwheel.jar" }
    if ($PolyShadows) {
        # TaCZ disables poly_mesh shadows by default. Opt in on the isolated viewer only.
        $null = New-Item -ItemType File "$base/poly-shadows"
        @('[mesh_loader]', 'MeshPolyInShadow = true') | Add-Content -Encoding ascii "$viewer/config/tacz-client.toml"
    }
    Copy-Item -LiteralPath "$iris/shaderpacks" -Destination "$viewer/shaderpacks" -Recurse
    $enable = if ($Handoff) { 'true' } else { 'false' }
    @("shaderPack=$pack", "enableShaders=$enable", 'disableUpdateMessage=true', 'maxShadowRenderDistance=32') |
        Set-Content -Encoding ascii "$viewer/config/iris.properties"
}
if ($SharedAvatars) {
    $null = New-Item -ItemType File "$base/shared-avatars"
    $digest | Set-Content -Encoding ascii "$base/hash-x"
}
if ($YsmJar) {
    foreach ($dir in $clients) {
        $null = New-Item "$dir/mods" -ItemType Directory -Force
        $jar = if ($LegacyYsmJar -and (Split-Path $dir -Leaf) -eq 'ViewerB') { $LegacyYsmJar } else { $YsmJar }
        Copy-Item -LiteralPath $jar -Destination "$dir/mods"
    }
}
if ($ServerSources) {
    & "$PSScriptRoot/../database/Install-ServerSources.ps1" -Server $serverDir -ServerSources $ServerSources -YsmJar $YsmJar
}
if (!$avatar) {
    foreach ($game in $servers + $clients) {
        $null = New-Item "$game/mods","$game/tacz" -ItemType Directory -Force
        $jar = if ($LegacyTaCZJar -and (Split-Path $game -Leaf) -eq 'ViewerB') { $LegacyTaCZJar } else { $TaCZJar }
        Copy-Item -LiteralPath $jar -Destination "$game/mods"
        Copy-Item -LiteralPath $HostPack -Destination "$game/tacz/fwprobe" -Recurse
    }
}

if ($Actions) {
    $null = New-Item -ItemType File "$base/actions"
    if ($PalJar) { $null = New-Item -ItemType File "$base/pal" }
    if ($BetterCombatJar) { $null = New-Item -ItemType File "$base/better-combat" }
    foreach ($game in $servers + $clients) {
        $null = New-Item -ItemType Directory -Path "$game/mods" -Force
        if ($game -in $servers) { Copy-Item -LiteralPath $YsmJar -Destination "$game/mods" }
        if ($avatar) { Copy-Item -LiteralPath $TaCZJar -Destination "$game/mods" }
        else {
            # Only the isolated copy of the public host changes. Keep all skin data on the server.
            $display = "$game/tacz/fwprobe/assets/fwprobe/display/guns/gear.json"
            $config = Get-Content $display -Raw | ConvertFrom-Json -AsHashtable
            $config.player_animator_3rd = 'tacz:pistol_default.player_animation'
            $config.animation = 'tacz:glock_17'
            $config.use_default_animation = 'pistol'
            $config | ConvertTo-Json -Depth 32 | Set-Content $display -Encoding utf8
        }
        # Better Combat declares both dependencies on both sides. Pure PAL needs no dedicated-server mod.
        if ($BetterCombatJar) {
            Copy-Item -LiteralPath $PalJar,$BetterCombatJar,$ClothJar -Destination "$game/mods"
        } elseif ($PalJar -and $game -in $clients) {
            Copy-Item -LiteralPath $PalJar -Destination "$game/mods"
        }
    }
}
foreach ($dir in $clients) {
    # TaCZ's @OnlyIn migration notice blocks Quick Play. Keep loader diagnostics in the logs.
    'showLoadWarnings = false' | Set-Content -Encoding ascii "$dir/config/neoforge-client.toml"
    Copy-Item -LiteralPath "$PSScriptRoot/writes.jfc" -Destination $dir
}
$packBaselines = @{}
function Test-ProtectedClientFiles([switch] $SelfTest) {
    if (!$SelfTest) {
        foreach ($dir in $clients) {
            $role = Split-Path $dir -Leaf
            $dbFile = "$dir/flywheel-aic/skins.sqlite"
            $digest = (Get-FileHash -Algorithm SHA256 -LiteralPath $dbFile).Hash
            if (!(Select-String -LiteralPath "$dir/$role.log" -Quiet -Pattern "PROTECTED_LIBRARY_EMPTY sha256=$digest") -or
                    (Get-ChildItem -LiteralPath "$dir/flywheel-aic" -Force | Where-Object Name -ne 'skins.sqlite')) {
                throw "Client library changed or has unexpected sidecars for $role"
            }
            $cache = "$dir/.cache/flywheel-aic"
            $files = @()
            if (Test-Path -LiteralPath $cache) { $files = @(Get-ChildItem -LiteralPath $cache -Force | Sort-Object Name) }
            $recorded = @(Select-String -LiteralPath "$dir/$role.log" -Pattern 'PROTECTED_PACK_BASE ' | ForEach-Object { $_.Line })
            if (!($recorded -match "PROTECTED_PACK_BASE count=$($files.Count)\b")) { throw "Local pack count changed for $role" }
            $hashes = foreach ($file in $files) {
                if ($file.Name -cnotin 'ysm_local.sqlite','tacz_geometry.sqlite' -or $file.PSIsContainer -or $file.LinkType) {
                    throw "Unexpected pack cache file for $role"
                }
                $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $file.FullName).Hash
                $name = [regex]::Escape($file.Name)
                if (!($recorded -match "PROTECTED_PACK_BASE file=$name sha256=$hash")) { throw "Local pack content changed for $role" }
                "$($file.Name)=$hash"
            }
            if ($packBaselines.ContainsKey($role) -and $packBaselines[$role] -cne ($hashes -join ',')) {
                throw "Changed local pack cache across logins for $role"
            }
            $packBaselines[$role] = $hashes -join ','
            Write-Host "PROTECTED_LIBRARY_PASS $role empty=true unchanged=true localIndexes=$($files.Count)"
        }
    }
    $extraChecks = @{}
    if ($Combined -or $twoAvatars -or $handoffAvatar) {
        # Run the second fixture's controls independently, then scan both signatures in a single pass.
        if ($SelfTest) { & "$PSScriptRoot/Inspect-Clients.ps1" -Asset $serverAvatar -SelfTest }
        $extraChecks.AvatarAsset = $serverAvatar
    }
    & "$PSScriptRoot/Inspect-Clients.ps1" -Asset $serverAsset -Variant $variant -Clients $clients -VerifiedFiles $verified -SelfTest:$SelfTest @extraChecks
}
Test-ProtectedClientFiles -SelfTest

$vars = @{}
if ($LocalStore) { $null = New-Item "$base/local-library" -ItemType File }
if ($pgFixture) {
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
    try {
        $listener.Start()
        $dbPort = $listener.LocalEndpoint.Port
    } finally {
        $listener.Stop()
    }
    if ($port -eq $dbPort -or ($Cluster -and $secondaryPort -eq $dbPort)) { throw 'Port collision, retry the run' }
    $vars = @{
        FW_PG_HOST='127.0.0.1'; FW_PG_PORT="$dbPort"; FW_PG_DATABASE='postgres'
        FW_PG_USER='postgres'; FW_PG_PASSWORD=[guid]::NewGuid().ToString('N'); FW_PG_INIT='false'
        FW_REALM="probe_$test"
    }
}
if ($Burst) {
    $digest | Set-Content -Encoding ascii "$base/hash-x"
    $null = New-Item "$base/burst" -ItemType File
    $lastPhase = 5
} elseif ($LocalStore -and $avatar) {
    # Exercise the zero-config owner avatar defaults, including a completely empty environment.
    $lastPhase = 3
} else {
    $vars.FW_ADAPTER = 'tacz:display'
    $vars.FW_TARGET = 'fwprobe:gear'
    $vars.FW_ITEM_INSTANCES = $Instances.IsPresent.ToString().ToLowerInvariant()
    $vars.FW_ITEM_OBSERVERS = $Observers.IsPresent.ToString().ToLowerInvariant()
    if ($Retry) { $null = New-Item "$base/retry" -ItemType File }
    if ($Reuse) {
        $digest | Set-Content -Encoding ascii "$base/hash-x"
        $null = New-Item "$base/reuse" -ItemType File
    }
    if ($Observers) { $null = New-Item "$base/observers" -ItemType File }
    if ($Tracking) { $null = New-Item "$base/tracking" -ItemType File }
    $lastPhase = if ($Combined -or $handoffAvatar) {
        $vars.FW_PLAYER_AVATARS = 'true'
        $vars.FW_AVATAR_OBSERVERS = 'true'
        7
    } elseif ($avatar) {
        $vars.FW_ADAPTER = 'ysm:avatar'
        $vars.FW_TARGET = 'ysm:active'
        if ($threeViewers) {
            $vars.FW_AVATAR_OBSERVERS = 'true'
            if ($HotSwap) { 13 } else { $rejoinB + 2 }
        } elseif ($LegacyYsmJar) { 4 } else { 3 }
    } elseif ($Reuse) { 8 } elseif ($Cluster) { 7 } elseif ($Tracking) { 12 } elseif ($Observers) { 9 } elseif ($Instances) { 5 } else { 6 }
    if ($Instances) {
        [guid]::NewGuid().ToString() | Set-Content -Encoding ascii "$base/instance"
    }
}
if ($pgFixture) {
    $db = "$serverDir/pgdata"
    $pw = "$serverDir/pg-init.txt"
    try {
        Set-Content -LiteralPath $pw -Value $vars.FW_PG_PASSWORD -Encoding ascii
        & "$PgBin/initdb.exe" -D $db -U postgres --no-locale --no-sync -E UTF8 --auth=scram-sha-256 "--pwfile=$pw"
        if ($LASTEXITCODE) { throw 'Cannot initialize disposable database' }
    } finally {
        Remove-Item -LiteralPath $pw -ErrorAction SilentlyContinue
    }
}

function Wait-ProbeFiles([string[]] $Names, [string] $Restart) {
    $until = (Get-Date).AddMinutes(3)
    while ($true) {
        if ((Get-ChildItem "$base/FAIL-*") -or (Get-Date) -gt $until) { throw "Probe failure waiting for $Names" }
        # A broken client can leave background worker threads alive after the crash report.
        foreach ($role in 'ViewerA','ViewerB','ViewerC','Server','Second') {
            if (Test-Path "$base/$role/crash-reports/crash-*.txt") { throw "See $base/$role/crash-reports" }
        }
        if (!($Names | Where-Object { !(Test-Path -LiteralPath "$base/$_") })) { return }
        if (($server.HasExited -and !(Test-Path "$base/server.pass")) -or
            ($second -and $second.HasExited -and !(Test-Path "$base/second.pass")) -or
            ($viewerA -and $viewerA.HasExited -and !(Test-Path "$base/ViewerA.pass") -and $Restart -ne 'ViewerA') -or
            ($viewerB -and $viewerB.HasExited -and !(Test-Path "$base/ViewerB.pass") -and $Restart -ne 'ViewerB') -or
            ($viewerC -and $viewerC.HasExited -and !(Test-Path "$base/ViewerC.pass"))) {
            throw "Unexpected JVM exit waiting for $Names"
        }
        Start-Sleep -Milliseconds 250
    }
}
function Confirm-ProbeExit($Process) {
    if (!$Process.WaitForExit(30000) -or $Process.ExitCode -ne 0) { throw "Abnormal JVM exit $($Process.Id)" }
}
$procs = @()
$second = $viewerA = $viewerB = $viewerC = $null
$offline = $null
try {
    if ($LocalStore -eq 'Fallback') {
        # Non-listening, exclusively bound loopback port. Never contact an existing service.
        $offline = [Net.Sockets.Socket]::new([Net.Sockets.AddressFamily]::InterNetwork, 'Stream', 'Tcp')
        $offline.ExclusiveAddressUse = $true
        $offline.Bind([Net.IPEndPoint]::new([Net.IPAddress]::Loopback, 0))
        $null = New-Item -ItemType Directory -Path "$serverDir/config" -Force
        @"
[database]
enabled = true
host = "127.0.0.1"
port = $($offline.LocalEndPoint.Port)
username = "probe"
password = "unreachable-probe-only"
database = "postgres"
"@ | Set-Content -Encoding utf8 -LiteralPath "$serverDir/config/flywheel-aic.toml"
    }
    if ($pgFixture) {
        if ($Tls) {
            . "$PSScriptRoot/tls.ps1"
            Initialize-ProbeTls $db
            $null = New-Item "$base/tls" -ItemType File
            $vars.FW_PG_HOST = 'localhost'
            $vars.FW_PG_ROOT_CERT = "$db/probe.crt"
        }
        # Don't let postgres inherit a PowerShell output pipe and hold it open after pg_ctl exits.
        # NeoForge may prefer IPv6 for the same localhost certificate as the IPv4 operator.
        $listen = if ($Tls) { '127.0.0.1,::1' } else { '127.0.0.1' }
        $ctl = Start-Process -FilePath "$PgBin/pg_ctl.exe" -WindowStyle Hidden -PassThru `
            -ArgumentList @('-D',"`"$db`"",'-l',"`"$serverDir/postgres.log`"",'-o',"`"-h $listen -p $dbPort`"",'-w','start') `
            -RedirectStandardOutput "$serverDir/start.log" -RedirectStandardError "$serverDir/start.err"
        if (!$ctl.WaitForExit(75000) -or $ctl.ExitCode) { throw 'Cannot start disposable database' }
    }
    if ($Cluster) {
        if ($Tls) {
            Invoke-ClusterOperator (-3)
            Invoke-ClusterOperator (-2)
            Copy-Item -LiteralPath "$db/next.crt" -Destination "$db/server.crt" -Force
            & "$PgBin/pg_ctl.exe" -D $db reload
            if ($LASTEXITCODE) { throw 'Cannot reload the disposable server certificate' }
        }
        Invoke-ClusterOperator (-1)
        if ($Tls) { Test-DatabaseRecovery }
        $vars.FW_PG_USER = 'probe_reader'
        $vars.FW_PG_PASSWORD = $readerPassword
        if ($Handoff) { $vars.FW_PROBE_INVENTORY = $inventoryPassword }
        Invoke-ClusterOperator 0
    }
    $server = Start-ViewerProbeProcess Server -Variables $vars -Isolate -HeapMiB $ServerHeapMiB
    $procs += $server
    if ($Cluster) {
        $vars2 = $vars.Clone()
        $vars2.FW_PROBE_SECOND = 'true'
        if ($Realms) { $vars2.FW_REALM = "probe_${test}_second" }
        $second = Start-ViewerProbeProcess Second -Variables $vars2 -Isolate -HeapMiB $ServerHeapMiB
        $procs += $second
        Wait-ProbeFiles 'second.ready'
    }
    Wait-ProbeFiles 'server.ready'
    if ($Optics -or ($Actions -and $avatar)) {
        # A drives the real scope controls. Let its window open last.
        $viewerB = Start-ViewerProbeProcess ViewerB -Isolate -HeapMiB $ViewerHeapMiB
        $procs += $viewerB
        Start-Sleep -Seconds 3
    }
    $viewerA = Start-ViewerProbeProcess ViewerA -Isolate -HeapMiB $ViewerHeapMiB
    $procs += $viewerA
    if (!$Optics -and !($Actions -and $avatar)) {
        $viewerB = Start-ViewerProbeProcess ViewerB -Isolate -HeapMiB $ViewerHeapMiB
        $procs += $viewerB
    }
    if ($threeViewers) {
        $viewerC = Start-ViewerProbeProcess ViewerC -Isolate -HeapMiB $ViewerHeapMiB
        $procs += $viewerC
    }
    foreach ($phase in 0..$lastPhase) {
        $participants = $viewers
        if ($restartB -and $phase -eq $offlineB) {
            Wait-ProbeFiles @("ViewerB.restart$phase","detached$phase") -Restart ViewerB
            Confirm-ProbeExit $viewerB
            $viewerB = $null
            $participants = @('ViewerA','ViewerC')
            if ((Test-Path "$base/ViewerB.pass") -or (Test-Path "$base/ViewerB.ack$phase") -or (Test-Path "$base/ViewerB.receipt$phase")) {
                throw 'Unexpected ViewerB completion or receipt during the offline phase'
            }
        } elseif ($restartB -and $phase -eq $rejoinB) {
            $viewerB = Start-ViewerProbeProcess ViewerB "Rejoin$phase" -Isolate -HeapMiB $ViewerHeapMiB
            $procs += $viewerB
        }
        if ((!$avatar -and !$Burst -and !$Instances -and $phase -in 3,5) -or ($Tracking -and $phase -eq 12) -or ($Reuse -and $phase -eq 8) -or ($LegacyYsmJar -and $phase -eq 4)) {
            Wait-ProbeFiles @("ViewerA.restart$phase","detached$phase") -Restart ViewerA
            Confirm-ProbeExit $viewerA
            Test-ProtectedClientFiles
            $viewerA = Start-ViewerProbeProcess ViewerA "Rejoin$phase" -Isolate -HeapMiB $ViewerHeapMiB
            $procs += $viewerA
        }
        if ($Cluster -and $phase -in 3,6) {
            $previous = $phase - 1
            Wait-ProbeFiles @("ViewerA.left$previous","ViewerB.left$previous","detached$phase")
            if ($phase -eq 3 -and !$Realms -and !$Handoff) { Invoke-ClusterOperator 3 }
            Test-ProtectedClientFiles
            $null = New-Item "$base/connect$phase" -ItemType File
        }
        Wait-ProbeFiles @($participants | ForEach-Object { "$_.ack$phase" })
        foreach ($role in $participants) {
            # Receipts are cumulative within each JVM. The final reuse phase has a fresh A.
            $count = if ($SplitViews -and $role -eq 'ViewerB') { @(0,1,1,1,1,2,$null,1,1,2)[$phase] }
                elseif ($role -ne 'ViewerA') { 0 }
                elseif ($HotSwap) { @(1,3,5,9,11).Where({ $_ -le $phase }).Count }
                elseif ($SplitViews) { @(0,1,1,2,2,2,2,2,2,3)[$phase] }
                elseif ($SharedAvatars) { @(0,1,1,1,1,1,1,2,2,2,2,2,2,3)[$phase] }
                elseif ($Combined) { @(0,1,1,2,2,2,2,3)[$phase] }
                elseif ($avatar) { @(0,1,1,2,1)[$phase] }
                elseif ($Reuse) { @(0,1,1,1,1,1,2,3,1)[$phase] }
                elseif ($Burst) { @(0,24,24,24,48,72)[$phase] }
                elseif ($phase -eq 0 -or (!$Instances -and $phase -eq 3)) { 0 }
                elseif ($phase -eq 11) { 4 }
                elseif ($phase -in 9,10) { 3 }
                elseif ($phase -in 7,8) { 2 }
                else { 1 }
            if ($Retry -and $count) { $count++ }
            $expected = if ($count) { "$($count * $length) $digest" } else { '0 none' }
            if ($HotSwap) {
                # A reconnects in the same JVM after phase 9. Keep both totals across the connection change.
                $y = if ($role -eq 'ViewerA') { @(2,4,6,8,10,13).Where({ $_ -le $phase }).Count }
                    else { [int]($role -eq 'ViewerB' -and $phase -ge 1) }
                $clears = if ($role -eq 'ViewerA') { @(7,12).Where({ $_ -le $phase }).Count } else { 0 }
                $expected = "$count $y $($count * $length + $y * $avatarLength) $clears"
            }
            if ($SplitViews) {
                $clears = if ($role -eq 'ViewerA') { @(0,0,1,1,1,1,1,1,2,2)[$phase] }
                    elseif ($role -eq 'ViewerB') { @(0,0,0,0,1,1,$null,0,1,1)[$phase] }
                    else { 0 }
                if ($role -eq 'ViewerB' -and $count) { $expected = "$($count * $avatarLength) $avatarDigest" }
                $expected += " $clears"
            }
            if ($SharedAvatars) {
                $refs = if ($role -eq 'ViewerA') { @(0,0,1,1,2,2,2,3,3,4,4,5,5,6)[$phase] } else { 0 }
                $clears = if ($role -eq 'ViewerA') { @(0,0,0,1,1,2,3,3,4,4,5,5,7,7)[$phase] } else { 0 }
                $expected += " $refs $clears"
            }
            if ($Combined) {
                $avatars = if ($role -eq 'ViewerB') { 0 } else { @(0,1,1,1,1,2,2,3)[$phase] }
                $expected += if ($avatars) { " $($avatars * $avatarLength) $avatarDigest" } else { ' 0 none' }
            }
            if ($Cluster) { $expected = Get-ClusterReceipt $role $phase }
            if ($Reuse) {
                $refs = if ($role -eq 'ViewerB') { 0 } else { @(0,23,23,24,24,24,24,25,1)[$phase] }
                $expected += " $refs"
            }
            $actual = Get-Content -Raw -LiteralPath "$base/$role.receipt$phase"
            if ($actual -cne $expected) { throw "Wrong asset receipt for $role at phase $phase" }
        }
        Write-Host "PROTECTED_RECEIPT_PASS phase=$phase"
        Test-ProtectedClientFiles
        $null = New-Item "$base/next$phase" -ItemType File
        if ($Cluster -and $phase -in 0,1,3,4,6) {
            $upcoming = $phase + 1
            Wait-ProbeFiles "change$upcoming"
            Invoke-ClusterOperator $upcoming
            $null = New-Item "$base/changed$upcoming" -ItemType File
        }
    }
    Wait-ProbeFiles 'server.pass'
    if ($Combined -or $threeViewers) { Wait-ProbeFiles @($viewers | ForEach-Object { "$_.pass" }) }
    if ($Cluster) { Wait-ProbeFiles 'second.pass' }
    foreach ($proc in $procs) { Confirm-ProbeExit $proc }
    Test-ProtectedClientFiles
    if ($ServerSources) {
        $serviceLog = Get-Content "$serverDir/Server.log"
        if (!($serviceLog -match 'server pack index total=2 hits=0 compiled=2 removed=0') -or
                !($serviceLog -match 'authorized pack reads=2\b') -or $serviceLog -match 'server pack scan failed') {
            throw 'Expected both cold server products to be read by their authorized digests'
        }
        Write-Host 'SERVER_PACK_PASS compiled=2 authorizedReads=2'
    }
    if ($LocalStore) {
        $serviceLog = Get-Content "$serverDir/Server.log"
        $fallback = $LocalStore -eq 'Fallback'
        $backend = if ($fallback) { 'SQLITE_FALLBACK' } else { 'SQLITE' }
        $adapterCount = if ($Combined -or $Actions) { 2 } else { 1 }
        if (@($serviceLog -match "Flywheel-AIC asset service started \($backend, $adapterCount adapters\)").Count -ne 1 -or
                @($serviceLog -match 'PostgreSQL unavailable').Count -ne [int]$fallback -or
                $serviceLog -match 'unreachable-probe-only' -or !(Test-Path "$serverDir/flywheel-aic/skins.sqlite")) {
            throw "Unexpected backend or warning for $LocalStore"
        }
        Write-Host "LOCAL_LIBRARY_SERVER_PASS backend=$backend clients=2"
    }
    $java = (Get-Content -Raw "$serverDir/launch.json" | ConvertFrom-Json).java
    $recordings = @("$base/ViewerA/ViewerA.jfr", "$base/ViewerB/ViewerB.jfr")
    if ($LegacyYsmJar) { $recordings += "$base/ViewerA/Rejoin4.jfr" }
    if ($threeViewers) { $recordings += "$base/ViewerC/ViewerC.jfr" }
    if ($restartB) { $recordings += "$base/ViewerB/Rejoin$rejoinB.jfr" }
    if (!$avatar -and !$Burst -and !$Instances) { $recordings += @("$base/ViewerA/Rejoin3.jfr", "$base/ViewerA/Rejoin5.jfr") }
    if ($Tracking) { $recordings += "$base/ViewerA/Rejoin12.jfr" }
    if ($Reuse) { $recordings += "$base/ViewerA/Rejoin8.jfr" }
    & $java "$PSScriptRoot/WriteAudit.java" @recordings
    if ($LASTEXITCODE) { throw 'Client file write audit failed' }
    if ($Cluster) { Assert-ClusterEvidence }
    $required = @()
    if ($Actions) {
        $pal = [bool]$PalJar
        $required += "ACTION_GUN_PASS remote=$($Combined.ToString().ToLowerInvariant()) pal=$($pal.ToString().ToLowerInvariant())"
        $required += 'ACTION_RETURN_PASS','ACTION_EFFECTS_PASS springs=3'
        $controller = if ($Combined) { 'ViewerB' } else { 'ViewerA' }
        if (!(Select-String -Path "$serverDir/Server.log" -SimpleMatch 'ACTION_SERVER_PASS fired=true reloaded=true' -Quiet)) {
            throw 'Incomplete server gun action'
        }
        if (!(Select-String -Path "$base/$controller/$controller.log" -SimpleMatch 'ACTION_HAND_PASS' -Quiet)) {
            throw 'Missing first-person hand check'
        }
        if ($BetterCombatJar) {
            $required += 'ACTION_COMBAT_PASS','ACTION_ATTACK mirrored=true','ACTION_ATTACK mirrored=false'
            if (!(Select-String -Path "$base/$controller/$controller.log" -SimpleMatch 'ACTION_FP_PASS' -Quiet)) {
                throw 'No Better Combat first-person check'
            }
        }
    }
    if ($Wardrobe) {
        $required += 'WARDROBE_SELECT_PASS viewer=A index=1'
        if ($avatar) { $required += 'WARDROBE_LOCK_PASS viewer=A' }
        else { $required += 'WARDROBE_STALE_PASS changedSlot=true' }
        if (!(Select-String -LiteralPath "$base/ViewerB/ViewerB.log" -SimpleMatch 'WARDROBE_DENIED_PASS viewer=B options=0' -Quiet)) {
            throw 'Denied player saw menu metadata or never issued a real query'
        }
    }
    if ($Submission) {
        $required += 'SUBMISSION_END frames=560 liveFrames=1120 draws=verified fallback=0'
        foreach ($size in 1..4) {
            $required += "SUBMISSION_PASS kind=ysm size=$size ", "SUBMISSION_PASS kind=tacz size=$size ",
                "SUBMISSION_FRAME_PASS size=$size pairs=120 "
        }
    }
    if ($LegacyTaCZJar -and !(Select-String -LiteralPath "$serverDir/Server.log" -SimpleMatch 'MIXED_ITEM phase=9 authorizedB=true materialA=true materialB=false sentB=0' -Quiet)) {
        throw 'Missing FWS2 legacy client capability check'
    }
    if ($material -and (!$Cluster -or $Handoff) -and !$Burst) {
        $required += 'ITEM_MAPS_PASS normal=256 specular=256 debugDump=0', 'ITEM_MAPS_RELEASE closed=2'
        if ($IrisFixture) { $required += 'ITEM_MAPS_IRIS live=true pending=false','ITEM_MAPS_IRIS live=false pending=false' }
        if ($RequirePbrSamplers) {
            $contexts = @('THIRD_PERSON_RIGHT_HAND')
            if (!$Workbench) { $contexts += 'hand', 'GROUND' }
            if ($Optics) { $contexts += 'scope' }
            foreach ($view in $contexts) { $required += "ITEM_MAPS_PROGRAM view=$view normals=true specular=true" }
        }
    }
    if ($Optics) { $required += 'OPTIC_PASS held=true', 'OPTIC_PASS held=false' }
    if ($Refit) {
        foreach ($role in 'ViewerA','ViewerB') {
            $events = @(Select-String -LiteralPath "$base/$role/$role.log" -SimpleMatch "REFIT_PASS $role ")
            if ($events.Count -ne 7) { throw "Missing refit checkpoints for $role" }
            $phases = if ($role -eq 'ViewerA') { 0,1,3,5,7,8,9 } else { 5,7,8,9 }
            foreach ($stage in $phases) {
                if (!(Select-String -LiteralPath "$base/$role/$role.log" -SimpleMatch "ATLAS_PASS $role phase=$stage frames=6 " -Quiet)) {
                    throw "Missing HUD redraw check for $role phase $stage"
                }
            }
        }
    }
    if ($ColorwheelJar) {
        $required += 'backend=colorwheel:indirect live=1 instances=1 visible=1 calls='
        $required += 'GUN_INDIRECT view=THIRD_PERSON_RIGHT_HAND replacement=true glass=false shadow=false vertices=5784 samples='
        $required += 'GUN_INDIRECT_RELEASE retired='
        if ($PolyShadows) {
            $required += 'GUN_SHADOW_PASS phase=4 samples=', 'GUN_SHADOW_PASS phase=5 samples='
            foreach ($view in 'GROUND','THIRD_PERSON_RIGHT_HAND') {
                $required += "GUN_INDIRECT view=$view replacement=true glass=false shadow=true vertices=5784 samples="
            }
        }
        if (!$Workbench -and !$Realms) {
            $required += 'GUN_INDIRECT view=GROUND replacement=true glass=false shadow=false vertices=5784 samples='
            $required += 'GUN_INDIRECT_LENS visible=true'
        }
        foreach ($other in $servers + @("$base/ViewerB")) {
            if (Test-Path -LiteralPath "$other/mods/colorwheel.jar") { throw 'Colorwheel escaped ViewerA' }
        }
    }
    if ($IrisFixture -and $Handoff) {
        $required += 'IRIS_PROGRAM world=false'
        if (!$ColorwheelJar) { $required += 'IRIS_PROGRAM world=true' }
        if (!$Realms) {
            $required += 'IRIS_MOVE_PASS phase=3 view=0 vertices=5784', 'IRIS_MOVE_PASS phase=4 view=1 vertices=5784',
                'IRIS_MOVE_PASS phase=5 view=2 vertices=5784', 'fallback=0 collector=0 blank=0 '
        }
    } elseif ($IrisFixture) {
        $required += "WORKBENCH_SHADER_TOGGLE enabled=true pack=$pack", "WORKBENCH_SHADER_TOGGLE enabled=false pack=$pack"
        if (!$ColorwheelJar -or !$Workbench) { $required += 'IRIS_PROGRAM world=' }
        if (!$Workbench) {
            $required += 'IRIS_UPLOAD world=false vertices=5784', 'IRIS_HAND_PASS frames=5 vertices=5784', 'IRIS_HAND_RETURN frames=5 vertices=5784'
            $required += 'IRIS_PROGRAM world=false'
            if (!$ColorwheelJar) { $required += 'IRIS_PROGRAM world=true' }
            foreach ($role in 'ViewerA','ViewerB') {
                $trace = Get-Content -LiteralPath "$base/$role/$role.log"
                $first = $role -eq 'ViewerA'
                $vertices = if ($first) { 5784 } else { 264 }
                $order = if ($first) { 0,1,2 } else { 2,1,0 }
                $steps = @($trace -match 'IRIS_MOVE_PASS phase=')
                if ($steps.Count -ne 3) { throw "Missing transfer checkpoints for $role" }
                for ($i = 0; $i -lt 3; $i++) {
                    $prefix = "IRIS_MOVE_PASS phase=$($i+3) view=$($order[$i]) vertices=$vertices"
                    if ($steps[$i] -notmatch "$prefix stable=(\d+) samples=([1-9]\d*) uploads=(\d+)" -or
                            [int]$Matches[1] -lt 12 -or ([int]$Matches[3] -gt 0) -ne $first) {
                        throw "Invalid transfer draw for $role at $i"
                    }
                }
                if (!($trace -match 'IRIS_TRANSFER frames=\d+ fallback=0 collector=0 ')) {
                    throw "Unverified transfer continuity for $role"
                }
                if ($first -and !($trace -match 'IRIS_TRANSFER frames=\d+ fallback=0 collector=0 blank=0 ')) {
                    throw "No visible marked gun in one or more frames on $role"
                }
            }
        }
    }
    if ($Workbench) {
        $menus = 3
        $additional = 5
        if ($IrisFixture) {
            $menus = 4
            $additional = 7
            if ($ColorwheelJar) {
                $required += 'WORKBENCH_SHADER_MESH hand=264 world=5784 grant=true ranges=1'
            } else {
                $required += 'IRIS_UPLOAD world=true vertices=5784', 'WORKBENCH_SHADER_MESH hand=264 world=5784 grant=true ranges=3'
            }
            $required += 'WORKBENCH_SHADER_RETURN world=5784 uploads=2'
            foreach ($angle in 'FRONT','RIGHT','NEAR','LEFT','RETURN') {
                $required += "WORKBENCH_IRIS_LENS view=$angle frames=5"
            }
            foreach ($step in 'SHADER','SHADER_HOT') {
                $required += "WORKBENCH_DRAW step=$step collector=0 independent=5784"
                $required += "PART_PANEL step=$step mask=15"
            }
        }
        $required += "WORKBENCH_PASS observer=A steps=10 menus=$menus additional=$additional localMaterials=3 released=3"
        $alphaPasses = @(Select-String -LiteralPath "$base/ViewerA/ViewerA.log" -SimpleMatch 'WORKBENCH_ALPHA_PASS body=')
        if ($alphaPasses.Count -ne $(if ($IrisFixture) { 8 } else { 6 })) { throw 'Missing workbench alpha coverage' }
        if ($IrisFixture) { $required += 'WORKBENCH_VBO_PASS draws=8 vertices=5784 buffers=3 revoked=true' }
        else { $required += 'WORKBENCH_VBO_PASS draws=6 vertices=5784 buffers=2 revoked=true' }
        $required += 'WORKBENCH_RELOAD_PASS oldBufferClosed=true grantRetained=true'
        $required += 'WORKBENCH_DRAW step=REVOKE_MESH_AFTER_EXTRACTION collector=264 independent=0'
        foreach ($step in 'SERVER_MESH','REOPEN','ZOOM','HOT','RELOADED','RELOADED_HOT') {
            $required += "WORKBENCH_DRAW step=$step collector=0 independent=5784"
            if ($Parts) { $required += "PART_PANEL step=$step mask=15" }
        }
        foreach ($event in (0..($menus-1) | ForEach-Object { "open=$_"; "close=$_" })) {
            if (!(Select-String -LiteralPath "$serverDir/Server.log" -SimpleMatch "WORKBENCH_MENU $event id=" -Quiet)) {
                throw "Missing workbench server event $event"
            }
        }
    }
    if ($Selector) {
        $required += 'FWY2_SELECTOR_PASS','FWY2_RETURN_PASS','FWY2_SURFACE_PASS transparent=true releasedSameFrame=true',
            'FWY2_REVOKE_PASS','FWY2_RELEASE_PASS'
    }
    foreach ($evidence in $required) {
        if (!(Select-String -LiteralPath "$base/ViewerA/ViewerA.log" -SimpleMatch $evidence -Quiet)) {
            throw "Missing render check: $evidence"
        }
    }
    if ($LegacyYsmJar) {
        foreach ($stage in 0..4) {
            $evidence = "MIXED_AVATAR phase=$stage authorizedB=true effectsA=true effectsB=false sentB=0"
            if (!(Select-String -LiteralPath "$serverDir/Server.log" -SimpleMatch $evidence -Quiet)) {
                throw "Missing capabilities check at phase $stage"
            }
        }
    }
    $logs = @("$serverDir/Server.log","$base/ViewerA/*.log","$base/ViewerB/ViewerB.log")
    if ($threeViewers) { $logs += "$base/ViewerC/ViewerC.log" }
    if ($restartB) { $logs += "$base/ViewerB/Rejoin$rejoinB.log" }
    if ($Cluster) { $logs += "$secondDir/Second.log" }
    Select-String -Path $logs `
        -Pattern 'ACTION_|PROTECTED_(SERVER_PASS|PHASE|RELEASE_PASS|TRACK|WALK|GUN_)|SLOT_CHECK|COLORWHEEL_WORLD_|SUBMISSION_|CLUSTER_|HANDOFF_|BURST_SEND|RETRY_PROBE|REUSE_PASS|AVATAR_(ARM|SELECTOR|RELOAD|RELEASE)|MIXED_AVATAR|FWY2_|WORKBENCH_|IRIS_|COMBINED_|SHARED_|SPLIT_|HOT_' | ForEach-Object { $_.Line }
} finally {
    if ($offline) { $offline.Dispose() }
    foreach ($proc in $procs) {
        if (!$proc.HasExited -and !$proc.WaitForExit(3000)) { Stop-Process -InputObject $proc -ErrorAction SilentlyContinue }
    }
    if ($pgFixture -and (Test-Path "$db/postmaster.pid")) {
        & "$PgBin/pg_ctl.exe" -D $db -m fast -w stop
        if ($LASTEXITCODE) { throw 'Failed to stop disposable database' }
    }
    if ($Tls) { Remove-Item -LiteralPath "$db/server.key" -ErrorAction SilentlyContinue }
}
