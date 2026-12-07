param(
    [switch]$All,
    [string[]]$Versions = @()
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
$gradle = (Get-Command gradle.bat -ErrorAction SilentlyContinue).Source
if (-not $gradle) {
    $gradle = (Get-Command gradle -ErrorAction SilentlyContinue).Source
}
if (-not $gradle) {
    throw "未找到 gradle，请安装 Gradle 9.x 并加入 PATH"
}

$jvmArgs = "-Xmx2G -XX:MaxMetaspaceSize=512m"
if ($env:M2SGUARD_TRUSTSTORE -and (Test-Path -LiteralPath $env:M2SGUARD_TRUSTSTORE)) {
    $trustStore = $env:M2SGUARD_TRUSTSTORE -replace '\\', '/'
    $jvmArgs = "$jvmArgs -Djavax.net.ssl.trustStore=$trustStore -Djavax.net.ssl.trustStorePassword=changeit"
}

$matrix = [ordered]@{
    '1.20.5'  = @('1.20.5+build.1',  '>=1.20.5 <1.20.6')
    '1.20.6'  = @('1.20.6+build.3',  '>=1.20.6 <1.21')
    '1.21'    = @('1.21+build.9',    '>=1.21 <1.21.1')
    '1.21.1'  = @('1.21.1+build.3',  '>=1.21.1 <1.21.2')
    '1.21.2'  = @('1.21.2+build.1',  '>=1.21.2 <1.21.3')
    '1.21.3'  = @('1.21.3+build.2',  '>=1.21.3 <1.21.4')
    '1.21.4'  = @('1.21.4+build.8',  '>=1.21.4 <1.21.5')
    '1.21.5'  = @('1.21.5+build.1',  '>=1.21.5 <1.21.6')
    '1.21.6'  = @('1.21.6+build.1',  '>=1.21.6 <1.21.7')
    '1.21.7'  = @('1.21.7+build.8',  '>=1.21.7 <1.21.8')
    '1.21.8'  = @('1.21.8+build.1',  '>=1.21.8 <1.21.9')
    '1.21.9'  = @('1.21.9+build.1',  '>=1.21.9 <1.21.10')
    '1.21.10' = @('1.21.10+build.3', '>=1.21.10 <1.21.11')
    '1.21.11' = @('1.21.11+build.6', '>=1.21.11 <1.21.12')
}

function Invoke-Build([string]$mc, [string]$yarn, [string]$range, [string]$suffix) {
    Write-Host "==> $mc ($suffix)"
    & $gradle -p $project build --no-daemon --console=plain `
        "-Dorg.gradle.jvmargs=$jvmArgs" "-Pbuild_mc=$mc" "-Pbuild_yarn=$yarn" "-Pbuild_range=$range" "-Pbuild_suffix=$suffix"
    if ($LASTEXITCODE -ne 0) { throw "构建失败: $mc" }
}

if ($All) {
    foreach ($key in $matrix.Keys) {
        $entry = $matrix[$key]
        Invoke-Build $key $entry[0] $entry[1] $key
    }
} elseif ($Versions.Count -gt 0) {
    foreach ($key in $Versions) {
        if (-not $matrix.Contains($key)) { throw "未知版本: $key" }
        $entry = $matrix[$key]
        Invoke-Build $key $entry[0] $entry[1] $key
    }
} else {
    Invoke-Build '1.21.11' '1.21.11+build.6' '>=1.20.5 <1.21.12' '1.20.5-1.21.11'
}
