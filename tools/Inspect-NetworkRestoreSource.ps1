#Requires -Version 5.1
# Read only: exact existing corrected D1, no source IDs or tokens printed.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$account='fd9f2e4fe4c195f9cd5d08340037b5e0'
$name='syriacplatform-commerce-network-fixture-v2'
$id='445d1ac4-8d31-4160-96bc-540cf79015b6'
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
        if($matches.Count -ne 1){throw 'Expected exactly one corrected test database.'}
        # Only fixed aggregate counts. Never export the source HMAC or pin.
        $sql=@"
SELECT
 (SELECT count(*) FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db='$id' AND runtime_subject='$subject') AS identity_ok,
 (SELECT count(*) FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1 AND ack_attempted=1 AND length(config_hash)=64) AS consumed_pin,
 (SELECT count(*) FROM occasion_commerce_v1_sources) AS sources,
 (SELECT count(*) FROM occasion_commerce_v1_sources WHERE state='ACKNOWLEDGED' AND ack_attempts=1 AND length(source_id)=64 AND length(scope_id)=64) AS acknowledged,
 (SELECT count(*) FROM occasion_commerce_v1_decisions) AS decisions,
 (SELECT count(*) FROM occasion_commerce_v1_decisions d JOIN occasion_commerce_v1_sources s ON d.scope_id=s.scope_id WHERE d.verdict='CONFIRMED_OWNED' AND d.decision_sequence=1 AND s.state='ACKNOWLEDGED' AND s.ack_attempts=1) AS owned;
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
        Write-Host "V3 SOURCE COUNT: $($r.sources) / ACKNOWLEDGED: $($r.acknowledged)"
        Write-Host "DECISION COUNT: $($r.decisions) / OWNED SEQUENCE 1: $($r.owned)"
        if($r.consumed_pin -ne 1 -or $r.sources -ne 1 -or $r.acknowledged -ne 1 -or $r.decisions -ne 1 -or $r.owned -ne 1){throw 'Expected exactly one confirmed test source. STOP; no migration.'}
        Write-Host 'V3 ACKNOWLEDGED SOURCE SHAPE VERIFIED / READ ONLY / NO NEW PURCHASE'
        Write-Host 'No migration, permission change, device change or cloud deployment. Exact original correlation and fresh Google read still required.'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    Remove-Item -LiteralPath $temp -Recurse -Force
}
