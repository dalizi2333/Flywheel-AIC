# Windows V9 workload. Keep pixel readback in a separate process from both timed runs.
param(
    [Parameter(Mandatory)][string]$Project,
    [string]$StageHome = (Join-Path $PSScriptRoot '../../build/install/stage'),
    [string]$Output = (Join-Path $PSScriptRoot ("../../build/ui-" + [guid]::NewGuid().ToString('N'))),
    [ValidateRange(1,10)][int]$Repeats = 1,
    [ValidateRange(1,1000000)][int]$Warmup = 512,
    [ValidateRange(100,1000000)][int]$Frames = 8192,
    [ValidateSet('0','30')][int[]]$SweepHz = @(0,30),
    [ValidateRange(1,1000000)][int]$MinimumRepaints = 120,
    [switch]$Bundled,
    [switch]$SkipCapture
)
$ErrorActionPreference = 'Stop'
$Project = (Resolve-Path -LiteralPath $Project).Path
$StageHome = (Resolve-Path -LiteralPath $StageHome).Path
$Output = [IO.Path]::GetFullPath($Output)
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$game = Join-Path $Output 'project'
if (Test-Path -LiteralPath $Output) { throw 'Use an unused directory for benchmark output.' }
$null = New-Item -ItemType Directory -Path $game
Write-Host "Stage benchmark files in $Output"
foreach ($item in @('game.json','pages.js','locales','dialogue','rehearsal.js','sunset.js','shaders',
        'cast.json','model','mare-faces.json','mare-io.fwskin')) {
    Copy-Item -LiteralPath (Join-Path $Project $item) -Destination $game -Recurse
}
if (!$Bundled) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'paired-ui.html') -Destination "$game/flywheel.html"
}
$common = @('--enable-native-access=ALL-UNNAMED', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
    '-Daic.mute=true', '-Daic.buttons=start', '-Daic.answers=-1,-1', '-Daic.time=1.95',
    '-cp', (Join-Path $StageHome 'lib/*'))
$main = 'dev.engine_room.flywheel.stage.Stage'
$inputFile = Join-Path $game 'game.json'
$page = if ($Bundled) { 'builtin' } else { 'paired-ui.html' }
if (!$SkipCapture) {
    $lines = & $java @common "-Daic.saves=$Output/capture-saves" $main $inputFile "$Output/flywheel.png"
    if ($LASTEXITCODE -ne 0 -or !($lines -match '^STAGE_FLYWHEEL_PASS')) { throw 'Capture failed.' }
    if (!$Bundled) {
        # Opaque and translucent patches in the V9 scene. Avoid glyphs and antialiased edges.
        Add-Type -AssemblyName System.Drawing
        $image = [Drawing.Bitmap]::new("$Output/flywheel.png")
        try {
            if ($image.Width -ne 960 -or $image.Height -ne 540) { throw 'Expected a 960x540 framebuffer.' }
            foreach ($p in @(@(40,50,222,146,108), @(80,384,167,60,32), @(400,490,251,235,210),
                    @(888,285,69,38,43), @(888,335,67,38,43), @(860,451,189,86,60))) {
                $pixel = $image.GetPixel($p[0],$p[1])
                $rgb = @($pixel.R,$pixel.G,$pixel.B)
                for ($i=0; $i -lt 3; $i++) {
                    if ([Math]::Abs([int]$rgb[$i] - $p[2+$i]) -gt 4) {
                        throw "Expected x y R G B = $p in the V9 sample. Found $pixel"
                    }
                }
            }
        } finally { $image.Dispose() }
        Write-Host 'STAGE_UI_PIXELS_PASS'
    }
}
$errors = @()
for ($run = 1; $run -le $Repeats; $run++) {
    $order = $SweepHz.Clone()
    if ($run % 2 -eq 0) { [array]::Reverse($order) }
    foreach ($hz in $order) {
        $log = Join-Path $Output "run-$run-$hz.log"
        $lines = @(& $java @common "-Daic.saves=$Output/saves-$run-$hz" "-Daic.bench=$Frames" "-Daic.warmup=$Warmup" "-Daic.sweepHz=$hz" $main $inputFile 2>&1)
        $exitCode = $LASTEXITCODE
        $lines | Set-Content -LiteralPath $log -Encoding UTF8
        $row = @($lines -match '^STAGE_BENCH ')
        if ($exitCode -ne 0 -or $row.Count -ne 1) { throw "Missing benchmark at $hz Hz. Check $log" }
        $record = $row[0].Substring(12) | ConvertFrom-Json
        $record | Add-Member -NotePropertyName sweepHz -NotePropertyValue $hz
        $record | Add-Member -NotePropertyName run -NotePropertyValue $run
        $record | Add-Member -NotePropertyName page -NotePropertyValue $page
        $record | Add-Member -NotePropertyName recordedUtc -NotePropertyValue ([datetime]::UtcNow.ToString('o'))
        $record | ConvertTo-Json -Compress -Depth 5 | Add-Content -LiteralPath "$Output/results.jsonl" -Encoding UTF8
        if ($record.uiBackend -ne 'flywheel' -or $record.frames -ne $Frames -or $record.warmup -ne $Warmup -or
                $record.width -ne 960 -or $record.height -ne 540 -or $record.gpuSamples -ne $Frames) {
            $errors += "Wrong backend, resolution or frame count in $log"
        }
        if ($record.gpuRingWaits) { Write-Warning "$($record.gpuRingWaits) pending timestamp queries in $log" }
        $metrics = @('cpuFrameMs','gpuFrameMs','gpuActorsMs','cpuUiPaintMs','gpuUiPaintMs','gpuUiMs')
        if ($hz -eq 0) {
            if ($record.lightUpdates -ne 0 -or $record.uiRepaints -ne 0 -or $record.flywheelDrawCalls -ne 0 -or
                    $record.flywheelBytes -ne 0 -or $null -ne $record.cpuUiRepaintMs -or $null -ne $record.gpuUiRepaintMs) {
                $errors += "Unexpected idle UI work in $log"
            }
        } else {
            if ($record.uiRepaints -lt $MinimumRepaints -or $record.uiRepaints -gt $record.lightUpdates -or
                    $record.flywheelBytes -le 0 -or $record.flywheelDrawCalls -lt $record.uiRepaints) {
                $errors += "Expected at least $MinimumRepaints real repaints in $log. Got $($record.uiRepaints)."
            }
            $metrics += 'cpuUiRepaintMs','gpuUiRepaintMs'
        }
        foreach ($metric in $metrics) {
            $n = if ($metric.EndsWith('RepaintMs')) { $record.uiRepaints } else { $record.frames }
            $stats = $record.$metric
            $tail = if ($n -ge 100) { $stats.p99 } else { $stats.max }
            $mid = if ($n -ge 20) { $stats.p95 } else { $stats.p50 }
            if ($null -eq $stats.p50 -or $null -eq $mid -or $null -eq $tail -or
                    $stats.p50 -lt 0 -or $stats.p50 -gt $mid -or $mid -gt $tail -or
                    ($n -lt 20 -and $null -ne $stats.p95) -or ($n -lt 100 -and $null -ne $stats.p99)) {
                $errors += "Missing or unordered $metric percentiles in $log"
            }
        }
        Write-Host "$run $page $hz Hz, $($record.uiRepaints) paints, $($record.flywheelDrawCalls) draws, $($record.flywheelBytes) bytes"
    }
}
if ($errors.Count) { throw ($errors -join [Environment]::NewLine) }
Write-Host 'STAGE_UI_BENCH_PASS'
