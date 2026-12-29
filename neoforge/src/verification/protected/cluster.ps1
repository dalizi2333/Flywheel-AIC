# Dot-sourced by run.ps1. Only the short-lived operator processes get the setup or writer password.
function Invoke-ClusterOperator([int] $Stage) {
    $environment = @{
        FW_PG_HOST=$vars.FW_PG_HOST; FW_PG_PORT="$dbPort"; FW_PG_DATABASE='postgres'
        FW_PG_USER='probe_writer'; FW_PG_PASSWORD=$writerPassword; FW_REALM="probe_$test"
    }
    if ($Tls) {
        $environment.FW_PG_ROOT_CERT = if ($Stage -eq -3) { "$db/untrusted.crt" } else { $vars.FW_PG_ROOT_CERT }
    }
    if ($Realms -and $Stage -in 3,4,5) { $environment.FW_REALM += '_second' }
    if ($Stage -eq -1) {
        $environment.FW_PG_USER = 'postgres'
        $environment.FW_PG_PASSWORD = $vars.FW_PG_PASSWORD
        $environment.SETUP_READER = $readerPassword
        $environment.SETUP_WRITER = $writerPassword
        if ($Handoff) { $environment.SETUP_HOST = $inventoryPassword }
    }
    $process = Start-Process -FilePath $operatorJava -WorkingDirectory $serverDir -WindowStyle Hidden -PassThru `
        -ArgumentList @('-Xmx128m','-XX:ActiveProcessorCount=2','-Duser.language=en','-cp',"`"$operatorCp`"",'dev.engine_room.flywheel.protectedprobe.ClusterOperator',"$Stage") `
        -Environment $environment -RedirectStandardOutput "$serverDir/operator$Stage.log" -RedirectStandardError "$serverDir/operator$Stage.err"
    if (!$process.WaitForExit(30000)) {
        Stop-Process -InputObject $process -ErrorAction SilentlyContinue
        throw "Cluster operator timeout at $Stage"
    }
    if ($process.ExitCode) { throw "Cluster operator failed at $Stage. Inspect Server/operator$Stage.err" }
}

$operatorJava = (Get-Content -LiteralPath "$serverDir/launch.json" -Raw | ConvertFrom-Json).java
$jdbc = @((Get-Content -LiteralPath "$serverDir/classpath.txt" -Raw) -split ';' | Where-Object { $_ -match '[/\\]postgresql-[\d.]+\.jar$' })
if ($jdbc.Count -ne 1 -or !(Test-Path -LiteralPath $jdbc[0])) { throw 'Expected one PostgreSQL driver on the game classpath' }
$operatorCp = @("$root/neoforge/build/classes/java/api","$root/neoforge/build/classes/java/protectedProbe",
    "$root/neoforge/build/resources/main",$jdbc[0]) -join [IO.Path]::PathSeparator
$readerPassword = [Security.Cryptography.RandomNumberGenerator]::GetHexString(48)
$writerPassword = [Security.Cryptography.RandomNumberGenerator]::GetHexString(48)
if ($Handoff) { $inventoryPassword = [Security.Cryptography.RandomNumberGenerator]::GetHexString(48) }

function Test-DatabaseRecovery {
    $classes = (New-Item -ItemType Directory -Path "$serverDir/recovery-classes").FullName
    $libs = @((Get-Content "$serverDir/classpath.txt" -Raw) -split ';' |
        Where-Object { $_ -match '[/\\](sqlite-jdbc|slf4j-api|gson|toml|core)-[\d.]+\.jar$' })
    $cp = @($classes,"$root/neoforge/build/classes/java/main",$operatorCp) + $libs -join [IO.Path]::PathSeparator
    $compiler = Join-Path (Split-Path $operatorJava) 'javac.exe'
    & $compiler -proc:none -encoding UTF-8 -d $classes -cp $cp "$PSScriptRoot/../database/DatabaseRecovery.java"
    if ($LASTEXITCODE) { throw 'Cannot compile database recovery probe' }
    $process = Start-Process -FilePath $operatorJava -WorkingDirectory $serverDir -WindowStyle Hidden -PassThru `
        -ArgumentList @('-Xmx128m','-XX:ActiveProcessorCount=2','-cp',"`"$cp`"",'dev.engine_room.flywheel.impl.DatabaseRecovery') `
        -Environment $vars -RedirectStandardOutput "$serverDir/recovery.log" -RedirectStandardError "$serverDir/recovery.err"
    if (!$process.WaitForExit(60000)) {
        Stop-Process -InputObject $process -ErrorAction SilentlyContinue
        throw 'Database recovery probe timed out'
    }
    if ($process.ExitCode -or !(Select-String -Quiet -LiteralPath "$serverDir/recovery.log" -Pattern 'DATABASE_RECOVERY_PASS') -or
            !(Select-String -Quiet -LiteralPath "$serverDir/recovery.log" -Pattern 'DATABASE_RECONNECT_PASS')) {
        throw 'Database startup/recovery failed. Inspect Server/recovery.err'
    }
    Get-Content "$serverDir/recovery.log"
}

