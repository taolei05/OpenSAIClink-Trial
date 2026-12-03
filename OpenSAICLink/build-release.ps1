param([Parameter(Mandatory=$true)][string]$CertificateSha256)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 17' }
if (-not $env:ANDROID_HOME) { throw 'Set ANDROID_HOME to Android SDK 36' }
$env:GRADLE_USER_HOME=Join-Path $PSScriptRoot '.gradle-user'
$env:ANDROID_USER_HOME=Join-Path $PSScriptRoot '.android-user'
$taskTemp=Join-Path $PSScriptRoot '.tmp'
New-Item -ItemType Directory -Path $taskTemp -Force | Out-Null
$env:JAVA_TOOL_OPTIONS='-Djava.io.tmpdir="'+$taskTemp+'" -Dfile.encoding=UTF-8 -Duser.language=en -Duser.country=US'
& "$PSScriptRoot/gradlew.bat" :app:assembleRelease :app:lintRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw 'Gradle build or lint failed' }
& python "$PSScriptRoot/tests/run_offline.py"
if ($LASTEXITCODE -ne 0) { throw 'Offline checks failed' }
& python "$PSScriptRoot/tests/package_release.py" --certificate-sha256 $CertificateSha256
if ($LASTEXITCODE -ne 0) { throw 'Packaging failed' }
