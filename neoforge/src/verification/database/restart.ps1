#Requires -Version 7.4
# Fresh dedicated server. Optional pack checks load both host jars and exercise /reload and a warm fourth boot.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $PgBin,
    [string] $ServerSources, [string] $YsmJar, [string] $TaCZJar,
    [string] $Gradle, [string[]] $GradleArgs = @()
)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem Env: | Where-Object Name -match '^FW_(PG_|REALM$|ADAPTER$|TARGET$|ITEM_|AVATAR_|PLAYER_)') {
    throw 'Run the packaged-server test without external database or adapter settings'
}
$PgBin = (Resolve-Path -LiteralPath $PgBin).Path
$GradleArgs += ':flywheel-neoforge:jar'
. "$PSScriptRoot/../s2c/prepare.ps1" -ServerOnly
$game = "$base/Server"
$null = New-Item -ItemType Directory -Path "$game/mods","$game/config" -Force
$jar = Resolve-Path -LiteralPath "$root/neoforge/build/libs/flywheel-neoforge-1.0.7-mc26.1.jar"
Copy-Item -LiteralPath $jar.Path -Destination "$game/mods"
if ($ServerSources) {
    if (!$YsmJar -or !$TaCZJar) { throw 'Supply both host mod jars for server pack verification' }
    & "$PSScriptRoot/Install-ServerSources.ps1" -Server $game -ServerSources $ServerSources -YsmJar $YsmJar
    Copy-Item -LiteralPath $TaCZJar -Destination "$game/mods"
}
$launch = Get-Content "$game/launch.json" -Raw | ConvertFrom-Json
# Exclude source outputs, test mods and loose drivers. NeoForge must locate both nested drivers.
$entries = (Get-Content "$game/classpath.txt")[1].Trim('"') -split ';'
$runtime = @($entries | Where-Object { $_ -match '\.jar$' -and $_ -notmatch '/(flywheel[^/]*|postgresql|sqlite-jdbc)-[^/]+\.jar$' })
if (!$runtime -or $runtime.Count -eq $entries.Count) { throw 'Unexpected development classpath' }
@('-cp',('"' + ($runtime -join ';') + '"')) | Set-Content -Encoding utf8 "$game/runtime.txt"
$vm = @('-Xmx1050m','-XX:ActiveProcessorCount=2') + @($launch.args |
    Where-Object { $_ -notmatch '^-Dfml\.modFolders=' } |
    ForEach-Object { if ($_ -eq '@classpath.txt') { '@runtime.txt' } else { $_ } })

$admin = [Security.Cryptography.RandomNumberGenerator]::GetHexString(48)
$data = "$base/pgdata"
$pgLog = "$base/postgres.log"
$config = "$game/config/flywheel-aic.toml"
$library = "$game/flywheel-aic/skins.sqlite"
$reserved = [Net.Sockets.Socket]::new([Net.Sockets.SocketType]::Stream, [Net.Sockets.ProtocolType]::Tcp)
$reserved.Bind([Net.IPEndPoint]::new([Net.IPAddress]::Loopback,0))
$dbPort = $reserved.LocalEndPoint.Port
if ($dbPort -eq $port) { $reserved.Dispose(); throw 'Port collision, retry this test' }

function Start-LoopbackDatabase {
    $reserved.Dispose()
    $ctl = Start-Process -FilePath "$PgBin/pg_ctl.exe" -WindowStyle Hidden -PassThru `
        -ArgumentList @('-D',"`"$data`"",'-l',"`"$pgLog`"",'-o',"`"-h 127.0.0.1 -p $dbPort`"",'-w','start') `
        -RedirectStandardOutput "$base/pg.start" -RedirectStandardError "$base/pg.err"
    if (!$ctl.WaitForExit(75000) -or $ctl.ExitCode) { throw 'Cannot start disposable PostgreSQL' }
}

function Assert-Logins([int] $Expected) {
    $count = @(Select-String -LiteralPath $pgLog -Pattern 'connection authorized: user=probe_instance\b').Count
    if ($count -ne $Expected) { throw "Expected $Expected PostgreSQL logins, saw $count" }
}

