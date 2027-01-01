#Requires -Version 7.4
# Compare the receive-side counters against the exact files used on the server, not a target size
# supplied to a client. Count the encoded models, not Minecraft's packet headers or compression.
[CmdletBinding()]
param([Parameter(Mandatory)][string] $RunDirectory, [ValidateSet(2,4)][int] $BellCount = 2)
$ErrorActionPreference = 'Stop'
$inputDir = Join-Path $RunDirectory 'Server/test-input'
$bell = (Get-Item -LiteralPath "$inputDir/bell.fwskin").Length
$courier = (Get-Item -LiteralPath "$inputDir/courier.fwskin").Length
$jade = (Get-Item -LiteralPath "$inputDir/jade.fwskin").Length
$normal = $bell + $courier + $jade
# In the deliberately incompatible round each body adapter receives the blade, and vice versa.
# Only sheep share a receiver. Additional sheep always use references.
$wrong = 2 * $jade + $bell
$rounds = @(0,1,1,1,1,1,1,2,2,2,3,4,5,6)
$all = $BellCount + 2
$both = 2 * $all
$clears = @(0,0,0,0,0,1,$all,$all,$all,$both,$both,$both,$both,$both)
foreach ($role in 'ViewerA','ViewerB') {
    $log = Join-Path $RunDirectory "$role/$role.log"
    $events = @(Select-String -LiteralPath $log -SimpleMatch "ACTOR_WIRE role=$role ")
    if ($events.Count -ne $rounds.Count) { throw "$role missing or duplicate checkpoints ($($events.Count))" }
    for ($i=0; $i -lt $rounds.Count; $i++) {
        $n = if ($role -eq 'ViewerA') { $rounds[$i] } else { 0 }
        $clear = if ($role -eq 'ViewerA') { $clears[$i] } else { 0 }
        $bytes = $normal * $n
        if ($n -ge 5) { $bytes += $wrong - $normal }
        $expected = "stage=$i full=$($n * 3) ref=$($n * ($BellCount - 1)) clear=$clear bytes=$bytes "
        if (!$events[$i].Line.Contains("ACTOR_WIRE role=$role $expected")) {
            throw "Unexpected $role traffic. Expected $expected at checkpoint $i, got $($events[$i].Line)"
        }
    }
}
"ACTOR_TRAFFIC_PASS checkpoints=28 firstBytes=$normal wrongRigBytes=$wrong viewerBBytes=0"
