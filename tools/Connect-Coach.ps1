# Requires PowerShell 7 and an authenticated Wrangler installation.
[CmdletBinding()]
param([switch]$NewDeviceOnly)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$cli=Join-Path $root 'work/cloudflare/node_modules/.bin/wrangler.cmd'
$config=Join-Path $root 'coach/wrangler.toml'
if (!(Test-Path -LiteralPath $cli)) {throw 'Wrangler fehlt. Bitte docs/COACH.md lesen.'}
if ($PSVersionTable.PSVersion.Major -lt 7) {throw 'PowerShell 7 erforderlich.'}
$env:WRANGLER_SEND_METRICS='false'
if (!$NewDeviceOnly) {
    & $cli deploy --config $config
    if ($LASTEXITCODE) {throw 'Veröffentlichung fehlgeschlagen.'}
    Write-Host 'Den OpenAI-Projektschlüssel nur in die folgende verdeckte Eingabe von Wrangler einfügen.'
    & $cli secret put OPENAI_API_KEY --config $config
    if ($LASTEXITCODE) {throw 'OpenAI-Schlüssel konnte nicht gespeichert werden.'}
}
$bytes=New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
$code=[Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
$code | & $cli secret put PAIR_CODE --config $config
if ($LASTEXITCODE) {throw 'Einrichtungscode konnte nicht eingerichtet werden.'}
Set-Clipboard -Value $code
Write-Host 'Der einmalige Einrichtungscode liegt in der Zwischenablage. Vertraulich auf das Handy übertragen und die Zwischenablage anschließend leeren.'