function Wait-PackIndex([string] $Log, [int] $Nth, [string] $Expected) {
    $deadline = (Get-Date).AddSeconds(75)
    do {
        $lines = @(Select-String -LiteralPath $Log -Pattern 'Flywheel-AIC server pack (index|scan failed)')
        if ($lines.Count -ge $Nth) {
            if (!$lines[$Nth-1].Line.Contains($Expected)) { throw "Unexpected pack result in $Log at $Nth, wanted $Expected" }
            Write-Host "SERVER_INDEX_PASS check=$Nth $Expected"
            return
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    throw "Missing pack result in $Log at $Nth"
}

function Invoke-PackReload($Process, [string] $Log, [int] $Nth, [string] $Expected) {
    $Process.StandardInput.WriteLine('reload')
    $Process.StandardInput.Flush()
    Wait-PackIndex $Log $Nth $Expected
}

function Invoke-PackagedServer([string] $Backend, [switch] $Warm) {
    $info = [Diagnostics.ProcessStartInfo]::new($launch.java)
    $info.WorkingDirectory = $game
    $info.CreateNoWindow = $true
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    foreach ($option in $vm) { $info.ArgumentList.Add($option) }
    # Temporary role and directory only. A real server normally has a pre-provisioned reader.
    $info.Environment['FW_PG_PASSWORD'] = $admin
    $info.Environment['FW_PG_INIT'] = 'true'
    $proc = [Diagnostics.Process]::Start($info)
    $output = if ($Warm) { "$base/$Backend-warm.log" } else { "$base/$Backend.log" }
    $file = [IO.FileStream]::new($output, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::Read, 1)
    $stdout = $proc.StandardOutput.BaseStream.CopyToAsync($file)
    $stderr = $proc.StandardError.ReadToEndAsync()
    try {
        $until = (Get-Date).AddMinutes(2)
        while ($true) {
            $text = Get-Content -LiteralPath $output -Raw
            if ($text -match 'Done \(' -and $text.Contains("Flywheel-AIC asset service started ($Backend,")) { break }
            if ($proc.HasExited -or (Get-Date) -gt $until -or $text -match 'asset database unavailable|Failed to start the minecraft server') {
                throw "Server did not reach $Backend. Check $output"
            }
            Start-Sleep -Milliseconds 300
        }
        if ($Backend -eq 'SQLITE_FALLBACK') {
            if (!(Test-Path -LiteralPath $library)) { throw 'Missing local database after fallback' }
            Start-LoopbackDatabase
            # A working PostgreSQL is available for several polling periods before shutdown.
            Start-Sleep -Seconds 5
            Assert-Logins 0
        }
        if ($ServerSources) {
            $hot = 'total=2 hits=2 compiled=0 removed=0'
            $cold = 'total=2 hits=0 compiled=2 removed=0'
            Wait-PackIndex $output 1 $(if ($Warm) { $hot } else { $cold })
            if ($Warm) {
                Invoke-PackReload $proc $output 2 $hot
                $entry = "$game/world/datapacks/compiled/data/fwprobe/flywheel/tacz/mare"
                Add-Content -LiteralPath "$entry/skin.json" -Value ' ' -Encoding utf8
                Invoke-PackReload $proc $output 3 'total=2 hits=1 compiled=1 removed=0'
                Rename-Item -LiteralPath "$entry/skin.json" -NewName 'inactive.json'
                try {
                    Invoke-PackReload $proc $output 4 'total=1 hits=1 compiled=0 removed=1'
                } finally {
                    Rename-Item -LiteralPath "$entry/inactive.json" -NewName 'skin.json'
                }
                Invoke-PackReload $proc $output 5 'total=2 hits=1 compiled=1 removed=0'
                # Corrupt one manifest and remove a sibling in the same reload. Neither change
                # may be published, and no parser text may end up in the server warning.
                $other = "$game/world/datapacks/compiled/data/fwprobe/flywheel/ysm/mare"
                $saved = [IO.File]::ReadAllBytes("$entry/skin.json")
                Rename-Item -LiteralPath "$other/ysm.json" -NewName 'inactive.json'
                try {
                    Set-Content -LiteralPath "$entry/skin.json" -Value '{"version":"invalid-private-value"}' -Encoding ascii
                    Invoke-PackReload $proc $output 6 'server pack scan failed (key=fwprobe:tacz/mare,'
                    if (Select-String -LiteralPath $output -SimpleMatch 'invalid-private-value' -Quiet) {
                        throw 'Parser error exposed a private value'
                    }
                } finally {
                    [IO.File]::WriteAllBytes("$entry/skin.json", $saved)
                    Rename-Item -LiteralPath "$other/inactive.json" -NewName 'ysm.json'
                }
                Invoke-PackReload $proc $output 7 $hot
            }
        }
        $proc.StandardInput.WriteLine('stop')
        $proc.StandardInput.Flush()
        if (!$proc.WaitForExit(45000) -or $proc.ExitCode) { throw "Server did not shut down cleanly ($Backend)" }
    } finally {
        if (!$proc.HasExited) { $proc.Kill(); $proc.WaitForExit() }
        $null = $stdout.GetAwaiter().GetResult()
        $file.Dispose()
        $stderr.GetAwaiter().GetResult() | Set-Content "$base/$Backend.err"
        $proc.Dispose()
    }
    if (@(Select-String -LiteralPath $output -Pattern 'Flywheel-AIC asset service started').Count -ne 1 -or
            @(Select-String -LiteralPath $output -Pattern 'PostgreSQL unavailable').Count -ne [int]($Backend -eq 'SQLITE_FALLBACK') -or
            (Select-String -LiteralPath $output,"$base/$Backend.err" -SimpleMatch $admin -Quiet)) {
        throw "Unexpected backend change, warning or credential in logs ($Backend)"
    }
    Write-Host "PACKAGED_SERVER_PASS backend=$Backend"
}

try {
    $passwordFile = "$base/init.pw"
    try {
        Set-Content -LiteralPath $passwordFile -Value $admin -Encoding ascii
        & "$PgBin/initdb.exe" -D $data -U probe_instance --no-locale --no-sync -E UTF8 --auth=scram-sha-256 "--pwfile=$passwordFile" > "$base/init.log"
        if ($LASTEXITCODE) { throw 'Cannot initialize temporary cluster' }
    } finally { Remove-Item -LiteralPath $passwordFile -ErrorAction SilentlyContinue }
    Add-Content -LiteralPath "$data/postgresql.conf" -Encoding ascii -Value "log_connections = on"
    @"
[database]
enabled = true
host = "127.0.0.1"
port = $dbPort
database = "postgres"
username = "probe_instance"
realm = "local"
"@ | Set-Content -LiteralPath $config -Encoding ascii
    Invoke-PackagedServer SQLITE_FALLBACK
    $before = (Get-FileHash -LiteralPath $library).Hash
    Invoke-PackagedServer POSTGRESQL
    $logins = 1
    if ($ServerSources) {
        Invoke-PackagedServer POSTGRESQL -Warm
        $logins++
    }
    Assert-Logins $logins
    (Get-Content -LiteralPath $config) -replace 'enabled = true','enabled = false' |
        Set-Content -LiteralPath $config -Encoding ascii
    Invoke-PackagedServer SQLITE
    Assert-Logins $logins
    if ((Get-FileHash -LiteralPath $library).Hash -ne $before) { throw 'Unexpected change in the SQLite database' }
    Write-Host "DATABASE_RESTART_PASS boots=$($logins+2) logins=$logins sqliteUnchanged=true"
} finally {
    $reserved.Dispose()
    if (Test-Path -LiteralPath "$data/postmaster.pid") {
        & "$PgBin/pg_ctl.exe" -D $data -m fast -w stop
        if ($LASTEXITCODE) { throw "Stop the isolated database in $data" }
    }
}
