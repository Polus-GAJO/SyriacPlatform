// First production library gateway, metadata only. The gateway is built
// from the exact signed catalog envelope, not a secret-bearing R2 runtime.
// No listener startup/deployment here; the approved caller owns ingress.
import {createServer} from 'node:http';
import {readFirstEnvelope} from './publication-envelope.mjs';
import {publication} from './staged-wire.mjs';
import {CATALOG_HISTORY_PATH,CATALOG_HISTORY_TYPE,createProductionCatalogDelivery} from '../../services/occasion-commerce/production-catalog-delivery.mjs';

export function createLibraryCatalogHost({catalogPublicationApproved=false,envelopeBytes}={}){
  if(catalogPublicationApproved!==true)throw Error('Catalog publication not approved.');
  if(!Buffer.isBuffer(envelopeBytes)||envelopeBytes.length<1||envelopeBytes.length>4*1024*1024+1024)
    throw Error('Catalog envelope refused.');
  // Independent verification at the receiving gateway; no caller-supplied
  // publisher key, digest, catalog sequence or transport destination.
  const {envelope}=readFirstEnvelope(Buffer.from(envelopeBytes),publication.payloadSha,publication.envelopeSha);
  const serve=createProductionCatalogDelivery({publicationApproved:true,minimumCurrentSequence:1,envelopes:[envelope]});
  const answer=(res,status,headers={},body=Buffer.alloc(0))=>{
    res.writeHead(status,{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Content-Length':String(body.length),
      'Connection':'close',...headers});
    res.end(body);
  };
  const server=createServer({maxHeaderSize:8192,headersTimeout:10000,requestTimeout:15000},(req,res)=>{
    // A single exact GET path. No archive URLs, checkout, grants, installation
    // admission, credentials, search/query or fallback serving.
    if(req.url!==CATALOG_HISTORY_PATH)return answer(res,404);
    if(req.method!=='GET')return answer(res,405,{Allow:'GET'});
    if(req.headers['transfer-encoding']!==undefined||
      (req.headers['content-length']!==undefined&&req.headers['content-length']!=='0')||
      req.headers['content-encoding']!==undefined||req.headers.range!==undefined)
      return answer(res,400);
    if(req.headers.accept!==CATALOG_HISTORY_TYPE)return answer(res,406);
    const result=serve('GET',CATALOG_HISTORY_PATH);
    return answer(res,result.status,result.headers,result.body);
  });
  // Do not accept a request body after an automatic 100 Continue response.
  server.on('checkContinue',(_req,res)=>answer(res,400));
  server.on('checkExpectation',(_req,res)=>answer(res,417));
  server.maxRequestsPerSocket=1;
  return server;
}
