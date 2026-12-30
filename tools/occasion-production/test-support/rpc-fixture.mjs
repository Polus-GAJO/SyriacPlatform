// Local-only synthetic identity and SQLite-backed D1 simulation.
import {generateKeyPairSync,sign} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {production as p,identityCreate} from '../deployment-identity.mjs';
import {rpcPhase,rpcUrl} from '../rpc-contract.mjs';
import {createProductionRpcWorker,gateTable,gateSchema,nonceSchema,nonceIndex,rpcAudience} from '../rpc-worker.mjs';
import {createProductionRpcClient} from '../rpc-client.mjs';
import {createFirstFreeLibraryWorker} from '../first-free-library-worker.mjs';

export function rpcFixture(t,{enabled=true,time=Date.now(),firstFreeOnly=false}={}){
  const sql=new DatabaseSync(':memory:');
  t.after(()=>sql.close());sql.exec('PRAGMA foreign_keys=ON');sql.exec(identityCreate);
  sql.exec(gateSchema);sql.exec(nonceSchema);sql.exec(nonceIndex);
  sql.prepare('INSERT INTO '+gateTable+' VALUES(1,?,?,?,?,?)').run(p.databaseId,p.runtimeSubject,p.authoritySha256,rpcPhase,enabled?1:0);
  const keys=generateKeyPairSync('rsa',{modulusLength:2048});
  const jwk={...keys.publicKey.export({format:'jwk'}),kid:'local-rpc-test',alg:'RS256',use:'sig'};
  const b64=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
  const jwt=(aud,claims={})=>{
    const data=b64({alg:'RS256',kid:jwk.kid,typ:'JWT'})+'.'+b64({iss:'https://accounts.google.com',
      aud,sub:p.runtimeSubject,azp:p.runtimeSubject,iat:Math.floor(time/1000),exp:Math.floor(time/1000)+3600,...claims});
    return data+'.'+sign('RSA-SHA256',Buffer.from(data),keys.privateKey).toString('base64url');
  };
  let batches=0;
  const storage={withSession(mode){
    if(mode!=='first-primary')throw Error('Not primary');
    return {prepare:s=>({bind:(...args)=>()=>{
      const stmt=sql.prepare(s);
      return stmt.columns().length?{success:true,results:stmt.all(...args),meta:{changes:0}}:
        {success:true,results:[],meta:{changes:Number(stmt.run(...args).changes)}};
    }}),async batch(ops){batches++;sql.exec('BEGIN IMMEDIATE');try{
      const rows=ops.map(fn=>fn());sql.exec('COMMIT');return rows;
    }catch(e){sql.exec('ROLLBACK');throw e;}}};
  }};
  const env={TARGET_DB:p.databaseId,RUNTIME_SUBJECT:p.runtimeSubject,AUTHORITY_SHA256:p.authoritySha256,PRODUCTION_PHASE:rpcPhase,PRODUCTION_DB:storage};
  const worker=(firstFreeOnly?createFirstFreeLibraryWorker:createProductionRpcWorker)({now:()=>time,fetchImpl:async url=>{
    if(url!=='https://www.googleapis.com/oauth2/v3/certs')throw Error('Unexpected verifier endpoint');
    return Response.json({keys:[jwk]});
  }});
  const request=async(raw,{token,claims,headers={},url=rpcUrl}={})=>worker.fetch(new Request(url,{method:'POST',
    headers:{'Content-Type':'application/json',Authorization:'Bearer '+(token??jwt(await rpcAudience(raw),claims)),...headers},body:raw}),env);
  const transport=async(url,options)=>{
    if(url.endsWith('/email'))return new Response(p.runtimeEmail,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/identity?audience='))return new Response(jwt(new URL(url).searchParams.get('audience')),{headers:{'Metadata-Flavor':'Google'}});
    if(url!==rpcUrl)throw Error('Unexpected client endpoint');
    return worker.fetch(new Request(url,options),env);
  };
  const client=createProductionRpcClient({fetchImpl:transport,now:()=>time});
  return {sql,env,client,request,jwt,transport,time,batches:()=>batches};
}
