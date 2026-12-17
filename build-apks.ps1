param(
    [switch]$Clean,
    [switch]$WithWhisper,
    [switch]$RunTests
)

# Keep PowerShell cmdlet errors terminating, but do not let normal stderr output
# from native tools (Java/Gradle) abort the script. Native exit codes are checked
# explicitly below.
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

$GradleVersion = '9.3.1'
$GradleHome = Join-Path $env:USERPROFILE ".gradle\tankrobot-gradle"
$GradleDist = Join-Path $GradleHome "gradle-$GradleVersion"
$GradleExe = Join-Path $GradleDist 'bin\gradle.bat'

function Get-JavaVersionText {
    param(
        [Parameter(Mandatory = $true)]
        [string]$JavaExe
    )

    # java -version writes to stderr by design. Use System.Diagnostics.Process
    # so Windows PowerShell does not convert that normal output into a terminating
    # NativeCommandError when ErrorActionPreference is Stop.
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $JavaExe
    $startInfo.Arguments = '-version'
    $startInfo.UseShellExecute = $false
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $startInfo.CreateNoWindow = $true

    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $startInfo

    try {
        if (-not $process.Start()) {
            throw "Could not start Java executable: $JavaExe"
        }

        # Read both streams asynchronously to avoid pipe-buffer deadlocks.
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        $process.WaitForExit()

        $stdout = $stdoutTask.Result
        $stderr = $stderrTask.Result
        $exitCode = $process.ExitCode

        if ($exitCode -ne 0) {
            throw "java -version returned exit code $exitCode. Output: $stdout`n$stderr"
        }

        return (($stdout + "`n" + $stderr).Trim())
    }
    finally {
        $process.Dispose()
    }
}

function Invoke-Gradle {
    param(
        [Parameter(Mandatory = $true)]
        [string[]]$GradleArguments
    )

    $previousErrorActionPreference = $ErrorActionPreference
    $nativePreference = Get-Variable -Name 'PSNativeCommandUseErrorActionPreference' -ErrorAction SilentlyContinue
    $hadNativePreference = $null -ne $nativePreference
    if ($hadNativePreference) {
        $previousNativePreference = $nativePreference.Value
    }

    try {
        # In Windows PowerShell 5.1, native stderr is a PowerShell error stream.
        # Continue lets Gradle print diagnostics; the native exit code remains
        # the authoritative success/failure signal.
        $ErrorActionPreference = 'Continue'
        if ($hadNativePreference) {
            Set-Variable -Name 'PSNativeCommandUseErrorActionPreference' -Value $false -Scope Local
        }

        # Merge the native stderr stream into stdout for reliable display and
        # PowerShell's normal *> build-log.txt capture.
        & $script:GradleExe @GradleArguments 2>&1
        $script:LastGradleExitCode = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
        if ($hadNativePreference) {
            Set-Variable -Name 'PSNativeCommandUseErrorActionPreference' -Value $previousNativePreference -Scope Local
        }
    }

}

# Find a JDK if JAVA_HOME was not set by the user.
if (-not $env:JAVA_HOME) {
    $Candidates = @(
        "$env:ProgramFiles\Android\Android Studio\jbr",
        "$env:LOCALAPPDATA\Programs\Android Studio\jbr"
    )
    foreach ($Candidate in $Candidates) {
        if (Test-Path (Join-Path $Candidate 'bin\java.exe')) {
            $env:JAVA_HOME = $Candidate
            break
        }
    }
}

$JavaExe = $null
if ($env:JAVA_HOME) {
    $JavaExe = Join-Path $env:JAVA_HOME 'bin\java.exe'
}
if (-not $JavaExe -or -not (Test-Path $JavaExe)) {
    throw 'JDK 17 or newer was not found. Install Android Studio or a JDK, then set JAVA_HOME to its JDK folder.'
}

$javaVersionText = Get-JavaVersionText -JavaExe $JavaExe
if ($javaVersionText -match '(?i)\bversion\s+"(?<major>\d+)') {
    $javaMajor = [int]$Matches['major']
}
elseif ($javaVersionText -match '(?i)\bopenjdk\s+(?<major>\d+)') {
    $javaMajor = [int]$Matches['major']
}
else {
    throw "Could not determine the Java major version from: $javaVersionText"
}

