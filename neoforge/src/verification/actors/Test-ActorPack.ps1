#Requires -Version 7.4
[CmdletBinding()]
param([Parameter(Mandatory)][string] $Backend)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$repo = (Resolve-Path "$PSScriptRoot/../../../..").Path
$work = Join-Path $repo "build/actor-pack/$([guid]::NewGuid().ToString('N'))"
$null = New-Item -ItemType Directory -Path "$work/classes"
$Backend = (Resolve-Path -LiteralPath $Backend).Path
& node "$repo/tools/skin-service/make-actors.mjs" $work --source
if ($LASTEXITCODE) { throw "Generating the comparison files requires Node.js with node:zlib crc32" }
& javac -encoding UTF-8 -cp $Backend -d "$work/classes" "$repo/tools/asset-service/PackParts.java"
if ($LASTEXITCODE) { throw 'PackParts compilation failed' }
$cp = @("$work/classes", $Backend) -join [IO.Path]::PathSeparator
foreach ($entry in @{doki='bell';maid='courier';blade='jade'}.GetEnumerator()) {
    $inputDir = "$work/$($entry.Value)"
    $result = "$inputDir/output.fwskin"
    & java -cp $cp PackParts $entry.Key $inputDir $result
    if ($LASTEXITCODE -or (Get-FileHash -LiteralPath "$inputDir.fwskin").Hash -ne (Get-FileHash -LiteralPath $result).Hash) {
        throw "Round-trip mismatch for $($entry.Key)"
    }
}
$small = New-Item -ItemType Directory -Path "$work/triangle"
Copy-Item -LiteralPath "$work/bell/palette.png","$work/bell/icon.png" -Destination $small
$obj = @('o head','v 0 0 0','v 1 0 0','v 0 1 0','vt 0 1','vt 1 1','vt 0 0','f -3/-3 -2/-2 -1/-1')
$obj | Set-Content -LiteralPath "$small/model.obj" -Encoding ascii
& java -cp $cp PackParts doki "$small" "$small/check.fwskin"
if ($LASTEXITCODE) { throw 'Triangle and negative index support failed' }
$bytes = [IO.File]::ReadAllBytes("$small/check.fwskin")
if ([Text.Encoding]::ASCII.GetString($bytes, 0, 4) -ne 'FWS1' -or $bytes.Length -ne 5172 -or
        [Convert]::ToHexString($bytes,5152,10) -ne [Convert]::ToHexString($bytes,5162,10)) {
    throw 'Triangle must end with a duplicated corner in FWS1'
}
function Confirm-RejectedActorInput([string]$Name, [string]$Reason) {
    $output = & java -cp $cp PackParts doki "$small" "$small/$Name.fwskin" 2>&1
    if (!$LASTEXITCODE -or ($output -join ' ') -notmatch $Reason) { throw "Expected $Name to be rejected with $Reason" }
    if ($Name -ne 'check' -and (Test-Path -LiteralPath "$small/$Name.fwskin")) { throw 'Rejected input produced a file' }
}
Confirm-RejectedActorInput 'check' 'FileAlreadyExistsException'
($obj -replace 'vt 0 1','vt NaN 1') | Set-Content -LiteralPath "$small/model.obj" -Encoding ascii
Confirm-RejectedActorInput 'uv' 'UV outside'
($obj -replace 'v 1 0 0','v 3 0 0') | Set-Content -LiteralPath "$small/model.obj" -Encoding ascii
Confirm-RejectedActorInput 'bounds' 'outside host bounds'
($obj -replace 'o head','g head/arm') | Set-Content -LiteralPath "$small/model.obj" -Encoding ascii
Confirm-RejectedActorInput 'group' 'face group'
$obj | Set-Content -LiteralPath "$small/model.obj" -Encoding ascii
Copy-Item -LiteralPath "$work/bell/normal.png" -Destination $small
Confirm-RejectedActorInput 'unpaired' 'together'
Write-Host 'ACTOR_PACK_PASS exact=3 legacy=1 rejected=5'
