$ErrorActionPreference = 'Stop'
$tokens = $null; $parseErrors = $null
$collector = Join-Path $PSScriptRoot 'Collect-WazeResume.ps1'
$ast = [System.Management.Automation.Language.Parser]::ParseFile($collector, [ref]$tokens, [ref]$parseErrors)
if ($parseErrors.Count) { throw ($parseErrors | Out-String) }
$function = $ast.Find({
    param($node)
    $node -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq 'Select-WazeCrash'
}, $true)
if (-not $function) { throw 'Crash filter not found' }
# Load only the pure filter; running these checks never launches ADB or contacts a device.
Invoke-Expression $function.Extent.Text

$sample = @'
10-24 15:01:01.000  1001  1001 E AndroidRuntime: FATAL EXCEPTION: main
10-24 15:01:01.001  1001  1001 E AndroidRuntime: Process: com.waze, PID: 1001
10-24 15:01:01.002  1001  1001 E AndroidRuntime: java.lang.IllegalStateException: waze-failure
10-24 15:01:01.003  1001  1001 E AndroidRuntime:     at com.waze.Foo.run(Foo.java:1)
10-24 15:01:02.000  2002  2002 E AndroidRuntime: FATAL EXCEPTION: main
10-24 15:01:02.001  2002  2002 E AndroidRuntime: Process: com.example.other, PID: 2002
10-24 15:01:02.002  2002  2002 E AndroidRuntime: private-other-failure
10-24 15:01:03.000  3003  3003 E AndroidRuntime: Process: com.waze.beta, PID: 3003
10-24 15:01:03.001  3003  3003 E AndroidRuntime: similarly-named-other-package
10-24 15:01:04.000  4004  4004 F DEBUG   : *** *** *** native-waze-header
10-24 15:01:04.001  4004  4004 F DEBUG   : Cmdline: com.waze
10-24 15:01:04.002  4004  4004 F DEBUG   : backtrace: native-waze-stack
10-24 15:01:05.001  5005  5005 F DEBUG   : pid: 111, tid: 111 >>> com.example.other <<<
10-24 15:01:05.002  5005  5005 F DEBUG   : private-other-native-stack
10-24 15:01:06.000  6006  6006 E AndroidRuntime: Process: com.waze:service, PID: 6006
10-24 15:01:06.001  6006  6006 E AndroidRuntime: waze-service-stack
10-24 15:01:07.000  7007  7007 F libc    : Fatal signal 11 (SIGSEGV), pid 7007 (com.waze)
10-24 15:01:07.001  8008  8008 F libc    : Fatal signal 11 (SIGSEGV), pid 8008 (com.example.other)
'@
$filtered = Select-WazeCrash $sample
foreach ($expected in @('FATAL EXCEPTION: main', 'waze-failure', 'Foo.run', 'native-waze-header', 'native-waze-stack', 'waze-service-stack', 'pid 7007')) {
    if (-not $filtered.Contains($expected)) { throw "Missing Waze evidence: $expected" }
}
foreach ($excluded in @('private-other', 'similarly-named', 'com.waze.beta', 'com.example.other', 'pid 8008')) {
    if ($filtered.Contains($excluded)) { throw "Unexpected other-app evidence: $excluded" }
}
if ((Select-WazeCrash '') -ne '') { throw 'Empty crash buffer must remain empty' }
if ((Select-WazeCrash '--------- beginning of crash') -ne '') { throw 'Empty buffer header must remain empty' }
Write-Host 'PASS: PowerShell syntax; Waze Java/native crash preservation; unrelated package exclusion; empty buffers. No ADB commands executed.'
