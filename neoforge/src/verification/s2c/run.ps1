# PowerShell 7 on Windows x64. Keep all work and screenshots in a fresh, ignored run directory.
[CmdletBinding()]
param([string] $Gradle, [string[]] $GradleArgs = @())
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/prepare.ps1"

$procs = @()
try {
    $procs += Start-ViewerProbeProcess 'Server'
    $stop = (Get-Date).AddMinutes(3)
    while (!(Test-Path "$base/server.ready")) {
        if ($procs[0].HasExited -or (Get-Date) -gt $stop) { throw 'Server startup failed' }
        Start-Sleep -Milliseconds 500
    }
    $procs += Start-ViewerProbeProcess 'ViewerA'
    $procs += Start-ViewerProbeProcess 'ViewerB'
    $stop = (Get-Date).AddMinutes(5)
    while (!(Test-Path "$base/server.pass")) {
        if (@(Get-ChildItem "$base/FAIL-*").Count -gt 0 -or $procs[0].HasExited -or (Get-Date) -gt $stop) {
            throw 'Probe failed. See Server, ViewerA, ViewerB and Rejoined logs in the run directory.'
        }
        if ($procs[1].HasExited -and $procs.Count -eq 3) {
            if ($procs[1].ExitCode -ne 0 -or !(Test-Path "$base/ViewerA.restart")) { throw 'A stopped before reconnect' }
            if (Test-Path "$base/ViewerB.ack5") { $procs += Start-ViewerProbeProcess 'ViewerA' 'Rejoined' }
        }
        if ($procs[2].HasExited -and !(Test-Path "$base/ViewerB.pass")) { throw 'Unexpected exit of B' }
        if ($procs.Count -eq 4 -and $procs[3].HasExited -and !(Test-Path "$base/ViewerA.pass")) {
            throw 'Unexpected exit of reconnected A'
        }
        Start-Sleep -Milliseconds 500
    }
    if ($procs.Count -ne 4 -or !(Test-Path "$base/ViewerA.pass") -or !(Test-Path "$base/ViewerB.pass")) {
        throw 'Expected both clients to complete after reconnect'
    }
    foreach ($proc in $procs) {
        if (!$proc.WaitForExit(20000) -or $proc.ExitCode -ne 0) { throw 'Abnormal exit after assertions' }
    }
    foreach ($role in 'Server','ViewerA','Rejoined','ViewerB') {
        Get-Content "$base/$role.log" | Select-String 'S2C_.*PASS|S2C_CLIENT_PHASE|S2C_UPDATE'
    }
} finally {
    foreach ($proc in $procs) {
        if (!$proc.HasExited -and !$proc.WaitForExit(5000)) { Stop-Process -InputObject $proc -ErrorAction SilentlyContinue }
    }
}
