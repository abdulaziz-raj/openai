# Dev launcher: loads .env, then builds and runs the Spring Boot backend.
# Usage:  .\run.ps1     (from the openai/ folder)
#
# This is a convenience script, not application code. It exists because Spring
# Boot doesn't read .env files itself, so the key must be in the environment
# before Maven starts. Running mvn without loading .env first makes Spring send
# the literal "${OPENAI_API_KEY}" to OpenAI and get a 401.

$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here

# --- load .env into this session ---
$envFile = Join-Path $here '.env'
if (-not (Test-Path $envFile)) { Write-Error ".env not found at $envFile - create it with: OPENAI_API_KEY=sk-..."; exit 1 }
Get-Content $envFile | ForEach-Object {
    if ($_ -match '^\s*([^#=]+)=(.*)$') { Set-Item "env:$($matches[1].Trim())" $matches[2].Trim() }
}
if ([string]::IsNullOrWhiteSpace($env:OPENAI_API_KEY)) {
    Write-Error "OPENAI_API_KEY is empty after loading .env - check the file contents."; exit 1
}
Write-Host "OPENAI_API_KEY loaded (length=$($env:OPENAI_API_KEY.Length))" -ForegroundColor Green

# --- ensure a JDK is found ---
if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"
}

# --- clean build + run (clean avoids stale-bytecode surprises) ---
mvn clean spring-boot:run
