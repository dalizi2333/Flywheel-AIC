#Requires -Version 7.4
# Disposable integrated client. Test author-owned input, never an asset taken from a server.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Asset,
    [Parameter(Mandatory)][string] $YsmJar,
    [string] $Gradle, [string[]] $GradleArgs = @()
)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Use a clean shell for the singleplayer library test'
}
$root = (Resolve-Path "$PSScriptRoot/../../../..").Path
if (!$Gradle) { $Gradle = Join-Path $root 'gradlew.bat' }
$Asset = (Resolve-Path -LiteralPath $Asset).Path
$YsmJar = (Resolve-Path -LiteralPath $YsmJar).Path
$test = [guid]::NewGuid().ToString('N').Substring(0,12)
$game = Join-Path $root "neoforge/run/library/$test"
Write-Host "Library run: $game"
& $Gradle -p $root --no-configuration-cache --console=plain -I "$PSScriptRoot/../s2c/prepare.gradle" @GradleArgs `
    "-PlibraryRun=$test" :flywheel-neoforge:runS2pLibrary
if ($LASTEXITCODE) { throw 'Cannot prepare singleplayer client' }
$null = New-Item "$game/mods","$game/config" -ItemType Directory -Force
$null = New-Item "$game/library-probe" -ItemType File
Copy-Item -LiteralPath $YsmJar -Destination "$game/mods"
'earlyWindowControl = false' | Set-Content -Encoding ascii "$game/config/fml.toml"
'showLoadWarnings = false' | Set-Content -Encoding ascii "$game/config/neoforge-client.toml"
@"
onboardAccessibility:false
pauseOnLostFocus:false
renderDistance:4
simulationDistance:5
enableVsync:false
maxFps:45
guiScale:2
tutorialStep:none
showAutosaveIndicator:false
soundCategory_master:0.0
bobView:false
inactivityFpsLimit:"minimized"
"@ | Set-Content -Encoding ascii "$game/options.txt"

$launch = Get-Content -LiteralPath "$game/launch.json" -Raw | ConvertFrom-Json
$libs = @((Get-Content "$game/classpath.txt" -Raw) -split ';' |
    Where-Object { $_ -match '[/\\](sqlite-jdbc|slf4j-api|gson)-[\d.]+\.jar$' })
$cp = (@("$root/neoforge/build/classes/java/api","$root/neoforge/build/resources/main") + $libs) -join [IO.Path]::PathSeparator

function Invoke-OwnerCommand([string[]] $Command, [string] $Expected) {
    $answer = & $launch.java -cp $cp "$root/tools/asset-service/Manage.java" --local $game @Command
    if ($LASTEXITCODE -or !($answer -match $Expected)) { throw "Unexpected owner command result $answer" }
    Write-Host "$($Command[0]) $answer"
}

function Wait-LibraryLine([string] $Pattern) {
    $until = (Get-Date).AddMinutes(3)
    while ($true) {
        $match = Select-String -LiteralPath $log -Pattern $Pattern -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($match) { return $match.Matches[0].Value }
        if ($proc.HasExited -or (Get-Date) -gt $until) { throw "Missing $Pattern in $log" }
        Start-Sleep -Milliseconds 250
    }
}

$digest = (Get-FileHash -LiteralPath $Asset).Hash.ToLowerInvariant()
foreach ($stage in 'install','restore') {
    $log = "$game/$stage.log"
    $options = @('-Xmx1450m','-XX:ActiveProcessorCount=3') + @($launch.args | ForEach-Object { '"' + $_ + '"' })
    if ($stage -eq 'restore') {
        # A client must ignore even an explicitly enabled external configuration. Port zero
        # would fail validation on a dedicated server. This never contacts an external host.
        "[database]`nenabled = true`nhost = `"127.0.0.1`"`nport = 0`nrealm = `"wrong`"" |
            Set-Content -Encoding utf8 "$game/config/flywheel-aic.toml"
        $options = @('-Dflywheel.test.restore=true') + $options
    }
    $proc = Start-Process -FilePath $launch.java -WorkingDirectory $game -WindowStyle Hidden -PassThru `
        -ArgumentList $options -RedirectStandardOutput $log -RedirectStandardError "$game/$stage.err"
    try {
        $ready = Wait-LibraryLine 'LIBRARY_READY uuid=[a-f0-9-]{36}'
        $player = [guid]::Parse(($ready -split '=')[1]).ToString()
        if ($stage -eq 'install') {
            $owner = $player
            Invoke-OwnerCommand @('equip',$owner,'0',$Asset) "revision=1 digest=$digest"
        } elseif ($player -ne $owner) { throw 'Changed player identity on restart' }
        $draw = Wait-LibraryLine 'LIBRARY_DRAW_PASS .*'
        Write-Host $draw
        if ($stage -eq 'restore') {
            Invoke-OwnerCommand @('revoke',$owner,'1') 'revision=2 digest=null'
            Write-Host (Wait-LibraryLine 'LIBRARY_REVOKE_PASS .*')
        }
        if (!$proc.WaitForExit(45000) -or $proc.ExitCode) { throw 'Library client did not exit cleanly' }
        foreach ($pattern in 'Flywheel-AIC client library ready \(SQLite\)', 'Flywheel-AIC asset service started \(SQLITE,') {
            if (!(Select-String -Quiet -LiteralPath $log -Pattern $pattern)) { throw "Missing $pattern" }
        }
        if (Select-String -LiteralPath $log -Quiet -Pattern 'PostgreSQL unavailable|SQLITE_FALLBACK|asset database unavailable') {
            throw 'Integrated server unexpectedly used the external settings'
        }
    } finally {
        if (!$proc.HasExited) { Stop-Process -InputObject $proc }
    }
}
Invoke-OwnerCommand @('show',$owner) 'revision=2 digest=null'
Write-Host 'SINGLEPLAYER_LIBRARY_PASS startups=2 worlds=2 imports=1 restored=true revoked=true'
