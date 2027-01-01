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
# A second server may first load a class minutes after the clients. Use one immutable set
# of local classes, resources and run arguments even while other Gradle builds are running.
function Copy-ProbeInputs {
    $snapshot = Join-Path $base 'inputs'
    $null = New-Item -Path $snapshot -ItemType Directory
    $folders = @{}
    $roles = @('Server')
    if (!$ServerOnly) { $roles += $viewers }
    foreach ($role in $roles) {
        $launch = Join-Path $base "$role/launch.json"
        $classpath = Join-Path $base "$role/classpath.txt"
        $data = Get-Content -LiteralPath $launch -Raw | ConvertFrom-Json
        $cp = Get-Content -LiteralPath $classpath -Raw
        for ($i = 0; $i -lt $data.args.Count; $i++) {
            $arg = $data.args[$i]
            if ($arg.StartsWith('-Dfml.modFolders=')) {
                $entries = $arg.Substring('-Dfml.modFolders='.Length).Split([IO.Path]::PathSeparator)
                for ($j = 0; $j -lt $entries.Count; $j++) {
                    $id, $path = $entries[$j] -split '%%', 2
                    if (!$path -or !(Test-Path -LiteralPath $path -PathType Container)) { continue }
                    if (!$folders.ContainsKey($path)) {
                        $frozen = Join-Path $snapshot "mod-$($folders.Count)"
                        Copy-Item -LiteralPath $path -Destination $frozen -Recurse
                        $folders[$path] = $frozen
                    }
                    $entries[$j] = "$id%%$($folders[$path])"
                    $cp = $cp.Replace($path.Replace('\','/'), $folders[$path].Replace('\','/'))
                }
                $data.args[$i] = '-Dfml.modFolders=' + ($entries -join [IO.Path]::PathSeparator)
            } elseif ($arg -match '^@(.+Run(Vm|Program)Args\.txt)$') {
                $source = $Matches[1].Replace('\\','\')
                # The title-screen test identifies the program argument file to strip the multiplayer shortcut.
                $dest = Join-Path $snapshot "$role-$i-$(Split-Path -Leaf $source)"
                Copy-Item -LiteralPath $source -Destination $dest
                if ($role -ne 'Server' -and $source.EndsWith('RunProgramArgs.txt') -and
                        "127.0.0.1:$port" -notin (Get-Content -LiteralPath $dest)) {
                    throw "Incorrect loopback address for $role in the captured ModDev inputs"
                }
                $data.args[$i] = '@' + $dest.Replace('\','/')
            }
        }
        Set-Content -LiteralPath $classpath -Value $cp -Encoding utf8 -NoNewline
        $data | ConvertTo-Json -Compress | Set-Content -LiteralPath $launch -Encoding utf8
    }
    if (!$folders.Count) { throw 'No development mod inputs were captured' }
    Write-Host "S2C_INPUTS_SNAPSHOT folders=$($folders.Count) roles=$($roles.Count)"
}
# ModDev uses shared Run*Args files under the build directory. Another probe
# must not rewrite them between this Gradle invocation and Copy-ProbeInputs.
# Release the preparation lock before starting any game processes.
$key = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($root.ToLowerInvariant())))
$launchLock = [Threading.Mutex]::new($false, "FlywheelAic-S2C-$key")
$owned = $false
try {
    try { $owned = $launchLock.WaitOne([TimeSpan]::FromMinutes(10)) }
    catch [Threading.AbandonedMutexException] { $owned = $true }
    if (!$owned) { throw 'Timed out waiting to prepare the shared ModDev inputs' }
    & $Gradle -p $root --no-configuration-cache --console=plain -I "$PSScriptRoot/prepare.gradle" @GradleArgs `
        "-Ps2cRun=$test" "-Ps2cPort=$port" :flywheel-neoforge:runS2cServer @clientTasks
    if ($LASTEXITCODE) { throw 'Could not prepare NeoForge launches' }
    Copy-ProbeInputs
} finally {
    if ($owned) { $launchLock.ReleaseMutex() }
    $launchLock.Dispose()
}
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

function Start-ViewerProbeProcess([string] $role, [string] $logName = $role, [hashtable] $Variables = @{}, [switch] $Isolate,
                                  [ValidateRange(512,16384)][int] $HeapMiB = 1450) {
    $dir = Join-Path $base $role
    $conf = Get-Content "$dir/launch.json" -Raw | ConvertFrom-Json
    $argsList = @("-Xmx${HeapMiB}m",'-XX:ActiveProcessorCount=3') + @($conf.args | ForEach-Object { '"' + $_ + '"' })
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
