param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$GradleArgs = @('build')
)
$ErrorActionPreference = 'Stop'
$GradleVersion = '8.10.2'
$ToolsDir = Join-Path $PSScriptRoot '.tools'
$GradleHome = Join-Path $ToolsDir "gradle-$GradleVersion"
$GradleBat = Join-Path $GradleHome 'bin\gradle.bat'
$ZipPath = Join-Path $ToolsDir "gradle-$GradleVersion-bin.zip"

$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { throw 'Java 21 is required. Install JDK 21 and add java.exe to PATH.' }
$javaVersion = (& $env:ComSpec /d /c 'java -version 2>&1' | Out-String)
if ($javaVersion -notmatch 'version "21') {
    Write-Warning "Detected Java version may not be 21. NeoForge 1.21.1 development should use JDK 21. `n$javaVersion"
}

New-Item -ItemType Directory -Force -Path $ToolsDir | Out-Null
if (-not (Test-Path $GradleBat)) {
    Write-Host "Downloading Gradle $GradleVersion..."
    Invoke-WebRequest "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip" -OutFile $ZipPath
    Expand-Archive -Path $ZipPath -DestinationPath $ToolsDir -Force
}

& $GradleBat @GradleArgs
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "Build complete. Check build\libs for the RenderCore JAR."
