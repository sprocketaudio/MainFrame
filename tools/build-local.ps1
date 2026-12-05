param(
    [ValidateSet('1.21.1', '26.1.2')]
    [string]$Target
)

$ErrorActionPreference = 'Stop'
if (-not $Target) { throw 'Specify Minecraft 1.21.1 or 26.1.2.' }
[string[]]$GradleArgs = if ($args.Count -eq 0) { @('build') } else { $args }
$root = Split-Path -Parent $PSScriptRoot
$local = Join-Path $root '.local-build'
$platform = Join-Path (Join-Path $root 'platform') $Target
$previousGradleHome = $env:GRADLE_USER_HOME
$env:GRADLE_USER_HOME = Join-Path $local 'gradle-home'
$scratch = Join-Path $local 'tmp'
$userDir = Join-Path $local 'home'
foreach ($directory in @($scratch, $userDir, $env:GRADLE_USER_HOME)) {
    [IO.Directory]::CreateDirectory($directory) | Out-Null
}
$previousTemp = $env:TEMP
$previousTmp = $env:TMP
$previousAppData = $env:APPDATA
$previousLocalAppData = $env:LOCALAPPDATA
$previousCacheHome = $env:XDG_CACHE_HOME
$previousJdkOptions = $env:JDK_JAVA_OPTIONS
Push-Location -LiteralPath $platform
try {
    $env:TEMP = $scratch
    $env:TMP = $scratch
    $env:APPDATA = Join-Path $local 'appdata'
    $env:LOCALAPPDATA = Join-Path $local 'localappdata'
    $env:XDG_CACHE_HOME = Join-Path $local 'cache'
    foreach ($directory in @($env:APPDATA, $env:LOCALAPPDATA, $env:XDG_CACHE_HOME)) {
        [IO.Directory]::CreateDirectory($directory) | Out-Null
    }
    $env:JDK_JAVA_OPTIONS = "$previousJdkOptions `"-Djava.io.tmpdir=$scratch`" `"-Duser.home=$userDir`""
    & .\gradlew.bat --no-daemon @GradleArgs
    $result = $LASTEXITCODE
} finally {
    Pop-Location
    $env:TEMP = $previousTemp
    $env:TMP = $previousTmp
    $env:APPDATA = $previousAppData
    $env:LOCALAPPDATA = $previousLocalAppData
    $env:XDG_CACHE_HOME = $previousCacheHome
    $env:JDK_JAVA_OPTIONS = $previousJdkOptions
    $env:GRADLE_USER_HOME = $previousGradleHome
}
exit $result
