#Requires -Version 7.2
# Each round launches six fresh clients serially. Build runtimeBundle first.
[CmdletBinding()]
param(
    [ValidateSet(1,2,3)][int] $Round = 1,
    [ValidatePattern('^[A-Za-z0-9][A-Za-z0-9_-]{0,60}$')][string] $Name = "round-$Round",
    [string] $JavaHome = $env:JAVA_HOME,
    [int] $MinimumFreeMiB = 0,
    [switch] $CheckOnly
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
if (!$JavaHome) { throw 'Set JAVA_HOME to a JDK 25 installation or pass -JavaHome' }
$jdk = (Resolve-Path -LiteralPath $JavaHome).Path
$project = (Resolve-Path -LiteralPath "$PSScriptRoot/../../..").Path
$reports = Join-Path $project 'neoforge/build/reports/webui'
$published = Join-Path $reports $Name
$webui = Join-Path $project 'standalone/webui'
$jars = @(Get-ChildItem -Path "$webui/build/runtime/*-runtime.jar" -File)
if ($jars.Count -ne 1) { throw 'Run gradlew.bat runtimeBundle in standalone/webui first' }
$runtime = $jars[0].FullName
$jarSHA = (Get-FileHash -LiteralPath $runtime).Hash
$series = if ($Round -eq 1) { @(0,32,256) } elseif ($Round -eq 2) { @(32,256,0) } else { @(256,0,32) }
$games = if ($Round -eq 2) { @('webUiTestCompat','webUiTest') } else { @('webUiTest','webUiTestCompat') }
$parts = @('.txt','.png','-resized.png','-latency.csv','-early.csv')
$files = foreach ($game in $games) { foreach ($part in $parts) { $game + $part } }
$context = [Collections.Generic.List[string]]::new()
$startup = [Collections.Generic.List[object]]::new()

function Assert-UiArtifacts {
    if ((Get-FileHash -LiteralPath $runtime).Hash -ne $jarSHA) { throw "Unexpected JAR $runtime" }
}

function Get-UiProfile([int]$Count) {
    if ($Count) { return "preheat$Count" }
    return 'default'
}

function Add-UiObservation([string]$Message) {
    $entry = "UTC $([DateTime]::UtcNow.ToString('o')) $Message"
    $context.Add($entry)
    Write-Host $entry
}

function Test-UiResults([string]$Directory, [string]$Game, [int]$Heat) {
    $text = Get-Content -LiteralPath "$Directory/$Game.txt" -Encoding UTF8
    $compat = ($Game -eq 'webUiTestCompat').ToString().ToLowerInvariant()
    if (!($text -match "^PASS Web UI, Sodium\+Iris=$compat,.*preheat=$Heat,.*released=2,.*cancelled=1") -or
            !($text -match '^PASS held :active') -or !($text -match '^shutdown=complete')) {
        throw "Unexpected result for $Game with $Heat startup clicks"
    }
    $early = @(Import-Csv -LiteralPath "$Directory/$Game-early.csv")
    $warm = @(Import-Csv -LiteralPath "$Directory/$Game-latency.csv")
    if (($early.mode -join ',') -ne 'click,click,enter,click' -or $warm.Count -ne 280) { throw "Bad rows for $Game" }
    foreach ($kind in 'hover','click') {
        $group = @($warm | Where-Object mode -eq $kind)
        if (@($group | Where-Object phase -eq 'warmup').Count -ne 20 -or
                @($group | Where-Object phase -eq 'sample').Count -ne 120) { throw "Bad 20+120 sample $Game $kind" }
    }
    foreach ($r in ($early + $warm)) {
        [long[]]$ts = @($r.input_ns,$r.first_input_ns,$r.first_start_ns,$r.first_ready_ns,$r.first_received_ns,
                $r.first_draw_start_ns,$r.first_draw_end_ns,$r.first_composite_ns,$r.stable_composite_ns)
        for ($i = 1; $i -lt $ts.Length; $i++) {
            if ($ts[$i] -lt $ts[$i-1]) { throw "Non-monotonic $Game $($r.mode) round $($r.round)" }
        }
        if ([long]$r.total_upload_bytes -lt 1 -or [int]$r.draws -lt 1 -or
                [int]$r.total_gl_draw_calls -lt [int]$r.draws -or [int]$r.frames -lt [int]$r.draws) {
            throw "Incomplete GPU or frame counters for $Game"
        }
    }
}

function Get-UiTimestamp([string[]]$Lines, [string]$Pattern) {
    $event = @($Lines -match $Pattern)[0]
    if ($event -notmatch '^\[[^ ]+ (\d\d:\d\d:\d\d\.\d\d\d)\]') { throw "Missing event $Pattern" }
    return [TimeSpan]::ParseExact($Matches[1], 'hh\:mm\:ss\.fff', [Globalization.CultureInfo]::InvariantCulture)
}

function Get-UiElapsedMs([TimeSpan]$Start, [TimeSpan]$End) {
    if ($End -lt $Start) { $End = $End.Add([TimeSpan]::FromDays(1)) }
    return [long]($End - $Start).TotalMilliseconds
}

function Add-UiStartup([string]$Game, [string]$Profile, [int]$Heat) {
    $log = Get-Content -LiteralPath "$project/neoforge/run/$Game/logs/debug.log" -Encoding UTF8
    $result = @(Get-Content -LiteralPath "$reports/$Game.txt")[0]
    $evidence = @($log -match 'PASS Web UI, Sodium\+Iris=')[0]
    if (!$evidence.EndsWith($result) -or $result -notmatch 'loading frames=(\d+),') { throw "Wrong debug log $Game" }
    $frameCount = $Matches[1]
    $t0 = Get-UiTimestamp $log 'JVM Uptime at startup'
    $mod = Get-UiTimestamp $log 'NeoForge mod loading, version'
    $reload = Get-UiTimestamp $log 'Reloading ResourceManager'
    $cancel = Get-UiTimestamp $log 'Cancelled the first page'
    $draw = Get-UiTimestamp $log 'Web UI INITIAL drew'
    $shutdown = Get-UiTimestamp $log 'WebPage shutdown complete'
    $client = if ($Game -eq 'webUiTest') { 'native' } else { 'sodium-iris' }
    $format = 'hh\:mm\:ss\.fff'
    $startup.Add([pscustomobject][ordered]@{
        config=$Profile; host=$client; preheat=$Heat; loading_frames=$frameCount
        startup_log=$t0.ToString($format); neoforge_mod_loading=$mod.ToString($format)
        resource_reload=$reload.ToString($format); cancel_reopen=$cancel.ToString($format)
        first_paint=$draw.ToString($format); shutdown=$shutdown.ToString($format)
        startup_log_to_first_paint_ms=Get-UiElapsedMs $t0 $draw
        mod_marker_to_cancel_ms=Get-UiElapsedMs $mod $cancel
        cancel_to_first_paint_ms=Get-UiElapsedMs $cancel $draw
    })
}

function Invoke-UiClients([int]$Heat) {
    $label = Get-UiProfile $Heat
    $destination = Join-Path $staging $label
    $context.Clear()
    $context.Add("Independent process round $Round. Startup click count $Heat. Schedule $($series -join ', '), order $($games -join ', ').")
    $context.Add('Two fresh clients. Shader pack disabled. Four early inputs, then 20 warmups and 120 samples each for hover and click.')
    $context.Add('Post stamps precede counter reads. No pixel readback during samples. The observations do not time GPU completion or display scan-out.')
    $context.Add('The warm-up uses a separate bundled demo on the loader FIFO. It overlaps game startup. The debug log cannot isolate warm-up duration.')
    $context.Add('Startup times are recorded as local debug log timestamps. Physical memory samples are system-wide. Working set is for the full client.')
    $memory = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
    $interactive = @(Get-Process java -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -like 'Minecraft*' })
    $benchmarks = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'LatencyBench|AsyncBench|StageBench' })
    if ($interactive.Count -or $benchmarks.Count -or $memory / 1024 -lt $MinimumFreeMiB) { throw "Check active games or benchmarks and free RAM ($memory KiB)" }
    Assert-UiArtifacts
    Add-UiObservation "$label prelaunch free=$memory KiB, active game windows=0, matching benchmark JVMs=0, runtime SHA256=$jarSHA"
    $arguments = @('--offline','--no-daemon','--max-workers=2','--console=plain',
            '-Dorg.gradle.jvmargs=-Xmx1536M --enable-native-access=ALL-UNNAMED','-PflywheelWebUi')
    if ($Heat) { $arguments += "-PflywheelWebUiPreheat=$Heat" }
    foreach ($game in $games) {
        $arguments += ':flywheel-neoforge:run' + $game.Substring(0,1).ToUpperInvariant() + $game.Substring(1)
    }
    $context.Add('Gradle arguments ' + ($arguments -join ' '))
    $log = Join-Path $attempt "$label.log"
    $observed = [Collections.Generic.List[string]]::new()
    $writer = [IO.StreamWriter]::new($log, $false, [Text.UTF8Encoding]::new($false))
    $writer.AutoFlush = $true
    try {
        & .\gradlew.bat @arguments 2>&1 | ForEach-Object {
            $line = $_.ToString()
            $writer.WriteLine($line)
            if ($line -match 'Game directory: .+[\\/](webUiTest(?:Compat)?)\s*$') { $observed.Add($Matches[1]) }
            if ($line -match 'NeoForge mod loading, version') {
                $actual = (Get-FileHash -LiteralPath $runtime).Hash
                $free = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
                $processes = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'webUiTest(Compat)?RunProgramArgs' })
                $resident = if ($processes.Count -eq 1) { [math]::Floor($processes[0].WorkingSetSize / 1024) } else { 'unavailable' }
                Add-UiObservation "$($observed[-1]) loading, free=$free KiB, working set=$resident KiB, runtime SHA256=$actual"
            }
        }
        $result = $LASTEXITCODE
    } finally {
        $writer.Dispose()
    }
    $free = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
    Add-UiObservation "$label exit=$result, free=$free KiB"
    if ($result -ne 0) { throw "Gradle failed. See $log" }
    Assert-UiArtifacts
    $events = Get-Content -LiteralPath $log -Encoding UTF8
    if (($observed -join ',') -ne ($games -join ',') -or !($events -match '^BUILD SUCCESSFUL') -or
            @($events -match 'WebPage shutdown complete').Count -ne 2 -or @($events -match 'Minecraft.*Stopping!').Count -ne 2 -or
            !($events -match 'Shaders are disabled because no valid shaderpack') -or
            ($events -match '/ERROR|/FATAL|GL Error|Exception in thread|AssertionError|BUILD FAILED')) {
        throw "Review game order or completion markers in $log"
    }
    if (@($context -match "loading,.*runtime SHA256=$jarSHA").Count -ne 2) { throw "Unexpected client runtime(s) $log" }
    foreach ($game in $games) {
        Test-UiResults $reports $game $Heat
        Add-UiStartup $game $label $Heat
    }
    [void][IO.Directory]::CreateDirectory($destination)
    foreach ($file in $files) {
        Copy-Item -LiteralPath "$reports/$file" -Destination $destination
        if ((Get-FileHash "$reports/$file").Hash -ne (Get-FileHash "$destination/$file").Hash) { throw "Copy failed $file" }
    }
    $context | Set-Content -LiteralPath "$destination/context.txt" -Encoding UTF8
    @("Runtime: $([IO.Path]::GetFileName($runtime))","SHA256: $jarSHA",
        "Runtime generated: $((Get-Item $runtime).LastWriteTime.ToString('yyyy-MM-dd HH:mm:ss zzz'))") |
        Set-Content -LiteralPath "$destination/runtime.txt" -Encoding UTF8
    & "$jdk/bin/java.exe" -Xmx128m -XX:ActiveProcessorCount=2 "$PSScriptRoot/CompareFrames.java" $destination
    if ($LASTEXITCODE) { throw "Pixel comparison failed for $label" }
}

