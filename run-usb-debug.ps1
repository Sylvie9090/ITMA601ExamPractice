param(
    [string]$Serial
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$apiUrl = "http://127.0.0.1:8080/PracticalExamination/api/index.php"
$apiCheckUrl = "http://127.0.0.1/PracticalExamination/api/index.php?path=login"

if (-not (Test-Path -LiteralPath $adb)) {
    throw "Android SDK platform-tools not found at $adb"
}

$apiResult = & curl.exe -sS -o NUL -w "%{http_code}" -X POST `
    -H "Content-Type: application/json" --data "{}" $apiCheckUrl
if ($LASTEXITCODE -ne 0 -or $apiResult -ne "401") {
    throw "XAMPP API is not responding. Start Apache and MySQL in XAMPP, then run this script again."
}

$deviceLines = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "^\S+\s+device$" })
$devices = @($deviceLines | ForEach-Object { ($_ -split "\s+")[0] } | Where-Object { $_ -notmatch "^emulator-" })

if ([string]::IsNullOrWhiteSpace($Serial)) {
    if ($devices.Count -ne 1) {
        throw "Connect and authorize one USB phone, or specify its serial with -Serial. Found $($devices.Count) authorized USB phones."
    }
    $Serial = $devices[0]
} elseif ($devices -notcontains $Serial) {
    throw "USB device '$Serial' is not connected and authorized. Check the phone's USB debugging prompt."
}

Push-Location $projectRoot
try {
    & $adb -s $Serial reverse tcp:8080 tcp:80
    if ($LASTEXITCODE -ne 0) {
        throw "Could not set up USB port forwarding for $Serial."
    }

    & .\gradlew.bat :app:assembleDebug "-PPRINT_API_URL=$apiUrl"
    if ($LASTEXITCODE -ne 0) {
        throw "Android build failed."
    }

    $apk = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"
    if (-not (Test-Path -LiteralPath $apk)) {
        $apk = Join-Path $projectRoot "app\build\intermediates\apk\debug\app-debug.apk"
    }
    if (-not (Test-Path -LiteralPath $apk)) {
        throw "The debug APK was not produced."
    }

    $deliveryApk = Join-Path $projectRoot "Campus-Print-USB.apk"
    Copy-Item -LiteralPath $apk -Destination $deliveryApk -Force

    & $adb -s $Serial install -r $deliveryApk
    if ($LASTEXITCODE -ne 0) {
        throw "Could not install the app on $Serial."
    }

    & $adb -s $Serial shell am start -n com.example.practicalexamination/.MainActivity
    if ($LASTEXITCODE -ne 0) {
        throw "Could not launch Campus Print on $Serial."
    }

    Write-Host "USB debugging is ready. API URL: $apiUrl"
    Write-Host "Installed APK: $deliveryApk"
    Write-Host "Keep the phone connected by USB while using the app."
} finally {
    Pop-Location
}
