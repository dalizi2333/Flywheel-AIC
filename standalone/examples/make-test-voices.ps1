# Build optional, synthetic local test recordings with Windows SAPI.
# Usage: pwsh -File make-test-voices.ps1 C:\path\to\project
param([Parameter(Mandatory=$true)][string]$Project)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $Project).Path
$speaker=New-Object -ComObject SAPI.SpVoice
$voices=@{"zh-CN"="Huihui";"en-US"="Zira"}
foreach($locale in $voices.Keys) {
    $voice=$speaker.GetVoices() | Where-Object { $_.GetDescription().Contains($voices[$locale]) } | Select-Object -First 1
    if (!$voice) {Write-Warning "No voice for $locale";continue}
    $speaker.Voice=$voice
    $dir=Join-Path $root "voices/$locale"
    $null=New-Item -Path $dir -ItemType Directory -Force
    foreach($file in Get-ChildItem -LiteralPath "$root/dialogue" -Filter "*.jsonl" -File) {
        foreach($row in Get-Content -LiteralPath $file.FullName -Encoding utf8) {
            if (!$row.Trim()) {continue}
            $line=ConvertFrom-Json -InputObject $row
            if ($line.id -notmatch '^[a-zA-Z0-9_.-]{1,128}$' -or $line.voice.$locale -ne "voices/$locale/$($line.id).wav") {continue}
            $out=Join-Path $dir "$($line.id).wav"
            if (Test-Path -LiteralPath $out) {continue}
            $stream=New-Object -ComObject SAPI.SpFileStream
            $stream.Format.Type=22
            $stream.Open($out,3,$false)
            try {
                $speaker.AudioOutputStream=$stream
                $speaker.Rate=if($line.speaker -eq 'partner'){1}else{0}
                $null=$speaker.Speak([string]$line.text.$locale,16)
            } finally {$stream.Close()}
        }
    }
}
Get-ChildItem -Path "$root/voices/*/*.wav" -File|Measure-Object -Property Length -Sum|Select-Object Count,Sum
