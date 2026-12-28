# PowerShell 7 on Windows x64. Keep all work and screenshots in a fresh, ignored run directory.
[CmdletBinding()]
param([string] $Gradle, [string[]] $GradleArgs = @())
$ErrorActionPreference = 'Stop'
# This dedicated test instance never joins a configured skin database.
if ($env:FW_PG_HOST) { throw 'Use a development shell without FW_PG_HOST for this isolated probe.' }
$root = (Resolve-Path "$PSScriptRoot/../../../..").Path
if (!$Gradle) { $Gradle = Join-Path $root 'gradlew.bat' }
$test = [guid]::NewGuid().ToString('N').Substring(0,12)
$base = Join-Path $root "neoforge/run/s2c/$test"
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
try {
    $listener.Start()
    $port = $listener.LocalEndpoint.Port
} finally {
    $listener.Stop()
}
Write-Host "S2C run: $base"
& $Gradle -p $root --no-configuration-cache --console=plain -I "$PSScriptRoot/prepare.gradle" @GradleArgs `
    "-Ps2cRun=$test" "-Ps2cPort=$port" :flywheel-neoforge:runS2cServer `
    :flywheel-neoforge:runS2cViewerA :flywheel-neoforge:runS2cViewerB
if ($LASTEXITCODE) { throw 'Could not prepare the three NeoForge launches' }
if (Test-Path -LiteralPath "$base/Server/server.properties") { throw 'Test requires a fresh directory' }
@"
server-ip=127.0.0.1
server-port=$port
online-mode=false
enable-status=true
enforce-secure-profile=false
enable-rcon=false
enable-query=false
max-players=2
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
generate-structures=false
difficulty=peaceful
spawn-monsters=false
view-distance=4
simulation-distance=4
spawn-protection=0
pause-when-empty-seconds=0
level-seed=4512
"@ |Set-Content -Encoding ascii "$base/Server/server.properties"
foreach ($role in 'ViewerA','ViewerB') {
    $dir = Join-Path $base $role
    $null = New-Item -Path "$dir/config" -ItemType Directory -Force
    'earlyWindowControl = false' | Set-Content -Encoding ascii "$dir/config/fml.toml"
@"
onboardAccessibility:false
pauseOnLostFocus:false
skipMultiplayerWarning:true
renderDistance:4
simulationDistance:5
enableVsync:false
maxFps:45
guiScale:2
tutorialStep:none
showAutosaveIndicator:false
soundCategory_master:0.0
bobView:false
inactivityFpsLimit:"minimized"
overrideWidth:854
overrideHeight:480
"@|Set-Content -Encoding ascii "$dir/options.txt"
}

function Start-ViewerProbeProcess([string] $role, [string] $logName = $role) {
    $dir = Join-Path $base $role
    $conf = Get-Content "$dir/launch.json" -Raw | ConvertFrom-Json
    $argsList = @('-Xmx1450m','-XX:ActiveProcessorCount=3') + @($conf.args | ForEach-Object { '"' + $_ + '"' })
    Start-Process -FilePath $conf.java -ArgumentList $argsList -WorkingDirectory $dir `
        -RedirectStandardOutput "$base/$logName.log" -RedirectStandardError "$base/$logName.err" `
        -WindowStyle Hidden -PassThru
}

$procs = @()
try {
    $procs += Start-ViewerProbeProcess 'Server'
    $stop = (Get-Date).AddMinutes(3)
    while (!(Test-Path "$base/server.ready")) {
        if ($procs[0].HasExited -or (Get-Date) -gt $stop) { throw 'Server startup failed' }
        Start-Sleep -Milliseconds 500
    }
    $procs += Start-ViewerProbeProcess 'ViewerA'
    $procs += Start-ViewerProbeProcess 'ViewerB'
    $stop = (Get-Date).AddMinutes(5)
    while (!(Test-Path "$base/server.pass")) {
        if (@(Get-ChildItem "$base/FAIL-*").Count -gt 0 -or $procs[0].HasExited -or (Get-Date) -gt $stop) {
            throw 'Probe failed. See Server, ViewerA, ViewerB and Rejoined logs in the run directory.'
        }
        if ($procs[1].HasExited -and $procs.Count -eq 3) {
            if ($procs[1].ExitCode -ne 0 -or !(Test-Path "$base/ViewerA.restart")) { throw 'A stopped before reconnect' }
            if (Test-Path "$base/ViewerB.ack5") { $procs += Start-ViewerProbeProcess 'ViewerA' 'Rejoined' }
        }
        if ($procs[2].HasExited -and !(Test-Path "$base/ViewerB.pass")) { throw 'Unexpected exit of B' }
        if ($procs.Count -eq 4 -and $procs[3].HasExited -and !(Test-Path "$base/ViewerA.pass")) {
            throw 'Unexpected exit of reconnected A'
        }
        Start-Sleep -Milliseconds 500
    }
    if ($procs.Count -ne 4 -or !(Test-Path "$base/ViewerA.pass") -or !(Test-Path "$base/ViewerB.pass")) {
        throw 'Expected both clients to complete after reconnect'
    }
    foreach ($proc in $procs) {
        if (!$proc.WaitForExit(20000) -or $proc.ExitCode -ne 0) { throw 'Abnormal exit after assertions' }
    }
    foreach ($role in 'Server','ViewerA','Rejoined','ViewerB') {
        Get-Content "$base/$role.log" | Select-String 'S2C_.*PASS|S2C_CLIENT_PHASE|S2C_UPDATE'
    }
} finally {
    foreach ($proc in $procs) {
        if (!$proc.HasExited -and !$proc.WaitForExit(5000)) { Stop-Process -InputObject $proc -ErrorAction SilentlyContinue }
    }
}
