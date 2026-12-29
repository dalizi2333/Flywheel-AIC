#Requires -Version 7.4
# Explicit local mode only. PostgreSQL administration uses Manage.java separately.
[CmdletBinding()]
param(
    [Parameter(Mandatory,Position=0)][string] $GameDirectory,
    [Parameter(Mandatory,Position=1)][ValidateSet("init","show","equip","equip-index","catalog","unbind","revoke")][string] $Action,
    [string] $Classpath,
    [ValidatePattern('^[a-z0-9][a-z0-9._-]{0,39}$')][string] $Choice,
    [Parameter(Position=2,ValueFromRemainingArguments)][string[]] $Parameters
)
$ErrorActionPreference = 'Stop'
$instance = Get-Item -LiteralPath $GameDirectory
if (!$instance.PSIsContainer) { throw "Expected the game directory" }
$cp = $Classpath
if (!$cp) {
    $backend = "$PSScriptRoot/../mods/flywheel-neoforge-1.0.7-mc26.1.jar"
    if (!(Test-Path -LiteralPath $backend -PathType Leaf) -or !(Test-Path -LiteralPath "$PSScriptRoot/lib" -PathType Container)) {
        throw "Use the matching development kit or pass -Classpath with the backend, Gson, SQLite JDBC and SLF4J"
    }
    $cp = @($backend, "$PSScriptRoot/lib/*") -join [IO.Path]::PathSeparator
}
if ($Choice -and $Action -in 'catalog','init') { throw "Choose an item/character action for -Choice" }
$mode = @()
if ($Choice) { $mode = @('--choice', $Choice) }
if ($Action -eq 'catalog') {
    if ($Parameters) { throw "catalog takes no additional parameters" }
    & java --enable-native-access=ALL-UNNAMED -cp $cp "$PSScriptRoot/Manage.java" catalog $instance.FullName
} else {
    & java --enable-native-access=ALL-UNNAMED -cp $cp "$PSScriptRoot/Manage.java" --local $instance.FullName @mode $Action.ToLowerInvariant() @Parameters
}
if ($LASTEXITCODE) { throw "Local asset command failed (exit $LASTEXITCODE)" }
