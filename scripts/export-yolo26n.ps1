$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Python = Get-Command python -ErrorAction SilentlyContinue
if (-not $Python) { throw 'Install Python 3.10 or 3.11 and add it to PATH.' }
$Venv = Join-Path $Root '.venv-yolo'
if (-not (Test-Path $Venv)) { python -m venv $Venv; if ($LASTEXITCODE -ne 0) { throw 'Could not create Python virtual environment.' } }
$Py = Join-Path $Venv 'Scripts\python.exe'
& $Py -m pip install --upgrade pip ultralytics
if ($LASTEXITCODE -ne 0) { throw 'Ultralytics install failed.' }
& $Py (Join-Path $Root 'scripts\export_yolo26n.py')
if ($LASTEXITCODE -ne 0) { throw 'YOLO26n LiteRT export failed.' }
