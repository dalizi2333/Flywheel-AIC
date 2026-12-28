# Windows x64, JDK 25, cached NeoForge development dependencies.
[CmdletBinding()]
param([string] $JavaHome, [switch] $Benchmark, [ValidateSet('33', '43')][string] $Context = '43')

$ErrorActionPreference = 'Stop'
$java = if ($JavaHome) { Join-Path $JavaHome 'bin/java.exe' } else { (Get-Command java.exe).Source }
$javac = Join-Path (Split-Path $java) 'javac.exe'
$repo = (Resolve-Path "$PSScriptRoot/../../../..").Path
$backend = "$repo/standalone/core/src/main"
$out = "$repo/neoforge/build/verification/pose"
$manifest = "$repo/neoforge/build/tmp/createMinecraftArtifacts/nfrt_artifact_manifest.properties"
if (!(Test-Path -LiteralPath $manifest)) {
    throw 'Build the NeoForge development artifacts before running the pose probe.'
}
$jars = foreach ($line in Get-Content -LiteralPath $manifest) {
    $id, $path = $line.Replace('\:', ':').Replace('\\', '\') -split '=', 2
    if ($id -match '^(org.lwjgl:lwjgl(-opengl|-glfw)?:3\.4\.1(:natives-windows)?|org.joml:joml:1\.10\.8)$') { $path }
}
if ($jars.Count -ne 7) { throw 'Expected LWJGL, OpenGL, GLFW, their Windows x64 natives and JOML.' }
$sources = (Get-ChildItem -LiteralPath "$backend/java/dev/engine_room/flywheel/backend/pose" -File -Filter '*.java').FullName
$main = if ($Benchmark) { 'PoseBench' } else { 'PoseProbe' }
$jvm = @('--enable-native-access=ALL-UNNAMED', "-Dpose.major=$($Context[0])")
if (!$Benchmark) { $jvm += '-Djoml.nounsafe=true' }
$null = New-Item -ItemType Directory -Path $out -Force
& $javac --release 25 -encoding UTF-8 -proc:none -d $out -cp ($jars -join ';') $sources "$PSScriptRoot/$main.java"
if ($LASTEXITCODE) { throw 'Pose probe compilation failed' }
$classpath = @($out, "$backend/resources") + $jars
$previous = $env:SHIM_MCCOMPAT
try {
    # Requests are hints. Verify GL_RENDERER in the output on hybrid systems.
    foreach ($hint in '0x800000001', '0x800000000') {
        $env:SHIM_MCCOMPAT = $hint
        & $java @jvm -cp ($classpath -join ';') $main
        if ($LASTEXITCODE) { throw "Pose probe failed for $hint" }
    }
} finally {
    $env:SHIM_MCCOMPAT = $previous
}
