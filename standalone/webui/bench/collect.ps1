param(
    [ValidateRange(1, 30)][int] $Rounds = 3,
    [ValidateRange(1, 1000)][int] $FirstRound = 1,
    [ValidateRange(1, 5000)][int] $Samples = 120,
    [ValidateRange(0, 512)][int] $Preheat = 32,
    [ValidateSet('cpu','gl','async','preheat','preheat-gl','isolated')][string[]] $Modes = @('cpu','gl','async','preheat'),
    [string] $WebUI = (Join-Path $PSScriptRoot '..'),
    [int] $MinimumFreeMiB = 0,
    [string] $BaselineClasspath,
    [switch] $Baseline,
    [switch] $SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $WebUI).Path
$batch = Get-Date -Format 'yyyyMMdd-HHmmss'
$dir = Join-Path $root "build/reports/latency/$batch"
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
Push-Location -LiteralPath $root
try {
    if (!$SkipBuild) {
        & .\gradlew.bat desktopBundle probeClasses --offline --max-workers=2
        if ($LASTEXITCODE) { throw 'Build failed' }
    }
    New-Item -ItemType Directory -Path $dir | Out-Null
    $cp = 'build/classes/java/probe;build/desktop/lib/*'
    $variants = if ($Baseline) { @('base-cpu','base-gl') } else { $Modes }
    if ($BaselineClasspath -and !$Baseline) { $variants = @('base-cpu','base-gl') + $variants }
    for ($round = $FirstRound; $round -lt $FirstRound + $Rounds; $round++) {
        $order = @($variants)
        if ($round % 2 -eq 0) { [array]::Reverse($order) }
        foreach ($mode in $order) {
            $file = "$mode-$round"
            $reference = $mode.StartsWith('base-')
            $classes = if ($reference -and $BaselineClasspath) { $BaselineClasspath } else { $cp }
            $params = @('-Xmx960m','--enable-native-access=ALL-UNNAMED','-cp',$classes)
            if ($mode -eq 'isolated') { $params += '-Dflywheelui.shared=false' }
            if ($mode -eq 'async') {
                $params += @('AsyncBench',"$batch/$file.csv",$Samples)
            } else {
                $path = if ($mode.EndsWith('gl')) { 'gl' } else { 'cpu' }
                $params += @('LatencyBench',$path,"$batch/$file.csv",$Samples)
                if (!$reference) {
                    $params += $(if ($mode.StartsWith('preheat')) { $Preheat } else { 0 })
                    if ($mode -eq 'gl') { $params += 'motion' }
                }
            }
            $memory = [Math]::Round((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
            "[$file] $(Get-Date -Format o) freeMiB=$memory" | Tee-Object -FilePath (Join-Path $dir 'processes.log') -Append
            if ($memory -lt $MinimumFreeMiB) {
                throw "Available memory below requested measurement floor, run $file pending. Data kept at $dir"
            }
            & $java @params | Tee-Object -FilePath (Join-Path $dir "$file.log")
            if ($LASTEXITCODE) { throw "Probe failed at $file" }
            $after = [Math]::Round((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024)
            "[$file done] $(Get-Date -Format o) freeMiB=$after" | Tee-Object -FilePath (Join-Path $dir 'processes.log') -Append
        }
    }
    if (Get-Command node -ErrorAction SilentlyContinue) {
        & node (Join-Path $PSScriptRoot 'summarize.mjs') $dir
        if ($LASTEXITCODE) { throw 'Summary failed' }
    }
    Write-Output "Raw measurements in $dir"
} finally {
    Pop-Location
}
