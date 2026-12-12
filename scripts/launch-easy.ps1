$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $root
. (Join-Path $PSScriptRoot 'demo-credentials.ps1')
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
[System.Windows.Forms.Application]::EnableVisualStyles()

function Initialize-LocalAccounts {
    param([string]$Directory = (Join-Path $env:LOCALAPPDATA 'PurchaseTracker'))
    $path = Join-Path $Directory 'demo.credentials.clixml'
    if (-not (Test-Path -LiteralPath $path)) {
        $first = New-DemoSecret
        do { $second = New-DemoSecret } while ($first -ceq $second)
        if (-not (Test-DemoPassword $first) -or -not (Test-DemoPassword $second)) {
            throw 'Generated passwords did not pass validation.'
        }
        $new = [pscustomobject]@{
            Version = 1
            GeneratedForLocalDemo = $true
            Requester = ConvertTo-SecureString $first -AsPlainText -Force
            Approver = ConvertTo-SecureString $second -AsPlainText -Force
            Database = ConvertTo-SecureString (New-DemoSecret) -AsPlainText -Force
        }
        [IO.Directory]::CreateDirectory($Directory) | Out-Null
        $tmp = Join-Path $Directory ([IO.Path]::GetRandomFileName())
        try {
            $new | Export-Clixml -LiteralPath $tmp
            # A concurrent setup must never overwrite another credential file.
            [IO.File]::Move($tmp, $path)
        } finally {
            if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
        }
    }
    return (Get-DemoCredentials -Directory $Directory)
}

$accounts = Initialize-LocalAccounts
$form = New-Object System.Windows.Forms.Form
$form.Text = 'Purchase Tracker | Локальный запуск'
$form.StartPosition = 'CenterScreen'
$form.ClientSize = New-Object Drawing.Size(520,320)
$form.FormBorderStyle = 'FixedDialog'
$form.MaximizeBox = $false
$form.Font = New-Object Drawing.Font('Segoe UI',10)
function Add-ItemControl($Type,$Text,$X,$Y,$W,$H) {
    $control = New-Object ("System.Windows.Forms." + $Type)
    $control.Text = $Text
    $control.SetBounds($X,$Y,$W,$H)
    $form.Controls.Add($control)
    return $control
}
$intro = Add-ItemControl 'Label' "Нажми «Запустить проект». Когда в консоли появится health 200 UP, открой сайт. Для входа введи логин и вставь пароль через Ctrl+V." 20 15 480 65
$launch = Add-ItemControl 'Button' 'Запустить проект' 20 83 230 40
$site = Add-ItemControl 'Button' 'Открыть сайт' 270 83 230 40
$labelOne = Add-ItemControl 'Label' 'buyer' 23 147 150 30
$labelTwo = Add-ItemControl 'Label' 'manager' 23 195 150 30
$copyOne = Add-ItemControl 'Button' 'Копировать пароль buyer' 185 138 315 38
$copyTwo = Add-ItemControl 'Button' 'Копировать пароль manager' 185 186 315 38
$notice = Add-ItemControl 'Label' 'Два случайных пароля сохранены для этого пользователя Windows. После вставки скопируй другой текст, чтобы заменить пароль в буфере обмена.' 20 240 480 75
if ($accounts.GeneratedForLocalDemo -ne $true) {
    $copyOne.Enabled = $false
    $copyTwo.Enabled = $false
    $notice.Text = 'Уже были сохранены пароли, которые ты задал вручную. Используй их для входа. Файл остался без изменений.'
}
function Copy-LocalLogin([Security.SecureString]$Value, [string]$Login) {
    try {
        [Windows.Forms.Clipboard]::SetText((Get-DemoPlaintext $Value))
        $notice.Text = "Пароль для $Login скопирован. Вставь его только в поле пароля на localhost. После входа скопируй другой текст."
    } catch {
        $notice.Text = 'Буфер обмена занят. Повтори нажатие.'
    }
}
$copyOne.Add_Click({ Copy-LocalLogin $accounts.Requester 'buyer' })
$copyTwo.Add_Click({ Copy-LocalLogin $accounts.Approver 'manager' })
$site.Add_Click({ Start-Process 'http://127.0.0.1:8080/' })
$launch.Add_Click({
    try {
        Start-Process -FilePath $env:ComSpec -WorkingDirectory $root -ArgumentList '/d /c Check-Container.cmd'
        $launch.Enabled = $false
        $intro.Text = 'Идёт запуск в отдельном окне. Оставь оба окна открытыми. Дождись строки health 200 UP и нажми «Открыть сайт».'
    } catch {
        $intro.Text = 'Не удалось запустить проект. Открой Check-Container.cmd вручную.'
    }
})
try { [void]$form.ShowDialog() } finally { $form.Dispose() }
