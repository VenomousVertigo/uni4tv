# Sends an update to every installed TV Aberta, through the newest GitHub release.
#   .\publish.ps1 "What changed"             new app version (older sticks ask the viewer to install it)
#   .\publish.ps1 "What changed" -Channels   only the channel list, applied without asking
param([Parameter(Mandatory)][string]$Notes, [switch]$Channels)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location -LiteralPath $PSScriptRoot
$repo = 'VenomousVertigo/uni4tv'
$list = 'app\src\main\assets\channels.json'
$latest = "https://github.com/$repo/releases/latest/download/update.json"

function Step-Number([string]$File, [string]$Pattern) {
    $text = [IO.File]::ReadAllText("$PSScriptRoot\$File")
    $match = [regex]::Match($text, $Pattern)
    if (-not $match.Success) { throw "No version number in $File" }
    $number = [int]$match.Groups[1].Value + 1
    $text = $text.Remove($match.Groups[1].Index, $match.Groups[1].Length).Insert($match.Groups[1].Index, "$number")
    [IO.File]::WriteAllText("$PSScriptRoot\$File", $text)
    $number
}

# A TV only takes a list with a higher number than the one it has.
Step-Number $list '"version":\s*(\d+)' | Out-Null
$channelList = [IO.File]::ReadAllText("$PSScriptRoot\$list") | ConvertFrom-Json

if ($Channels) {
    $info = Invoke-RestMethod $latest
    $version = $info.versionCode
    $info.channels = $channelList
} else {
    $version = Step-Number 'gradle.properties' '(?m)^appVersion=(\d+)'
    & .\build.ps1 -Live
    if ($LASTEXITCODE -ne 0) { throw 'The build or its tests failed. Nothing was published.' }
    $info = [pscustomobject]@{
        versionCode = $version
        apk = "https://github.com/$repo/releases/download/v0.$version/uni4tv.apk"
        sha256 = (Get-FileHash -LiteralPath uni4tv.apk -Algorithm SHA256).Hash.ToLower()
        channels = $channelList
    }
}
$file = Join-Path $PSScriptRoot 'build\update.json'
New-Item -ItemType Directory -Force (Split-Path $file) | Out-Null
[IO.File]::WriteAllText($file, ($info | ConvertTo-Json -Depth 20))

git add $list gradle.properties
git commit -q -m $Notes
git push -q origin main
if ($Channels) {
    gh release upload "v0.$version" $file --repo $repo --clobber
} else {
    # A draft until both files are up, so no TV ever sees half a release.
    gh release create "v0.$version" uni4tv.apk $file --repo $repo --target main --title "TV Aberta 0.$version" --notes $Notes --draft
    gh release edit "v0.$version" --repo $repo --draft=false --latest
}

# Check it the way the TV sees it: no login.
for ($i = 0; $i -lt 20; $i++) {
    $seen = try { Invoke-RestMethod $latest } catch { $null }
    if ($seen.versionCode -eq $version -and $seen.channels.version -eq $channelList.version) { break }
    Start-Sleep -Seconds 3
}
if ($seen.versionCode -ne $version -or $seen.channels.version -ne $channelList.version) { throw 'Published, but the public address does not show the update yet.' }
$download = Join-Path $PSScriptRoot 'build\check.apk'
Invoke-WebRequest $seen.apk -OutFile $download
$same = (Get-FileHash -LiteralPath $download -Algorithm SHA256).Hash -eq $seen.sha256
Remove-Item -LiteralPath $download
if (-not $same) { throw 'The published app does not match its checksum, so TVs will refuse it.' }
Write-Host "Published: app version $version, channel list $($channelList.version)"
