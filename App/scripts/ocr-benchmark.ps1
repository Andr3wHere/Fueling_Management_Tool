param(
    [string]$DatasetVersion = "v1",
    [string]$DatasetDir = "",
    [string]$OutputDir = "",
    [string]$Serial = "",
    [switch]$PrepareOnly,
    [switch]$PullOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$appRoot = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($DatasetDir)) {
    $DatasetDir = Join-Path $appRoot "ocr-datasets\$DatasetVersion"
}
if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    $OutputDir = Join-Path $appRoot "build\ocr-benchmark\$DatasetVersion"
}

$manifestPath = Join-Path $appRoot "app\src\test\resources\ocr-dataset\$DatasetVersion\manifest.json"
if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf)) {
    throw "Manifest not found: $manifestPath"
}

$manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ($manifest.version -ne $DatasetVersion) {
    throw "Manifest version mismatch: expected '$DatasetVersion', found '$($manifest.version)'"
}

function Resolve-AdbPath {
    param([string]$AppRootPath)

    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    $localProps = Join-Path $AppRootPath "local.properties"
    if (Test-Path -LiteralPath $localProps -PathType Leaf) {
        $sdkLine = Get-Content -LiteralPath $localProps -Encoding UTF8 |
            Where-Object { $_ -match '^\s*sdk\.dir\s*=' } |
            Select-Object -First 1
        if ($sdkLine) {
            $rawSdk = ($sdkLine -split '=', 2)[1].Trim()
            $unescapedSdk = $rawSdk.Replace('\\', '\').Replace('\:', ':')
            $candidate = Join-Path $unescapedSdk "platform-tools\adb.exe"
            if (Test-Path -LiteralPath $candidate -PathType Leaf) {
                return $candidate
            }
        }
    }

    foreach ($envVar in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)) {
        if (-not [string]::IsNullOrWhiteSpace($envVar)) {
            $candidate = Join-Path $envVar "platform-tools\adb.exe"
            if (Test-Path -LiteralPath $candidate -PathType Leaf) {
                return $candidate
            }
        }
    }

    throw "Could not find 'adb'. Add Android SDK platform-tools to PATH or set sdk.dir in App/local.properties."
}

function Invoke-Adb {
    param(
        [string]$AdbExe,
        [string]$DeviceSerial,
        [string[]]$AdbArgs
    )

    $allArgs = @()
    if (-not [string]::IsNullOrWhiteSpace($DeviceSerial)) {
        $allArgs += @("-s", $DeviceSerial)
    }
    $allArgs += $AdbArgs

    & $AdbExe @allArgs
    if ($LASTEXITCODE -ne 0) {
        throw "adb command failed (exit $LASTEXITCODE): adb $($allArgs -join ' ')"
    }
}

$adbExe = Resolve-AdbPath -AppRootPath $appRoot
Write-Host "Using adb: $adbExe"

if ([string]::IsNullOrWhiteSpace($Serial)) {
    $deviceLines = & $adbExe devices | Select-Object -Skip 1
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to run 'adb devices'."
    }
    $onlineSerials = @()
    foreach ($line in $deviceLines) {
        if ($line -match '^\s*(\S+)\s+device\s*$') {
            $onlineSerials += $Matches[1]
        }
    }
    if ($onlineSerials.Count -eq 0) {
        throw "No online Android device/emulator found. Start Pixel_4_API_29_Fueling_Ref and retry."
    }
    if ($onlineSerials.Count -gt 1) {
        throw "Multiple devices connected ($($onlineSerials -join ', ')). Re-run with -Serial <id>."
    }
    $Serial = $onlineSerials[0]
}
Write-Host "Target device: $Serial"

$appId = "cz.ddt.fuelingmanagementtool"
$deviceDatasetDir = "/sdcard/Android/data/$appId/files/ocr-dataset/$DatasetVersion"
$deviceOutputDir = "/sdcard/Android/data/$appId/files/ocr-benchmark"

