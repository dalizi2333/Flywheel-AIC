#Requires -Version 7.4
# Use the shared isolated PostgreSQL / NeoForge harness. TaCZ is compile-only in this mode.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Asset,
    [Parameter(Mandatory)][string] $TaCZJar,
    [Parameter(Mandatory)][string] $YsmJar,
    [string] $LegacyYsmJar,
    [switch] $Selector,
    [Parameter(Mandatory)][string] $PgBin,
    [switch] $SharedAvatars,
    [switch] $SplitViews,
    [switch] $HotSwap,
    [string] $AvatarAsset,
    [string] $Gradle, [string[]] $GradleArgs = @()
)
$ErrorActionPreference = 'Stop'
& "$PSScriptRoot/run.ps1" @PSBoundParameters
