#Requires -Version 7.4
param([Parameter(Mandatory)][string]$Destination, [string]$CefArchive)
$ErrorActionPreference = 'Stop'
$dist = (Resolve-Path "$PSScriptRoot/../stage/build/install/stage").Path
$ui = (Resolve-Path "$PSScriptRoot/../examples").Path
if (Test-Path -LiteralPath $Destination) { throw 'Select a new output directory' }
$out = (New-Item -ItemType Directory -Path $Destination).FullName
Copy-Item -LiteralPath "$dist/bin","$dist/lib","$ui/shaders" -Destination $out -Recurse
foreach ($file in 'game.json','cast.json','motion.js','Physics.cmd','Debug.cmd') {
    Copy-Item -LiteralPath "$PSScriptRoot/$file" -Destination $out
}
$null = New-Item -ItemType Directory "$out/locales"
foreach ($lang in 'zh-CN','en-US') {
    $base = Get-Content "$ui/locales/$lang.json" -Raw | ConvertFrom-Json -AsHashtable
    $local = Get-Content "$PSScriptRoot/$lang.json" -Raw | ConvertFrom-Json -AsHashtable
    foreach ($key in $local.Keys) { $base[$key] = $local[$key] }
    $base | ConvertTo-Json | Set-Content "$out/locales/$lang.json" -Encoding utf8NoBOM
}
foreach ($name in 'ui.html','pages.js') {
    $source = Get-Content "$ui/$name" -Raw
    $source.Replace('GOLDEN HOUR  ·  MARE-IO','STAGE  /  MOTION STUDY').Replace('GOLDEN HOUR','STAGE   /   MOTION').Replace('Before Sunset','When the Wind Rises').Replace('日落前的彩排','风起时') |
        Set-Content "$out/$name" -Encoding utf8NoBOM
}
if ($CefArchive) { Copy-Item -LiteralPath $CefArchive -Destination "$out/windows_amd64.tar.gz" }
Copy-Item -LiteralPath "$PSScriptRoot/../PHYSICS.md" -Destination "$out/README.md"