if (-not $PullOnly) {
    if (-not (Test-Path -LiteralPath $DatasetDir -PathType Container)) {
        throw "Dataset folder not found: '$DatasetDir'. Download SharePoint 'Test DS/$DatasetVersion' into 'App/ocr-datasets/$DatasetVersion' or pass -DatasetDir `"<path>`"."
    }

    Write-Host "Verifying $($manifest.samples.Count) sample files and SHA-256 checksums in '$DatasetDir'..."
    foreach ($sample in $manifest.samples) {
        $localFile = Join-Path $DatasetDir $sample.fileName
        if (-not (Test-Path -LiteralPath $localFile -PathType Leaf)) {
            throw "Missing dataset image '$($sample.fileName)' for $($sample.id) in '$DatasetDir'."
        }
        $actualHash = (Get-FileHash -LiteralPath $localFile -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($actualHash -ne $sample.sha256) {
            throw "SHA-256 mismatch for '$($sample.fileName)' ($($sample.id)): expected $($sample.sha256), got $actualHash"
        }
    }
    Write-Host "All $($manifest.samples.Count) SHA-256 checksums verified."
}

if (-not $PrepareOnly -and -not $PullOnly) {
    Write-Host "Installing debug and androidTest APKs on $Serial..."
    $gradlew = Join-Path $appRoot "gradlew.bat"
    $previousAndroidSerial = $env:ANDROID_SERIAL
    Push-Location $appRoot
    try {
        $env:ANDROID_SERIAL = $Serial
        & $gradlew installDebug installDebugAndroidTest
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle installDebug installDebugAndroidTest failed with exit code $LASTEXITCODE."
        }
    } finally {
        if ($null -eq $previousAndroidSerial) {
            Remove-Item Env:ANDROID_SERIAL -ErrorAction SilentlyContinue
        } else {
            $env:ANDROID_SERIAL = $previousAndroidSerial
        }
        Pop-Location
    }
}

if (-not $PullOnly) {
    Write-Host "Pushing dataset images to $deviceDatasetDir..."
    Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("shell", "rm", "-rf", $deviceDatasetDir)
    Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("shell", "mkdir", "-p", $deviceDatasetDir)

    foreach ($sample in $manifest.samples) {
        $localFile = Join-Path $DatasetDir $sample.fileName
        $remoteFile = "$deviceDatasetDir/$($sample.fileName)"
        Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("push", $localFile, $remoteFile)
    }
    Write-Host "Pushed $($manifest.samples.Count) images to device."
}

if (-not $PrepareOnly -and -not $PullOnly) {
    Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("shell", "rm", "-rf", $deviceOutputDir)

    $commitHash = "unknown"
    try {
        $gitHash = (& git -C $appRoot rev-parse --short HEAD 2>$null)
        if ($LASTEXITCODE -eq 0 -and -not [string]::IsNullOrWhiteSpace($gitHash)) {
            $commitHash = $gitHash.Trim()
        }
    } catch {
        $commitHash = "unknown"
    }

    Write-Host "Running OcrDatasetV1BenchmarkTest on $Serial (commit: $commitHash)..."
    $instrumentArgs = @(
        "-s", $Serial,
        "shell", "am", "instrument", "-w",
        "-e", "class", "cz.ddt.fuelingmanagementtool.feature.camera.OcrDatasetV1BenchmarkTest",
        "-e", "ocrDatasetVersion", $DatasetVersion,
        "-e", "requireOcrDataset", "true",
        "-e", "ocrCommitHash", $commitHash,
        "$appId.test/androidx.test.runner.AndroidJUnitRunner"
    )
    $prevErrorAction = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $instrumentOutput = @(& $adbExe @instrumentArgs 2>&1)
        $instrumentExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevErrorAction
    }
    foreach ($line in $instrumentOutput) {
        Write-Host $line
    }
    $joinedOutput = ($instrumentOutput | ForEach-Object { $_.ToString() }) -join "`n"
    if ($instrumentExitCode -ne 0 -or $joinedOutput -notmatch 'OK \(\d+ tests?\)') {
        throw "Instrumentation benchmark failed (exit $instrumentExitCode)."
    }
}

if (-not $PrepareOnly) {
    if (-not (Test-Path -LiteralPath $OutputDir -PathType Container)) {
        New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
    }

    $outputsFileName = "baseline-$DatasetVersion-outputs.json"
    $reportFileName = "baseline-$DatasetVersion-report.json"

    Write-Host "Pulling benchmark results to '$OutputDir'..."
    Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("pull", "$deviceOutputDir/$outputsFileName", (Join-Path $OutputDir $outputsFileName))
    Invoke-Adb -AdbExe $adbExe -DeviceSerial $Serial -AdbArgs @("pull", "$deviceOutputDir/$reportFileName", (Join-Path $OutputDir $reportFileName))

    $reportPath = Join-Path $OutputDir $reportFileName
    $report = Get-Content -LiteralPath $reportPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $s = $report.summary

    Write-Host ""
    Write-Host "=== OCR Benchmark Summary ($($report.datasetVersion)) ==="
    Write-Host "Device: $($report.device) | Commit: $($report.commitHash) | Measured: $($report.measuredAt)"
    Write-Host ("Total samples: {0}" -f $s.totalSamples)
    Write-Host ("  Success:         {0}/{1} ({2:N1}%)" -f $s.successCount, $s.totalSamples, $s.successRate)
    Write-Host ("  Partial success: {0}/{1} ({2:N1}%)" -f $s.partialSuccessCount, $s.totalSamples, $s.partialSuccessRate)
    Write-Host ("  Failure:         {0}/{1} ({2:N1}%)" -f $s.failureCount, $s.totalSamples, $s.failureRate)
    Write-Host ("  Liters (L):      {0}/{1} ({2:N1}%)" -f $s.litersAccuracy.matched, $s.litersAccuracy.applicable, $s.litersAccuracy.percentage)
    Write-Host ("  Total price:     {0}/{1} ({2:N1}%)" -f $s.totalPriceAccuracy.matched, $s.totalPriceAccuracy.applicable, $s.totalPriceAccuracy.percentage)
    Write-Host ("  Unit price:      {0}/{1} ({2:N1}%)" -f $s.pricePerLiterAccuracy.matched, $s.pricePerLiterAccuracy.applicable, $s.pricePerLiterAccuracy.percentage)
    Write-Host ""
    Write-Host "Outputs saved to:"
    Write-Host "  $(Join-Path $OutputDir $outputsFileName)"
    Write-Host "  $reportPath"
}
