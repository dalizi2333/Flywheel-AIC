# Rebuild the bundled, offline WebUI layout module. Normal Gradle builds do not run Cargo.
[CmdletBinding()]
param([switch]$Verify)

$ErrorActionPreference = 'Stop'
$previousFlags = $env:CARGO_ENCODED_RUSTFLAGS
Push-Location -LiteralPath (Join-Path $PSScriptRoot 'taffy')
try {
    if ((rustc --version) -notmatch '^rustc 1\.101\.0 ') {
        throw 'Use the pinned Rust 1.101.0 toolchain with its wasm32-unknown-unknown target'
    }
    $meta = cargo metadata --format-version 1 --filter-platform wasm32-unknown-unknown --locked | ConvertFrom-Json
    if ($LASTEXITCODE -ne 0) { throw 'cargo metadata failed' }
    $taffy = $meta.packages | Where-Object { $_.name -eq 'taffy' }
    $registry = Split-Path -Parent (Split-Path -Parent $taffy.manifest_path)
    $env:CARGO_ENCODED_RUSTFLAGS = @(
        "--remap-path-prefix=$registry=/crates"
        "--remap-path-prefix=$($meta.workspace_root)=/flywheel-layout"
        '-Clink-arg=--max-memory=67108864'
    ) -join [char]31
    cargo build --locked --target wasm32-unknown-unknown --release
    if ($LASTEXITCODE -ne 0) { throw 'cargo build failed' }
    $compiled = Join-Path $meta.target_directory 'wasm32-unknown-unknown/release/flywheel_layout.wasm'
    $runtime = Join-Path $PSScriptRoot 'runtime/dev/flywheelui/layout/taffy.wasm'
    if ($Verify) {
        if ((Get-FileHash -LiteralPath $compiled).Hash -ne (Get-FileHash -LiteralPath $runtime).Hash) {
            throw 'The rebuilt module differs from the bundled module'
        }
    } else {
        Copy-Item -LiteralPath $compiled -Destination $runtime
    }
    Get-FileHash -LiteralPath $runtime
} finally {
    Pop-Location
    $env:CARGO_ENCODED_RUSTFLAGS = $previousFlags
}
