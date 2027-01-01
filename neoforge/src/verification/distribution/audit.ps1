#Requires -Version 7.4
# Inspect the physical artifacts, including nested dependencies. Run on trusted local builds.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Backend,
    [Parameter(Mandatory)][string[]] $Downstream,
    [switch] $PassThru
)
$ErrorActionPreference = 'Stop'

function Read-JarText([IO.Compression.ZipArchiveEntry]$Entry) {
    $reader = [IO.StreamReader]::new($Entry.Open())
    try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
}

function Get-ModIds([string]$Toml) {
    foreach ($part in ($Toml -split '(?m)^\s*\[\[mods\]\][ \t]*(?:#[^\r\n]*)?\r?$' | Select-Object -Skip 1)) {
        if (($part -split '\[\[',2)[0] -notmatch '(?m)^\s*modId\s*=\s*"([^"]+)"') { throw "Missing mod ID" }
        $Matches[1]
    }
}

function Test-Entries([IO.Compression.ZipArchive]$Zip, [string]$Path, [int]$Depth, [bool]$IsBackend) {
    if ($Depth -gt 12) { throw "Unexpected nesting at $Path" }
    foreach ($entry in $Zip.Entries) {
        $name = $entry.FullName
        if ($name -match '(^|/)(org/graalvm/polyglot/Engine|com/oracle/truffle/api/Truffle|dev/flywheelui/web/(AsyncPage|WebPage))\.class$') {
            throw "Optional GUI runtime bundled under mods at $Path!$name"
        }
        if ($name -match '\.jar$') {
            if ($entry.Name -match '^flywheel([.-]|_aic)') { throw "Embedded Flywheel at $Path!$name" }
            $stream = $entry.Open()
            try {
                $inner = [IO.Compression.ZipArchive]::new($stream, 'Read', $true)
                try { Test-Entries $inner "$Path!$name" ($Depth + 1) $false } finally { $inner.Dispose() }
            } finally { $stream.Dispose() }
        } elseif (!$IsBackend) {
            if ($name -match '(^|/)dev/engine_room/flywheel/.+\.class$|(^|/)flywheel/(api/Flywheel|impl/SkinTransport|api/skin/ClientSkins)\.class$|^flywheel\.(backend|impl).*mixins\.json$') {
                throw "Bundled Flywheel code at $Path!$name"
            }
            if ($name -eq 'META-INF/neoforge.mods.toml' -and
                    (Get-ModIds (Read-JarText $entry) | Where-Object { $_ -in 'flywheel','flywheel_aic' })) {
                throw "Bundled Flywheel mod at $Path"
            }
            if ($name -eq 'fabric.mod.json' -and (Read-JarText $entry | ConvertFrom-Json).id -in 'flywheel','flywheel_aic') {
                throw "Bundled Fabric Flywheel at $Path"
            }
        }
    }
}

