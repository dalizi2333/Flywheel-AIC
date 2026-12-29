#Requires -Version 7.4
# Pass the captured output from each *completed* run.ps1 invocation, in execution order.
# Return only controlled labels and numeric aggregates. Do not publish the input.
[CmdletBinding()]
param([Parameter(Mandatory)][string[]] $Runs)
$ErrorActionPreference = 'Stop'

function Get-Quartet([string] $Value) {
    if ($Value -notmatch '^host/(\d+)/(\d+),flywheel/(\d+)/(\d+)$') { throw 'Missing median or p95' }
    $Matches[1],$Matches[2],$Matches[3],$Matches[4] -join ','
}

$rows = [Collections.Generic.List[string]]::new()
$rows.Add('run,order,stage,instances,width,height,pairs,warm_per_arm,host_draws,group_draws,host_cpu_ns_median,host_cpu_ns_p95,group_cpu_ns_median,group_cpu_ns_p95,host_render_wall_ns_median,host_render_wall_ns_p95,group_render_wall_ns_median,group_render_wall_ns_p95,host_gpu_ns_median,host_gpu_ns_p95,group_gpu_ns_median,group_gpu_ns_p95,paired_cpu_ns_median,paired_render_wall_ns_median,paired_gpu_ns_median,group_gpu_faster_pairs,exact_color_depth_pairs,resident_vbo_bytes,material_bytes,shared_probe_ring_bytes,palette_bytes,oit_bytes,vertex_uploads,host_matrix_writes,group_matrix_writes,matrix_content_bytes')
$runNumber = 0
foreach ($file in $Runs) {
    $runNumber++
    $lines = Get-Content -LiteralPath $file
    foreach ($required in @(
        'SUBMISSION_BEGIN .*backend=flywheel:indirect iris=false offscreenAndLive=true',
        'SUBMISSION_END frames=560 liveFrames=1120 draws=verified fallback=0',
        'PROTECTED_SERVER_PASS A models=[1-9]\d* bytes=[1-9]\d* clears=\d+ B models=0 bytes=0 clears=0',
        'PROTECTED_WRITE_PASS ViewerA\.jfr ', 'PROTECTED_WRITE_PASS ViewerB\.jfr ',
        'PROTECTED_RELEASE_PASS ViewerA phase=7 ', 'PROTECTED_RELEASE_PASS ViewerB phase=7 '
    )) {
        if (@($lines -match $required).Count -ne 1) { throw "Run $runNumber missing or duplicate evidence: $required" }
    }
    $samples = @($lines -match 'SUBMISSION_(FRAME_)?PASS ')
    if ($samples.Count -ne 12) { throw "Incomplete run $runNumber" }
    $reverse = $samples[0] -match '\bsize=4 '
    $order = $reverse ? 'descending' : 'ascending'
    for ($i = 0; $i -lt 12; $i++) {
        $size = 1 + [Math]::Floor($i / 3)
        if ($reverse) { $size = 5 - $size }
        $stage = @('tacz','ysm','combined_frame')[$i % 3]
        $f = @{}
        foreach ($pair in [regex]::Matches($samples[$i], '\b(\w+)=(\S+)')) {
            $f.Add($pair.Groups[1].Value, $pair.Groups[2].Value)
        }
        $frame = $stage -eq 'combined_frame'
        $warm = $frame ? $f.perArmWarm : $f.warm
        $expected = @("$size/1","$(3*$size)/$(2*$size+1)","$(4*$size)/$(2*$size+2)")[$i % 3]
        if ($f.size -ne $size -or $f.draws -ne $expected -or $f.pairs -ne '120' -or $warm -ne '20') {
            throw "Unexpected order, calls or sample count in run $runNumber"
        }
        if ($frame) {
            if ($f.fallback -ne '0' -or $f.fasterGpuPairs -notmatch '^\d+$' -or [int]$f.fasterGpuPairs -gt 120) {
                throw 'Expected non-fallback frame pairs'
            }
        } else {
            if ($f.kind -ne $stage -or $f.exactRGBAandDepth -ne '7' -or $f.vertexUploads -ne '0' -or
                    $f.resolution -notmatch '^\d+x\d+$' -or [int]$f.pixels -lt 32*$size) { throw 'Invalid isolated draw' }
            if ($i -eq 0) { $resolution = $f.resolution }
            if ($f.resolution -ne $resolution) { throw 'Target size changed during run' }
            if ($stage -eq 'ysm' -and ($f.pbr -ne 'true' -or $f.ssbo -ne 'true')) { throw 'Expected SSBO and PBR' }
        }
        $columns = switch ($stage) {
            'combined_frame' { 'wallPairedDeltaNs' }
            'tacz' { 'cpuPairedDeltaNs', 'staticVertexBytes', 'materialBytes', 'sharedProbeRingBytes', 'matrixBytes' }
            'ysm' { 'cpuPairedDeltaNs', 'staticVertexBytes', 'materialBytes', 'paletteBytes', 'oitBytes' }
        }
        foreach ($name in @($columns) + 'gpuPairedDeltaNs') {
            if ($f[$name] -notmatch '^-?\d+$') { throw "Missing measurement $name" }
        }
        $cpu = $frame ? ',,,' : (Get-Quartet $f.cpuNs)
        $wall = $frame ? (Get-Quartet $f.wallNs) : ',,,'
        $gpu = Get-Quartet $f.gpuNs
        $writes = $frame ? ',' : ($f.paletteWrites -eq '0' ? '0,0' : $f.paletteWrites.Replace('/',','))
        $numbers = @($size, $resolution.Replace('x',','), $f.pairs, $warm, $expected.Replace('/',','),
            $cpu, $wall, $gpu, $f.cpuPairedDeltaNs, $f.wallPairedDeltaNs, $f.gpuPairedDeltaNs,
            $f.fasterGpuPairs, $f.exactRGBAandDepth, $f.staticVertexBytes, $f.materialBytes,
            $f.sharedProbeRingBytes, $f.paletteBytes, $f.oitBytes, $f.vertexUploads, $writes, $f.matrixBytes) -join ','
        $fields = $numbers.Split(',')
        if ($fields.Count -ne 33 -or @($fields -notmatch '^(?:-?\d+)?$').Count) { throw 'Unexpected measurement' }
        $rows.Add("$runNumber,$order,$stage,$numbers")
    }
}
$rows
