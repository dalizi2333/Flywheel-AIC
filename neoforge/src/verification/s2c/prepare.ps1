# Dot-sourced by the two independent multiplayer probes. Use a private world and loopback port.
# The caller supplies $Gradle and $GradleArgs. No configured database is reused.
param([switch] $ThirdViewer, [switch] $ServerOnly)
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
$viewers = @('ViewerA','ViewerB')
if ($ThirdViewer) { $viewers += 'ViewerC' }
$clientTasks = @($viewers | ForEach-Object { ":flywheel-neoforge:runS2c$_" })
if ($ServerOnly) { $clientTasks = @() }
& $Gradle -p $root --no-configuration-cache --console=plain -I "$PSScriptRoot/prepare.gradle" @GradleArgs `
    "-Ps2cRun=$test" "-Ps2cPort=$port" :flywheel-neoforge:runS2cServer @clientTasks
if ($LASTEXITCODE) { throw 'Could not prepare NeoForge launches' }
if (Test-Path -LiteralPath "$base/Server/server.properties") { throw 'Test requires a fresh directory' }
@"
server-ip=127.0.0.1
server-port=$port
online-mode=false
enable-status=true
enforce-secure-profile=false
enable-rcon=false
enable-query=false
max-players=$($viewers.Count)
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
if ($ServerOnly) { return }
foreach ($role in $viewers) {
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

function Start-ViewerProbeProcess([string] $role, [string] $logName = $role, [hashtable] $Variables = @{}, [switch] $Isolate) {
    $dir = Join-Path $base $role
    $conf = Get-Content "$dir/launch.json" -Raw | ConvertFrom-Json
    $argsList = @('-Xmx1450m','-XX:ActiveProcessorCount=3') + @($conf.args | ForEach-Object { '"' + $_ + '"' })
    $logs = $base
    $overrides = @{}
    if ($Isolate) {
        $logs = $dir
        if (Test-Path "$dir/writes.jfc") {
            $argsList = @("-XX:StartFlightRecording=settings=writes.jfc,filename=$logName.jfr,dumponexit=true") + $argsList
        }
        $null = New-Item "$dir/tmp" -ItemType Directory -Force
        $Variables.TEMP = $Variables.TMP = "$dir/tmp"
        $overrides.Environment = $Variables
        $argsList = @("`"-Djava.io.tmpdir=$dir/tmp`"") + $argsList
    }
    Start-Process @overrides -FilePath $conf.java -ArgumentList $argsList -WorkingDirectory $dir `
        -RedirectStandardOutput "$logs/$logName.log" -RedirectStandardError "$logs/$logName.err" `
        -WindowStyle Hidden -PassThru
}
