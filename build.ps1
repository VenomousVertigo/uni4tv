# Tests and builds the app, then puts the result in uni4tv.apk.
# -Live also checks the real SBT and Euronews broadcasts (SBT is skipped outside Brazil).
param([switch]$Live)

$env:JAVA_HOME = Join-Path $PSScriptRoot '.tools\jdk'
$env:ANDROID_HOME = Join-Path $PSScriptRoot '.tools\sdk'
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tools\gradle-home'

$tasks = @('testDebugUnitTest', 'assembleRelease')
if ($Live) { $tasks += '-Plive' }
& (Join-Path $PSScriptRoot 'gradlew.bat') -p $PSScriptRoot @tasks
$result = $LASTEXITCODE
& (Join-Path $PSScriptRoot 'gradlew.bat') -p $PSScriptRoot --stop | Out-Null
if ($result -ne 0) { exit $result }
Copy-Item (Join-Path $PSScriptRoot 'app\build\outputs\apk\release\app-release.apk') (Join-Path $PSScriptRoot 'uni4tv.apk')
Write-Host 'Built uni4tv.apk'
