// A separate, verification-only ingress. Never mount the private commerce
// host's configuration or secrets. No access to D1, R2, billing or entitlement.
import {createServer} from 'node:http';
import {createHash,randomBytes,timingSafeEqual} from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {createInternalAppIntegrityCheck} from './internal-app-integrity-check.mjs';

export const SERVICE='syriac-occasion-integrity-internal';
export const PROJECT='879756913301';
export const ACCOUNT='syriac-occasion-play-read@syriacplatform-commerce-prod.iam.gserviceaccount.com';
export const ORIGIN='https://'+SERVICE+'-'+PROJECT+'.europe-west1.run.app';
const METADATA='http://metadata.google.internal/computeMetadata/v1/';
const SCOPE='https://www.googleapis.com/auth/playintegrity';
const MAX_BODY=34000, LEASE=12*60*60_000;
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const digest=v=>createHash('sha256').update(v,'ascii').digest('hex');
const safeTime=v=>Number.isSafeInteger(v)&&v>0;
const denied=()=>Response.json({status:'INTERNAL_CHECK_REFUSED'},{status:403});
const response=(status,body)=>Response.json(body,{status});
const bearer=req=>req.headers.get('authorization')?.match(/^Bearer ([a-f0-9]{64})$/)?.[1];
async function bounded(res,limit) {
  const r=res.body?.getReader();if(!r)throw Error('Missing response');
  const parts=[];let size=0;
  try {
    for(;;){const {done,value}=await r.read();if(done)break;
      size+=value.byteLength;if(size>limit)throw Error('Response limit');parts.push(Buffer.from(value));}
    return new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(parts));
  }finally{try{await r.cancel();}catch{}r.releaseLock();}
}
/** The attached dedicated Cloud Run identity can request the Play Integrity
 * scope from the metadata server directly. No human impersonation, JSON key,
 * self-impersonation or broad OAuth fallback. */
export async function scopedRuntimeAccessToken(fetchImpl=globalThis.fetch) {
  async function get(path,limit) {
    const r=await fetchImpl(METADATA+path,{headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
    if(r.status!==200||r.headers.get('Metadata-Flavor')!=='Google'){
      try{await r.body?.cancel();}catch{}
      throw Error(Number.isInteger(r.status)&&r.status>=400&&r.status<=599?'Provider HTTP '+r.status:'Metadata refused');
    }
    return bounded(r,limit);
  }
  if((await get('project/numeric-project-id',64)).trim()!==PROJECT||
    (await get('instance/service-accounts/default/email',256)).trim()!==ACCOUNT)throw Error('Runtime identity refused');
  const raw=JSON.parse(await get('instance/service-accounts/default/token?scopes='+encodeURIComponent(SCOPE),8192));
  if(typeof raw.access_token!=='string'||!/^[!-~]{20,4096}$/.test(raw.access_token)||
    raw.token_type!=='Bearer'||!Number.isInteger(raw.expires_in)||raw.expires_in<30||
    raw.expires_in>3600)throw Error('Scoped token refused');
  return raw.access_token;
}
/** Operator digest authorizes explicit issuance, not use of the Play API.
 * Each running process creates a fresh random tester capability at issuance.
 * A restart/replica therefore cannot recognize an old capability or challenge.
 * The absolute operator lease bounds issuance; a deliberate operator issue
 * on a new instance is a new session, never a replay. No tester secret or
 * challenge survives process restart. */
export function createInternalIntegrityIngress({operatorSha256,operatorExpiresAt,
    getAccessToken=scopedRuntimeAccessToken,fetchImpl=globalThis.fetch,now=Date.now}={}) {
  if(!hex(operatorSha256)||!safeTime(now())||!safeTime(operatorExpiresAt)||
    operatorExpiresAt<=now()||operatorExpiresAt-now()>LEASE)throw Error('Operator lease refused');
  const digestBytes=Buffer.from(operatorSha256,'hex');let child=null;
  const authorized=value=>hex(value)&&timingSafeEqual(digestBytes,Buffer.from(digest(value),'hex'));
  return Object.freeze({
    async handle(request) {
      try {
        const url=new URL(request.url);
        if(!safeTime(now())||now()>=operatorExpiresAt||request.method!=='POST'||url.search||url.hash)return denied();
        if(url.pathname==='/internal-integrity/session'){
          if(child!==null||!authorized(bearer(request))||request.headers.get('content-type')!=='application/json')return denied();
          if(await bounded(request,2)!=='{}'||child!==null||now()>=operatorExpiresAt)return denied();
          const capability=randomBytes(32).toString('hex');
          const expiresAt=Math.min(now()+15*60_000,operatorExpiresAt);
          child=createInternalAppIntegrityCheck({testerCapabilitySha256:digest(capability),expiresAt,getAccessToken,fetchImpl,now});
          return response(200,{status:'SESSION_READY',capability,expiresAt});
        }
        if(!child||!['/internal-integrity/challenge','/internal-integrity/verify'].includes(url.pathname))return denied();
        return await child.handle(request);
      }catch{return denied();}
    }
  });
}
/** HTTP adapter with fixed routes, short read deadlines, bounded size and
 * concurrency. HTTPS terminates at Cloud Run. Never echo headers, request
 * bodies or exception text. */
export function createInternalIntegrityServer(ingress) {
  const server=createServer({maxHeaderSize:8192,headersTimeout:5000,requestTimeout:10000,
    connectionsCheckingInterval:1000,keepAliveTimeout:1000},async(req,res)=>{
    const send=(status,body)=>{
      if(res.destroyed||res.headersSent)return;
      res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Connection':'close'});
      res.end(body);
    };
    const refuse=()=>send(403,'{"status":"INTERNAL_CHECK_REFUSED"}');
    try {
      if(req.method!=='POST'||!['/internal-integrity/session','/internal-integrity/challenge','/internal-integrity/verify'].includes(req.url)||
        req.headers['content-type']!=='application/json'||req.headers['content-encoding']||
        typeof req.headers.authorization!=='string'||!/^Bearer [a-f0-9]{64}$/.test(req.headers.authorization)||
        !/^([1-9][0-9]{0,5})$/.test(req.headers['content-length']??'')||
        Number(req.headers['content-length'])>MAX_BODY){req.resume();return refuse();}
      const chunks=[];let size=0;
      for await(const chunk of req){
        size+=chunk.length;if(size>MAX_BODY){req.destroy();return;}chunks.push(chunk);
      }
      if(size!==Number(req.headers['content-length']))return refuse();
      const request=new Request(ORIGIN+req.url,{method:'POST',headers:{
        'Content-Type':'application/json','Authorization':req.headers.authorization
      },body:Buffer.concat(chunks)});
      const result=await ingress.handle(request);
      send(result.status,await bounded(result,8192));
    }catch{refuse();}
  });
  server.maxConnections=16;
  return server;
}
if(process.argv[1]&&pathToFileURL(process.argv[1]).href===import.meta.url){
  try {
    if(process.env.K_SERVICE!==SERVICE||process.env.PORT!=='8080')throw Error('Wrong service');
    const ingress=createInternalIntegrityIngress({operatorSha256:process.env.INTERNAL_OPERATOR_SHA256,
      operatorExpiresAt:Number(process.env.INTERNAL_OPERATOR_EXPIRES_AT)});
    createInternalIntegrityServer(ingress).listen(8080,'0.0.0.0',()=>console.log('INTERNAL VERIFICATION ONLY / NO COMMERCE'));
  }catch{console.error('INTERNAL VERIFICATION STARTUP REFUSED');process.exitCode=1;}
}
