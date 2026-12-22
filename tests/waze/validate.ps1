param(
    [Parameter(Mandatory=$true)][string]$Apkm,
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [string]$OutputDir = "$PSScriptRoot/results"
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path "$PSScriptRoot/../..").Path
$source = "$project/app/src/main/java/com/bydspotifymanager/app"
New-Item -ItemType Directory -Force "$OutputDir/classes" | Out-Null
$production = "$project/desktop/build/install/byd-multi-patcher/lib/*"
if (!(Test-Path "$project/desktop/build/install/byd-multi-patcher/lib/desktop.jar")) {
    throw 'Build :desktop:installDist first; validation must use the production patcher classes.'
}
& "$JavaHome/bin/javac.exe" -cp $production -d "$OutputDir/classes" `
    "$PSScriptRoot/WazeValidation.java" "$PSScriptRoot/WazeProfileGuardTest.java" `
    "$PSScriptRoot/WazeGooglePolicyTest.java"
if ($LASTEXITCODE -ne 0) { throw 'Validation harness compilation failed' }
& "$JavaHome/bin/java.exe" -cp "$production;$OutputDir/classes" `
    com.bydspotifymanager.app.WazeValidation $Apkm $OutputDir
if ($LASTEXITCODE -ne 0) { throw 'Waze binary validation failed' }

& "$JavaHome/bin/java.exe" -cp "$production;$OutputDir/classes" `
    com.bydspotifymanager.app.WazeGooglePolicyTest $OutputDir
if ($LASTEXITCODE -ne 0) { throw 'Waze Google policy guard validation failed' }
