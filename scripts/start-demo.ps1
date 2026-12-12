param([int]$DatabasePort = 15432, [switch]$Verify, [switch]$ResetPasswords,
      [switch]$WithBudgetStub, [switch]$Container)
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
$dbContainer = 'purchase-tracker-demo-db'
$names = docker container ls -a --format '{{.Names}}'
Check-Exit 'Start Docker Desktop, then retry.'
if ($names -contains $dbContainer) {
    docker start $dbContainer | Out-Null
    Check-Exit 'Cannot start the demo database.'
    $mapping = docker port $dbContainer 5432/tcp
    Check-Exit 'Cannot read the database port.'
    if ($mapping -ne "127.0.0.1:$DatabasePort") {
        throw "Database must be bound only to 127.0.0.1:$DatabasePort. Current mapping: $mapping"
    }
} else {
    docker run -d --name $dbContainer -e POSTGRES_DB=css -e POSTGRES_USER=css -e POSTGRES_PASSWORD -p "127.0.0.1:${DatabasePort}:5432" -v purchase-tracker-demo-data:/var/lib/postgresql/data postgres:16-alpine | Out-Null
    Check-Exit 'Database port is unavailable. Retry with -DatabasePort and a free port.'
}
$ready = $false
for ($attempt = 0; $attempt -lt 30; $attempt++) {
    docker exec $dbContainer pg_isready -h 127.0.0.1 -U css -d css *> $null
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 1
}
if (-not $ready) { throw 'Database did not become ready.' }
# Verify the existing volume without changing its database credentials.
$env:PGPASSWORD = $env:CSS_DB_PASSWORD
try {
    docker exec -e PGPASSWORD $dbContainer psql -h 127.0.0.1 -U css -d css -w -c "SELECT 1" | Out-Null
    Check-Exit 'Database credentials do not match this volume. Restore the matching saved login file. No data was removed.'
} finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
if ($Verify) {
    mvn -B -ntp verify
    Check-Exit 'Verification failed.'
}
$stub = $null
$network = $null
$instance = 'purchase-local-' + [guid]::NewGuid().ToString('N')
try {
    if ($Container) {
        docker build -t purchase-tracker:local .
        Check-Exit 'Docker image build failed.'
    }
    if ($WithBudgetStub) {
        $mappings = (Resolve-Path '.\scripts\fixtures\budget').Path
        $mount = "${mappings}:/home/wiremock/mappings:ro"
        if ($Container) {
            $network = "$instance-net"
            docker network create $network | Out-Null
            Check-Exit 'Could not create the demo network.'
            $stub = docker run -d --rm --network $network --network-alias budget-demo -v $mount wiremock/wiremock:3.13.2 --no-request-journal
            Check-Exit 'Could not start the budget fixture.'
            $env:APP_DOWNSTREAM_BASEURL = 'http://budget-demo:8080'
        } else {
            $stub = docker run -d --rm -p 127.0.0.1:9090:8080 -v $mount wiremock/wiremock:3.13.2 --no-request-journal
            Check-Exit 'Could not start the budget fixture. Check port 9090.'
            $env:APP_DOWNSTREAM_BASEURL = 'http://127.0.0.1:9090'
        }
        Write-Host 'Local WireMock fixture enabled. Use synthetic data only.'
    }
    if ($Container) {
        if (-not $env:APP_DOWNSTREAM_BASEURL) { throw 'Set APP_DOWNSTREAM_BASEURL or use -WithBudgetStub.' }
        $env:CSS_DB_URL = "jdbc:postgresql://host.docker.internal:$DatabasePort/css"
        $env:CSS_DB_USER = 'css'
        $netArgs = @()
        if ($network) { $netArgs = @('--network', $network) }
        docker run -d --rm --name $instance @netArgs -p 127.0.0.1:8080:8080 `
            -e SPRING_PROFILES_ACTIVE=prod -e CSS_DB_URL -e CSS_DB_USER -e CSS_DB_PASSWORD `
            -e CSS_JWT_SECRET -e CSS_REQUESTER_PASSWORD -e CSS_APPROVER_PASSWORD `
            -e APP_DOWNSTREAM_BASEURL purchase-tracker:local | Out-Null
        Check-Exit 'Could not start the local container.'
        $up = $false
        for ($i = 0; $i -lt 90; $i++) {
            try {
                $health = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/actuator/health' -TimeoutSec 3
                if ($health.status -eq 'UP') { $up = $true; break }
            } catch { }
            Start-Sleep -Seconds 2
        }
        if (-not $up) { throw 'Container health did not become UP. Check the Docker Desktop database connection.' }
        Write-Host 'health 200 UP'
        foreach ($path in @('env','heapdump','metrics','beans','shutdown')) {
            $status = 0
            try { $status = (Invoke-WebRequest "http://127.0.0.1:8080/actuator/$path" -UseBasicParsing).StatusCode }
            catch { if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode } }
            if ($status -ne 404) { throw "Expected 404 on $path, received $status" }
            Write-Host "$path 404"
        }
        Write-Host 'Local prod container at http://127.0.0.1:8080/  Sign in as buyer or manager using your saved local passwords.'
        Read-Host 'Press Enter to stop the local app' | Out-Null
    } else {
        Write-Host 'Local dev at http://localhost:8080/  Sign in as requester or approver.'
        mvn spring-boot:run
        Check-Exit 'Application stopped with an error.'
    }
} finally {
    if ($Container) { docker rm -f $instance 2>$null | Out-Null }
    if ($stub) { docker rm -f $stub 2>$null | Out-Null }
    if ($network) { docker network rm $network 2>$null | Out-Null }
}