if ($javaMajor -lt 17) {
    throw "JDK 17 or newer is required. Detected Java $javaMajor. Full output: $javaVersionText"
}

Write-Host "Using Java $javaMajor from $JavaExe" -ForegroundColor Cyan
$env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path

# Locate the Android SDK.
if (-not $env:ANDROID_HOME -and $env:ANDROID_SDK_ROOT) {
    $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
}
if (-not $env:ANDROID_HOME) {
    $candidate = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path $candidate) {
        $env:ANDROID_HOME = $candidate
    }
}
if (-not $env:ANDROID_SDK_ROOT -and $env:ANDROID_HOME) {
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}
if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    throw 'Android SDK not found. Install SDK Platform 36 and Build Tools 36.0.0 in Android Studio > SDK Manager.'
}
if (-not (Test-Path (Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar'))) {
    throw 'Android SDK Platform 36 is missing. Install it in Android Studio > SDK Manager > SDK Platforms.'
}
if (-not (Test-Path (Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'))) {
    throw 'Android SDK Build-Tools 36.0.0 are missing. Install them in Android Studio > SDK Manager > SDK Tools.'
}

# Optional native Whisper prerequisites.
if ($WithWhisper) {
    $ndk = Join-Path $env:ANDROID_HOME 'ndk\27.2.12479018'
    $cmake = Join-Path $env:ANDROID_HOME 'cmake\3.22.1\bin\cmake.exe'
    if (-not (Test-Path $ndk)) {
        throw 'For -WithWhisper, install NDK 27.2.12479018 in Android Studio > SDK Manager > SDK Tools.'
    }
    if (-not (Test-Path $cmake)) {
        throw 'For -WithWhisper, install CMake 3.22.1 in Android Studio > SDK Manager > SDK Tools.'
    }
    if (-not (Test-Path (Join-Path $Root 'third_party\whisper.cpp\CMakeLists.txt'))) {
        throw 'whisper.cpp is missing. Run .\setup-whisper.ps1 first.'
    }
}

# Download the pinned Gradle distribution if it is not already cached.
if (-not (Test-Path $GradleExe)) {
    New-Item -ItemType Directory -Force -Path $GradleHome | Out-Null
    $ZipPath = Join-Path $env:TEMP "gradle-$GradleVersion-bin.zip"
    $Url = "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
    Write-Host "Downloading Gradle $GradleVersion from $Url ..." -ForegroundColor Cyan
    Invoke-WebRequest -Uri $Url -OutFile $ZipPath
    Expand-Archive -Path $ZipPath -DestinationPath $GradleHome -Force
}

if (-not (Test-Path $GradleExe)) {
    throw "Gradle $GradleVersion was not found after download at: $GradleExe"
}

if ($Clean) {
    Write-Host "`nRunning Gradle clean..." -ForegroundColor Cyan
    Invoke-Gradle -GradleArguments @('--no-daemon', 'clean')
    if ($script:LastGradleExitCode -ne 0) {
        throw "Gradle clean failed with exit code $script:LastGradleExitCode."
    }
}

$tasks = @('assembleDebug')
if ($RunTests) {
    $tasks += 'testDebugUnitTest'
}
if ($WithWhisper) {
    $tasks += '-PwithWhisperNative=true'
}

Write-Host "`nBuilding TankRobot v1.01.6 (Gradle $GradleVersion)..." -ForegroundColor Cyan
$buildArguments = @('--no-daemon', '--stacktrace') + $tasks
Invoke-Gradle -GradleArguments $buildArguments
if ($script:LastGradleExitCode -ne 0) {
    throw "Android build failed with exit code $script:LastGradleExitCode. Capture the full output with: .\build-apks.ps1 -Clean -RunTests *> .\build-log.txt"
}

Write-Host "`nTankRobot v1.01.6 debug APKs:" -ForegroundColor Green
Write-Host (Join-Path $Root 'brain-app\build\outputs\apk\debug\brain-app-debug.apk')
Write-Host (Join-Path $Root 'controller-app\build\outputs\apk\debug\controller-app-debug.apk')
Write-Host (Join-Path $Root 'backup-controller\build\outputs\apk\debug\backup-controller-debug.apk')
if (-not $WithWhisper) {
    Write-Host 'NOTE: Whisper native inference is optional and was not built.' -ForegroundColor Yellow
}
