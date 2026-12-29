#Requires -Version 7.4
# Disposable local server only. Copy the two author-supplied test sources, never a downloaded bundle.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Server,
    [Parameter(Mandatory)][string] $ServerSources,
    [Parameter(Mandatory)][string] $YsmJar
)
$ErrorActionPreference = 'Stop'
$packRoot = "$Server/world/datapacks/compiled"
$tree = "$packRoot/data/fwprobe/flywheel"
if (Test-Path -LiteralPath $packRoot) { throw 'Requires a fresh server directory' }
$null = New-Item -ItemType Directory -Path $tree,"$Server/mods" -Force
'{"pack":{"description":"Local compilation check","min_format":[101,1],"max_format":[101,1]}}' |
    Set-Content -Encoding ascii "$packRoot/pack.mcmeta"
foreach ($name in 'tacz','ysm') {
    $from = Get-Item -LiteralPath "$ServerSources/$name/mare"
    if (!$from.PSIsContainer -or $from.LinkType -or
            (Get-ChildItem -LiteralPath $from.FullName -Force -Recurse | Where-Object LinkType)) {
        throw 'Expected the local Mare-io source directories without links'
    }
    $null = New-Item -ItemType Directory -Path "$tree/$name"
    Copy-Item -LiteralPath $from.FullName -Recurse -Destination "$tree/$name/mare"
}
Copy-Item -LiteralPath $YsmJar -Destination "$Server/mods"
