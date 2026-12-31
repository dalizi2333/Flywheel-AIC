#Requires -Version 7.4
# Run a downstream's test-only PanelProbe consumer on a hidden local OpenGL context.
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Backend,
    [Parameter(Mandatory)] [string] $Bundle,
    [Parameter(Mandatory)] [string] $Source,
    [Parameter(Mandatory)] [string] $Page,
    [string] $LwjglCache,
    [string] $Output
)
$ErrorActionPreference = 'Stop'
$Backend = (Resolve-Path -LiteralPath $Backend).Path
$Bundle = (Resolve-Path -LiteralPath $Bundle).Path
$Source = (Resolve-Path -LiteralPath $Source).Path
$Page = (Resolve-Path -LiteralPath $Page).Path
if (!$Output) { $Output = Join-Path $PSScriptRoot '../../../../build/gui-probe' }
$null = New-Item -Path $Output -ItemType Directory -Force
$Output = (Resolve-Path -LiteralPath $Output).Path
if (!$LwjglCache) {
    $cache = $env:GRADLE_USER_HOME ?? (Join-Path $HOME '.gradle')
    $LwjglCache = Join-Path $cache 'caches/modules-2/files-2.1/org.lwjgl'
}
$modules = foreach ($part in 'lwjgl','lwjgl-glfw','lwjgl-opengl') {
    foreach ($suffix in '.jar','-natives-windows.jar') {
        $name = "$part-3.3.6$suffix"
        $file = Get-ChildItem -LiteralPath "$LwjglCache/$part/3.3.6" -Recurse -File -Filter $name | Select-Object -First 1
        if (!$file) { throw "Missing $name. Run the standalone GUI SDK smoke test first." }
        $file.FullName
    }
}
$className = [IO.Path]::GetFileNameWithoutExtension($Source)
$cp = (@($Backend, $Output) + $modules) -join [IO.Path]::PathSeparator
& javac -encoding UTF-8 -cp $cp -d $Output "$PSScriptRoot/PanelProbe.java" $Source
if ($LASTEXITCODE) { throw 'Panel test compile failed' }
& java -Xmx384m --enable-native-access=ALL-UNNAMED "-Dflywheel.webui.bundle=$Bundle" -cp $cp $className $Page $Output
if ($LASTEXITCODE) { throw "Panel test failed for $className" }
