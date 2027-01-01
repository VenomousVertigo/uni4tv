# Installs or updates TV Aberta on a Fire TV stick on the same network.
# Usage: .\install.ps1 192.168.0.50
param([Parameter(Mandatory)][string]$StickIp)

$adb = Join-Path $PSScriptRoot '.tools\sdk\platform-tools\adb.exe'
$apk = Join-Path $PSScriptRoot 'uni4tv.apk'
$device = "${StickIp}:5555"

& $adb connect $device
Write-Host 'If the TV asks to allow USB debugging, choose "Always allow" and OK. Waiting up to 60 seconds.'
$ready = $false
for ($i = 0; $i -lt 30 -and -not $ready; $i++) {
    $ready = (& $adb -s $device get-state 2>$null) -eq 'device'
    if (-not $ready) {
        Start-Sleep -Seconds 2
        & $adb connect $device | Out-Null
    }
}
if ($ready) {
    # -i: the app counts as its own installer, so Android 12 and newer let it update without asking.
    & $adb -s $device install -r -i local.uni4tv $apk
    $installed = $LASTEXITCODE -eq 0
    # The "allow this app to install apps" switch, so the viewer never has to find it in Settings.
    if ($installed) { & $adb -s $device shell appops set local.uni4tv REQUEST_INSTALL_PACKAGES allow }
    if ($installed) { & $adb -s $device shell am start -n local.uni4tv/.MainActivity }
}
& $adb disconnect $device | Out-Null
& $adb kill-server

if (-not $ready) { Write-Error "Could not reach $device. Check the IP address and that ADB debugging is on."; exit 1 }
if (-not $installed) { Write-Error 'The install failed. The reason is above.'; exit 1 }
Write-Host 'Done. TV Aberta is open on the TV.'
