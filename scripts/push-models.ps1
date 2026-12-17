$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$ModelDir = Join-Path $Root 'models\downloaded'
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw 'adb not found. Install Android SDK Platform-Tools.' }
$BrainSerial = Read-Host 'Enter the Redmi Note 7 Pro ADB serial'
if ([string]::IsNullOrWhiteSpace($BrainSerial)) { throw 'Redmi serial is required.' }
$online = (adb devices) | Where-Object { $_ -match ('^' + [regex]::Escape($BrainSerial) + '\s+device$') }
if (-not $online) { throw 'Redmi is not connected and authorized. Check adb devices.' }
$remote = '/sdcard/Android/data/com.tankrobot.brain/files/models'
adb -s $BrainSerial shell "mkdir -p $remote"
if ($LASTEXITCODE -ne 0) { throw 'Could not create the Brain model folder.' }
$files = @('yolo26n.tflite','functiongemma-270m.litertlm','ggml-tiny.en.bin')
foreach ($name in $files) {
    $path = Join-Path $ModelDir $name
    if (Test-Path $path) {
        Write-Host "Pushing $name ..." -ForegroundColor Cyan
        adb -s $BrainSerial push $path "$remote/$name"
        if ($LASTEXITCODE -ne 0) { throw "ADB push failed for $name" }
    } else { Write-Host "Skipping missing model: $name" -ForegroundColor Yellow }
}
Write-Host 'Model push finished. Open Tank Brain > Check Model Installation.' -ForegroundColor Green
