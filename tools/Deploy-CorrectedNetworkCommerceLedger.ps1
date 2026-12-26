#Requires -Version 5.1
# Corrected v2 independent D1 + restricted Worker + one content-addressed synthetic R2
# ZIP. Existing databases, workers, and ordinary app content remain untouched.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$state=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v2'
$public=Join-Path $state 'public'
$node=(Get-Command node.exe -ErrorAction Stop).Source
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$curl=(Get-Command curl.exe -ErrorAction Stop).Source
$v=& $node (Join-Path $PSScriptRoot 'play-commerce-proof/network-library/verify-public.mjs') $public
if($LASTEXITCODE -ne 0){throw 'Prepare and verify the public APK assets first.'}
$cfg=($v -join '') | ConvertFrom-Json
if($cfg.catalogSha256 -cne '6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc'){
    throw 'Wrong corrected catalog.'
}
$oldPublic=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v1\public'
& $node (Join-Path $PSScriptRoot 'play-commerce-proof/network-library/verify-transition.mjs') $oldPublic $public | Out-Null
if($LASTEXITCODE -ne 0){throw 'Corrected public transition refused.'}
$dbName='syriacplatform-commerce-network-fixture-v2'
$subject='105590479189381455548'
$worker='syriac-commerce-network-ledger-v2'
$endpoint='https://syriac-commerce-network-ledger-v2.poles-gajuo.workers.dev/batch'
$oldAccount=$env:CLOUDFLARE_ACCOUNT_ID
$env:CLOUDFLARE_ACCOUNT_ID=$cfg.accountId
$temp=Join-Path ([IO.Path]::GetTempPath()) ('syriac-network-ledger-'+[Guid]::NewGuid().ToString('N'))
$null=New-Item -ItemType Directory -Path $temp
function Get-Dbs {
    $r=& $npx --yes wrangler@4 d1 list --json
    if($LASTEXITCODE -ne 0){throw 'D1 list failed.'}
    # Explicit enumeration handles the array returned by Windows PowerShell 5.1.
    $decoded=($r -join [Environment]::NewLine) | ConvertFrom-Json
    foreach($db in $decoded){
        if($null -eq $db -or $db -is [array] -or -not $db.PSObject.Properties['name']){
            throw 'Unexpected D1 list entry. STOP.'
        }
        if($db.name -isnot [string]){throw 'Invalid D1 database name. STOP.'}
        $db
    }
}
function Get-DbId($db){
    if($null -eq $db -or $db -is [array]){throw 'Expected one D1 record. STOP.'}
    if($db.PSObject.Properties['uuid']){return $db.uuid}
    if($db.PSObject.Properties['id']){return $db.id}
    throw 'Missing D1 database ID.'
}
try {
    Push-Location $temp
    try {
        $dbs=@(Get-Dbs)
        foreach($pair in @(@('syriacplatform-commerce-sandbox','c6a0aa82-8246-44ea-9c38-30f9dee53a3c'),
                          @('syriacplatform-commerce-live-proof','2083ca21-04db-4217-829c-f32769724817'),
                          @('syriacplatform-commerce-network-fixture','7db63f0e-98dc-4bdb-8182-13f99dc377ac'))){
            $match=@($dbs|Where-Object {$_.name -ceq $pair[0] -and (Get-DbId $_) -ieq $pair[1]})
            if($match.Count -ne 1){throw 'Wrong Cloudflare account. STOP.'}
        }
        if(@($dbs|Where-Object {$_.name -ceq $dbName}).Count -ne 0 -or (Test-Path -LiteralPath (Join-Path $state 'd1.json'))){
            throw 'Network fixture DB already exists or was partially created. Do not reset; report current state.'
        }
        # Read only the original isolated ledger, never its source IDs or secrets.
        $sqlOld="SELECT (SELECT count(*) FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db='7db63f0e-98dc-4bdb-8182-13f99dc377ac' AND runtime_subject='105590479189381455548') AS identity_ok, (SELECT count(*) FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1 AND ack_attempted=0) AS pin_ok, (SELECT count(*) FROM occasion_commerce_v1_sources) AS sources, (SELECT count(*) FROM occasion_commerce_v1_decisions) AS decisions, (SELECT count(*) FROM occasion_commerce_v1_challenges) AS challenges, (SELECT count(*) FROM occasion_commerce_v1_download_challenges) AS downloads;"
        $oldResult=& $npx --yes wrangler@4 d1 execute syriacplatform-commerce-network-fixture --remote --json --command $sqlOld
        if($LASTEXITCODE -ne 0){throw 'Original ledger read-only check failed.'}
        # Do not wrap ConvertFrom-Json directly in @(): WinPS 5.1 emits a nested array.
        $decodedOld=($oldResult -join [Environment]::NewLine) | ConvertFrom-Json
        $oldRows=@(foreach($row in $decodedOld){
            if($null -eq $row -or $row -is [array] -or -not $row.PSObject.Properties['success'] -or -not $row.PSObject.Properties['results']){throw 'Original ledger response refused.'}
            $row
        })
        if($oldRows.Count -ne 1 -or $oldRows[0].success -ne $true -or @($oldRows[0].results).Count -ne 1){throw 'Original ledger response refused.'}
        $oldRow=$oldRows[0].results[0]
        if($oldRow.identity_ok -ne 1 -or $oldRow.pin_ok -ne 1 -or $oldRow.sources -ne 0 -or $oldRow.decisions -ne 0 -or
            $oldRow.challenges -ne 0 -or $oldRow.downloads -ne 0){throw 'Original ledger has commerce activity or invalid identity; no new resources.'}
        Write-Host 'ORIGINAL LEDGER EMPTY / ACKNOWLEDGEMENT UNUSED / READ ONLY'
        Write-Host 'EXISTING TEST ACCOUNT VERIFIED / NEW DEDICATED D1 ONLY'
        Write-Host 'Create the isolated D1 and Worker; upload the verified synthetic paid ZIP to the sandbox bucket. Cloud usage may incur charges.'
        if((Read-Host 'Type DEPLOY CORRECTED NETWORK to continue') -cne 'DEPLOY CORRECTED NETWORK'){throw 'Cancelled.'}
        & $npx --yes wrangler@4 d1 create $dbName --location weur
        if($LASTEXITCODE -ne 0){throw 'D1 creation failed; do not retry blindly.'}
        $matches=@((Get-Dbs)|Where-Object {$_.name -ceq $dbName})
        if($matches.Count -ne 1){throw 'Missing dedicated new D1.'}
        $dbId=Get-DbId $matches[0]
        if($dbId -cnotmatch '^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$'){throw 'Invalid D1 ID.'}
        $utf8=New-Object Text.UTF8Encoding($false)
        [IO.File]::WriteAllText((Join-Path $state 'd1.json'),(@{databaseId=$dbId;catalogSha256=$cfg.catalogSha256;accountId=$cfg.accountId}|ConvertTo-Json),$utf8)
        # Create the sentinel before deploying the bridge. No IF NOT EXISTS,
        # reset, deletion, or fallback against a previously used database.
        $sql=& $node (Join-Path $PSScriptRoot 'play-commerce-proof/network-library/initialize-d1-sql.mjs') $dbId
        if($LASTEXITCODE -ne 0){throw 'D1 identity SQL preparation failed.'}
        $sqlPath=Join-Path $temp 'initialize.sql'
        [IO.File]::WriteAllText($sqlPath,($sql -join [Environment]::NewLine),$utf8)
        & $npx --yes wrangler@4 d1 execute $dbName --remote --file=$sqlPath --yes
        if($LASTEXITCODE -ne 0){throw 'D1 identity initialization failed; no Worker deployed.'}
        # Stage only reviewed Worker source (imports retain repo paths).
        foreach($path in @('services/occasion-commerce/commerce-sql.mjs','tools/play-commerce-proof/network-library/d1-wire.mjs',
            'tools/play-commerce-proof/network-library/d1-worker.mjs','tools/play-commerce-proof/runtime-d1-fixture/wire.mjs',
            'tools/play-commerce-proof/runtime-d1-fixture/google-identity.mjs')){
            $dest=Join-Path $temp $path
            $null=New-Item -ItemType Directory -Path (Split-Path -Parent $dest) -Force
            Copy-Item -LiteralPath (Join-Path $root $path) -Destination $dest
        }
        $wrangler=@{name=$worker;main='tools/play-commerce-proof/network-library/d1-worker.mjs';compatibility_date='2026-12-22'
            workers_dev=$true;preview_urls=$false;observability=@{enabled=$false}
            vars=@{RUNTIME_SUBJECT=$subject;TARGET_DB=$dbId;NETWORK_FIXTURE_GENERATION='2'}
            d1_databases=@(@{binding='NETWORK_DB';database_name=$dbName;database_id=$dbId})} | ConvertTo-Json -Depth 8
        [IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'),$wrangler,$utf8)
        & $npx --yes wrangler@4 r2 object put "syriacplatform-sandbox/$($cfg.paidObject)" "--file=$(Join-Path $public $cfg.paidObject)" --remote --content-type='application/zip'
        if($LASTEXITCODE -ne 0){throw 'Synthetic archive upload failed.'}
        $output=& $npx --yes wrangler@4 deploy --config wrangler.json
        $code=$LASTEXITCODE
        Write-Host ($output -join [Environment]::NewLine)
        if($code -ne 0 -or ($output -join [Environment]::NewLine) -cnotmatch 'https://syriac-commerce-network-ledger-v2\.poles-gajuo\.workers\.dev(?=\s|$)'){
            throw 'Worker deployment uncertain; do not redeploy blindly.'
        }
        $http=''
        for($i=0;$i -lt 6;$i++){
            $http=& $curl -sS --max-time 15 -o NUL -w '%{http_code}' -X POST $endpoint -H 'Content-Type: application/json' -d '{}'
            if($LASTEXITCODE -eq 0 -and $http -eq '401'){break}
            Start-Sleep -Seconds 3
        }
        if($http -ne '401'){throw "Anonymous Worker HTTP $http, expected 401."}
        Write-Host 'CORRECTED NETWORK LEDGER DEPLOYED / ANONYMOUS HTTP 401 / SYNTHETIC ARCHIVE UPLOADED'
        Write-Host "D1_DATABASE_ID=$dbId"
        Write-Host 'NO PLAY WRITE / NO REAL ENTITLEMENT'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp -Recurse -Force}
}
