# SPDX-License-Identifier: MIT
# Summarize one successful -WorldTiming run. Input is the output of run.ps1, including its final verdict.
[CmdletBinding()]
param([Parameter(Mandatory)][object[]] $Result)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$verdict = @($Result -match 'ACTOR_RUN_PASS ')
$marker = @($Result -match 'ACTOR_TIMING_PASS ')
if ($verdict.Count -ne 1 -or $marker.Count -ne 1 -or
        $marker[0] -notmatch 'ACTOR_TIMING_PASS reverse=(true|false) .* samples=160\b' -or
        ($Result -match 'ACTOR_FAIL|AssertionError')) {
    throw 'Expected one successful world timing run'
}
$order = if ($Matches[1] -eq 'true') { 'WDDWDWWD' } else { 'DWWDWDDW' }

$blocks = @($Result -match 'ACTOR_STUDY actors=')
if ($blocks.Count -ne $order.Length) { throw 'Expected eight timing blocks' }
$samples = for ($i = 0; $i -lt $blocks.Count; $i++) {
    $line = $blocks[$i]
    if ($line -notmatch 'ACTOR_STUDY actors=\d+ block=(\d+) mode=(direct|world) n=160\b' -or
            [int]$Matches[1] -ne $i -or $Matches[2][0] -ine $order[$i] -or
            $line -notmatch '\bmeshWrites=0\b') {
        throw "Invalid block $i"
    }
    $sample = @{}
    foreach ($metric in 'cpuUs','gpuUs','stagesUs') {
        if ($line -notmatch "\b$metric=(\d+\.\d+)/(\d+\.\d+)\b") { throw "Missing $metric in block $i" }
        $sample["$metric.p50"] = [double]$Matches[1] / 1000
        $sample["$metric.p95"] = [double]$Matches[2] / 1000
    }
    $sample
}

function Get-BlockMedian([double[]] $Values) {
    if ($Values.Count -ne 4) { throw 'Expected four samples' }
    $sorted = $Values | Sort-Object
    [math]::Round(($sorted[1] + $sorted[2]) / 2, 3)
}

foreach ($metric in 'cpuUs.p50','cpuUs.p95','gpuUs.p50','gpuUs.p95','stagesUs.p50','stagesUs.p95') {
    $direct = @()
    $world = @()
    $differences = for ($i = 0; $i -lt $samples.Count; $i += 2) {
        $first = $samples[$i][$metric]
        $second = $samples[$i + 1][$metric]
        if ($order[$i] -eq 'W') { $first,$second = $second,$first }
        $direct += $first
        $world += $second
        $second - $first
    }
    [pscustomobject]@{
        Metric = $metric.Replace('Us.', '.')
        DirectMs = Get-BlockMedian $direct
        WorldMs = Get-BlockMedian $world
        PairedDeltaMs = Get-BlockMedian $differences
        FasterPairs = @($differences | Where-Object { $_ -lt 0 }).Count
    }
}
