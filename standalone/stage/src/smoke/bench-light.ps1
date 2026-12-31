# Windows Stage bundle. Each case starts an isolated JVM with the same two-person shot.
param(
    [Parameter(Mandatory)][string]$Stage,
    [string]$Project = $Stage,
    [string]$Output = 'stage-light.jsonl',
    [ValidateRange(1,10)][int]$Repeats = 3,
    [int]$Warmup = 1500,
    [int]$Frames = 5000,
    [switch]$WallOnly
)
$ErrorActionPreference = 'Stop'
$Stage = (Resolve-Path -LiteralPath $Stage).Path
$Project = (Resolve-Path -LiteralPath $Project).Path
if (Test-Path -LiteralPath "$Project/flywheel.html") { throw 'Use the bundled page for the medal benchmark.' }
$outPath = [IO.Path]::GetFullPath($Output)
if (Test-Path -LiteralPath $outPath) { throw "Choose an unused output file" }
$work = Join-Path ([IO.Path]::GetTempPath()) ("stage-light-" + [guid]::NewGuid().ToString("N"))
$null = New-Item -ItemType Directory -Path $work
$original = $env:STAGE_OPTS
$gpu = (-not $WallOnly).ToString().ToLowerInvariant()
$cases = [ordered]@{
    cel = '-Daic.pbr=false'
    actor = '-Daic.webPbr=false'
    shared = ''
    motion = '-Daic.sweepHz=30 -Daic.webPbr=false'
    sync = '-Daic.sweepHz=30'
}
try {
    for ($i=0; $i -lt $Repeats; $i++) {
        $keys = @($cases.Keys)
        if ($i % 2) { [array]::Reverse($keys) }
        for ($j=0; $j -lt $keys.Count; $j++) {
            $name = $keys[($j + 2*$i) % $keys.Count]
            $env:STAGE_OPTS = "-Daic.saves=`"$work`" -Daic.buttons=start -Daic.answers=-1,-1 -Daic.warmup=$Warmup -Daic.bench=$Frames -Daic.benchGpu=$gpu -Daic.mute=true " + $cases[$name]
            $log = Join-Path $work "$i-$name.log"
            Push-Location -LiteralPath $Stage
            try {
                & ".\bin\stage.bat" "$Project/game.json" *> $log
            } finally { Pop-Location }
            $code = $LASTEXITCODE
            $lines = Get-Content -LiteralPath $log
            $row = @($lines -match '^STAGE_BENCH ')
            if ($code -or $row.Count -ne 1 -or !($lines -match 'LabPBR=true') -or $lines -match 'Compile failed|Link failed|Exception') {
                throw "Check $log"
            }
            $record = ($row[0].Substring(12) | ConvertFrom-Json)
            if ($record.uiBackend -ne 'flywheel' -or $record.frames -ne $Frames) { throw "Wrong output in $log" }
            if ($name -eq 'sync' -and $record.lightUpdates -gt 2 -and $record.uiRepaints -eq 0) { throw "No light updates in $log" }
            if ($name -ne 'sync' -and $record.uiRepaints -ne 0) { throw "Unexpected UI paint in $log" }
            $record | Add-Member -NotePropertyName case -NotePropertyValue $name
            $record | Add-Member -NotePropertyName run -NotePropertyValue ($i+1)
            $record | ConvertTo-Json -Compress | Add-Content -LiteralPath $outPath -Encoding utf8
            "$i $name {0:F1} fps, {1} paints, {2} bytes" -f $record.fps,$record.uiRepaints,$record.flywheelBytes
        }
    }
} finally { $env:STAGE_OPTS = $original }
