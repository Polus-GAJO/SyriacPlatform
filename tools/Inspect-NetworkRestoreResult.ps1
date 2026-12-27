#Requires -Version 5.1
# Closeout: read only, both retained test D1s. No identities or tokens printed.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
# Recheck the original single acknowledged source before the new association.
& (Join-Path $PSScriptRoot 'Inspect-NetworkRestoreSource.ps1')
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$account='fd9f2e4fe4c195f9cd5d08340037b5e0'
$name='syriacplatform-commerce-network-restore-fixture'
$id='155c7abb-b471-4a74-b1e9-5d9b80135c07'
$subject='105590479189381455548'
$temp=Join-Path ([IO.Path]::GetTempPath()) ('syriac-restore-inspect-'+[Guid]::NewGuid().ToString('N'))
$null=New-Item -ItemType Directory -Path $temp
$oldAccount=$env:CLOUDFLARE_ACCOUNT_ID
try {
    $env:CLOUDFLARE_ACCOUNT_ID=$account
    Push-Location $temp
    try {
        $listing=& $npx --yes wrangler@4 d1 list --json
        if($LASTEXITCODE -ne 0){throw 'D1 listing failed.'}
        $decoded=($listing -join [Environment]::NewLine) | ConvertFrom-Json
        $matches=@(foreach($db in $decoded){
            if($null -eq $db -or $db -is [array] -or -not $db.PSObject.Properties['name']){throw 'D1 listing refused.'}
            if($db.name -ceq $name){
                $actual=if($db.PSObject.Properties['uuid']){$db.uuid} elseif($db.PSObject.Properties['id']){$db.id} else {throw 'D1 ID missing.'}
                if($actual -cne $id){throw 'Wrong D1 ID.'}
                $db
            }
        })
        if($matches.Count -ne 1){throw 'Expected exactly one retained restore database.'}
        # Only fixed aggregate counts. Never export the source HMAC or pin.
        $sql=@"
SELECT
 (SELECT count(*) FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db='$id' AND runtime_subject='$subject') AS identity_ok,
 (SELECT count(*) FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED') AS mode_ok,
 (SELECT count(*) FROM occasion_commerce_v3_test_migration WHERE singleton=1 AND admitted=1) AS marker_ok,
 (SELECT count(*) FROM occasion_commerce_v1_sources) AS sources,
 (SELECT count(*) FROM occasion_commerce_v1_sources WHERE state='ACKNOWLEDGED' AND ack_attempts=1 AND length(source_id)=64 AND length(scope_id)=64) AS acknowledged,
 (SELECT count(*) FROM occasion_commerce_restore_v1_origins) AS origins,
 (SELECT count(*) FROM occasion_commerce_v1_decisions) AS decisions,
 (SELECT count(*) FROM occasion_commerce_v1_decisions WHERE verdict='CONFIRMED_OWNED') AS owned_decisions,
 (SELECT count(*) FROM occasion_commerce_restore_v1_bindings) AS diagnostic_bindings,
 (SELECT count(*) FROM occasion_commerce_restore_v1_entitled_bindings) AS restored_bindings,
 (SELECT count(*) FROM occasion_commerce_restore_v1_entitled_bindings b
  JOIN occasion_commerce_v1_sources s ON s.source_id=b.source_id AND s.scope_id=b.original_scope_id
  JOIN occasion_commerce_restore_v1_origins o ON o.source_id=s.source_id AND o.scope_id=s.scope_id
  JOIN occasion_commerce_v1_decisions d ON d.scope_id=b.scope_id
  JOIN occasion_commerce_v1_decisions od ON od.scope_id=s.scope_id
  WHERE b.scope_id<>b.original_scope_id AND length(b.scope_id)=64 AND length(o.installation_fingerprint)=71
    AND s.state='ACKNOWLEDGED' AND s.ack_attempts=1
    AND d.verdict='CONFIRMED_OWNED' AND od.verdict='CONFIRMED_OWNED') AS verified_new_scope;
"@
        # Windows npx.cmd passes arguments through cmd.exe. A multiline
        # here-string can break the native command line. Send one SQL argument,
        # using the same --command path as the earlier successful D1 checks.
        $sql=($sql -replace '[\r\n]+',' ').Trim()
        if($sql -cnotmatch '^SELECT ' -or $sql -match '[\r\n]' -or @($sql.ToCharArray() | Where-Object {$_ -eq ';'}).Count -ne 1 -or -not $sql.EndsWith(';')){
            throw 'Read-only query shape refused.'
        }
        $stderr=Join-Path $temp 'wrangler-query.stderr'
        $oldPreference=$ErrorActionPreference
        try {
            # Native stderr may be represented as an ErrorRecord in Windows
            # PowerShell 5.1. Capture it separately, then check the exit code.
            $ErrorActionPreference='Continue'
            $reply=& $npx --yes wrangler@4 d1 execute $name --remote --json --command $sql 2> $stderr
            $queryExit=$LASTEXITCODE
        } finally {$ErrorActionPreference=$oldPreference}
        if($queryExit -ne 0){
            # Do not echo arbitrary CLI output: only fixed diagnostic labels.
            $errText=($reply -join ' ')
            if(Test-Path -LiteralPath $stderr -PathType Leaf){$errText+=' '+(Get-Content -LiteralPath $stderr -Raw)}
            $reason='UNCLASSIFIED'
            if($errText -match '(?i)no such table|does not exist.*table'){$reason='MISSING_TABLE'}
            elseif($errText -match '(?i)no such column'){$reason='MISSING_COLUMN'}
            elseif($errText -match '(?i)syntax error|incomplete input|unterminated|not recognized as an internal or external command|unknown argument|not enough arguments'){$reason='SQL_OR_ARGUMENT_SYNTAX'}
            elseif($errText -match '(?i)unauthorized|authentication|not logged in|invalid access token|\b401\b'){$reason='AUTHENTICATION'}
            elseif($errText -match '(?i)forbidden|permission|access denied|\b403\b'){$reason='PERMISSION'}
            elseif($errText -match '(?i)rate limit|\b429\b'){$reason='RATE_LIMIT'}
            elseif($errText -match '(?i)fetch failed|network|ECONN|ETIMEDOUT|timed out|ENOTFOUND'){$reason='NETWORK'}
            Write-Host "D1 READ DIAGNOSTIC: $reason / CLI EXIT: $queryExit"
            throw 'Read-only ledger query failed. No database write performed.'
        }
        $parsed=($reply -join [Environment]::NewLine) | ConvertFrom-Json
        $rows=@(foreach($item in $parsed){
            if($null -eq $item -or $item -is [array] -or -not $item.PSObject.Properties['success'] -or -not $item.PSObject.Properties['results']){throw 'D1 read response refused.'}
            $item
        })
        if($rows.Count -ne 1 -or $rows[0].success -ne $true -or @($rows[0].results).Count -ne 1){throw 'D1 read response refused.'}
        $r=$rows[0].results[0]
        if($r.identity_ok -ne 1){throw 'D1 identity mismatch.'}
        Write-Host "RESTORE SOURCE COUNT: $($r.sources) / ACKNOWLEDGED: $($r.acknowledged)"
        Write-Host "RESTORE ORIGINS: $($r.origins) / DECISIONS: $($r.decisions) / OWNED: $($r.owned_decisions)"
        Write-Host "RESTORED BINDINGS: $($r.restored_bindings) / VERIFIED DISTINCT SCOPE: $($r.verified_new_scope)"
        if($r.mode_ok -ne 1 -or $r.marker_ok -ne 1 -or $r.sources -ne 1 -or $r.acknowledged -ne 1 -or
            $r.origins -ne 1 -or $r.decisions -ne 2 -or $r.owned_decisions -ne 2 -or
            $r.diagnostic_bindings -ne 0 -or $r.restored_bindings -ne 1 -or $r.verified_new_scope -ne 1){
            throw 'Unexpected restored test ledger shape. Preserve phone/data; no database write.'
        }
        Write-Host 'FRESH RESTORE LEDGER VERIFIED / ONE ACKNOWLEDGED PURCHASE / ONE DISTINCT RESTORED INSTALLATION'
        Write-Host 'READ ONLY / NO PLAY WRITE / NO REAL ENTITLEMENT / OLD D1 RETAINED'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    Remove-Item -LiteralPath $temp -Recurse -Force
}