function Assert-ClusterEvidence {
    $source = Get-Content -LiteralPath "$serverDir/Server.log"
    $destination = Get-Content -LiteralPath "$secondDir/Second.log"
    $all = $source + $destination
    if ($Tls) {
        if (!(Select-String -Quiet -LiteralPath "$serverDir/operator-3.log" -Pattern 'CLUSTER_TLS_REJECT authority') -or
                !(Select-String -Quiet -LiteralPath "$serverDir/operator-2.log" -Pattern 'CLUSTER_TLS_REJECT hostname') -or
                @($all -match 'CLUSTER_READER .* transport=TLSv1\.[23]').Count -ne 2) {
            throw 'Missing TLS rejection or encrypted connections'
        }
        Write-Host 'CLUSTER_TLS_PASS mode=verify-full rejected=authority,hostname readers=2'
    }
    foreach ($lines in $source,$destination) {
        if (@($lines -match 'CLUSTER_READER role=probe_reader denied=9 ').Count -ne 1 -or
            @($lines -match 'PROTECTED_CLUSTER_IDLE .* noLookups=true noPackets=true').Count -ne 1 -or
            @($lines -match 'PROTECTED_SERVER_PASS .* B models=0 bytes=0 clears=0').Count -ne 1) {
            throw 'Incomplete cluster read-only, idle or denied-viewer checks'
        }
    }
    if (!$Handoff) { return }
    $id = (Get-Content "$base/instance" -Raw).Trim()
    $issue = @($all -match 'HANDOFF_ISSUE ')
    if ($issue.Count -ne 1 -or $issue[0] -notmatch "HANDOFF_ISSUE id=$id serial=([a-f0-9-]{36})") {
        throw 'Expected a single marked gun'
    }
    $serial = [guid]::Parse($Matches[1])
    if (@($source -match 'HANDOFF_PUBLISH leg=3 offline=2 sourceEmpty=2 unpublishedClaims=0').Count -ne 1 -or
        @($destination -match 'HANDOFF_PUBLISH leg=6 offline=2 sourceEmpty=2 unpublishedClaims=0').Count -ne 1 -or
        @($destination -match "HANDOFF_RESTORE phase=3 carrier=ViewerA serial=$serial .* rollback=true replay=0").Count -ne 1 -or
        @($source -match "HANDOFF_RESTORE phase=6 carrier=ViewerB serial=$serial .* rollback=true replay=0").Count -ne 1 -or
        @($destination -match "HANDOFF_SAVED server=2 carrier=none serial=$serial pending=0").Count -ne 1 -or
        @($source -match "HANDOFF_SAVED server=1 carrier=ViewerB serial=$serial pending=0").Count -ne 1) {
        throw 'Invalid inventory transfer, rollback, replay or final player save'
    }
    $drop = @($destination -match 'PROTECTED_GUN_DROP ')
    if ($drop.Count -ne 1 -or $drop[0] -notmatch "entity=([a-f0-9-]{36}) marker=flywheel:instance/$id" -or
        @($destination -match "PROTECTED_GUN_PICKUP entity=$($Matches[1]) marker=flywheel:instance/$id owner=").Count -ne 1) {
        throw 'The pickup must match the original drop'
    }
    $aLog = Get-Content -LiteralPath "$base/ViewerA/ViewerA.log"
    $bLog = Get-Content -LiteralPath "$base/ViewerB/ViewerB.log"
    foreach ($step in 0..7) {
        $grant = [int]($step -notin 1,7 -and !($Realms -and $step -eq 3))
        $body = $handoffAvatar -and $step -ne 4 -and !($Realms -and $step -eq 3)
        $mask = $grant + 2 * [int]$body
        if (@($all -match "HANDOFF_PHASE .* phase=$step grant=$mask .* Bbytes=0").Count -ne 1 -or
            @($aLog -match "CLUSTER_PHASE ViewerA phase=$step .* mask=$mask ").Count -ne 1 -or
            @($bLog -match "CLUSTER_PHASE ViewerB phase=$step .* mask=0 X/Y=0 none ").Count -ne 1) {
            throw "Missing handoff checkpoint $step"
        }
        if ($handoffAvatar -and (@($aLog -match "HANDOFF_AVATAR ViewerA phase=$step enabled=$body ").Count -ne 1 -or
            @($bLog -match "HANDOFF_AVATAR ViewerB phase=$step enabled=false ").Count -ne 1)) {
            throw "Missing independent avatar checkpoint $step"
        }
        if ($body -and $IrisFixture -and @($aLog -match "HANDOFF_PIXELS phase=$step changed=\d+ retained=\d+").Count -ne 1) {
            throw "Missing YSM colour at frame end for phase $step"
        }
        if ($IrisFixture -and @($aLog -match "HANDOFF_IRIS phase=$step installed=$([bool]$grant) pack=$([regex]::Escape($pack))").Count -ne 1) {
            throw "Missing Iris checkpoint $step"
        }
    }
    $bodies = if (!$handoffAvatar) { 0 } elseif ($Realms) { 3 } else { 4 }
    $total = 4 + $bodies
    $clears = 2 + [int]($handoffAvatar -and !$Realms)
    $bytesA = 4 * $length + $bodies * [long]$avatarLength
    if (@($aLog -match 'CLUSTER_RELEASE ViewerA ').Count -ne 3 -or @($bLog -match 'CLUSTER_RELEASE ViewerB .* models=0 clears=0').Count -ne 3 -or
        !($aLog -match "CLUSTER_RELEASE ViewerA phase=7 .* models=$total clears=$clears") -or ($bLog -match 'ITEM_MAPS_PASS ')) {
        throw 'Wrong session releases'
    }
    if ($material -and (@($aLog -match 'ITEM_MAPS_PASS ').Count -ne 4 -or @($aLog -match 'ITEM_MAPS_RELEASE closed=2').Count -ne 4)) {
        throw 'Every FWS2 delivery must mount and retire one material pair'
    }
    if ($handoffAvatar -and (@($aLog -match 'AVATAR_RELEASE revision=').Count -ne $bodies -or
            @($aLog -match 'HANDOFF_BODY_RELEASE .* closed=true').Count -ne $bodies)) {
        throw 'Missing YSM resource releases'
    }
    Write-Host "HANDOFF_PASS realms=$Realms issued=1 transfers=2 pending=0 gunsA=4 bodiesA=$bodies bytesA=$bytesA bytesB=0"
}

