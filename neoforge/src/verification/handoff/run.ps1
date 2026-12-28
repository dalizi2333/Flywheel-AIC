#Requires -Version 7.4
# Use the local Minecraft codec and cached libraries, never a game directory.
[CmdletBinding()]
param([string] $JavaHome, [string] $PgBin, [string] $JdbcJar)
$ErrorActionPreference = 'Stop'
if ([bool]$PgBin -ne [bool]$JdbcJar) { throw 'For the optional database check, supply both -PgBin and -JdbcJar' }
$repo = (Resolve-Path "$PSScriptRoot/../../../..").Path
$gradleHome = $env:GRADLE_USER_HOME ?? "$HOME/.gradle"
$mc = "$gradleHome/caches/neoformruntime/artifacts/minecraft_26.1.2"
$minecraft = "$gradleHome/caches/fabric-loom/26.1.2/minecraft-merged.jar"
$patched = "$repo/neoforge/build/moddev/artifacts/minecraft-patched-26.1.2.126.jar"
$manifest = "$repo/neoforge/build/tmp/createMinecraftArtifacts/nfrt_artifact_manifest.properties"
foreach ($file in $minecraft, $patched, $manifest) {
    if (!(Test-Path -LiteralPath $file)) { throw "Missing 26.1.2 development artifact $file" }
}
$libraries = (Get-Content -Raw -LiteralPath "$($mc)_version_manifest.json" | ConvertFrom-Json).libraries.name
$jars = foreach ($line in Get-Content -LiteralPath $manifest) {
    $id, $path = $line.Replace('\:', ':').Replace('\\', '\') -split '=', 2
    if ($id -cin $libraries -or $id -like 'org.jetbrains:annotations:*') { $path }
}
$java = if ($JavaHome) { Join-Path $JavaHome 'bin/java' } else { (Get-Command java -CommandType Application).Source }
$javac = Join-Path (Split-Path $java) 'javac'
$sources = @("$repo/neoforge/src/api/java", "$repo/standalone/api/src/main/java") -join [IO.Path]::PathSeparator
$instance = [guid]::NewGuid().ToString()
$out = (New-Item -ItemType Directory -Path "$repo/neoforge/build/verification/handoff/$instance").FullName
# ItemSkinInstance uses NeoForge's CustomData.contains. Supply that class without booting the mod loader.
$component = 'net/minecraft/world/item/component/CustomData.class'
$null = New-Item -ItemType Directory -Path (Split-Path "$out/$component")
$zip = [IO.Compression.ZipFile]::OpenRead($patched)
try { [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry($component), "$out/$component") }
finally { $zip.Dispose() }
$cp = (@($out, $minecraft) + $jars) -join [IO.Path]::PathSeparator
& $javac -J-XX:ActiveProcessorCount=2 -J-Xmx256m --release 25 -proc:none -encoding UTF-8 -sourcepath $sources -d $out -cp $cp "$PSScriptRoot/HandoffProbe.java"
if ($LASTEXITCODE) { throw 'Offline handoff probe compilation failed' }
foreach ($side in 'source', 'destination') {
    $info = [Diagnostics.ProcessStartInfo]::new($java)
    $info.WorkingDirectory = $out
    $info.UseShellExecute = $false
    foreach ($key in @($info.Environment.Keys)) {
        if ($key -like 'FW_*') { $null = $info.Environment.Remove($key) }
    }
    $info.Environment['FW_REALM'] = "handoff_$side"
    foreach ($arg in '-XX:ActiveProcessorCount=2', '-Xmx512m', '-Djoml.nounsafe=true', '-cp', $cp, 'dev.engine_room.flywheel.api.skin.HandoffProbe', $side, $instance) {
        $info.ArgumentList.Add($arg)
    }
    $proc = [Diagnostics.Process]::Start($info)
    try {
        $proc.WaitForExit()
        if ($proc.ExitCode) { throw "Offline handoff probe failed on $side" }
    } finally { $proc.Dispose() }
}
if ($PgBin) {
    & "$PSScriptRoot/postgres.ps1" -RunDirectory $out -Java $java -PgBin $PgBin -JdbcJar $JdbcJar
}
