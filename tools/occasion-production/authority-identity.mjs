// Secret generation is pipe-only. Public inspection never returns private data.
import {createHash,createPublicKey,generateKeyPairSync,randomBytes} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {assertProductionReceiptAuthority} from '../../services/occasion-commerce/production-paid-policy.mjs';
const keyId='occasion-production-entitlement-v1';
export function generateAuthority(){
  const {privateKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  return {kind:'OCCASION_PRODUCTION_AUTHORITY_V1',keyId,
    privateKey:privateKey.export({type:'pkcs8',format:'pem'}),sourceKeyHex:randomBytes(32).toString('hex')};
}
export function publicAuthority(value){
  if(value?.kind!=='OCCASION_PRODUCTION_AUTHORITY_V1'||value.keyId!==keyId||
    typeof value.sourceKeyHex!=='string'||!(/^[a-f0-9]{64}$/.test(value.sourceKeyHex))||
    /^0+$/.test(value.sourceKeyHex)||typeof value.privateKey!=='string'||
    Object.keys(value).sort().join(',')!=='keyId,kind,privateKey,sourceKeyHex')throw Error('Authority secret refused.');
  const authority=assertProductionReceiptAuthority({keyId:value.keyId,privateKey:value.privateKey});
  const spki=createPublicKey(authority.privateKey).export({type:'spki',format:'der'});
  return {keyId,spkiHex:spki.toString('hex'),spkiSha256:createHash('sha256').update(spki).digest('hex')};
}
if(process.argv[1]&&fileURLToPath(import.meta.url)===resolve(process.argv[1])){
  try{
    if(process.argv[2]==='generate'&&!process.stdout.isTTY){
      process.stdout.write(JSON.stringify(generateAuthority()));
    }else if(process.argv[2]==='public'){
      const result=publicAuthority(JSON.parse(readFileSync(0,'utf8')));
      console.log('PRODUCTION_AUTHORITY_SPKI_HEX='+result.spkiHex);
      console.log('PRODUCTION_AUTHORITY_SPKI_SHA256='+result.spkiSha256);
    }else throw Error('Invalid authority operation.');
  }catch{console.error('STOP: authority identity operation refused.');process.exitCode=1;}
}
