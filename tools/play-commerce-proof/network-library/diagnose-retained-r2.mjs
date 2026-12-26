// Read only original secret via stdin. The only emitted value is an allowlisted
// status. Do not print provider exceptions, credentials, URLs or object data.
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {inspectRetainedNetworkR2} from './server.mjs';
try {
  const dir=process.argv[2];
  const assets={config:readFileSync(join(dir,'config.json')),catalog:readFileSync(join(dir,'catalog.json')),
    signature:readFileSync(join(dir,'catalog-signature.hex'),'utf8')};
  const raw=readFileSync(0,'utf8');
  if(raw.length>16384)throw Error('invalid input');
  const result=await inspectRetainedNetworkR2({assets,secret:JSON.parse(raw)});
  console.log(result);
  if(result!=='R2_HTTP_200_DIGEST_VERIFIED')process.exitCode=1;
}catch{
  console.log('R2_DIAGNOSTIC_INPUT_REFUSED');
  process.exitCode=1;
}
