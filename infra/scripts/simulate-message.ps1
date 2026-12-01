# Simulates a WhatsApp message to the bot, with no phone involved: by default from a (fictitious) customer, or from
# the restaurant's admin number with -Admin. It posts the same webhook the Evolution API would send, waits for the
# debounce, and prints the bot's reply. The reply is NOT delivered to any phone when the channel is not connected
# (it shows up as FAILED); it is read from the database.
#
# Usage (from the repository root, with the compose stack running):
#   .\infra\scripts\simulate-message.ps1 -Admin "Hoje: frango assado, bife acebolado. P R`$18, M R`$22, G R`$26"
#   .\infra\scripts\simulate-message.ps1 -Admin "ok"
#   .\infra\scripts\simulate-message.ps1 "oi, qual o cardápio de hoje?"
#   .\infra\scripts\simulate-message.ps1 -Phone 5521900000002 -Name "Outra cliente" "quero uma marmita"
param(
    [Parameter(Mandatory = $true, Position = 0)][string]$Text,
    [switch]$Admin,                                  # send as the admin number registered for the test tenant
    [string]$Phone,                                  # default: 5521900000001 (customer) or 5511988887777 (-Admin)
    [string]$Name,
    [string]$Instance = 'kenvia-marmitaria-teste',
    [string]$AppUrl = 'http://localhost:8082',
    [string]$WebhookToken = 'local-dev-webhook-token-change-me',
    [int]$TimeoutSeconds = 120
)
$ErrorActionPreference = 'Stop'
if (-not $Phone) { $Phone = if ($Admin) { '5511988887777' } else { '5521900000001' } }
if (-not $Name) { $Name = if ($Admin) { 'Dono (simulado)' } else { 'Cliente (simulado)' } }
# psql prints UTF-8; decode it as UTF-8 before the first native call (otherwise accents come out garbled)
[Console]::OutputEncoding = [Text.Encoding]::UTF8

function Invoke-Sql([string]$sql) {
    docker exec kenvia-postgres-1 psql -U kenvia -d kenvia -tAc $sql
}

$lastId = Invoke-Sql "select coalesce(max(m.created_at)::text, '-infinity') from messages m join conversations c on c.id = m.conversation_id where c.customer_phone = '$Phone' and m.direction = 'OUTBOUND'"

$payload = @{
    event    = 'messages.upsert'
    instance = $Instance
    data     = @{
        key              = @{ remoteJid = "$Phone@s.whatsapp.net"; fromMe = $false; id = "SIM-$([guid]::NewGuid())" }
        pushName         = $Name
        message          = @{ conversation = $Text }
        messageType      = 'conversation'
        messageTimestamp = [int][double]::Parse((Get-Date -UFormat %s))
    }
} | ConvertTo-Json -Depth 5
$body = [Text.Encoding]::UTF8.GetBytes($payload)
$result = Invoke-RestMethod -Method Post -Uri "$AppUrl/webhooks/evolution?token=$WebhookToken" -ContentType 'application/json; charset=utf-8' -Body $body
Write-Host "Webhook: $($result.result). Waiting for the bot (debounce + Claude)..."

$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 2
    $reply = Invoke-Sql "select string_agg(m.content, E'\n---\n' order by m.created_at) from messages m join conversations c on c.id = m.conversation_id where c.customer_phone = '$Phone' and m.direction = 'OUTBOUND' and m.created_at > '$lastId'::timestamptz"
    if ($reply -and ($reply -join '').Trim()) {
        Write-Host "`nBot:" -ForegroundColor Green
        $reply | ForEach-Object { Write-Host $_ }
        exit 0
    }
}
Write-Host "No reply within $TimeoutSeconds s. Check: docker logs kenvia-app-1 --tail 50" -ForegroundColor Yellow
exit 1
