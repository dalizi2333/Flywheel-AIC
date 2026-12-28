#Requires -Version 7.4
<#
.SYNOPSIS
Produces a disposable copy of the public TaCZ gear with three independent attachments and a translucent lens.
The probe equips the parts using IGun.installAttachment. No protected model is read or added to this pack.
#>
[CmdletBinding()]
param(
    [string] $HostPack = "$PSScriptRoot/../../../../build/asset-source-check/tacz/fwprobe",
    [string] $Destination = "$PSScriptRoot/../../../../build/advanced/parts/fwprobe"
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$HostPack = (Resolve-Path -LiteralPath $HostPack).Path
$Destination = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Destination)
if (Test-Path -LiteralPath $Destination) { $Destination = (Resolve-Path -LiteralPath $Destination).Path }
$separator = [IO.Path]::DirectorySeparatorChar
if ("$Destination$separator".StartsWith("$HostPack$separator", [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Generate the test pack outside the original public fixture'
}
$source = "$HostPack/assets/fwprobe"
$art = "$Destination/assets/fwprobe"
$data = "$Destination/data/fwprobe"

function Write-FixtureJson([string] $File, $Value) {
    [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($File)) | Out-Null
    ConvertTo-Json -InputObject $Value -Compress -Depth 24 | Set-Content -LiteralPath $File -Encoding utf8NoBOM
}

function New-PartCube($Origin, $Size, [int] $Row = 0) {
    [ordered]@{ origin = $Origin; size = $Size; uv = @(0, $Row) }
}

# Positions are in Bedrock units relative to root, +Y up. The mean of the vertices
# in each attachment's own frame is (-2,0,0), (0,-2.5,0) and (0,2,0), respectively.
$parts = [ordered]@{
    muzzle = @{
        pivot = @(-9.25,-0.25,0); data = 'tacz:muzzle_brake_pioneer_data'
        cubes = @(
            New-PartCube @(-2,-1.5,-1.5) @(2,3,3)
            New-PartCube @(-4,-1,-1) @(2,2,2) 8
        )
    }
    grip = @{
        pivot = @(-6,-1.75,0); data = 'tacz:grip_rk0_data'
        cubes = @(
            New-PartCube @(-1.5,-1,-1) @(3,1,2) 8
            New-PartCube @(-1,-4,-1) @(2,3,2)
            New-PartCube @(-1.25,-5,-1) @(2.5,1,2) 8
        )
    }
    scope = @{
        pivot = @(-4,1.25,0); data = 'tacz:sight_t2_data'
        cubes = @(
            New-PartCube @(-2,0,-1) @(4,1,2) 8
            New-PartCube @(-2,3,-1) @(4,1,2) 8
            New-PartCube @(-2,1,-1) @(1,2,2)
            New-PartCube @(1,1,-1) @(1,2,2)
        )
    }
}

$file = Get-Content -LiteralPath "$source/geo_models/gear.json" -Raw | ConvertFrom-Json -AsHashtable
$geo = $file.'minecraft:geometry'[0]
$opaque = @($geo.bones | Where-Object { $_.Contains('poly_mesh') })
$counts = $opaque | ForEach-Object { $_.poly_mesh.polys.Count }
if (($opaque.name -join ',') -ne 'rim,plate,axle' -or ($counts -join ',') -ne '48,12,6' -or
        $geo.description.texture_width -ne 32 -or $geo.description.texture_height -ne 8 -or
        ($geo.bones[0].pivot -join ',') -ne '0,4,0' -or $geo.bones[0].name -ne 'root') {
    throw 'Expected the original three-part 264-vertex public fixture'
}

$marker = 'FWPROBE attachments v1'
if ((Test-Path -LiteralPath $Destination) -and (Get-ChildItem -LiteralPath $Destination -Force)) {
    if (!(Test-Path -LiteralPath "$Destination/FWPROBE.txt" -PathType Leaf) -or
            (Get-Content -LiteralPath "$Destination/FWPROBE.txt" -TotalCount 1) -ne $marker) {
        throw 'Use a fresh output directory or a previously generated attachment fixture'
    }
}
[IO.Directory]::CreateDirectory("$art/textures") | Out-Null
Copy-Item -LiteralPath "$HostPack/LICENSE.txt", "$HostPack/gunpack.meta.json" -Destination $Destination
Copy-Item -LiteralPath "$source/gunpack_info.json" -Destination $art
Copy-Item -LiteralPath "$source/textures/gear.png" -Destination "$art/textures/gear_icon.png"
& java '-Djava.awt.headless=true' "$PSScriptRoot/parts/FixtureTextures.java" "$art/textures"
if ($LASTEXITCODE) { throw 'Could not create attachment fixture textures' }

# The left half is still the original texture. Reserve the right half for alpha=128.
$geo.description.texture_width = 64
foreach ($bone in $opaque) {
    if (!$bone.poly_mesh.normalized_uvs) { throw 'Expected normalized mesh UVs' }
    foreach ($uv in $bone.poly_mesh.uvs) { $uv[0] = $uv[0] / 2 }
}
foreach ($kind in $parts.Keys) {
    $id = "fwprobe:$kind"
    $part = $parts[$kind]
    $pivot = $part.pivot.Clone()
    $pivot[1] += 4
    $geo.bones += [ordered]@{name = "${kind}_pos"; parent = 'root'; pivot = $pivot}
    Write-FixtureJson "$art/geo_models/$kind.json" ([ordered]@{
        format_version = '1.12.0'
        'minecraft:geometry' = @([ordered]@{
            description = [ordered]@{
                identifier = "geometry.fwprobe_$kind"; texture_width = 16; texture_height = 16
                visible_bounds_width = 2; visible_bounds_height = 2; visible_bounds_offset = @(0,0,0)
            }
            bones = @([ordered]@{name = 'root'; pivot = @(0,0,0); cubes = $part.cubes})
        })
    })
    $display = [ordered]@{model = $id; texture = $id; slot = $id}
    if ($kind -eq 'scope') { $display.zoom = @(1.0); $display.sight = $true }
    Write-FixtureJson "$art/display/attachments/$kind.json" $display
    Write-FixtureJson "$data/index/attachments/$kind.json" ([ordered]@{
        name = "fwprobe.$kind.name"; type = $kind; display = $id; data = $part.data
    })
}
Write-FixtureJson "$data/tacz_tags/attachments/allow_attachments/gear.json" @($parts.Keys | ForEach-Object { "fwprobe:$_" })

# Reuse the public axle's box winding for a separate poly_mesh with 24 vertices.
# Fill the 2 x 2 opening in the scope. The lens is on the host, even without the frame.
$lens = $opaque[2].poly_mesh | ConvertTo-Json -Depth 12 | ConvertFrom-Json -AsHashtable
foreach ($v in $lens.positions) {
    $v[0] = -4 + [Math]::Sign($v[0])
    $v[1] = 7.25 + [Math]::Sign($v[1] - 4)
    $v[2] = 0.25 * [Math]::Sign($v[2])
}
foreach ($uv in $lens.uvs) { $uv[0] = 0.75; $uv[1] = 0.5 }
$geo.bones += [ordered]@{name = 'translucent_glass'; parent = 'root'; pivot = @(-4,7.25,0); poly_mesh = $lens}
Write-FixtureJson "$art/geo_models/gear.json" $file
$gun = Get-Content -LiteralPath "$HostPack/data/fwprobe/index/guns/gear.json" -Raw | ConvertFrom-Json -AsHashtable
$gun.data = 'tacz:m4a1_data'
Write-FixtureJson "$data/index/guns/gear.json" $gun
$display = Get-Content -LiteralPath "$source/display/guns/gear.json" -Raw | ConvertFrom-Json -AsHashtable
$display.hud = $display.slot = 'fwprobe:gear_icon'
Write-FixtureJson "$art/display/guns/gear.json" $display
foreach ($lang in 'en_us','zh_cn') {
    $names = Get-Content -LiteralPath "$source/lang/$lang.json" -Raw | ConvertFrom-Json -AsHashtable
    $names['fwprobe.muzzle.name'] = if ($lang -eq 'zh_cn') { '测试枪口' } else { 'Test muzzle' }
    $names['fwprobe.grip.name'] = if ($lang -eq 'zh_cn') { '测试握把' } else { 'Test grip' }
    $names['fwprobe.scope.name'] = if ($lang -eq 'zh_cn') { '测试瞄具' } else { 'Test sight' }
    Write-FixtureJson "$art/lang/$lang.json" $names
}
@($marker, 'fwprobe:gear', 'Opaque QUADS vertices = 264', 'Translucent QUADS vertices = 24',
    'Muzzle = 48, grip = 72, scope = 96') | Set-Content -LiteralPath "$Destination/FWPROBE.txt"
$Destination
