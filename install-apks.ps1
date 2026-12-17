$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Apks = @{
    Brain = Join-Path $Root 'brain-app\build\outputs\apk\debug\brain-app-debug.apk'
    Controller = Join-Path $Root 'controller-app\build\outputs\apk\debug\controller-app-debug.apk'
    Backup = Join-Path $Root 'backup-controller\build\outputs\apk\debug\backup-controller-debug.apk'
}
foreach ($item in $Apks.GetEnumerator()) { if (-not (Test-Path $item.Value)) { throw "$($item.Key) APK missing. Run .\build-apks.ps1 first." } }
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw 'adb not found. Install Android SDK Platform-Tools and add platform-tools to PATH.' }
Write-Host 'ADB devices:' -ForegroundColor Cyan
adb devices -l
$BrainSerial = Read-Host 'Enter Redmi Note 7 Pro serial'
$TabletSerial = Read-Host 'Enter Micromax P290 serial'
$InstallMoto = (Read-Host 'Install Moto G backup app now? (y/N)') -match '^(y|yes)$'
$MotoSerial = if ($InstallMoto) { Read-Host 'Enter Moto G serial' } else { '' }
$serials = @()
(adb devices) | ForEach-Object { if ($_ -match '^([^\s]+)\s+device$') { $serials += $Matches[1] } }
$required = @($BrainSerial, $TabletSerial); if ($InstallMoto) { $required += $MotoSerial }
if ($required | Where-Object { [string]::IsNullOrWhiteSpace($_) -or $serials -notcontains $_ } | Select-Object -First 1) { throw 'One or more selected devices are not connected and authorized. Recheck adb devices.' }
if (($required | Select-Object -Unique).Count -ne $required.Count) { throw 'Each device must have a different ADB serial.' }
Write-Host 'Installing Tank Brain on Redmi...' -ForegroundColor Cyan
adb -s $BrainSerial install -r $Apks.Brain; if ($LASTEXITCODE -ne 0) { throw 'Tank Brain installation failed.' }
Write-Host 'Installing Tank Controller on Micromax...' -ForegroundColor Cyan
adb -s $TabletSerial install -r $Apks.Controller; if ($LASTEXITCODE -ne 0) { throw 'Micromax installation failed.' }
if ($InstallMoto) { Write-Host 'Installing backup controller on Moto G...' -ForegroundColor Cyan; adb -s $MotoSerial install -r $Apks.Backup; if ($LASTEXITCODE -ne 0) { throw 'Moto G backup installation failed.' } }
Write-Host 'v1.01.6 APK installation complete.' -ForegroundColor Green