$oldJava = $env:JAVA_HOME
$oldPath = $env:Path
Push-Location -LiteralPath $project
try {
    Assert-UiArtifacts
    foreach ($tool in @("$jdk/bin/java.exe", "$project/gradlew.bat", "$webui/bench/game.mjs", "$PSScriptRoot/CompareFrames.java")) {
        if (!(Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Missing local prerequisite $tool" }
    }
    [void](Get-Command node -CommandType Application -ErrorAction Stop)
    Write-Host "Schedule $($series -join ' -> ') with $($games -join ' -> '). Output $published"
    if ($CheckOnly) {
        if (Test-Path -LiteralPath $published) {
            foreach ($heat in $series) {
                $label = Get-UiProfile $heat
                foreach ($game in $games) { Test-UiResults "$published/$label" $game $heat }
                if (!(Select-String -LiteralPath "$published/$label/runtime.txt" -Pattern $jarSHA -SimpleMatch -Quiet)) {
                    throw "Unexpected runtime under $published/$label"
                }
            }
            Write-Host 'PASS existing client logs and runtime identifiers'
        }
        Write-Host "PASS prerequisites (no client started), runtime $jarSHA"
        return
    }
    if (Test-Path -LiteralPath $published) { throw "Will not replace existing reports at $published" }
    $env:JAVA_HOME = $jdk
    $env:Path = "$jdk\bin;$oldPath"
    $attempt = Join-Path "$webui/build/reports/game-bench" ("round-$Round-" + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssfff'))
    $staging = Join-Path $attempt 'reports'
    $backup = Join-Path $attempt 'originals'
    [void][IO.Directory]::CreateDirectory($staging)
    [void][IO.Directory]::CreateDirectory($backup)
    foreach ($file in $files) {
        if (!(Test-Path -LiteralPath "$reports/$file")) { continue }
        Copy-Item -LiteralPath "$reports/$file" -Destination $backup
        if ((Get-FileHash "$reports/$file").Hash -ne (Get-FileHash "$backup/$file").Hash) { throw "Backup failed $file" }
    }
    foreach ($heat in $series) {
        try {
            Invoke-UiClients $heat
        } finally {
            foreach ($file in $files) {
                if (!(Test-Path -LiteralPath "$backup/$file")) { continue }
                Copy-Item -LiteralPath "$backup/$file" -Destination "$reports/$file"
                if ((Get-FileHash "$backup/$file").Hash -ne (Get-FileHash "$reports/$file").Hash) { throw "Restore failed $file" }
            }
        }
        $startup | Export-Csv -LiteralPath "$staging/startup.csv" -Encoding UTF8 -UseQuotes AsNeeded
    }
    if ($startup.Count -ne 6) { throw 'Expected six actual starts' }
    Push-Location -LiteralPath $webui
    try {
        & node bench/game.mjs $staging > "$attempt/summary.txt"
        if ($LASTEXITCODE) { throw 'Summary failed' }
    } finally {
        Pop-Location
    }
    $table = Import-Csv -LiteralPath "$staging/game-timings.csv"
    if (@($table | Where-Object { $_.n -eq '120' -and $_.metric -eq 'firstComposite' }).Count -ne 12) {
        throw 'Expected twelve measured groups, each with 120 samples'
    }
    if (Test-Path -LiteralPath $published) { throw "Result path occupied $published" }
    Copy-Item -LiteralPath $staging -Destination $published -Recurse
    foreach ($item in Get-ChildItem -LiteralPath $staging -File -Recurse) {
        $relative = [IO.Path]::GetRelativePath($staging, $item.FullName)
        if ((Get-FileHash -LiteralPath "$published/$relative").Hash -ne (Get-FileHash -LiteralPath $item.FullName).Hash) {
            throw "Report mismatch $relative"
        }
    }
    Write-Host "PASS round $Round. Reports $published. Raw logs $attempt"
} finally {
    Pop-Location
    $env:JAVA_HOME = $oldJava
    $env:Path = $oldPath
}
