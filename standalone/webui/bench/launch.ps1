#Requires -Version 7.0
param(
    [ValidateSet('cpu','gl')][string] $Mode = 'cpu',
    [ValidateRange(1,30)][int] $Rounds = 5,
    [switch] $Component,
    [string] $ReferencePage,
    [ValidateRange(100,5000)][int] $Samples = 120,
    [ValidateSet('default','default32','default256','tier1','quick','quick64','quick256')]
    [string[]] $Profiles = @('default','tier1','quick','quick64','quick256'),
    [string] $JavaHome = $env:JAVA_HOME
)

# Run only the desktop probes. Do not change JAVA_TOOL_OPTIONS or affect game JVMs.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$java = if ($JavaHome) { Join-Path $JavaHome 'bin/java.exe' } else { 'java.exe' }
$fixture = if ($Component) { 'component' } else { 'launch' }
$batch = $fixture + '-' + $Mode + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
$folder = Join-Path $root "build/reports/latency/$batch"
if (!$Profiles.Count -or @($Profiles | Select-Object -Unique).Count -ne $Profiles.Count) {
    throw 'Specify distinct profiles'
}
if ($ReferencePage) {
    if (!$Component) { throw 'Use -ReferencePage with -Component' }
    $ReferencePage = (Resolve-Path -LiteralPath $ReferencePage).Path
}
Push-Location -LiteralPath $root
try {
    if (!(Test-Path 'build/classes/java/probe/LatencyBench.class') -or !(Test-Path 'build/desktop/lib')) {
        throw 'Run gradlew.bat desktopBundle probeClasses first'
    }
    [void](New-Item -ItemType Directory -Path $folder)
    "Output: $folder"
    $history = Join-Path $folder 'processes.log'
    & $java -version 2>&1 | ForEach-Object { "$_" } | Set-Content -LiteralPath $history -Encoding utf8
    if ($LASTEXITCODE) { throw 'JDK not available' }
    $runtime = @(Get-ChildItem -LiteralPath 'build/desktop/lib' -Filter '*-runtime.jar' -File)
    if ($runtime.Count -ne 1) { throw 'Expected exactly one Flywheel UI runtime JAR' }
    "Runtime SHA256 $((Get-FileHash -LiteralPath $runtime[0].FullName).Hash)" | Add-Content -LiteralPath $history
    "Probe SHA256 $((Get-FileHash -LiteralPath 'build/classes/java/probe/LatencyBench.class').Hash)" | Add-Content -LiteralPath $history
    $order = @($Profiles)
    if ($Component -or $Mode -eq 'gl') {
        "Current HTML $((Get-FileHash 'src/desktop/MotionLab.html').Hash)" | Add-Content -LiteralPath $history
    }
    if ($ReferencePage) {
        "Reference HTML $((Get-FileHash -LiteralPath $ReferencePage).Hash)" | Add-Content -LiteralPath $history
        $order = @($Profiles | ForEach-Object { "previous-$_"; $_ })
    }
    for ($round = 1; $round -le $Rounds; $round++) {
        foreach ($variant in $order) {
            $profile = $variant -replace '^previous-', ''
            $options = @('-Xmx960m','--enable-native-access=ALL-UNNAMED')
            if (!$profile.StartsWith('default')) { $options += '-XX:TieredStopAtLevel=1' }
            if ($profile.StartsWith('quick')) {
                $options += @('-XX:CompileThresholdScaling=0.25','-Dpolyglot.engine.Mode=latency')
            }
            $clicks = if ($profile -match '^(quick|default)([0-9]+)$') { [int]$Matches[2] } else { 0 }
            $file = "$variant-$round"
            $arguments = $options + @('-cp','build/classes/java/probe;build/desktop/lib/*',
                'LatencyBench',$Mode,"$batch/$file.csv",$Samples,$clicks)
            if ($Component) {
                $arguments += 'component'
                if ($variant.StartsWith('previous-')) { $arguments += $ReferencePage }
            }
            elseif ($Mode -eq 'gl') { $arguments += 'motion' }
            $free = [Math]::Round((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
            "$(Get-Date -Format o) freeMiB=$free $($arguments -join ' ')" |
                Tee-Object -FilePath $history -Append
            & $java @arguments *> (Join-Path $folder "$file.log")
            if ($LASTEXITCODE) { throw "Probe failed at $file. See $folder" }
            if (!(Test-Path -LiteralPath (Join-Path $folder "$file.csv"))) { throw "Missing $file.csv" }
        }
        if ($order.Count -gt 1) { $order = @($order[1..($order.Count - 1)]) + $order[0] }
    }
    & node (Join-Path $PSScriptRoot 'summarize.mjs') $folder
    if ($LASTEXITCODE) { throw 'Summary failed' }
    & node (Join-Path $PSScriptRoot 'launch-results.mjs') $folder
    if ($LASTEXITCODE) { throw 'Startup summary failed' }
    "Output: $folder"
} finally {
    Pop-Location
}
