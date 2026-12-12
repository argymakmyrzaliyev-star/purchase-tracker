# Isolated PostgreSQL and Maven containers. No host JDK, Maven or user passwords required.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path $PSScriptRoot -Parent)
. (Join-Path $PSScriptRoot 'demo-credentials.ps1')
$db = 'purchase-verify-' + [guid]::NewGuid().ToString('N')
$env:POSTGRES_PASSWORD = New-DemoSecret
$env:CSS_DB_PASSWORD = $env:POSTGRES_PASSWORD
$env:CSS_JWT_SECRET = New-DemoSecret
$env:CSS_REQUESTER_PASSWORD = New-DemoSecret
$env:CSS_APPROVER_PASSWORD = New-DemoSecret
docker run --rm -d --name $db -e POSTGRES_DB=css -e POSTGRES_USER=css -e POSTGRES_PASSWORD postgres:16-alpine | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Cannot start the temporary test database.' }
try {
    $ready = $false
    for ($i=0; $i -lt 60; $i++) {
        docker exec $db pg_isready -h 127.0.0.1 -U css -d css *> $null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'Test database timeout.' }
    docker run --rm --network "container:$db" -v "${PWD}:/project:ro" -w /build `
        -v purchase-verify-maven:/root/.m2/repository `
        -e CSS_DB_PASSWORD -e CSS_JWT_SECRET -e CSS_REQUESTER_PASSWORD -e CSS_APPROVER_PASSWORD `
        maven:3.9-eclipse-temurin-21 sh -ec 'cp -r /project/pom.xml /project/domain /project/app . && mvn -B -ntp clean verify'
    if ($LASTEXITCODE -ne 0) { throw 'Verification failed. See the first Maven error above.' }
} finally {
    docker rm -f $db | Out-Null
}
