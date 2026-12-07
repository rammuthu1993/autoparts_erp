$ErrorActionPreference = 'Stop'

if ($env:SPRING_PROFILES_ACTIVE -ne 'prod') {
    throw "Refusing to start: SPRING_PROFILES_ACTIVE must be 'prod' (current: '$($env:SPRING_PROFILES_ACTIVE)')."
}

$requiredVars = @(
    'DB_URL',
    'DB_USERNAME',
    'DB_PASSWORD',
    'FLYWAY_DB_USERNAME',
    'FLYWAY_DB_PASSWORD',
    'AI_TOOL_DB_URL',
    'AI_TOOL_DB_USERNAME',
    'AI_TOOL_DB_PASSWORD',
    'JWT_SECRET',
    'SARVAM_API_KEY',
    'APP_CORS_ALLOWED_ORIGINS'
)

$missing = $requiredVars | Where-Object { [string]::IsNullOrWhiteSpace((Get-Item "Env:$_" -ErrorAction SilentlyContinue).Value) }
if ($missing.Count -gt 0) {
    throw "Missing mandatory production environment variable(s): $($missing -join ', ')"
}

if ($env:DB_USERNAME -eq $env:FLYWAY_DB_USERNAME) {
    throw "Security violation: DB_USERNAME and FLYWAY_DB_USERNAME must use separate database accounts."
}

$jar = Get-ChildItem -Path (Join-Path $PSScriptRoot '..\target') -Filter '*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch 'original' } |
    Select-Object -First 1

if (-not $jar) {
    throw "No executable JAR found in target/. Run 'mvn -DskipTests package' first."
}

& java -jar $jar.FullName '--spring.profiles.active=prod'
exit $LASTEXITCODE