$panels = @{
    dokimobs_aic = 'dokimobs/ui/catalog.html'
    slashblade_aic = 'slashblade/ui/inspect.html'
    tacz_aic = 'tacz_aic/ui/finishes.html'
    touhou_little_maid_aic = 'touhou_little_maid_aic/ui/wardrobe.html'
    ysm_aic = 'ysm_aic/ui/wardrobe.html'
}
$seenIds = @{}
foreach ($file in @($Backend) + $Downstream) {
    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $file).Path)
    try {
        $isBackend = $file -eq $Backend
        $toml = Read-JarText $zip.GetEntry('META-INF/neoforge.mods.toml')
        $ids = @(Get-ModIds $toml)
        if (!$ids) { throw "No mod in $file" }
        foreach ($id in $ids) {
            if ($seenIds.ContainsKey($id)) { throw "Duplicate ID $id" }
            $seenIds[$id] = $file
            if ($panels.ContainsKey($id)) {
                $page = $zip.GetEntry($panels[$id])
                if (!$page -or $page.Length -eq 0) { throw "Missing GUI for $id in $file" }
                $html = Read-JarText $page
                if ($html -notmatch 'aicRender' -or $html -notmatch 'aicSend') { throw "Missing GUI bindings for $id in $file" }
            }
        }
        if ($isBackend) {
            if (($ids -join ',') -ne 'flywheel,flywheel_aic' -or
                    $toml -notmatch '(?ms)modId\s*=\s*"flywheel_aic"\s*(?:#[^\n]+\n\s*)?version\s*=\s*"1\.0\.7\.8"' -or
                    !$zip.GetEntry('dev/engine_room/flywheel/backend/actor/WorldActors.class') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/backend/actor/SkinnedGeometry.class') -or
                    !$zip.GetEntry('assets/flywheel/flywheel/instance/skin.vert') -or
                    !$zip.GetEntry('assets/flywheel/flywheel/instance/skin_buffer.glsl') -or
                    !$zip.GetEntry('assets/flywheel/flywheel/instance/cull/skin.glsl') -or
                    !$zip.GetEntry('assets/flywheel/flywheel/instance/actor.vert') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/api/gui/BundledPage.class') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/api/gui/BundledPanel.class') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/backend/actor/ActorRenderer.class') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/api/skin/AppearanceMenu.class') -or
                    !$zip.GetEntry('dev/engine_room/flywheel/impl/SkinTransport.class')) {
                throw 'Expected one complete Flywheel-AIC mod'
            }
        } else {
            foreach ($primary in 'dokimobs','tacz','vanillin') {
                $extension = $primary + '_aic'
                if (($primary -in $ids -or $extension -in $ids) -and
                        ($ids.Count -ne 2 -or $primary -notin $ids -or $extension -notin $ids)) {
                    throw "Expected $primary and $extension in a single file $file"
                }
            }
            if (($ids -contains 'ysm') -or ($ids -contains 'yes_steve_model') -or
                    ($ids -contains 'touhou_little_maid') -or
                    ($ids -contains 'touhou_little_maid_aic' -and $ids.Count -ne 1) -or
                    ($ids -contains 'slashblade') -or
                    ($ids -contains 'slashblade_aic' -and $ids.Count -ne 1) -or
                    ($ids -contains 'ysm_aic' -and $ids.Count -ne 1)) { throw "Incorrect host IDs in $file" }
            $side = if ($ids -contains 'vanillin') { 'CLIENT' } else { 'BOTH' }
            $range = if ($ids -contains 'vanillin') { '[1.0.7,1.1)' }
                elseif ($ids -contains 'dokimobs_aic') { '[1.0.7.7,1.1)' }
                elseif ($ids -contains 'tacz_aic' -or $ids -contains 'slashblade_aic' -or $ids -contains 'touhou_little_maid_aic' -or
                        $ids -contains 'ysm_aic') { '[1.0.7.8,1.1)' }
                else { '[1.0.7.1,1.1)' }
            $required = @($toml -split '(?m)^\s*\[\[' | Where-Object {
                $_ -match '^dependencies\."?([^"\]]+)"?\]\]' -and $Matches[1] -in $ids -and
                $_ -match '(?m)^\s*modId\s*=\s*"flywheel_aic"' -and $_ -match '(?m)^\s*type\s*=\s*"required"' -and
                $_ -match ('(?m)^\s*versionRange\s*=\s*"' + [regex]::Escape($range) + '"') -and
                $_ -match ('(?m)^\s*side\s*=\s*"' + $side + '"')
            })
            $owners = @($required | ForEach-Object {
                if ($_ -match '^dependencies\."?([^"\]]+)"?\]\]') { $Matches[1] }
            })
            $expected = if ('tacz' -in $ids) { @('tacz','tacz_aic') } else { $ids[0] }
            foreach ($owner in $expected) {
                if ($owner -notin $owners) { throw "$owner requires flywheel_aic $range on $side in $file" }
            }
        }
        Test-Entries $zip $file 0 $isBackend
        if ($PassThru) { [pscustomobject]@{ Jar = $file; Group = $ids -join ',' } }
        Write-Host "AIC_JAR_PASS ids=$($ids -join ',') file=$([IO.Path]::GetFileName($file))"
    } finally { $zip.Dispose() }
}
