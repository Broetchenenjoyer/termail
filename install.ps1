# termail-update.ps1: downloads the latest Termail release and installs/updates it
# Usage: .\termail-update.ps1 [-f|--force|--reinstall]   (reinstall .jar even if up to date)
#        .\termail-update.ps1 [-u|--uninstall]           (remove everything again)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Fail($msg, $code = 1) {
    [Console]::Error.WriteLine($msg)
    exit $code
}

$Force     = $false
$Uninstall = $false
foreach ($arg in $args) {
    switch -Regex ($arg) {
        '^(?i:-f|--?force|--?reinstall)$' { $Force = $true }
        '^(?i:-u|--?uninstall)$'          { $Uninstall = $true }
        default { Fail "Unknown option: $arg" 2 }
    }
}

$Repo   = 'Broetchenenjoyer/termail'
$App    = 'termail'
$Share  = Join-Path $env:LOCALAPPDATA $App
$Bin    = Join-Path $Share 'bin'
$Config = Join-Path $env:APPDATA "$App\config.lua"   # default for config-path=
$Start  = Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs'
$Link   = Join-Path $Start 'Termail.lnk'

# Uninstall
if ($Uninstall) {
    # Start menu entry
    if (Test-Path $Link) { Remove-Item -Force $Link; Write-Host "removed start menu entry." }

    # PATH entry
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    if ($userPath) {
        $parts = $userPath -split ';' | Where-Object { $_ -and ($_ -ne $Bin) }
        $new   = $parts -join ';'
        if ($new -ne $userPath.TrimEnd(';')) {
            [Environment]::SetEnvironmentVariable('Path', $new, 'User')
            Write-Host "removed $Bin from PATH."
        }
    }

    # Program files (jar, VERSION, launcher)
    if (Test-Path $Share) { Remove-Item -Recurse -Force $Share; Write-Host "removed $Share." }

    # Config directory
    $cfgDir = Split-Path $Config
    if (Test-Path $cfgDir) { Remove-Item -Recurse -Force $cfgDir; Write-Host "removed $cfgDir." }

    Write-Host "uninstalled."
    exit 0
}

New-Item -ItemType Directory -Force -Path $Share, $Bin, (Split-Path $Config) | Out-Null

# Query latest release
$rel = Invoke-RestMethod -Headers @{ 'User-Agent' = $App } `
    -Uri "https://api.github.com/repos/$Repo/releases/latest"
$tag = $rel.tag_name
$url = ($rel.assets | Where-Object { $_.name -like '*.jar' } | Select-Object -First 1).browser_download_url

if (-not $tag) { Fail "Couldn't find a release." }
if (-not $url) { Fail "No .jar asset in release $tag." }

# Up to date?
$verFile = Join-Path $Share 'VERSION'
$jar     = Join-Path $Share "$App.jar"
if (-not $Force -and (Test-Path $verFile) -and (Test-Path $jar) -and ((Get-Content $verFile -Raw).Trim() -eq $tag)) {
    Write-Host "already up to date ($tag). Use --force to reinstall."
    exit 0
}

Write-Host "installing $tag ..."
Invoke-WebRequest -Headers @{ 'User-Agent' = $App } -Uri $url -OutFile "$jar.tmp"
Move-Item -Force "$jar.tmp" $jar
Set-Content -Path $verFile -Value $tag -NoNewline

# Launcher (config-path= is prepended; a user-supplied one after it can override)
$launcher = @'
@echo off
java -jar "%LOCALAPPDATA%\termail\termail.jar" "config-path=%APPDATA%\termail\config.lua" %*
'@
Set-Content -Path (Join-Path $Bin "$App.cmd") -Value $launcher -Encoding ASCII

# Add bin folder to user PATH
$userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
if (($userPath -split ';') -notcontains $Bin) {
    [Environment]::SetEnvironmentVariable('Path', ($userPath.TrimEnd(';') + ";$Bin"), 'User')
    Write-Host "added $Bin to PATH (open a new terminal)."
}

# Start menu entry (opens a console window)
$sc = (New-Object -ComObject WScript.Shell).CreateShortcut($Link)
$sc.TargetPath       = Join-Path $Bin "$App.cmd"
$sc.WorkingDirectory = $env:USERPROFILE
$sc.Description      = 'Terminal mail client'
$sc.Save()

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    [Console]::Error.WriteLine('Warning: java not found in PATH, Termail needs a JRE.')
}

Write-Host "ready: $tag"
