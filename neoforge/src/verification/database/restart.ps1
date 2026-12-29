#Requires -Version 7.4
# Three launches of a fresh dedicated server with only the built Flywheel JAR in mods.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $PgBin,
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

function Invoke-PackagedServer([string] $Backend) {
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
    $output = "$base/$Backend.log"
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
    Assert-Logins 1
    (Get-Content -LiteralPath $config) -replace 'enabled = true','enabled = false' |
        Set-Content -LiteralPath $config -Encoding ascii
    Invoke-PackagedServer SQLITE
    Assert-Logins 1
    if ((Get-FileHash -LiteralPath $library).Hash -ne $before) { throw 'Unexpected change in the SQLite database' }
    Write-Host 'DATABASE_RESTART_PASS boots=3 logins=1 sqliteUnchanged=true'
} finally {
    $reserved.Dispose()
    if (Test-Path -LiteralPath "$data/postmaster.pid") {
        & "$PgBin/pg_ctl.exe" -D $data -m fast -w stop
        if ($LASTEXITCODE) { throw "Stop the isolated database in $data" }
    }
}
