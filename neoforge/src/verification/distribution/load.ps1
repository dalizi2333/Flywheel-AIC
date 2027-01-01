#Requires -Version 7.4
# Isolated packaged-JAR tests. Only development dependencies and the game are on the launch classpath.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $UpstreamJar,
    [Parameter(Mandatory)][string] $YsmJar,
    [Parameter(Mandatory)][string] $TaCZJar,
    [string] $PreviousBackendJar,
    [string[]] $AdditionalHosts = @(), [string[]] $Libraries = @(),
    [string] $Gradle, [string[]] $GradleArgs = @(),
    [ValidateSet('full','missing','official','old_extension','previous_aic','ysm','yes_steve_model','slashblade','touhou_little_maid')][string[]] $Cases = @('full','missing','official','old_extension','ysm','yes_steve_model'),
    [ValidateSet('Server','ViewerA')][string[]] $Roles = @('Server','ViewerA')
)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Use a clean environment to avoid contacting a configured database'
}
$UpstreamJar, $YsmJar, $TaCZJar = @($UpstreamJar,$YsmJar,$TaCZJar | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
if ($PreviousBackendJar) {
    $PreviousBackendJar = (Resolve-Path -LiteralPath $PreviousBackendJar).Path
    $old = [IO.Compression.ZipFile]::OpenRead($PreviousBackendJar)
    try {
        $reader = [IO.StreamReader]::new($old.GetEntry('META-INF/neoforge.mods.toml').Open())
        try { $oldToml = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if ($oldToml -notmatch '(?ms)modId\s*=\s*"flywheel_aic"\s*(?:#[^\n]+\n\s*)?version\s*=\s*"(1\.0\.7\.[3456])"') {
            throw 'Expected a previously packaged Flywheel-AIC 1.0.7.3 through 1.0.7.6 backend'
        }
        $previous = $Matches[1]
    } finally { $old.Dispose() }
    if (!$PSBoundParameters.ContainsKey('Cases')) { $Cases += 'previous_aic' }
} elseif ('previous_aic' -in $Cases) {
    throw 'The previous_aic case requires a 1.0.7.3 through 1.0.7.6 backend via -PreviousBackendJar'
}
$GradleArgs += ':flywheel-neoforge:jar'
. "$PSScriptRoot/../s2c/prepare.ps1"
$backendJar = (Resolve-Path "$root/neoforge/build/libs/flywheel-neoforge-1.0.7-mc26.1.jar").Path

$AdditionalHosts = @($AdditionalHosts | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$Libraries = @($Libraries | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$groups = @(& "$PSScriptRoot/audit.ps1" -Backend $backendJar -Downstream (@($TaCZJar,$YsmJar) + $AdditionalHosts) -PassThru)
$groupList = $groups.Group -join ';'
$requiredIds = @($groups.Group | Select-Object -Skip 1 | ForEach-Object { ($_ -split ',')[0] })
$numContainers = ($groupList -split '[,;]').Count
$numFiles = $groups.Count
if ($previous -eq '1.0.7.6' -and 'previous_aic' -in $Cases -and 'dokimobs' -notin $requiredIds) {
    throw 'Include the new DokiMobs host to test rejection of 1.0.7.6'
}
$conflicts = [ordered]@{ ysm = 'ysm_aic'; yes_steve_model = 'ysm_aic'; slashblade = 'slashblade_aic'; touhou_little_maid = 'touhou_little_maid_aic' }
foreach ($legacy in $conflicts.Keys) {
    if ($conflicts[$legacy] -notin $requiredIds) {
        if ($legacy -in $Cases) { throw "Cannot test $legacy without $($conflicts[$legacy])" }
    } elseif (!$PSBoundParameters.ContainsKey('Cases') -and $legacy -notin $Cases) {
        $Cases += $legacy
    }
}

function New-LoadFixture([string]$Id, [string]$Source, [string]$Classpath, [string]$Version = '1.0.0') {
    $classes = "$base/$Id-classes"
    $null = New-Item -ItemType Directory -Path "$classes/META-INF"
    "modLoader=`"javafml`"`nloaderVersion=`"[0,)`"`nlicense=`"CC0-1.0`"`n[[mods]]`nmodId=`"$Id`"`nversion=`"$Version`"" |
        Set-Content -Encoding ascii "$classes/META-INF/neoforge.mods.toml"
    & javac -proc:none "@$Classpath" -d $classes $Source
    if ($LASTEXITCODE) { throw "Unable to compile $Id" }
    & jar --create --file "$base/$Id.jar" -C $classes .
    if ($LASTEXITCODE) { throw "Unable to package $Id" }
}

function Invoke-InstalledMods([string]$Role, [string]$Case) {
    $game = "$base/$Role-$Case"
    $client = $Role -eq 'ViewerA'
    $null = New-Item -ItemType Directory -Path "$game/mods","$game/config"
    $launch = Get-Content -LiteralPath "$base/$Role/launch.json" -Raw | ConvertFrom-Json
    $entries = (Get-Content "$base/$Role/classpath.txt")[1].Trim('"') -split ';'
    $runtime = @($entries | Where-Object {
        $_ -match '\.jar$' -and $_ -notmatch '/(flywheel[^/]*|postgresql|sqlite-jdbc|ysm|tacz)-[^/]+\.jar$'
    })
    if (!$runtime -or $runtime.Count -eq $entries.Count) { throw 'Unexpected development classpath' }
    @('-cp',('"' + ($runtime -join ';') + '"')) | Set-Content -Encoding utf8 "$game/runtime.txt"
    if (!(Test-Path -LiteralPath "$base/aic_load_check.jar")) {
        New-LoadFixture 'aic_load_check' "$PSScriptRoot/LoadCheck.java" "$game/runtime.txt"
    }
    $required = @($TaCZJar,$YsmJar,"$base/aic_load_check.jar") + $AdditionalHosts + $Libraries
    if ($Case -in 'official','old_extension') { $required += $UpstreamJar }
    elseif ($Case -eq 'previous_aic') { $required += $PreviousBackendJar }
    elseif ($Case -ne 'missing') { $required += $backendJar }
    if ($Case -eq 'old_extension') {
        if (!(Test-Path -LiteralPath "$base/flywheel_aic.jar")) {
            'package fixture.flywheel_aic; @net.neoforged.fml.common.Mod("flywheel_aic") public class Previous {}' |
                Set-Content -Encoding ascii "$base/Previous.java"
            New-LoadFixture flywheel_aic "$base/Previous.java" "$game/runtime.txt" '1.0.7'
        }
        $required += "$base/flywheel_aic.jar"
    }
    if ($conflicts.Contains($Case)) {
        if (!(Test-Path -LiteralPath "$base/$Case.jar")) {
            "package fixture.$Case; @net.neoforged.fml.common.Mod(`"$Case`") public class Legacy {}" |
                Set-Content -Encoding ascii "$base/Legacy.java"
            New-LoadFixture $Case "$base/Legacy.java" "$game/runtime.txt"
        }
        $required += "$base/$Case.jar"
    }
    Copy-Item -LiteralPath $required -Destination "$game/mods"
    if ($client) {
        Copy-Item -LiteralPath "$base/$Role/options.txt" -Destination $game
        'earlyWindowControl = false' | Set-Content -Encoding ascii "$game/config/fml.toml"
        'showLoadWarnings = false' | Set-Content -Encoding ascii "$game/config/neoforge-client.toml"
    } else {
        Copy-Item -LiteralPath "$base/Server/server.properties" -Destination $game
    }
    $info = [Diagnostics.ProcessStartInfo]::new($launch.java)
    $info.WorkingDirectory = $game
    $info.CreateNoWindow = $true
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $info.RedirectStandardOutput = $info.RedirectStandardError = $true
    foreach ($arg in @('-Xmx2048m','-XX:ActiveProcessorCount=3',"-Daic.load.groups=$groupList") + @($launch.args)) {
        if ($arg -match '^-Dfml\.modFolders=') { continue }
        if ($arg -eq '@classpath.txt') { $arg = '@runtime.txt' }
        if ($client -and $arg -like '@*RunProgramArgs.txt') {
            (Get-Content -LiteralPath $arg.Substring(1)) | Where-Object { $_ -notmatch '^--quickPlayMultiplayer$|^127\.0\.0\.1:' } |
                Set-Content "$game/program.txt" -Encoding utf8
            $arg = '@program.txt'
        }
        $info.ArgumentList.Add($arg)
    }
    $log = "$game/launch.log"
    $file = [IO.FileStream]::new($log, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::Read, 1)
    $proc = [Diagnostics.Process]::Start($info)
    $output = $proc.StandardOutput.BaseStream.CopyToAsync($file)
    $errors = $proc.StandardError.ReadToEndAsync()
    try {
        $until = (Get-Date).AddMinutes(3)
        do {
            if ($proc.HasExited) { $output.GetAwaiter().GetResult() | Out-Null }
            $body = Get-Content -LiteralPath $log -Raw
            $accepted = $body -match "AIC_LOADER_PASS containers=$numContainers files=$numFiles\b"
            if ($Case -eq 'full') {
                if ($client) {
                    if ($accepted -and $body -match 'AIC_TITLE_PASS') { break }
                } elseif ($accepted -and $body -match 'Done \(' -and $body -match 'Flywheel-AIC asset service started \(SQLITE,') {
                    $proc.StandardInput.WriteLine('stop')
                    $proc.StandardInput.Flush()
                    break
                }
            } else {
                if ($accepted) { throw "Incorrectly loaded $Role-$Case" }
                $failed = if ($Case -eq 'previous_aic') {
                    $newHosts = if ($previous -eq '1.0.7.6') { @('dokimobs') }
                        else { @($requiredIds | Where-Object { $_ -in 'ysm_aic','tacz','slashblade_aic','touhou_little_maid_aic','dokimobs' }) }
                    $body -match 'flywheel_aic' -and $body -match [regex]::Escape($previous) -and
                        ('dokimobs' -notin $newHosts -or $body -match '1\.0\.7\.7') -and
                        !($newHosts | Where-Object { $body -notmatch ("\b" + [regex]::Escape($_) + "\b") }) -and
                        ('tacz' -notin $newHosts -or ($body -match '\btacz_aic\b' -and $body -match '1\.0\.7\.6')) -and
                        $body -match '(?i)missing or unsupported|requires .+flywheel_aic'
                } elseif ($Case -in 'missing','official','old_extension') {
                    $body -match 'flywheel_aic' -and !($requiredIds | Where-Object { $body -notmatch ("\b" + [regex]::Escape($_) + "\b") }) -and
                        $body -match '(?i)missing or unsupported|requires .+flywheel_aic'
                } else {
                    $body -match "\b$Case\b" -and $body -match ("\b" + $conflicts[$Case] + "\b") -and $body -match '(?i)incompatible|conflict'
                }
                if ($failed) {
                    Write-Host "AIC_REJECT_PASS $Role $Case"
                    return
                }
            }
            if ($proc.HasExited -or (Get-Date) -gt $until) { throw "See $log and launch.err" }
            Start-Sleep -Milliseconds 300
        } while ($true)
        if (!$proc.WaitForExit(45000) -or $proc.ExitCode) { throw "$Role failed shutdown" }
        $output.GetAwaiter().GetResult() | Out-Null
        $body = Get-Content -LiteralPath $log -Raw
        $once = if ($client) { 'Flywheel-AIC client library ready' } else { 'Flywheel-AIC asset service started' }
        if ([regex]::Matches($body,$once).Count -ne 1 -or [regex]::Matches($body,'AIC_LOADER_PASS').Count -ne 1) {
            throw "Unexpected initialization count in $log"
        }
        Write-Host "AIC_PACKAGE_PASS $Role ids=$numContainers hosts=$($numFiles - 1) service=1"
    } finally {
        if (!$proc.HasExited) { $proc.Kill(); $proc.WaitForExit() }
        $output.GetAwaiter().GetResult() | Out-Null
        $errors.GetAwaiter().GetResult() | Set-Content -LiteralPath "$game/launch.err"
        $file.Dispose()
        $proc.Dispose()
    }
}

foreach ($role in $Roles) {
    foreach ($case in $Cases) { Invoke-InstalledMods $role $case }
}
