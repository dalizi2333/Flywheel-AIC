# Windows x64 / JDK 25. Uses a local, pinned official snapshot and the existing 1.20.1 SRG cache.
# -CompileOnly emits one JSON object with absolute classpath and dll fields. No model is opened.
[CmdletBinding()]
param(
    [string] $Model,
    [string] $YsmJar,
    [string] $MinecraftJar,
    [string] $Frames,
    [string] $Hide = '',
    [switch] $BatchBench,
    [switch] $CompileOnly
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../..").Path
$work = Join-Path $root 'build/legacy-probe'
$out = Join-Path $work 'probe'
$gradleHome = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $HOME '.gradle' }
$modules = Join-Path $gradleHome 'caches/modules-2/files-2.1'
$libs = Join-Path $root 'standalone/preview/build/install/preview/lib'
$jdk = Split-Path -Parent (Get-Command javac.exe).Source
if ($BatchBench -and ($Frames -or $CompileOnly)) { throw '-BatchBench expects -Model without -Frames or -CompileOnly.' }
if (!$CompileOnly) {
    if (!$Model) { throw 'Pass -Model with a local .ysm file, or use -CompileOnly.' }
    $Model = (Resolve-Path -LiteralPath $Model).Path
    if ($Frames) { $Frames = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Frames) }
}
if (!$YsmJar) { $YsmJar = Join-Path $work 'ysm-3.0-snap2-forge+mc1.20.1.jar' }
if (!$MinecraftJar) {
    $MinecraftJar = Join-Path $gradleHome 'caches/neoformruntime/intermediate_results/rename_30644eeb23c69aa7c2c80fe937ab80a056c1c354_output.jar'
}
$YsmJar = (Resolve-Path -LiteralPath $YsmJar).Path
$MinecraftJar = (Resolve-Path -LiteralPath $MinecraftJar).Path
$null = New-Item -ItemType Directory -Path $out,"$work/native" -Force
$dll = Join-Path $work 'native/ysm.dll'

# Only the JNI binary from the official YesSteveModel/YesSteveModel 3.0-snapshot1 release.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$stream = [System.IO.File]::OpenRead($YsmJar)
try {
    $expected = '2E199BB92487ACD217304613CE5841461C32DEC52C9B8F71ED412ADF22AF277E'
    if ((Get-FileHash -InputStream $stream -Algorithm SHA256).Hash -ne $expected) {
        throw 'Expected the official ysm-3.0-snap2-forge+mc1.20.1.jar release asset.'
    }
    $stream.Position = 0
    $archive = [System.IO.Compression.ZipArchive]::new($stream, [System.IO.Compression.ZipArchiveMode]::Read)
    try {
        $entry = $archive.GetEntry('META-INF/native/ysm.dll')
        if (!$entry) { throw 'Missing Windows library in YSM snapshot.' }
        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $dll, $true)
    } finally { $archive.Dispose() }
} finally { $stream.Dispose() }

if (!(Test-Path -Path "$libs/flywheel-aic-gl-*.jar")) {
    & "$root/gradlew.bat" -p "$root/standalone" preview:installDist | Out-Host
    if ($LASTEXITCODE) { throw 'Could not build desktop preview dependencies.' }
}

$dependencies = @(
    'net.minecraftforge/fmlcore/1.20.1-47.4.10'
    'net.minecraftforge/fmlloader/1.20.1-47.4.10'
    'net.minecraftforge/forge/1.20.1-47.4.10'
    'net.minecraftforge/forgespi/7.0.1'
    'com.electronwill.night-config/core/3.6.4'
    'com.mojang/logging/1.1.1'
    'org.apache.maven/maven-artifact/3.8.5'
    'net.java.dev.jna/jna/5.12.1'
    'com.google.guava/guava/31.1-jre'
    'it.unimi.dsi/fastutil/8.5.9'
    'org.apache.logging.log4j/log4j-api/2.19.0'
    'com.google.code.gson/gson/2.10'
    'org.slf4j/slf4j-api/2.0.1'
    'io.netty/netty-buffer/4.1.82.Final'
    'io.netty/netty-common/4.1.82.Final'
    'org.apache.commons/commons-lang3/3.12.0'
    'commons-io/commons-io/2.11.0'
)
$jars = @(
    $out
    $YsmJar
    foreach ($dep in $dependencies) {
        $files = @(Get-ChildItem -Path "$modules/$dep/*/*.jar" -File | Where-Object Name -NotMatch 'sources|javadoc')
        if (!$files) { throw "Missing cached 1.20.1 dependency: $dep" }
        $files.FullName
    }
    $MinecraftJar
    (Get-ChildItem -LiteralPath $libs -File -Filter '*.jar').FullName
)
$cp = $jars -join ';'
$sources = (Get-ChildItem -LiteralPath "$PSScriptRoot/src/main/java" -Recurse -File -Filter '*.java').FullName
$main = 'dev.engine_room.flywheel.legacy.LegacyCheck'
if ($BatchBench) {
    $sources += (Get-ChildItem -LiteralPath "$PSScriptRoot/src/bench/java" -Recurse -File -Filter '*.java').FullName
    $sources += (Resolve-Path "$root/standalone/preview/src/bench/java/dev/engine_room/flywheel/preview/BatchBench.java").Path
    $main = 'dev.engine_room.flywheel.legacy.LegacyBatch'
}
& "$jdk/javac.exe" --release 25 -proc:none -encoding UTF-8 -cp $cp -d $out @sources | Out-Host
if ($LASTEXITCODE) { throw 'Legacy probe compilation failed.' }
if ($CompileOnly) {
    [pscustomobject]@{ classpath = $cp; dll = $dll } | ConvertTo-Json -Compress
    return
}

$inputs = @($Model, $dll)
if ($Frames) { $inputs += $Frames }
Push-Location -LiteralPath $work
try {
    & "$jdk/java.exe" --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow -Xmx1536m "-Daic.probe.hide=$Hide" -cp $cp $main @inputs
    if ($LASTEXITCODE) { throw "Legacy probe failed ($LASTEXITCODE)." }
} finally { Pop-Location }
