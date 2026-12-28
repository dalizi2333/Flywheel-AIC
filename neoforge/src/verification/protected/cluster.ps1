# Dot-sourced by run.ps1. The second server gets only a launch configuration, TaCZ and the public gun pack.
$secondDir = "$base/Second"
$null = New-Item -ItemType Directory -Path $secondDir
foreach ($file in 'launch.json','classpath.txt') {
    Copy-Item -LiteralPath "$serverDir/$file" -Destination $secondDir
}
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
try {
    $listener.Start()
    $secondaryPort = $listener.LocalEndpoint.Port
} finally {
    $listener.Stop()
}
if ($secondaryPort -eq $port) { throw 'Port collision, retry the run' }
(Get-Content -LiteralPath "$serverDir/server.properties") -replace '^server-port=[0-9]+$',"server-port=$secondaryPort" |
    Set-Content -Encoding ascii "$secondDir/server.properties"
$port | Set-Content -Encoding ascii "$base/primary.port"
$secondaryPort | Set-Content -Encoding ascii "$base/secondary.port"
[guid]::NewGuid().ToString() | Set-Content -Encoding ascii "$base/other"
$null = New-Item -ItemType File -Path "$base/cluster"
if ($Realms) { $null = New-Item -ItemType File -Path "$base/realms" }

# Derive a second FWS1 fixture on S1. Cool the ARGB palette and icon. Adjust green so this is distinct even after RGBA/BGRA repacking.
$variant = "$serverDir/variant.fwskin"
$bytes = [IO.File]::ReadAllBytes($serverAsset)
if ($bytes.Length -lt 5125 -or $bytes.Length -gt 180224) { throw 'Unexpected FWS1 size' }
for ($i=5; $i -lt 5124; $i+=4) {
    $bytes[$i],$bytes[$i+2] = $bytes[$i+2],$bytes[$i]
    $bytes[$i+1] = (3 * $bytes[$i+1]) -shr 2
}
[IO.File]::WriteAllBytes($variant,$bytes)
$bytes = $null
$digestY = (Get-FileHash -LiteralPath $variant).Hash.ToLowerInvariant()
if ($digest -eq $digestY) { throw 'Expected two distinct colourways' }
$digest | Set-Content -Encoding ascii "$base/hash-x"
$digestY | Set-Content -Encoding ascii "$base/hash-y"

function Get-ClusterReceipt([string] $Role,[int] $Stage) {
    if ($Role -eq 'ViewerB') { return '0 none 0 none' }
    $x = if ($Realms) { @(1,1,2,2,3,3,4,4)[$Stage] } else { @(1,1,2,3,3,3,3,4)[$Stage] }
    $y = if ($Realms) { @(1,1,1,1,1,1,2,2)[$Stage] } else { @(1,1,1,1,2,2,3,3)[$Stage] }
    return "$($x * $length) $digest $($y * $length) $digestY"
}
