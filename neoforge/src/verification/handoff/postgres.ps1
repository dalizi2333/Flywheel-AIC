#Requires -Version 7.4
# Internal helper for run.ps1. Never uses an existing data directory or external DB.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $RunDirectory,
    [Parameter(Mandatory)][string] $PgBin,
    [Parameter(Mandatory)][string] $JdbcJar,
    [Parameter(Mandatory)][string] $Java
)
$ErrorActionPreference = 'Stop'
$PgBin = (Resolve-Path -LiteralPath $PgBin).Path
$JdbcJar = (Resolve-Path -LiteralPath $JdbcJar).Path
$run = (Resolve-Path -LiteralPath $RunDirectory).Path
$repo = (Resolve-Path "$PSScriptRoot/../../../..").Path
if ((Split-Path $run) -ne (Resolve-Path "$repo/neoforge/build/verification/handoff").Path) { throw 'Unexpected probe directory' }
$instance = [guid]::ParseExact((Split-Path $run -Leaf), 'D').ToString()
if (!(Test-Path -LiteralPath "$run/item.nbt")) { throw 'Run the handoff probe first' }
$work = (New-Item -Path "$run/pg-$([guid]::NewGuid().ToString('N'))" -ItemType Directory).FullName
$data = Join-Path $work 'data'
$null = New-Item -ItemType Directory -Path "$work/flywheel"
Copy-Item -LiteralPath "$repo/tools/asset-service/schema.sql" -Destination "$work/flywheel/skin-schema.sql"
$javac = Join-Path (Split-Path $Java) 'javac'
$cp = @($work, $run, $JdbcJar) -join [IO.Path]::PathSeparator
& $javac -J-XX:ActiveProcessorCount=2 -J-Xmx192m --release 25 -proc:none -encoding UTF-8 -d $work -cp $cp "$PSScriptRoot/HandoffDatabase.java"
if ($LASTEXITCODE) { throw 'Cannot compile the PostgreSQL handoff check' }

$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
try {
    $listener.Start()
    $port = $listener.LocalEndpoint.Port
} finally { $listener.Stop() }
$secrets = @{}
foreach ($role in 'admin','reader','writer') { $secrets[$role] = [Security.Cryptography.RandomNumberGenerator]::GetHexString(48) }

function Start-HandoffCheck([string] $Action, [string] $Realm = 'handoff_destination') {
    $role = switch ($Action) { 'init' { 'admin' } 'read' { 'reader' } default { 'writer' } }
    $info = [Diagnostics.ProcessStartInfo]::new($Java)
    $info.WorkingDirectory = $work
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    foreach ($key in @($info.Environment.Keys)) {
        if ($key -like 'FW_*' -or $key -like 'HANDOFF_*') { $null = $info.Environment.Remove($key) }
    }
    $info.Environment['FW_PG_HOST'] = '127.0.0.1'
    $info.Environment['FW_PG_PORT'] = "$port"
    $info.Environment['FW_PG_DATABASE'] = 'postgres'
    $info.Environment['FW_REALM'] = $Realm
    $info.Environment['FW_PG_USER'] = "handoff_$role"
    $info.Environment['FW_PG_PASSWORD'] = $secrets[$role]
    if ($Action -eq 'init') {
        $info.Environment['HANDOFF_READER'] = $secrets.reader
        $info.Environment['HANDOFF_WRITER'] = $secrets.writer
    }
    foreach ($arg in '-XX:ActiveProcessorCount=2', '-Xmx128m', '-cp', $cp, 'dev.engine_room.flywheel.api.skin.HandoffDatabase', $Action, $instance) {
        $info.ArgumentList.Add($arg)
    }
    $process = [Diagnostics.Process]::Start($info)
    if ($Action -eq 'read') { return $process }
    try {
        $process.WaitForExit()
        if ($process.ExitCode) { throw "Handoff DB action failed ($Action)" }
    } finally { $process.Dispose() }
}
function Test-HandoffRealm([string] $Realm) {
    $reader = Start-HandoffCheck read $Realm
    try {
        $phases = if ($Realm -eq 'handoff_source') { 0 } else { 3 }
        foreach ($phase in 0..$phases) {
            if ($phase -gt 0) {
                $action = if ($phase -eq 2) { 'revoke' } else { 'grant' }
                Start-HandoffCheck $action
                $reader.StandardInput.Write('1')
                $reader.StandardInput.Flush()
            }
            $line = $reader.StandardOutput.ReadLineAsync().WaitAsync([TimeSpan]::FromSeconds(30)).GetAwaiter().GetResult()
            $allowed = if ($Realm -eq 'handoff_source') { 'A' } elseif ($phase -in 1,3) { 'B' } else { 'none' }
            if ($line -cne "ITEM_HANDOFF_DB_PASS realm=$Realm phase=$phase allowed=$allowed") { throw "Unexpected reader result ($line)" }
            Write-Host $line
        }
        $reader.WaitForExit()
        if ($reader.ExitCode) { throw "Reader failed on $Realm" }
    } finally {
        $reader.StandardInput.Close()
        if (!$reader.WaitForExit(20000)) { $reader.Kill() }
        $reader.Dispose()
    }
}

$passwordFile = "$work/init.pw"
try {
    try {
        Set-Content -LiteralPath $passwordFile -Value $secrets.admin -Encoding ascii
        & "$PgBin/initdb.exe" -D $data -U handoff_admin --no-locale --no-sync -E UTF8 --auth=scram-sha-256 "--pwfile=$passwordFile" > "$work/init.log"
        if ($LASTEXITCODE) { throw 'Cannot initialize temporary cluster' }
    } finally { Remove-Item -LiteralPath $passwordFile -ErrorAction SilentlyContinue }
    $arguments = @('-D', "`"$data`"", '-l', "`"$work/postgres.log`"", '-o', "`"-h 127.0.0.1 -p $port`"", '-w', 'start')
    $ctl = Start-Process -FilePath "$PgBin/pg_ctl.exe" -WindowStyle Hidden -PassThru -ArgumentList $arguments -RedirectStandardOutput "$work/start.log" -RedirectStandardError "$work/start.err"
    if (!$ctl.WaitForExit(75000) -or $ctl.ExitCode) { throw 'Cannot start temporary cluster' }
    Start-HandoffCheck init
    Start-HandoffCheck seed
    Test-HandoffRealm handoff_source
    Test-HandoffRealm handoff_destination
    Test-HandoffRealm handoff_source
} finally {
    if (Test-Path -LiteralPath "$data/postmaster.pid") {
        & "$PgBin/pg_ctl.exe" -D $data -m fast -w stop
        if ($LASTEXITCODE) { throw "Cannot stop temporary cluster at $data" }
    }
    if ([IO.Path]::GetDirectoryName($work) -eq $run -and [IO.Path]::GetFileName($work) -cmatch '^pg-[0-9a-f]{32}$' -and
            (Test-Path -LiteralPath $data) -and !(Test-Path -LiteralPath "$data/postmaster.pid")) {
        $resolved = (Resolve-Path -LiteralPath $data).Path
        if ((Split-Path $resolved) -ne $work -or (Get-Item -LiteralPath $resolved).LinkType) { throw 'Unexpected data path' }
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
