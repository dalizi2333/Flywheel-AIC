param(
    [string] $JavaHome = $env:JAVA_HOME,
    [switch] $Gl
)

$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    $compiler = if ($JavaHome) { Join-Path $JavaHome 'bin\javac.exe' } else { 'javac.exe' }
    $runtime = if ($JavaHome) { Join-Path $JavaHome 'bin\java.exe' } else { 'java.exe' }
    if (-not (Get-ChildItem -Path '..\build\desktop\lib\*-runtime.jar' -File -ErrorAction SilentlyContinue)) {
        throw 'Run the desktopBundle task in standalone/webui first.'
    }
    foreach ($id in 'react', 'svelte') {
        if (-not (Test-Path -LiteralPath "build\$id\index.html")) {
            throw 'Run pnpm run build in frameworks first.'
        }
    }
    New-Item -ItemType Directory -Force -Path 'build\classes' | Out-Null
    & $compiler --release 21 -encoding UTF-8 -cp '..\build\desktop\lib\*' -d 'build\classes' 'FrameworkProbe.java'
    if ($LASTEXITCODE -ne 0) { throw 'Could not compile FrameworkProbe.java' }
    $options = @()
    if ($Gl) { $options += '--gl' }
    & $runtime -Xmx768m --enable-native-access=ALL-UNNAMED '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp 'build\classes;..\build\desktop\lib\*' FrameworkProbe @options
    if ($LASTEXITCODE -ne 0) { throw 'FrameworkProbe failed' }
} finally {
    Pop-Location
}
