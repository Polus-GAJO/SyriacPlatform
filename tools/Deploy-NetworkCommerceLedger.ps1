#Requires -Version 5.1
# New independent D1 + restricted Worker + one content-addressed synthetic R2
# ZIP. Existing databases, workers, and ordinary app content remain untouched.
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$state=Join-Path $env:LOCALAPPDATA 'SyriacPlatform\NetworkCommerceFixture-v1'
$public=Join-Path $state 'public'
$node=(Get-Command node.exe -ErrorAction Stop).Source
$npx=(Get-Command npx.cmd -ErrorAction Stop).Source
$curl=(Get-Command curl.exe -ErrorAction Stop).Source
$v=& $node (Join-Path $PSScriptRoot 'play-commerce-proof/network-library/verify-public.mjs') $public
if($LASTEXITCODE -ne 0){throw 'Prepare and verify the public APK assets first.'}
$cfg=($v -join '') | ConvertFrom-Json
$dbName='syriacplatform-commerce-network-fixture'
$subject='105590479189381455548'
$worker='syriac-commerce-network-ledger'
$endpoint='https://syriac-commerce-network-ledger.poles-gajuo.workers.dev/batch'
$oldAccount=$env:CLOUDFLARE_ACCOUNT_ID
$env:CLOUDFLARE_ACCOUNT_ID=$cfg.accountId
$temp=Join-Path ([IO.Path]::GetTempPath()) ('syriac-network-ledger-'+[Guid]::NewGuid().ToString('N'))
$null=New-Item -ItemType Directory -Path $temp
function Get-Dbs {
    $r=& $npx --yes wrangler@4 d1 list --json
    if($LASTEXITCODE -ne 0){throw 'D1 list failed.'}
    # Windows PowerShell 5.1 can emit the decoded JSON array as a single
    # pipeline object. Explicitly enumerate its entries before the caller
    # collects them with @(...); never match a whole array as one database.
    $decoded=($r -join [Environment]::NewLine) | ConvertFrom-Json
    foreach($db in $decoded){
        if($null -eq $db -or $db -is [array] -or -not $db.PSObject.Properties['name'] -or $db.name -isnot [string]){
            throw 'Unexpected D1 list entry. STOP.'
        }
        $db
    }
}
function Get-DbId($db){
    if($null -eq $db -or $db -is [array]){throw 'Expected one D1 database record. STOP.'}
    $id=$null
    if($db.PSObject.Properties['uuid']){$id=$db.uuid}
    elseif($db.PSObject.Properties['id']){$id=$db.id}
    if($id -isnot [string] -or $id -inotmatch '^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}
try {
    Push-Location $temp
    try {
        $dbs=@(Get-Dbs)
        foreach($pair in @(@('syriacplatform-commerce-sandbox','c6a0aa82-8246-44ea-9c38-30f9dee53a3c'),
                          @('syriacplatform-commerce-live-proof','2083ca21-04db-4217-829c-f32769724817'))){
            $match=@($dbs|Where-Object {$_.name -ceq $pair[0] -and (Get-DbId $_) -ieq $pair[1]})
            if($match.Count -ne 1){throw 'Wrong Cloudflare account. STOP.'}
        }
        if(@($dbs|Where-Object {$_.name -ceq $dbName}).Count -ne 0 -or (Test-Path -LiteralPath (Join-Path $state 'd1.json'))){
            throw 'Network fixture DB already exists or was partially created. Do not reset; report current state.'
        }
        Write-Host 'EXISTING TEST ACCOUNT VERIFIED / NEW DEDICATED D1 ONLY'
        Write-Host 'Create the isolated D1 and Worker; upload the verified synthetic paid ZIP to the sandbox bucket. Cloud usage may incur charges.'
        if((Read-Host 'Type DEPLOY NETWORK LEDGER to continue') -cne 'DEPLOY NETWORK LEDGER'){throw 'Cancelled.'}
        & $npx --yes wrangler@4 d1 create $dbName --location weur
        if($LASTEXITCODE -ne 0){throw 'D1 creation failed; do not retry blindly.'}
        $newDbMatches=@((Get-Dbs)|Where-Object {$_.name -ceq $dbName})
        if($newDbMatches.Count -ne 1){throw 'Missing dedicated new D1.'}
        $dbId=Get-DbId $newDbMatches[0]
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
            vars=@{RUNTIME_SUBJECT=$subject;TARGET_DB=$dbId}
            d1_databases=@(@{binding='NETWORK_DB';database_name=$dbName;database_id=$dbId})} | ConvertTo-Json -Depth 8
        [IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'),$wrangler,$utf8)
        & $npx --yes wrangler@4 r2 object put "syriacplatform-sandbox/$($cfg.paidObject)" "--file=$(Join-Path $public $cfg.paidObject)" --remote --content-type='application/zip'
        if($LASTEXITCODE -ne 0){throw 'Synthetic archive upload failed.'}
        $output=& $npx --yes wrangler@4 deploy --config wrangler.json
        $code=$LASTEXITCODE
        Write-Host ($output -join [Environment]::NewLine)
        if($code -ne 0 -or ($output -join [Environment]::NewLine) -cnotmatch 'https://syriac-commerce-network-ledger\.poles-gajuo\.workers\.dev(?=\s|$)'){
            throw 'Worker deployment uncertain; do not redeploy blindly.'
        }
        $http=''
        for($i=0;$i -lt 6;$i++){
            $http=& $curl -sS --max-time 15 -o NUL -w '%{http_code}' -X POST $endpoint -H 'Content-Type: application/json' -d '{}'
            if($LASTEXITCODE -eq 0 -and $http -eq '401'){break}
            Start-Sleep -Seconds 3
        }
        if($http -ne '401'){throw "Anonymous Worker HTTP $http, expected 401."}
        Write-Host 'NETWORK LEDGER DEPLOYED / ANONYMOUS HTTP 401 / SYNTHETIC ARCHIVE UPLOADED'
        Write-Host "D1_DATABASE_ID=$dbId"
        Write-Host 'NO PLAY WRITE / NO REAL ENTITLEMENT'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp -Recurse -Force}
}
){
        throw "Missing or invalid D1 database ID for $($db.name). STOP."
    }
    return $id
}
try {
    Push-Location $temp
    try {
        $dbs=@(Get-Dbs)
        foreach($pair in @(@('syriacplatform-commerce-sandbox','c6a0aa82-8246-44ea-9c38-30f9dee53a3c'),
                          @('syriacplatform-commerce-live-proof','2083ca21-04db-4217-829c-f32769724817'))){
            $match=@($dbs|Where-Object {$_.name -ceq $pair[0] -and (Get-DbId $_) -ieq $pair[1]})
            if($match.Count -ne 1){throw 'Wrong Cloudflare account. STOP.'}
        }
        if(@($dbs|Where-Object {$_.name -ceq $dbName}).Count -ne 0 -or (Test-Path -LiteralPath (Join-Path $state 'd1.json'))){
            throw 'Network fixture DB already exists or was partially created. Do not reset; report current state.'
        }
        Write-Host 'EXISTING TEST ACCOUNT VERIFIED / NEW DEDICATED D1 ONLY'
        Write-Host 'Create the isolated D1 and Worker; upload the verified synthetic paid ZIP to the sandbox bucket. Cloud usage may incur charges.'
        if((Read-Host 'Type DEPLOY NETWORK LEDGER to continue') -cne 'DEPLOY NETWORK LEDGER'){throw 'Cancelled.'}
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
            vars=@{RUNTIME_SUBJECT=$subject;TARGET_DB=$dbId}
            d1_databases=@(@{binding='NETWORK_DB';database_name=$dbName;database_id=$dbId})} | ConvertTo-Json -Depth 8
        [IO.File]::WriteAllText((Join-Path $temp 'wrangler.json'),$wrangler,$utf8)
        & $npx --yes wrangler@4 r2 object put "syriacplatform-sandbox/$($cfg.paidObject)" "--file=$(Join-Path $public $cfg.paidObject)" --remote --content-type='application/zip'
        if($LASTEXITCODE -ne 0){throw 'Synthetic archive upload failed.'}
        $output=& $npx --yes wrangler@4 deploy --config wrangler.json
        $code=$LASTEXITCODE
        Write-Host ($output -join [Environment]::NewLine)
        if($code -ne 0 -or ($output -join [Environment]::NewLine) -cnotmatch 'https://syriac-commerce-network-ledger\.poles-gajuo\.workers\.dev(?=\s|$)'){
            throw 'Worker deployment uncertain; do not redeploy blindly.'
        }
        $http=''
        for($i=0;$i -lt 6;$i++){
            $http=& $curl -sS --max-time 15 -o NUL -w '%{http_code}' -X POST $endpoint -H 'Content-Type: application/json' -d '{}'
            if($LASTEXITCODE -eq 0 -and $http -eq '401'){break}
            Start-Sleep -Seconds 3
        }
        if($http -ne '401'){throw "Anonymous Worker HTTP $http, expected 401."}
        Write-Host 'NETWORK LEDGER DEPLOYED / ANONYMOUS HTTP 401 / SYNTHETIC ARCHIVE UPLOADED'
        Write-Host "D1_DATABASE_ID=$dbId"
        Write-Host 'NO PLAY WRITE / NO REAL ENTITLEMENT'
    } finally {Pop-Location}
} finally {
    $env:CLOUDFLARE_ACCOUNT_ID=$oldAccount
    if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp -Recurse -Force}
}
