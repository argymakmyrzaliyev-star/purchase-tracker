param([int]$DatabasePort = 15432, [switch]$Verify, [switch]$ResetPasswords)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
. (Join-Path $PSScriptRoot 'demo-credentials.ps1')
function Check-Exit($Message) { if ($LASTEXITCODE -ne 0) { throw $Message } }
$credentials = Get-DemoCredentials -ResetPasswords:$ResetPasswords
# The signing key rotates to invalidate old sessions; login passwords remain the same.
$env:CSS_JWT_SECRET = New-DemoSecret
$env:CSS_REQUESTER_PASSWORD = Get-DemoPlaintext $credentials.Requester
$env:CSS_APPROVER_PASSWORD = Get-DemoPlaintext $credentials.Approver
$env:CSS_DB_PASSWORD = Get-DemoPlaintext $credentials.Database
$env:SPRING_DATASOURCE_PASSWORD = $env:CSS_DB_PASSWORD
$env:POSTGRES_PASSWORD = $env:CSS_DB_PASSWORD
$env:SPRING_DATASOURCE_USERNAME = 'css'
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://127.0.0.1:$DatabasePort/css"
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:SERVER_ADDRESS = '127.0.0.1'
$container = 'purchase-tracker-demo-db'
$names = docker container ls -a --format '{{.Names}}'
Check-Exit 'Start Docker Desktop, then retry.'
if ($names -contains $container) {
    docker start $container | Out-Null
    Check-Exit 'Cannot start the demo database.'
    $mapping = docker port $container 5432/tcp
    Check-Exit 'Cannot read the database port.'
    if ($mapping -ne "127.0.0.1:$DatabasePort") {
        throw "Database must be bound only to 127.0.0.1:$DatabasePort. Current mapping: $mapping"
    }
} else {
    docker run -d --name $container -e POSTGRES_DB=css -e POSTGRES_USER=css -e POSTGRES_PASSWORD -p "127.0.0.1:${DatabasePort}:5432" -v purchase-tracker-demo-data:/var/lib/postgresql/data postgres:16-alpine | Out-Null
    Check-Exit 'Database port is unavailable. Retry with -DatabasePort and a free port.'
}
$ready = $false
for ($attempt = 0; $attempt -lt 30; $attempt++) {
    docker exec $container pg_isready -U css -d css *> $null
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw 'Database did not become ready.' }
# Apply the same saved database password; also migrates the old rotating-password launcher.
# The credential loader accepts only generated Base64 for this value; no SQL metacharacters.
"ALTER ROLE css PASSWORD '$env:SPRING_DATASOURCE_PASSWORD';" | docker exec -i $container psql -U css -d css -v ON_ERROR_STOP=1 | Out-Null
Check-Exit 'Cannot configure the local database password.'
Write-Host 'Local demo: http://localhost:8080/'
Write-Host 'Sign in as requester or approver with your saved permanent password.'
Write-Host 'To change login passwords, restart with -ResetPasswords. Approval requires the configured budget service.'
if ($Verify) {
    mvn verify
    Check-Exit 'Verification failed.'
}
mvn spring-boot:run
Check-Exit 'Application stopped with an error.'
