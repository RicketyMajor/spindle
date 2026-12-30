<#
.SYNOPSIS
  Prepares the phone for Spindle: installs the release APK (ADR-010; -DebugBuild for the debug one), grants
  all-files access and optionally pushes the synthetic test library. Prints the manual HyperOS steps.

.EXAMPLE
  .\scripts\setup-device.ps1                # install release + AOT + grant
  .\scripts\setup-device.ps1 -DebugBuild    # install the debug APK instead
  .\scripts\setup-device.ps1 -PushTestLib   # also copy testlib\Biblioteca to the phone
#>
param([switch]$PushTestLib, [switch]$DebugBuild)

$ErrorActionPreference = 'Stop'
$pkg = 'dev.ricketymajor.spindle'
$root = Split-Path $PSScriptRoot -Parent
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" }

$devices = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' }
if (-not $devices) { throw 'No hay teléfono conectado (o falta autorizar la depuración USB).' }
$model = (& $adb shell getprop ro.product.marketname).Trim()
Write-Host "Teléfono: $model ($((& $adb shell getprop ro.product.model).Trim()))"

$variant = if ($DebugBuild) { 'debug' } else { 'release' } # ADR-010: release is the daily build
$apk = Join-Path $root "android\app\build\outputs\apk\$variant\app-$variant.apk"
$task = if ($DebugBuild) { 'assembleDebug' } else { 'assembleRelease' }
if (-not (Test-Path $apk)) { throw "Falta el APK. Compila primero: cd android; .\gradlew $task" }
Write-Host 'Instalando... acepta el aviso en el teléfono si aparece.'
# PS 5.1 turns native stderr into terminating errors under 'Stop'; capture it as text instead.
$ErrorActionPreference = 'Continue'
$out = & $adb install -r $apk 2>&1 | Out-String
$ErrorActionPreference = 'Stop'
if ($out -match 'INSTALL_FAILED_USER_RESTRICTED') {
    throw 'HyperOS bloqueó la instalación: activa "Instalar vía USB" en Opciones de desarrollador y acepta el aviso en el teléfono.'
}
if ($out -notmatch 'Success') { throw "adb install falló:`n$out" }
Write-Host "Instalado ($variant)."
if (-not $DebugBuild) { & $adb shell cmd package compile -m speed -f $pkg | Out-Null; Write-Host 'Compilado AOT.' } # ADR-010, as Bare's ADR-005

& $adb shell appops set $pkg MANAGE_EXTERNAL_STORAGE allow
Write-Host 'Acceso a todos los archivos: concedido.'
# HyperOS resets autostart (MIUI op 10008) ~9 s after each install and on every boot (Bare docs/DISPOSITIVO.md).
# Without it, play from Bluetooth with Spindle closed may not start the service (design F2, decision 6).
# The reset can land right after our grant (session 13 read "No operations"): read it back and grant again until it holds.
Start-Sleep -Seconds 10
& $adb shell appops set $pkg 10008 allow
$autostart = ''
for ($i = 0; $i -lt 4; $i++) {
    Start-Sleep -Seconds 5
    $autostart = (& $adb shell appops get $pkg 10008 | Out-String).Trim()
    if ($autostart -match 'allow') { break }
    & $adb shell appops set $pkg 10008 allow
}
Write-Host "Inicio automático: $autostart"
if ($autostart -notmatch 'allow') { Write-Warning "Inicio automático sin conceder: adb shell appops set $pkg 10008 allow" }

if ($PushTestLib) {
    $lib = Join-Path $root 'testlib\Biblioteca'
    if (-not (Test-Path $lib)) { throw 'Falta la biblioteca de prueba: python scripts\make_testlib.py' }
    # Only the test folder: Biblioteca also holds the real music (Station, Syncthing).
    $dest = '/sdcard/Music/Spindle/Biblioteca/Prueba Spindle'
    & $adb shell "rm -rf '$dest'"
    # One push per album: pushing the whole tree at once died midway with "Sync: EOF" on HyperOS.
    $albums = Get-ChildItem $lib -Directory | ForEach-Object { Get-ChildItem $_.FullName -Directory }
    foreach ($album in $albums) {
        $rel = $album.FullName.Substring($lib.Length + 1).Replace('\', '/')
        & $adb shell "mkdir -p '$dest/$rel'"
        & $adb push "$($album.FullName)\." "$dest/$rel/" | Select-Object -Last 1
    }
    $expected = (Get-ChildItem $lib -Recurse -File).Count
    $actual = [int](& $adb shell "find '$dest' -type f | wc -l").Trim()
    if ($actual -ne $expected) { throw "Copia incompleta: $actual de $expected archivos. Reconecta el cable y repite." }
    Write-Host "Biblioteca de prueba: $actual archivos."
}

Write-Host @"

Ajustes manuales (una sola vez, ver docs/DISPOSITIVO.md):
  1. Opciones de desarrollador > Instalar vía USB: activado (pide cuenta Mi)
  2. Opciones de desarrollador > Depuración USB (ajustes de seguridad): activado
  3. Inicio automático: lo concede este script. HyperOS lo vuelve a ignore al reiniciar, y retomar igual funciona
  4. Ajustes > Apps > Spindle > Ahorro de batería: Sin restricciones
  5. Recientes: mantener presionada la tarjeta de Spindle > candado
"@
