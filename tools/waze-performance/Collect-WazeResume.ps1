[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidateNotNullOrEmpty()][string]$Serial,
    [string]$AdbPath = 'adb',
    [ValidateRange(1, 65535)][int]$AdbServerPort = 5037,
    [string]$OutputDirectory = (Join-Path (Get-Location) ('waze-diagnostic-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss'))),
    [ValidatePattern('^[a-zA-Z0-9_-]{1,50}$')][string]$Label = 'manual'
)
$ErrorActionPreference = 'Stop'
$adb = (Get-Command $AdbPath -CommandType Application -ErrorAction Stop).Source
$OutputDirectory = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory)
$snapshot = Join-Path $OutputDirectory ($Label + '-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 6))
[void](New-Item -ItemType Directory -Path $snapshot -Force)
$utf8 = New-Object System.Text.UTF8Encoding($false)
$results = New-Object System.Collections.Generic.List[object]

# Windows argv quoting: paths/serials are arguments, never shell commands.
function Quote-Argument([string]$Value) {
    '"' + ([regex]::Replace(([regex]::Replace($Value, '(\\*)"', '$1$1\"')), '(\\+)$', '$1$1')) + '"'
}
function Select-WazeCrash([string]$Raw) {
    $rows = @($Raw -split '\r?\n' | ForEach-Object {
        if ($_ -match '^\d{2}-\d{2}\s+\S+\s+(\d+)\s+\d+\s+\w\s+(AndroidRuntime|DEBUG|libc)\s*:\s*(.*)$') {
            [pscustomobject]@{ line = $_; process = $Matches[1]; tag = $Matches[2]; message = $Matches[3] }
        }
    })
    # A crash can belong to a PID that has already disappeared. Keep its stack, not other apps' crashes.
    $owners = @{}
    foreach ($row in $rows) {
        if (($row.tag -eq 'AndroidRuntime' -and $row.message -match '\bProcess:\s*com\.waze(?=[:,\s]|$)') -or
            ($row.tag -eq 'DEBUG' -and $row.message -match '(?:Cmdline:\s*|>>>\s*)com\.waze(?=[:,\s]|$)')) {
            $owners[$row.tag + ':' + $row.process] = $true
        }
    }
    ($rows | Where-Object {
        $owners.ContainsKey($_.tag + ':' + $_.process) -or
        ($_.tag -eq 'libc' -and $_.message -match 'Fatal signal.*\bcom\.waze(?=[:,\s)]|$)')
    } | ForEach-Object { $_.line }) -join [Environment]::NewLine
}
function Capture([string]$Name, [string[]]$Arguments, [scriptblock]$Filter = $null) {
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo.FileName = $adb
    $process.StartInfo.Arguments = ((@('-P', [string]$AdbServerPort, '-s', $Serial) + $Arguments | ForEach-Object { Quote-Argument $_ }) -join ' ')
    $process.StartInfo.UseShellExecute = $false
    $process.StartInfo.CreateNoWindow = $true
    $process.StartInfo.RedirectStandardOutput = $true
    $process.StartInfo.RedirectStandardError = $true
    $output = ''; $errorText = ''; $exitCode = $null; $timedOut = $false
    try {
        [void]$process.Start()
        $handle = $process.Handle # Cache before WaitForExit so Windows PS 5.1 retains ExitCode.
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        if (-not $process.WaitForExit(15000)) {
            $timedOut = $true
            $process.Kill() # Only this local adb client; no command is sent to stop Waze.
        }
        if ($process.WaitForExit(2000)) {
            $exitCode = $process.ExitCode
            if ($stdout.Wait(1000) -and $stderr.Wait(1000)) {
                $output = $stdout.GetAwaiter().GetResult()
                $errorText = $stderr.GetAwaiter().GetResult()
            } else { $errorText = 'Output streams unavailable after client exit.'; $exitCode = $null }
        } else { $errorText = 'Local adb client did not exit after timeout.' }
    } catch { $errorText = $_.Exception.Message }
    finally { $process.Dispose() }
    if ($Filter) { $output = [string](& $Filter $output) }
    $status = if ($timedOut) { 'timeout' } elseif ($exitCode -ne 0) { 'unavailable' } else { 'collected' }
    [System.IO.File]::WriteAllText((Join-Path $snapshot ($Name + '.txt')), $output, $utf8)
    $results.Add([pscustomobject]@{ name = $Name; status = $status; exitCode = $exitCode; timedOut = $timedOut; stderr = $errorText })
    return $output
}
try {
    $state = Capture 'device' @('get-state')
    if ($state.Trim() -ne 'device') { throw 'Device unavailable: check serial, connection and ADB authorization.' }
    $null = Capture 'android-sdk' @('shell', 'getprop', 'ro.build.version.sdk')
    $null = Capture 'boot-id' @('shell', 'cat', '/proc/sys/kernel/random/boot_id')
    $null = Capture 'uptime' @('shell', 'cat', '/proc/uptime')
    $processIds = Capture 'waze-pids' @('shell', 'pidof', 'com.waze')
    foreach ($processId in ($processIds.Trim() -split '\s+' | Where-Object { $_ -match '^\d+$' })) {
        # Retain raw stat: comm can contain spaces; splitting fields blindly misreads starttime.
        $null = Capture "process-$processId-stat" @('shell', 'cat', "/proc/$processId/stat")
        $null = Capture "process-$processId-top" @('shell', 'top', '-H', '-b', '-n', '2', '-d', '1', '-p', $processId)
        $null = Capture "process-$processId-native-log" @('logcat', '-d', '-t', '200', '-v', 'brief', '--pid', $processId) {
            param($raw)
            ($raw -split '\r?\n' | Where-Object { $_ -match '(?i)power_on_background|power_on_foreground|Shutting down due to inactivity|main_start_exit|Exiting the application|render.*detach|native.*shutdown' }) -join [Environment]::NewLine
        }
    }
    $null = Capture 'cpuinfo' @('shell', 'dumpsys', 'cpuinfo')
    $null = Capture 'memory' @('shell', 'dumpsys', 'meminfo', 'com.waze')
    $null = Capture 'frames' @('shell', 'dumpsys', 'gfxinfo', 'com.waze')
    $null = Capture 'activities' @('shell', 'dumpsys', 'activity', 'activities', 'com.waze')
    $null = Capture 'window-focus' @('shell', 'dumpsys', 'window', 'windows') {
        param($raw)
        ($raw -split '\r?\n' | Where-Object { $_ -match 'mCurrentFocus=|mFocusedApp=|mDisplayId=|com\.waze\b' }) -join [Environment]::NewLine
    }
    $null = Capture 'services' @('shell', 'dumpsys', 'activity', 'services', 'com.waze')
    $null = Capture 'location-summary' @('shell', 'dumpsys', 'location') {
        param($raw)
        # Store request metadata only, never complete location lines or coordinates.
        $lines = @($raw -split '\r?\n' | Where-Object { $_ -match 'com\.waze\b' })
        $summary = @('Lines mentioning com.waze: ' + $lines.Count)
        foreach ($line in $lines) {
            $tokens = [regex]::Matches($line, '(?i)\b(?:gps|network|fused|passive|foreground|background)\b|(?:interval|fastestInterval|duration|quality|priority)\s*[=:]\s*\d+(?:ms|s)?')
            $summary += 'com.waze: ' + (($tokens | ForEach-Object { $_.Value }) -join ', ')
        }
        $summary -join [Environment]::NewLine
    }
    $null = Capture 'native-inactivity-log' @('logcat', '-d', '-t', '300', '-v', 'brief') {
        param($raw)
        # Also retain shutdown events when Waze has already exited (no current PID).
        ($raw -split '\r?\n' | Where-Object { $_ -match '(?i)power_on_background|power_on_foreground|Shutting down due to inactivity|main_start_exit' }) -join [Environment]::NewLine
    }
    $null = Capture 'startup-log' @('logcat', '-b', 'main', '-b', 'system', '-d', '-t', '2000', '-v', 'threadtime', 'BYD_WazeWarmup:I', 'BYD_WazePause:I', 'WazeInitializer:V', 'ShutdownManager:V', 'WAZE_Service:V', '*:S') {
        param($raw)
        ($raw -split '\r?\n' | Where-Object { $_ -match '\s(?:BYD_WazeWarmup|BYD_WazePause|WazeInitializer|ShutdownManager|WAZE_Service)\s*:' }) -join [Environment]::NewLine
    }
    $null = Capture 'waze-crash-log' @('logcat', '-b', 'crash', '-d', '-t', '2000', '-v', 'threadtime') {
        param($raw)
        Select-WazeCrash $raw
    }
    $null = Capture 'lifecycle-log' @('logcat', '-d', '-t', '2000', '-v', 'threadtime', 'ActivityManager:I', 'ActivityTaskManager:I', '*:S') {
        param($raw)
        # Only package lifecycle messages; rendering statistics are in frames.txt.
        ($raw -split '\r?\n' | Where-Object { $_ -match 'com\.waze\b' -and $_ -match '(?i)start|killing|died|displayed|idle|pause|resume|stop|power|sleep|wake|task|launch|finish|crash|ANR' }) -join [Environment]::NewLine
    }
} catch {
    $results.Add([pscustomobject]@{ name = 'snapshot'; status = 'unavailable'; exitCode = $null; timedOut = $false; stderr = $_.Exception.Message })
} finally {
    $complete = @($results | Where-Object { $_.status -ne 'collected' }).Count -eq 0
    $report = [ordered]@{ utc = [DateTime]::UtcNow.ToString('o'); serial = $Serial; adbServerPort = $AdbServerPort; label = $Label; complete = $complete; commands = @($results.ToArray()) }
    [System.IO.File]::WriteAllText((Join-Path $snapshot 'report.json'), ($report | ConvertTo-Json -Depth 5), $utf8)
    Write-Host "Snapshot: $snapshot"
    if (-not $complete) { Write-Warning 'Partial snapshot: see report.json for unavailable commands or timeouts.' }
}
if (-not $complete) { exit 1 }
