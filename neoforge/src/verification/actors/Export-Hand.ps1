#Requires -Version 7.4
# Read the output of the six completed run.ps1 invocations. Emit only numeric aggregates.
[CmdletBinding()]
param([Parameter(Mandatory)][string[]] $Runs, [switch] $Live, [switch] $Atlas)
$ErrorActionPreference = 'Stop'
if ($Live -and $Atlas) { throw 'Choose either atlas or live frame timing' }
if ($Runs.Count -ne 6) { throw 'Expected two orders for each of three vertex counts' }

function Get-HandTimes([string] $Value) {
    if ($Value -notmatch '^host/([1-9]\d*)/([1-9]\d*),flywheel/([1-9]\d*)/([1-9]\d*)$') { throw 'Missing timing data' }
    if ([long]$Matches[1] -gt [long]$Matches[2] -or [long]$Matches[3] -gt [long]$Matches[4]) { throw 'Median exceeds p95' }
    $Matches[1], $Matches[2], $Matches[3], $Matches[4] -join ','
}

$rows = [Collections.Generic.List[string]]::new()
if ($Atlas) {
    $rows.Add('run,reverse,vertices,slot_size,visible_pixels,checked_tiles,pairs,warmup,ready_cpu_ns_median,ready_cpu_ns_p95,redraw_cpu_ns_median,redraw_cpu_ns_p95,ready_gpu_ns_median,ready_gpu_ns_p95,redraw_gpu_ns_median,redraw_gpu_ns_p95,paired_cpu_ns_median,paired_gpu_ns_median,zero_gpu_hits')
} elseif ($Live) {
    $rows.Add('run,reverse,vertices,width,height,pairs,warmup,host_draws,group_draws,host_frame_ns_median,host_frame_ns_p95,group_frame_ns_median,group_frame_ns_p95,host_gpu_ns_median,host_gpu_ns_p95,group_gpu_ns_median,group_gpu_ns_p95,paired_frame_ns_median,paired_gpu_ns_median,faster_gpu_pairs,alignment,ring_buffers,palette_block_bytes,ring_bytes,shared_vbo_bytes')
} else {
    $rows.Add('run,first_size,instances,vertices_each,width,height,pairs,warmup,host_draws,group_draws,host_cpu_ns_median,host_cpu_ns_p95,group_cpu_ns_median,group_cpu_ns_p95,host_gpu_ns_median,host_gpu_ns_p95,group_gpu_ns_median,group_gpu_ns_p95,paired_cpu_ns_median,paired_gpu_ns_median,exact_color_depth_pairs,covered_pixels,shared_vbo_bytes,matrix_bytes,steady_vertex_uploads')
}
$seen = @{}
$worlds = @{}
$run = 0
foreach ($file in $Runs) {
    $run++
    $lines = Get-Content -LiteralPath $file
    if ($lines -match 'ACTOR_FAIL|AssertionError') { throw "Failed run $run" }
    $starts = @($lines -match 'HAND_TIMING_START ')
    if ($starts.Count -ne 1 -or $starts[0] -notmatch 'backend=flywheel:indirect vertices=(264|4224|67584) uploads=1$') {
        throw "Unexpected hand setup for run $run"
    }
    $v = [int]$Matches[1]
    foreach ($pattern in @(
        'HAND_FIXTURE_PASS ticks=\d+', 'ACTOR_SERVER_PASS mode=flywheel', 'ACTOR_CLIENT_PASS mode=flywheel'
    )) {
        if (@($lines -match $pattern).Count -ne 1) { throw "Missing completion for run $run ($pattern)" }
    }
    $end = @($lines -match 'ACTOR_RUN_PASS')
    if ($end.Count -ne 1 -or $end[0] -notmatch 'mode=flywheel test=([a-f0-9]+)$') { throw "Missing test ID for run $run" }
    if ($worlds.ContainsKey($Matches[1])) { throw "Repeated game directory in run $run" }
    $worlds.Add($Matches[1], $true)
    if ($Atlas) {
        $complete = @($lines -match 'HAND_ATLAS_PASS ')
        $sample = @($lines -match 'HAND_ATLAS_TIMES ')
        if ($complete.Count -ne 1 -or $sample.Count -ne 1 -or $lines -match 'HAND_FRAME_PASS|SUBMISSION_PASS kind=hand ' -or
            $complete[0] -notmatch "vertices=$v reverse=(true|false) frames=480 readyChecks=(2|3) redrawChecks=(2|3) pixels=([1-9]\d*) slotSize=([1-9]\d*) lookupsPerFrame=1$") {
            throw "Incomplete atlas sampling in run $run"
        }
        $reverse = [int]($Matches[1] -eq 'true')
        $checks = [int]$Matches[2] + [int]$Matches[3]
        $pixels = [int]$Matches[4]
        $size = [int]$Matches[5]
        if ($checks -ne 5 -or $pixels -lt 32 -or $pixels -gt $size * $size -or $seen.ContainsKey("$v-$reverse")) {
            throw "Incorrect atlas coverage or repeated order in run $run"
        }
        $seen.Add("$v-$reverse", $true)
        $f = @{}
        foreach ($pair in [regex]::Matches($sample[0], '\b(\w+)=(\S+)')) {
            $f.Add($pair.Groups[1].Value, $pair.Groups[2].Value)
        }
        if ($f.pairs -ne '120' -or $f.perSideWarm -ne '120' -or $f.zeroGpuHits -notmatch '^\d+$' -or
            [int]$f.zeroGpuHits -gt 120 -or $f.cpuPairedDeltaNs -notmatch '^-?\d+$' -or $f.gpuPairedDeltaNs -notmatch '^-?\d+$') {
            throw "Unexpected atlas timing for run $run"
        }
        $times = foreach ($label in 'cpuReady','cpuRedraw','gpuReady','gpuRedraw') {
            if ($f[$label] -notmatch '^(\d+)/(\d+)$' -or [long]$Matches[1] -gt [long]$Matches[2] -or
                ($label.EndsWith('Redraw') -and [long]$Matches[1] -lt 1)) {
                throw "Bad atlas timing for run $run ($label)"
            }
            $Matches[1],$Matches[2] -join ','
        }
        $rows.Add((($run, $reverse, $v, $size, $pixels, $checks, $f.pairs, $f.perSideWarm,
            ($times -join ','), $f.cpuPairedDeltaNs, $f.gpuPairedDeltaNs, $f.zeroGpuHits) -join ','))
        continue
    }
    if ($Live) {
        $complete = @($lines -match 'HAND_TIMING_LIVE ')
        $memory = @($lines -match 'HAND_TIMING_MEMORY ')
        $sample = @($lines -match 'HAND_FRAME_PASS ')
        if ($complete.Count -ne 1 -or $memory.Count -ne 1 -or $sample.Count -ne 1 -or
            $lines -match 'SUBMISSION_PASS kind=hand ' -or
            $complete[0] -notmatch "verticesEach=$v uploads=1 reverse=(true|false) resolution=854x480 uncapped=1 replay=0 backup=0$") {
            throw "Incomplete live timing in run $run"
        }
        $reverse = [int]($Matches[1] -eq 'true')
        if ($seen.ContainsKey("$v-$reverse")) { throw "Repeated live test order in run $run" }
        $seen.Add("$v-$reverse", $true)
        $f = @{}
        foreach ($line in @($sample[0], $memory[0])) {
            foreach ($pair in [regex]::Matches($line, '\b(\w+)=(\S+)')) {
                $key = $pair.Groups[1].Value
                if ($key -eq 'size' -and $pair.Groups[2].Value -eq '1') { continue }
                $f.Add($key, $pair.Groups[2].Value)
            }
        }
        if ($sample[0] -notmatch ' size=1 ' -or $memory[0] -notmatch ' size=1 ' -or
            $f.pairs -ne '120' -or $f.perArmWarm -ne '120' -or $f.draws -ne '3/1' -or $f.fallback -ne '0' -or
            $f.fasterGpuPairs -notmatch '^\d+$' -or [int]$f.fasterGpuPairs -gt 120 -or
            $f.wallPairedDeltaNs -notmatch '^-?\d+$' -or $f.gpuPairedDeltaNs -notmatch '^-?\d+$' -or
            $f.vertexBytes -ne "$($v * 36)" -or $f.ringBuffers -ne '3' -or $f.alignment -notmatch '^[1-9]\d*$' -or
            $f.blockBytes -notmatch '^[1-9]\d*$' -or $f.sharedRingBytes -notmatch '^[1-9]\d*$' -or
            [int]$f.blockBytes % [int]$f.alignment -ne 0 -or [int]$f.sharedRingBytes -lt [int]$f.blockBytes * 3) {
            throw "Inconsistent frame or buffer data for run $run"
        }
        $rows.Add((($run, $reverse, $v, 854, 480, $f.pairs, $f.perArmWarm, 3, 1,
            (Get-HandTimes $f.wallNs), (Get-HandTimes $f.gpuNs), $f.wallPairedDeltaNs, $f.gpuPairedDeltaNs,
            $f.fasterGpuPairs, $f.alignment, $f.ringBuffers, $f.blockBytes, $f.sharedRingBytes, $f.vertexBytes) -join ','))
        continue
    }
    if (@($lines -match "HAND_TIMING_PASS pairsWithWarmup=480 uploads=1 verticesEach=$v$").Count -ne 1) {
        throw "Incomplete replay for run $run"
    }
    $samples = @($lines -match 'SUBMISSION_PASS kind=hand ')
    if ($samples.Count -ne 2) { throw "Incomplete measurements for run $run" }
    $first = $samples[0] -match ' size=4 ' ? 4 : 1
    if ($seen.ContainsKey("$v-$first")) { throw "Repeated vertex count and test order in run $run" }
    $seen.Add("$v-$first", $true)
    foreach ($size in @($first, (5 - $first))) {
        $sample = @($samples -match " size=$size ")
        if ($sample.Count -ne 1) { throw "Expected size $size once per run" }
        $f = @{}
        foreach ($pair in [regex]::Matches($sample[0], '\b(\w+)=(\S+)')) {
            $f.Add($pair.Groups[1].Value, $pair.Groups[2].Value)
        }
        if ($f.resolution -ne '854x480' -or $f.verticesEach -ne "$v" -or $f.draws -ne "$($size * 3)/$size" -or
            $f.exactRGBAandDepth -ne '7' -or $f.vertexUploads -ne '0' -or $f.warm -ne '120' -or $f.pairs -ne '120' -or
            $f.sharedVertexBytes -ne "$($v * 36)" -or $f.matrixBytes -ne "$($size * 192)" -or
            $f.pixels -notmatch '^\d+$' -or [int]$f.pixels -lt 32 * $size -or [int]$f.pixels -gt 854 * 480 -or
            $f.cpuPairedDeltaNs -notmatch '^-?\d+$' -or $f.gpuPairedDeltaNs -notmatch '^-?\d+$') {
            throw "Unexpected sample in run $run, size $size"
        }
        $rows.Add((($run, $first, $size, $v, 854, 480, $f.pairs, $f.warm, ($size * 3), $size,
            (Get-HandTimes $f.cpuNs), (Get-HandTimes $f.gpuNs), $f.cpuPairedDeltaNs, $f.gpuPairedDeltaNs,
            $f.exactRGBAandDepth, $f.pixels, $f.sharedVertexBytes, $f.matrixBytes, $f.vertexUploads) -join ','))
    }
}
$rows
