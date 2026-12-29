[CmdletBinding()]
param([switch]$Headless, [switch]$Build, [switch]$NoInstall, [switch]$UiTest)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$env:ANDROID_HOME = Join-Path $root 'work/sdk'
$env:ANDROID_USER_HOME = Join-Path $root 'work/android'
$env:ANDROID_AVD_HOME = Join-Path $env:ANDROID_USER_HOME 'avd'
$env:GRADLE_USER_HOME = Join-Path $root 'work/gradle'
$jdk = Get-ChildItem (Join-Path $root 'work') -Directory -Filter 'jdk*' | Select-Object -First 1
if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
$adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
$emulator = Join-Path $env:ANDROID_HOME 'emulator/emulator.exe'
$apk = Join-Path $root 'app/build/outputs/apk/debug/app-debug.apk'
$serial = 'emulator-5564'
$name = 'TrainingPixel'
if (!(Test-Path $emulator) -or !(Test-Path (Join-Path $env:ANDROID_AVD_HOME "$name.ini"))) {
    throw 'TrainingPixel fehlt. Bitte zuerst die Testumgebung laut docs/PC-TEST.md einrichten.'
}
if ($UiTest -and $NoInstall) { throw 'UiTest requires its own debug APK.' }
$package=if ($UiTest) { 'de.myfirstfitness.training.uitest' } else { 'de.myfirstfitness.training' }
$metadata=Join-Path (Split-Path $apk) 'output-metadata.json'
if ($Build -or $UiTest -or (!$NoInstall -and (!(Test-Path $apk) -or !(Test-Path $metadata) -or
    (Get-Content $metadata -Raw | ConvertFrom-Json).applicationId -ne $package))) {
    Push-Location $root
    try {
        $variant=if ($UiTest) { 'true' } else { 'false' }
        & .\gradlew.bat assembleDebug --build-cache "-PtrainingUiTest=$variant"
        if ($LASTEXITCODE) {throw 'Build fehlgeschlagen.'}
    } finally { Pop-Location }
}
& $adb start-server
if (!(& $adb devices | Select-String "^$serial\s")) {
    $options = @('-avd',$name,'-port','5564','-gpu','swiftshader','-no-snapshot','-no-boot-anim','-no-metrics')
    if ($Headless) { $options += @('-no-window','-no-audio') }
    $window = if ($Headless) { 'Hidden' } else { 'Normal' }
    $process = Start-Process -FilePath $emulator -ArgumentList $options -PassThru -WindowStyle $window -RedirectStandardOutput (Join-Path $root 'work/emulator.log') -RedirectStandardError (Join-Path $root 'work/emulator-error.log')
}
$ready=$false
for ($n=0; $n -lt 150; $n++) {
    if ((& $adb devices | Select-String "^$serial\s+device") -and ((& $adb -s $serial shell getprop sys.boot_completed) -eq '1')) {
        $ready=$true
        break
    }
    Start-Sleep -Seconds 2
}
if (!$ready) { throw 'Start fehlgeschlagen. Siehe work/emulator-error.log und work/emulator.log.' }
if ((& $adb -s $serial emu avd name | Select-Object -First 1) -ne $name) {
    throw 'Port 5564 ist von einem anderen Emulator belegt.'
}
& $adb -s $serial shell input keyevent 82
if (!$NoInstall) {
    & $adb -s $serial install -r -t -g $apk
    if ($LASTEXITCODE) { throw 'Installation fehlgeschlagen.' }
}
& $adb -s $serial shell am start -W -n "$package/de.myfirstfitness.training.MainActivity"
if ($LASTEXITCODE) { throw 'App-Start fehlgeschlagen.' }
