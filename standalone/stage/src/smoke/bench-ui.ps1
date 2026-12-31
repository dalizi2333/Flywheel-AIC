# Compare the two Stage paths with the same V9 sample, HTML and shader settings on Windows.
param(
    [Parameter(Mandatory)][string]$Project,
    [string]$StageHome = (Join-Path $PSScriptRoot '../../build/install/stage'),
    [string]$Output = (Join-Path $PSScriptRoot ("../../build/ui-compare-" + [guid]::NewGuid().ToString('N'))),
    [string]$Cache,
    [ValidateRange(1,10)][int]$Repeats = 2,
    [ValidateRange(0,1000000)][int]$Warmup = 512,
    [ValidateRange(1,1000000)][int]$Frames = 2048,
    [ValidateRange(1,10)][int]$FirstRound = 1,
    [ValidateSet('0','30')][int[]]$SweepHz = @(0,30)
)
$ErrorActionPreference = 'Stop'
$Project = (Resolve-Path -LiteralPath $Project).Path
$StageHome = (Resolve-Path -LiteralPath $StageHome).Path
$Output = [IO.Path]::GetFullPath($Output)
if (!$Cache) { $Cache = Join-Path $Output 'cache' }
$archive = (Resolve-Path -LiteralPath (Join-Path $Project 'windows_amd64.tar.gz')).Path
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$game = Join-Path $Output 'project'
if (Test-Path -LiteralPath $Output) { throw 'Use an unused directory for comparison output.' }
$null = New-Item -ItemType Directory -Path $game
Write-Host "Stage comparison files in $Output"
foreach ($item in @('game.json','pages.js','locales','dialogue','rehearsal.js','sunset.js','shaders',
        'cast.json','model','mare-faces.json','mare-io.fwskin')) {
    Copy-Item -LiteralPath (Join-Path $Project $item) -Destination $game -Recurse
}
foreach ($page in @('ui.html','flywheel.html')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'paired-ui.html') -Destination (Join-Path $game $page)
}
$common = @('--enable-native-access=ALL-UNNAMED', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
    '-Daic.mute=true', '-Daic.offline=true', "-Daic.cache=$Cache", "-Daic.archive=$archive",
    "-Daic.saves=$Output/saves", '-Daic.buttons=start', '-Daic.answers=-1,-1', '-Daic.time=1.95',
    '-cp', (Join-Path $StageHome 'lib/*'))
$main = 'dev.engine_room.flywheel.stage.Stage'
$inputFile = Join-Path $game 'game.json'
foreach ($backend in @('cef','flywheel')) {
    $lines = & $java @common "-Daic.ui=$backend" $main $inputFile "$Output/$backend.png"
    if ($LASTEXITCODE -ne 0 -or !($lines -match "^STAGE_${backend}_PASS")) {
        throw "Could not capture $backend."
    }
}

# Compare opaque and translucent interiors, a transparent part of the scene, and the light swatch.
# Glyph rasterizers and antialiased edges differ, so these points avoid text and boundaries.
Add-Type -AssemblyName System.Drawing
$cef = [Drawing.Bitmap]::new("$Output/cef.png")
$flywheel = [Drawing.Bitmap]::new("$Output/flywheel.png")
try {
    foreach ($point in @(@(40,50),@(80,384),@(400,490),@(888,285),@(888,335),@(860,451))) {
        $a = $cef.GetPixel($point[0], $point[1])
        $b = $flywheel.GetPixel($point[0], $point[1])
        foreach ($channel in @('R','G','B')) {
            if ([Math]::Abs([int]$a.$channel - [int]$b.$channel) -gt 4) {
                throw "At $point CEF gave $a and Flywheel gave $b"
            }
        }
    }
} finally {
    $cef.Dispose()
    $flywheel.Dispose()
}
Write-Host 'STAGE_PAIRED_PIXELS_PASS'

for ($round = 0; $round -lt $Repeats; $round++) {
    $run = $FirstRound + $round
    foreach ($hz in $SweepHz) {
        $order = @('cef','flywheel')
        if ($run % 2 -eq 0) { [array]::Reverse($order) }
        foreach ($backend in $order) {
            $lines = & $java @common "-Daic.ui=$backend" "-Daic.bench=$Frames" "-Daic.warmup=$Warmup" "-Daic.sweepHz=$hz" $main $inputFile
            $row = @($lines -match '^STAGE_BENCH ')
            if ($LASTEXITCODE -ne 0 -or $row.Count -ne 1) { throw "Missing benchmark for $backend at $hz Hz." }
            $record = $row[0].Substring(12) | ConvertFrom-Json
            if ($record.uiBackend -ne $backend) { throw "Expected $backend, got $($record.uiBackend)." }
            if ($record.lightUpdates -gt 5 -and $record.uiRepaints -eq 0) { throw "No visible $backend updates during light sweep." }
            if ($backend -eq 'flywheel' -and $record.uiRepaints -gt 0 -and $record.flywheelBytes -le 0) {
                throw 'Repaints reported no GPU uploads.'
            }
            foreach ($metric in 'cpuFrameMs','gpuUiMs','cpuUiRepaintMs','gpuUiRepaintMs') {
                if ($metric.StartsWith('gpu') -and $record.gpuSamples -eq 0) { continue }
                $n = if ($metric.EndsWith('RepaintMs')) { $record.uiRepaints } else { $record.frames }
                if ($n -eq 0) { continue }
                $stats = $record.$metric
                $tail = if ($n -ge 100) { $stats.p99 } else { $stats.max }
                $mid = if ($n -ge 20) { $stats.p95 } else { $stats.p50 }
                if ($null -eq $stats.p50 -or $null -eq $mid -or $null -eq $tail -or
                        $stats.p50 -gt $mid -or $mid -gt $tail -or
                        ($n -lt 20 -and $null -ne $stats.p95) -or ($n -lt 100 -and $null -ne $stats.p99)) {
                    throw "Missing or unordered $backend $metric percentiles for $n samples."
                }
            }
            $record | Add-Member -NotePropertyName sweepHz -NotePropertyValue $hz
            $record | Add-Member -NotePropertyName run -NotePropertyValue $run
            $record | ConvertTo-Json -Compress -Depth 5 | Add-Content -LiteralPath "$Output/results.jsonl" -Encoding UTF8
            Write-Host "$run $backend $hz Hz, $($record.uiRepaints) updates, $($record.fps) fps"
        }
    }
}
