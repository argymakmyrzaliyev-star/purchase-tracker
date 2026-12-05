# Runs with Windows PowerShell 5.1 in CI; does not start Docker or the application.
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'demo-credentials.ps1')
function Assert-True($Condition, $Message) {
    if (-not $Condition) { throw $Message }
}
$directory = Join-Path ([IO.Path]::GetTempPath()) ('purchase-credentials-test-' + [guid]::NewGuid())
$script:answers = New-Object 'System.Collections.Generic.Queue[string]'
$script:prompts = 0
function Read-Host {
    param([string]$Prompt, [switch]$AsSecureString)
    $script:prompts++
    if (-not $AsSecureString -or $script:answers.Count -eq 0) { throw 'Unexpected or unmasked password prompt' }
    return ConvertTo-SecureString ($script:answers.Dequeue()) -AsPlainText -Force
}
function Set-Answers([string[]]$Values) {
    $script:answers.Clear()
    foreach ($value in $Values) { $script:answers.Enqueue($value) }
}
try {
    # Parse the actual launcher using the same Windows PowerShell version as the user.
    $parseErrors = $null; $tokens = $null
    [System.Management.Automation.Language.Parser]::ParseFile(
        (Join-Path $PSScriptRoot 'start-demo.ps1'), [ref]$tokens, [ref]$parseErrors) | Out-Null
    Assert-True ($parseErrors.Count -eq 0) 'Launcher syntax is invalid'

    $firstRequester = New-DemoSecret
    $firstApprover = New-DemoSecret
    Set-Answers @($firstRequester, $firstRequester, $firstApprover, $firstApprover)
    $first = Get-DemoCredentials -Directory $directory
    $path = Join-Path $directory 'demo.credentials.clixml'
    $serialized = [IO.File]::ReadAllText($path)
    $db = Get-DemoPlaintext $first.Database
    foreach ($secret in @($firstRequester, $firstApprover, $db)) {
        Assert-True (-not $serialized.Contains($secret)) 'Credential file contains plaintext'
    }
    Assert-True ($script:prompts -eq 4) 'Initial setup should request and confirm two passwords'
    Assert-True ((Get-DemoPlaintext $first.Requester) -ceq $firstRequester) 'Initial requester password changed'

    # Reload from disk in a fresh function invocation: no prompts or rewrite/rotation.
    $second = Get-DemoCredentials -Directory $directory
    Assert-True ($script:prompts -eq 4) 'Saved passwords must not prompt on restart'
    Assert-True ((Get-DemoPlaintext $second.Requester) -ceq $firstRequester) 'Requester password changed on restart'
    Assert-True ((Get-DemoPlaintext $second.Approver) -ceq $firstApprover) 'Approver password changed on restart'
    Assert-True ((Get-DemoPlaintext $second.Database) -ceq $db) 'Database password changed on restart'
    Assert-True ([IO.File]::ReadAllText($path) -ceq $serialized) 'Routine startup rewrote stored credentials'

    $nextRequester = New-DemoSecret
    $nextApprover = New-DemoSecret
    Set-Answers @($nextRequester, $nextRequester, $nextApprover, $nextApprover)
    $reset = Get-DemoCredentials -Directory $directory -ResetPasswords
    Assert-True ((Get-DemoPlaintext $reset.Requester) -ceq $nextRequester) 'Explicit reset did not update requester'
    Assert-True ((Get-DemoPlaintext $reset.Approver) -ceq $nextApprover) 'Explicit reset did not update approver'
    Assert-True ((Get-DemoPlaintext $reset.Database) -ceq $db) 'Account reset changed the database password'
    $savedAfterReset = [IO.File]::ReadAllText($path)

    # All validation failures preserve the last valid configuration.
    foreach ($scenario in @('short', 'same', 'confirmation')) {
        switch ($scenario) {
            'short' { Set-Answers @('short', 'short', $nextApprover, $nextApprover) }
            'same' { Set-Answers @($nextRequester, $nextRequester, $nextRequester, $nextRequester) }
            'confirmation' { Set-Answers @($nextRequester, $nextApprover, $nextApprover, $nextApprover) }
        }
        $failed = $false
        try { Get-DemoCredentials -Directory $directory -ResetPasswords | Out-Null }
        catch { $failed = $true }
        Assert-True $failed 'Invalid reset was accepted'
        Assert-True ([IO.File]::ReadAllText($path) -ceq $savedAfterReset) 'Invalid reset overwrote valid credentials'
    }

    [IO.File]::WriteAllText($path, 'corrupt credential file')
    $promptCount = $script:prompts
    $failed = $false
    try { Get-DemoCredentials -Directory $directory | Out-Null }
    catch { $failed = $true }
    Assert-True $failed 'Corrupt credential file was silently replaced'
    Assert-True ($script:prompts -eq $promptCount) 'Corrupt file triggered silent re-registration'
    Write-Host 'PASS: encrypted storage, stable passwords, prompt-free restart, explicit reset, validation and corruption handling.'
} finally {
    if (Test-Path -LiteralPath $directory) { Remove-Item -LiteralPath $directory -Recurse -Force }
}
