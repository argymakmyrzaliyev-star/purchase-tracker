# Windows DPAPI stores local demo credentials for the current Windows user.
function New-DemoSecret {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($bytes)
}

function Get-DemoPlaintext([Security.SecureString]$Secret) {
    $credential = New-Object System.Management.Automation.PSCredential('local', $Secret)
    return $credential.GetNetworkCredential().Password
}

function Test-DemoPassword([string]$Value) {
    return (-not [string]::IsNullOrWhiteSpace($Value) -and $Value.Length -ge 16 -and [Text.Encoding]::UTF8.GetByteCount($Value) -le 72)
}

function Get-DemoCredentials {
    param(
        [switch]$ResetPasswords,
        [string]$Directory = (Join-Path $env:LOCALAPPDATA 'PurchaseTracker')
    )
    if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
        throw 'Saved demo credentials require Windows DPAPI. On other systems, supply runtime environment variables manually.'
    }
    $path = Join-Path $Directory 'demo.credentials.clixml'
    $saved = $null
    if (Test-Path -LiteralPath $path) {
        try {
            $saved = Import-Clixml -LiteralPath $path
            if ($saved.Version -ne 1 -or
                $saved.Requester -isnot [Security.SecureString] -or
                $saved.Approver -isnot [Security.SecureString] -or
                $saved.Database -isnot [Security.SecureString]) { throw 'Invalid credential format' }
            $requester = Get-DemoPlaintext $saved.Requester
            $approver = Get-DemoPlaintext $saved.Approver
            $database = Get-DemoPlaintext $saved.Database
            if (-not (Test-DemoPassword $requester) -or -not (Test-DemoPassword $approver) -or $requester -ceq $approver -or
                $database -cnotmatch '^[A-Za-z0-9+/]{43}=$') { throw 'Invalid credential values' }
        } catch {
            throw 'Cannot read saved demo credentials. Use the same Windows user and computer that created them; restore the original file if it is damaged.'
        } finally { $requester = $null; $approver = $null; $database = $null }
        if (-not $ResetPasswords) { return $saved }
    }

    Write-Host 'Set your permanent login passwords. They are requested only on first setup or an explicit reset.'
    $requesterSecret = Read-Host 'Password for requester (16+ characters)' -AsSecureString
    $requesterConfirmation = Read-Host 'Repeat requester password' -AsSecureString
    $approverSecret = Read-Host 'Password for approver (16+, different)' -AsSecureString
    $approverConfirmation = Read-Host 'Repeat approver password' -AsSecureString
    try {
        $requester = Get-DemoPlaintext $requesterSecret
        $approver = Get-DemoPlaintext $approverSecret
        if (-not (Test-DemoPassword $requester) -or -not (Test-DemoPassword $approver) -or $requester -ceq $approver) {
            throw 'Use two distinct passwords of at least 16 characters and at most 72 UTF-8 bytes. Existing passwords were not changed.'
        }
        if ($requester -cne (Get-DemoPlaintext $requesterConfirmation) -or
            $approver -cne (Get-DemoPlaintext $approverConfirmation)) {
            throw 'Password confirmation does not match. Existing passwords were not changed.'
        }
    } finally {
        $requester = $null; $approver = $null
        $requesterConfirmation.Dispose(); $approverConfirmation.Dispose()
    }
    $databaseSecret = if ($saved) { $saved.Database } else {
        ConvertTo-SecureString (New-DemoSecret) -AsPlainText -Force
    }
    $credentials = [pscustomobject]@{
        Version = 1
        Requester = $requesterSecret
        Approver = $approverSecret
        Database = $databaseSecret
    }
    New-Item -ItemType Directory -Path $Directory -Force | Out-Null
    $temporary = Join-Path $Directory ([IO.Path]::GetRandomFileName())
    try {
        # On Windows Export-Clixml protects each SecureString with DPAPI, not plaintext.
        $credentials | Export-Clixml -LiteralPath $temporary
        Move-Item -LiteralPath $temporary -Destination $path -Force
    } finally {
        if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary -Force }
    }
    return $credentials
}
