# Load the bundled Vue SFC via a real game.json sibling in a private V9 copy.
param(
    [Parameter(Mandatory)][string]$Project,
    [string]$StageHome = (Join-Path $PSScriptRoot '../../build/install/stage'),
    [string]$Page = (Join-Path $PSScriptRoot '../../../webui/src/desktop/MotionLab.html'),
    [string]$Output = (Join-Path $PSScriptRoot ("../../build/motion-" + [guid]::NewGuid().ToString('N')))
)
$ErrorActionPreference = 'Stop'
$Project = (Resolve-Path -LiteralPath $Project).Path
$StageHome = (Resolve-Path -LiteralPath $StageHome).Path
$Page = (Resolve-Path -LiteralPath $Page).Path
$Output = [IO.Path]::GetFullPath($Output)
if (Test-Path -LiteralPath $Output) { throw 'Use an unused directory for test output.' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/javac.exe' } else { 'javac.exe' }
$lib = Join-Path $StageHome 'lib/*'
$classes = Join-Path $Output 'classes'
$game = Join-Path $Output 'project'
$null = New-Item -ItemType Directory -Path $game
Write-Host "Stage MotionLab test files in $Output"
foreach ($item in @('game.json','pages.js','locales','dialogue','rehearsal.js','sunset.js','shaders',
        'cast.json','model','mare-faces.json','mare-io.fwskin')) {
    Copy-Item -LiteralPath (Join-Path $Project $item) -Destination $game -Recurse
}
# Adapt component messages to the existing Stage action allowlist. The smoke test consumes
# these names directly and does not introduce additional game commands.
$bridge = @'
<script>
window.aicRender = () => {};
{
    const send = window.aicSend;
    window.aicSend = message => send('action:' + message.replace(':','_'));
}
</script>
'@
$html = [IO.File]::ReadAllText($Page)
if (!$html.Contains('</body>')) { throw "Expected a complete MotionLab document in $Page" }
[IO.File]::WriteAllText((Join-Path $game 'flywheel.html'),$html.Replace('</body>',$bridge + '</body>'))
$common = @('--enable-native-access=ALL-UNNAMED', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
    '-Daic.mute=true', '-Daic.offline=true', '-Daic.ui=flywheel', "-Daic.saves=$Output/saves")
& $java @common -cp $lib dev.engine_room.flywheel.stage.Stage "$game/game.json" "$Output/studio.png"
if ($LASTEXITCODE -ne 0) { throw 'Stage could not capture MotionLab.' }
& $javac -encoding UTF-8 -cp $lib -d $classes (Join-Path $PSScriptRoot 'WindowCheck.java')
if ($LASTEXITCODE -ne 0) { throw 'WindowCheck compilation failed.' }
& $java @common -cp "$classes;$lib" dev.engine_room.flywheel.stage.WindowCheck $game --motion
if ($LASTEXITCODE -ne 0) { throw 'MotionLab playback failed.' }
