# termail-update.ps1: lädt das neueste Release von Termail und installiert/aktualisiert es
# Aufruf: .\termail-update.ps1 [-Force]   (-Force / -Reinstall: .jar neu installieren, auch wenn aktuell)
param(
    [Alias('Reinstall')]
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Repo   = 'Broetchenenjoyer/termail'
$App    = 'termail'
$Share  = Join-Path $env:LOCALAPPDATA $App
$Bin    = Join-Path $Share 'bin'
$Config = Join-Path $env:APPDATA "$App\config.lua"   # Default für config-path=
$Start  = Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs'

New-Item -ItemType Directory -Force -Path $Share, $Bin, (Split-Path $Config) | Out-Null

# Neuestes Release abfragen
$rel = Invoke-RestMethod -Headers @{ 'User-Agent' = $App } `
    -Uri "https://api.github.com/repos/$Repo/releases/latest"
$tag = $rel.tag_name
$url = ($rel.assets | Where-Object { $_.name -like '*.jar' } | Select-Object -First 1).browser_download_url

if (-not $tag) { Write-Error "Couldn't find a release."; exit 1 }
if (-not $url) { Write-Error "No .jar asset in release $tag."; exit 1 }

# Update?
$verFile = Join-Path $Share 'VERSION'
$jar     = Join-Path $Share "$App.jar"
if (-not $Force -and (Test-Path $verFile) -and (Test-Path $jar) -and ((Get-Content $verFile -Raw).Trim() -eq $tag)) {
    Write-Host "already up to date ($tag). Use -Force to reinstall."
    exit 0
}

Write-Host "installing $tag ..."
Invoke-WebRequest -Headers @{ 'User-Agent' = $App } -Uri $url -OutFile "$jar.tmp"
Move-Item -Force "$jar.tmp" $jar
Set-Content -Path $verFile -Value $tag -NoNewline

# Starter (config-path= wird vorangestellt, eigene Angabe danach kann sie überschreiben)
$launcher = @'
@echo off
javaw -jar "%LOCALAPPDATA%\termail\termail.jar" "config-path=%APPDATA%\termail\config.lua" %*
'@
Set-Content -Path (Join-Path $Bin "$App.cmd") -Value $launcher -Encoding ASCII

# Bin-Ordner in den User-PATH
$userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
if (($userPath -split ';') -notcontains $Bin) {
    [Environment]::SetEnvironmentVariable('Path', ($userPath.TrimEnd(';') + ";$Bin"), 'User')
    Write-Host "added $Bin to PATH (neues Terminal öffnen)."
}

# Startmenü-Eintrag (öffnet ein Konsolenfenster)
$sc = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $Start 'Termail.lnk'))
$sc.TargetPath       = Join-Path $Bin "$App.cmd"
$sc.WorkingDirectory = $env:USERPROFILE
$sc.Description      = 'Terminal-Mailclient'
$sc.Save()

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Write-Warning 'Java nicht im PATH gefunden, Termail braucht eine JRE.'
}

Write-Host "ready: $tag"
