[CmdletBinding()]
param([switch]$NoStartApp)

$ErrorActionPreference = 'Stop'
$root = 'D:\BYD-Waze-Windows-vm'
$avd = 'byd_waze_windows35'
$serial = 'emulator-5558'
$adb = "$root\sdk\platform-tools\adb.exe"
$emulator = "$root\sdk\emulator\emulator.exe"
$image = "$root\sdk\system-images\android-35\google_apis\x86_64"
foreach ($file in @($adb, $emulator, "$image\system.img", "$image\vendor.img", "$image\kernel-ranchu", "$root\avd\$avd.ini", "$root\avd\$avd.avd\config.ini")) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Fichier VM manquant : $file" }
}
foreach ($dir in @('tmp', 'logs', 'prefs', 'emulator-home')) {
    New-Item -ItemType Directory -Force -Path "$root\$dir" | Out-Null
}
$env:ANDROID_SDK_ROOT = "$root\sdk"
$env:ANDROID_HOME = "$root\sdk"
$env:ANDROID_AVD_HOME = "$root\avd"
$env:ANDROID_EMULATOR_HOME = "$root\emulator-home"
$env:ANDROID_USER_HOME = "$root\prefs"
$env:ANDROID_SDK_HOME = "$root\prefs"
$env:ANDROID_ADB_SERVER_PORT = '5041'
$env:TEMP = "$root\tmp"
$env:TMP = "$root\tmp"
$run = Join-Path "$root\logs" (Get-Date -Format 'yyyyMMdd-HHmmss-ffff')
New-Item -ItemType Directory -Path $run | Out-Null
$script:commandNumber = 0

function Invoke-Adb {
    param([string[]]$AdbArguments)
    $script:commandNumber++
    $prefix = Join-Path $run ('adb-{0:D2}' -f $script:commandNumber)
    $process = Start-Process -FilePath $adb -ArgumentList (@('-P', '5041') + $AdbArguments) -PassThru -NoNewWindow -WorkingDirectory $root -RedirectStandardOutput "$prefix.out.log" -RedirectStandardError "$prefix.err.log"
    # Cache the handle before waiting: Windows PowerShell 5.1 otherwise loses ExitCode.
    $handle = $process.Handle
    if (-not $process.WaitForExit(30000)) {
        $process.Kill()
        throw "ADB ne repond pas dans les 30 secondes. Journaux : $run"
    }
    $process.Refresh()
    if ($process.ExitCode -ne 0) {
        throw "Echec ADB ($($process.ExitCode)) : $($AdbArguments -join ' '). Voir $prefix.err.log"
    }
    return @(Get-Content -LiteralPath "$prefix.out.log")
}

# Serialize double-clicks so concurrent launchers cannot start duplicate emulators.
$launchLock = New-Object System.Threading.Mutex($false, 'Local\BYD-Waze-Windows35-Launcher')
$locked = $false
try {
try { $locked = $launchLock.WaitOne(300000) } catch [System.Threading.AbandonedMutexException] { $locked = $true }
if (-not $locked) { throw 'Un autre lanceur attend deja le demarrage de cette VM.' }
Invoke-Adb @('start-server') | Out-Null
$devices = Invoke-Adb @('devices')
$connected = @($devices | Where-Object { $_ -match "^$serial\s+device\s*$" }).Count -gt 0
$ownsRunningVm = @(
    Get-CimInstance Win32_Process -Filter "Name = 'qemu-system-x86_64.exe' OR Name = 'emulator.exe'" |
        Where-Object { $_.CommandLine -match ('-avd\s+"?' + [regex]::Escape($avd) + '(?:"|\s|$)') }
).Count -gt 0
$portOccupied = @(Get-NetTCPConnection -LocalPort 5558 -State Listen -ErrorAction SilentlyContinue).Count -gt 0
if ($connected) {
    $name = Invoke-Adb @('-s', $serial, 'emu', 'avd', 'name')
    if ($name -notcontains $avd) { throw "Le port 5558 appartient a une autre VM. Aucun changement effectue." }
    Write-Host 'VM Waze deja lancee : reutilisation.'
} elseif ($portOccupied -and -not $ownsRunningVm) {
    throw 'Le port 5558 est occupe par un autre processus. Aucun changement effectue.'
} elseif (-not $ownsRunningVm) {
    $arguments = @('-avd', $avd, '-no-snapshot', '-no-audio', '-no-boot-anim', '-gpu', 'host', '-accel', 'auto', '-cores', '4', '-feature', 'GLESDynamicVersion,-Vulkan', '-port', '5558', '-verbose')
    $process = Start-Process -FilePath $emulator -ArgumentList $arguments -PassThru -WorkingDirectory $root -RedirectStandardOutput "$run\emulator.stdout.log" -RedirectStandardError "$run\emulator.stderr.log"
    $process.Id | Set-Content -LiteralPath "$run\launcher.pid"
    Write-Host "Demarrage de la VM Waze (PID $($process.Id))."
} else {
    Write-Host 'Demarrage de la VM Waze deja en cours : attente.'
}

$deadline = (Get-Date).AddMinutes(4)
$ready = $false
while ((Get-Date) -lt $deadline) {
    $devices = Invoke-Adb @('devices')
    if (@($devices | Where-Object { $_ -match "^$serial\s+device\s*$" }).Count -gt 0) {
        $name = Invoke-Adb @('-s', $serial, 'emu', 'avd', 'name')
        if ($name -notcontains $avd) { throw 'Une autre VM utilise maintenant le port 5558.' }
        $boot = Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'sys.boot_completed')
        if ($boot -contains '1') { $ready = $true; break }
    }
    Start-Sleep -Seconds 2
}
if (-not $ready) { throw "La VM ne termine pas son demarrage en 4 minutes. Journaux : $run" }
$sdk = Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'ro.build.version.sdk')
$bridge = Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'ro.dalvik.vm.native.bridge')
$gles = Invoke-Adb @('-s', $serial, 'shell', 'getprop', 'ro.opengles.version')
if ($sdk -notcontains '35') { throw 'Cette VM doit utiliser Android API 35.' }
if ($bridge -notcontains 'libndk_translation.so') { throw 'La traduction ARM64 attendue est absente.' }
$glesVersion = 0
if (-not [int]::TryParse(($gles -join '').Trim(), [ref]$glesVersion) -or $glesVersion -lt 196608) {
    throw 'OpenGL ES 3 minimum est requis pour Waze.'
}
$googlePackages = Invoke-Adb @('-s', $serial, 'shell', 'pm', 'list', 'packages', '--user', '0', 'com.google.android.gms')
if ($googlePackages -contains 'package:com.google.android.gms') {
    throw 'Google Play Services est encore installe pour utilisateur 0. Ce lanceur ne modifie pas les paquets.'
}
$wazePackages = Invoke-Adb @('-s', $serial, 'shell', 'pm', 'list', 'packages', '--user', '0', 'com.waze')
if ($wazePackages -notcontains 'package:com.waze') { throw "Waze n'est pas installe dans cette VM." }
if (-not $NoStartApp) {
    $start = Invoke-Adb @('-s', $serial, 'shell', 'am', 'start', '-W', '-n', 'com.waze/.FreeMapAppActivity')
    if (($start -join "`n") -match '(?m)^Error:') { throw "Echec du lancement de Waze : $($start -join ' ')" }
    $start | Write-Host
}
Write-Host "VM prete : Android 15, traduction ARM64, GLES 3+, sans Google Play Services pour utilisateur 0. Journaux : $run"

} finally {
    if ($locked) { $launchLock.ReleaseMutex() }
    $launchLock.Dispose()
}
