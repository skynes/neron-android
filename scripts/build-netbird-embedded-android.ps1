[CmdletBinding()]
param(
    [string]$AndroidSdk = '',
    [string]$NdkVersion = '27.1.12297006',
    [int]$AndroidApi = 30,
    [ValidateSet('android', 'android/arm64')]
    [string]$Target = 'android',
    [string]$GoMobile = '',
    [string]$Output = ''
)

$ErrorActionPreference = 'Stop'

function Fail([string]$Message) {
    throw "NetBird embedded Android build failed: $Message"
}

if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = $env:ANDROID_HOME
}
if ([string]::IsNullOrWhiteSpace($AndroidSdk)) {
    $AndroidSdk = $env:ANDROID_SDK_ROOT
}
if ([string]::IsNullOrWhiteSpace($AndroidSdk) -and $env:LOCALAPPDATA) {
    $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
if (-not (Test-Path -LiteralPath $AndroidSdk)) {
    Fail "Android SDK does not exist: $AndroidSdk"
}
$AndroidSdk = (Resolve-Path -LiteralPath $AndroidSdk).Path
$ndkPath = Join-Path $AndroidSdk "ndk\$NdkVersion"
if (-not (Test-Path -LiteralPath $ndkPath)) {
    Fail "Android NDK $NdkVersion does not exist: $ndkPath"
}
$ndkPath = (Resolve-Path -LiteralPath $ndkPath).Path

if ([string]::IsNullOrWhiteSpace($GoMobile)) {
    $command = Get-Command gomobile -ErrorAction SilentlyContinue
    if ($null -eq $command) {
        Fail 'gomobile was not found. Pass -GoMobile with a pinned host-amd64 binary.'
    }
    $GoMobile = $command.Source
}
if (-not (Test-Path -LiteralPath $GoMobile)) {
    Fail "gomobile does not exist: $GoMobile"
}
$GoMobile = (Resolve-Path -LiteralPath $GoMobile).Path
$env:Path = "$(Split-Path -Parent $GoMobile);$env:Path"

$moduleRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\native\netbird')).Path
if ([string]::IsNullOrWhiteSpace($Output)) {
    $Output = Join-Path $PSScriptRoot '..\build\netbird-embedded\netbird-embedded.aar'
}
$outputPath = if ([System.IO.Path]::IsPathRooted($Output)) {
    [System.IO.Path]::GetFullPath($Output)
} else {
    [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $Output))
}
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $outputPath) | Out-Null

$env:ANDROID_HOME = $AndroidSdk
$env:ANDROID_SDK_ROOT = $AndroidSdk
$env:ANDROID_NDK_HOME = $ndkPath
$env:ANDROID_NDK_ROOT = $ndkPath
$env:CGO_ENABLED = '0'
$env:GOTOOLCHAIN = 'go1.26.0+auto'

$arguments = @(
    'bind',
    "-target=$Target",
    '-androidapi', $AndroidApi.ToString(),
    '-o', $outputPath,
    '-javapkg=one.neron.android.netbird',
    '-ldflags=-linkmode=external -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384',
    '.'
)

Write-Host "Source: $moduleRoot"
Write-Host "NDK: $ndkPath"
Write-Host "gomobile: $GoMobile"
Write-Host "Output: $outputPath"

Push-Location $moduleRoot
try {
    if ($env:GOWORK -ne 'off' -and ((Test-Path -LiteralPath 'go.work') -or ($env:GOWORK -and $env:GOWORK -ne 'auto'))) {
        & $GoMobile @arguments
    } else {
        & python -B build.py $GoMobile @arguments
    }
    if ($LASTEXITCODE -ne 0) {
        Fail "gomobile bind exited with code $LASTEXITCODE"
    }
}
finally {
    Pop-Location
}

if (-not (Test-Path -LiteralPath $outputPath)) {
    Fail "gomobile completed without producing $outputPath"
}
Write-Host "Built $outputPath"
