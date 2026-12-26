// Only fresh R2 credentials arrive on stdin. Keep all secret material in
// memory/subprocess pipes; never print a provider response or credential.
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {createPrivateKey,createPublicKey} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {pathToFileURL} from 'node:url';
import {inspectRetainedNetworkR2} from './server.mjs';

const PROJECT='syriacplatform-commerce-test',SECRET='syriac-network-library-fixture-v1';
const requireTest=v=>{if(!v)throw Error('REFUSED');};
const spki=pem=>createPublicKey(createPrivateKey(pem)).export({format:'der',type:'spki'}).toString('hex');

// Testable pure transformation: the source secret's two trust keys must
// match the prepared source state. Do not replace or regenerate either.
export function replaceOnlyR2(original,{accessKeyId,secretAccessKey},expectedSpki,expectedSource){
  requireTest(original&&Object.keys(original).sort().join(',')==='decisionPem,r2AccessKeyId,r2SecretAccessKey,sourceKey');
  requireTest(spki(original.decisionPem)===expectedSpki&&original.sourceKey===expectedSource&&
    /^[a-f0-9]{64}$/.test(expectedSource)&&/^[a-f0-9]{32}$/.test(accessKeyId)&&/^[a-f0-9]{64}$/.test(secretAccessKey));
  requireTest(accessKeyId!==original.r2AccessKeyId);
  return {...original,r2AccessKeyId:accessKeyId,r2SecretAccessKey:secretAccessKey};
}

if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  let stage='INPUT';
  try{
    const dir=process.argv[2],input=readFileSync(0,'utf8');
    requireTest(input.length<=100);
    const values=input.trim().split('\n');requireTest(values.length===2);
    const [accessKeyId,secretAccessKey]=values;
    const cloud=(args,input)=>execFileSync('gcloud',args,{input,encoding:'utf8',maxBuffer:32768,
      stdio:['pipe','pipe','pipe'],timeout:60000});
    stage='ORIGINAL_SECRET_IDENTITY';
    const old=JSON.parse(cloud(['secrets','versions','access','1','--secret='+SECRET,'--project='+PROJECT]));
    const candidate=replaceOnlyR2(old,{accessKeyId,secretAccessKey},
      readFileSync(join(dir,'decision-spki.hex'),'utf8').trim(),readFileSync(join(dir,'source-key.hex'),'utf8').trim());
    const asset=join(dir,'public','app-assets','commerce-network');
    const assets={config:readFileSync(join(asset,'config.json')),catalog:readFileSync(join(asset,'catalog.json')),
      signature:readFileSync(join(asset,'catalog-signature.hex'),'utf8')};
    stage='R2_PREFLIGHT';
    const result=await inspectRetainedNetworkR2({assets,secret:candidate});
    console.error(result);
    requireTest(result==='R2_HTTP_200_DIGEST_VERIFIED');
    stage='ADD_SECRET_VERSION';
    const added=JSON.parse(cloud(['secrets','versions','add',SECRET,'--project='+PROJECT,'--data-file=-','--format=json'],
      JSON.stringify(candidate)));
    const match=/^projects\/(?:686953482788|syriacplatform-commerce-test)\/secrets\/syriac-network-library-fixture-v1\/versions\/([1-9][0-9]*)$/.exec(added?.name??'');
    requireTest(match&&match[1]!=='1');
    const v=match[1];
    stage='VERIFY_NEW_VERSION';
    const retained=JSON.parse(cloud(['secrets','versions','access',v,'--secret='+SECRET,'--project='+PROJECT]));
    requireTest(Object.keys(retained).length===4&&Object.keys(candidate).every(k=>candidate[k]===retained[k]));
    console.log(v);
  }catch{
    console.error('R2 REPAIR STOPPED AT '+stage+' / NO DEPLOY');
    if(stage==='ADD_SECRET_VERSION'||stage==='VERIFY_NEW_VERSION')console.error('Check the dedicated secret version list; do not blindly rerun.');
    process.exitCode=1;
  }
}
