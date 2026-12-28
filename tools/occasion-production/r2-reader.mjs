// Streaming GET adapter for the private, content-addressed production R2 bucket.
// Does not upload, issue public URLs or confer any download entitlement.
import {production as p} from './deployment-identity.mjs';
import {validateRuntimeConfig,signedArchiveGet} from './runtime-config.mjs';
import {exact} from './held-wire.mjs';

export function createProductionR2Reader(config,{fetchImpl=globalThis.fetch,now=()=>new Date()}={}){
  const {accessKeyId,secretAccessKey}=validateRuntimeConfig(config).r2;
  return async request=>{
    if(!exact(request,['accountId','bucket','objectKey','expectedBytes','signal'])||
      request.accountId!==p.accountId||request.bucket!==p.bucket||
      !Number.isSafeInteger(request.expectedBytes)||request.expectedBytes<22||request.expectedBytes>2147483648||
      !(request.signal instanceof AbortSignal))throw Error('Production archive read request refused');
    const {objectKey,expectedBytes,signal}=request;
    signal.throwIfAborted();
    const signed=signedArchiveGet(accessKeyId,secretAccessKey,objectKey,now());
    const response=await fetchImpl(signed.url,{method:'GET',headers:signed.headers,redirect:'error',
      signal:AbortSignal.any([signal,AbortSignal.timeout(300000)])});
    try{
      const encoding=response.headers.get('content-encoding');
      if(response.status!==200||response.headers.get('content-length')!==String(expectedBytes)||
        response.headers.has('content-range')||(encoding!==null&&encoding!=='identity')||
        typeof response.body?.[Symbol.asyncIterator]!=='function')throw Error('Production archive response refused');
      return Object.freeze({objectKey,declaredBytes:expectedBytes,body:response.body});
    }catch(e){try{await response.body?.cancel();}catch{}throw e;}
  };
}