# The second server gets only a launch configuration, TaCZ and the public gun pack.
$secondDir = "$base/Second"
$null = New-Item -ItemType Directory -Path $secondDir
foreach ($file in 'launch.json','classpath.txt') {
    Copy-Item -LiteralPath "$serverDir/$file" -Destination $secondDir
}
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
try {
    $listener.Start()
    $secondaryPort = $listener.LocalEndpoint.Port
} finally {
    $listener.Stop()
}
if ($secondaryPort -eq $port) { throw 'Port collision, retry the run' }
(Get-Content -LiteralPath "$serverDir/server.properties") -replace '^server-port=[0-9]+$',"server-port=$secondaryPort" |
    Set-Content -Encoding ascii "$secondDir/server.properties"
$port | Set-Content -Encoding ascii "$base/primary.port"
$secondaryPort | Set-Content -Encoding ascii "$base/secondary.port"
$null = New-Item -ItemType File -Path "$base/cluster"
if ($Realms) { $null = New-Item -ItemType File -Path "$base/realms" }
$digest | Set-Content -Encoding ascii "$base/hash-x"
if ($Handoff) {
    $null = New-Item -ItemType File -Path "$base/handoff"
    function Get-ClusterReceipt([string] $Role,[int] $Stage) {
        if ($Role -eq 'ViewerB') { if ($handoffAvatar) { return '0 none 0 none' } else { return '0 none' } }
        $count = if ($Realms) { @(1,1,2,2,3,3,4,4)[$Stage] } else { @(1,1,2,3,3,3,4,4)[$Stage] }
        $result = "$($count * $length) $digest"
        if ($handoffAvatar) {
            $bodies = if ($Realms) { @(1,1,1,1,1,2,3,3)[$Stage] } else { @(1,1,1,2,2,3,4,4)[$Stage] }
            $result += " $($bodies * $avatarLength) $avatarDigest"
        }
        return $result
    }
    return
}
[guid]::NewGuid().ToString() | Set-Content -Encoding ascii "$base/other"

# Derive a second FWS1 fixture on S1. Cool the ARGB palette and icon. Adjust green so this is distinct even after RGBA/BGRA repacking.
$variant = "$serverDir/variant.fwskin"
$bytes = [IO.File]::ReadAllBytes($serverAsset)
if ($bytes.Length -lt 5125 -or $bytes.Length -gt 180224) { throw 'Unexpected FWS1 size' }
for ($i=5; $i -lt 5124; $i+=4) {
    $bytes[$i],$bytes[$i+2] = $bytes[$i+2],$bytes[$i]
    $bytes[$i+1] = (3 * $bytes[$i+1]) -shr 2
}
[IO.File]::WriteAllBytes($variant,$bytes)
$bytes = $null
$digestY = (Get-FileHash -LiteralPath $variant).Hash.ToLowerInvariant()
if ($digest -eq $digestY) { throw 'Expected two distinct colourways' }
$digestY | Set-Content -Encoding ascii "$base/hash-y"

function Get-ClusterReceipt([string] $Role,[int] $Stage) {
    if ($Role -eq 'ViewerB') { return '0 none 0 none' }
    $x = if ($Realms) { @(1,1,2,2,3,3,4,4)[$Stage] } else { @(1,1,2,3,3,3,3,4)[$Stage] }
    $y = if ($Realms) { @(1,1,1,1,1,1,2,2)[$Stage] } else { @(1,1,1,1,2,2,3,3)[$Stage] }
    return "$($x * $length) $digest $($y * $length) $digestY"
}
