// Server-side reviewed store map + currently accepted authenticated catalog.
// The caller MUST supply server-owned catalog/history, never a client's JSON.
// No key configuration, store product creation or public endpoint here.
import {channels,exact,identifier,positiveLong,canonicalScope,checkoutCorrelation} from './scope.mjs';

const bindingKeys=['occasionId','packageId','entitlementId','productId','purchaseOptionId'];
const packagePattern=/^[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+$/;
const isPreview=id=>/^org\.syriacplatform\.(?:preview|sandbox)\./i.test(id);
function unique(entries,key) {
  const values=entries.map(key).filter(v=>v!==null&&v!==undefined);
  if(new Set(values).size!==values.length) throw Error('Conflicting catalog identity');
}
export function createGooglePlayOccasionResolver({channel,storeAppId,acceptedCatalog,retainedBindings}) {
  if(!channels.includes(channel)||!identifier(storeAppId)||!packagePattern.test(storeAppId)||
    (channel==='PRODUCTION'&&storeAppId==='org.syriacplatform.commerce.fixture')||
    acceptedCatalog?.schemaVersion!==1||acceptedCatalog.channel!==channel||
    !Array.isArray(acceptedCatalog.entries)||acceptedCatalog.entries.length>2048||
    !Array.isArray(retainedBindings)||retainedBindings.length>10000) throw Error('Invalid trusted commerce configuration');
  positiveLong(acceptedCatalog.catalogSequence);
  // The permanent reviewed registry includes withdrawn/omitted paid identities.
  // Future publication must persist this history, not regenerate it from the latest catalog.
  const bindings=retainedBindings.map(b=>{
    if(!exact(b,bindingKeys)||![b.packageId,b.entitlementId,b.productId,b.purchaseOptionId].every(identifier)||
      (channel==='PRODUCTION'&&isPreview(b.packageId)))throw Error('Invalid approved store binding');
    return Object.freeze({...b,occasionId:positiveLong(b.occasionId)});
  });
  for(const name of ['occasionId','packageId','entitlementId','productId']) unique(bindings,b=>b[name]);
  const entries=acceptedCatalog.entries.map(e=>{
    if(!identifier(e?.revision?.packageId)||!identifier(e.entitlementId)||
      !['FREE','PAID'].includes(e.accessType)||!['AVAILABLE','WITHDRAWN'].includes(e.availability)||
      (e.androidProductId!=null&&!identifier(e.androidProductId))||
      (channel==='PRODUCTION'&&isPreview(e.revision.packageId)))throw Error('Invalid accepted catalog mapping');
    return Object.freeze({occasionId:positiveLong(e.revision.occasionId),packageId:e.revision.packageId,
      entitlementId:e.entitlementId,productId:e.androidProductId??null,accessType:e.accessType,availability:e.availability});
  });
  for(const name of ['occasionId','packageId','entitlementId','productId']) unique(entries,e=>e[name]);
  const approved=new Map(bindings.map(b=>[b.occasionId,b]));
  const current=new Map(entries.map(e=>[e.occasionId,e]));
  for(const e of entries) {
    for(const b of bindings) {
      if(!['occasionId','packageId','entitlementId','productId'].some(k=>b[k]===e[k])) continue;
      if(e.accessType!=='PAID'||!['occasionId','packageId','entitlementId','productId'].every(k=>b[k]===e[k]))
        throw Error('Approved purchase identity cannot be remapped');
    }
  }
  return Object.freeze({
    resolve(request) {
      if(!exact(request,['occasionId','installationKeyFingerprint','operation'])||
        !['CLAIM','RECHECK'].includes(request.operation)) throw Error('Invalid purchase selection');
      const id=positiveLong(request.occasionId), b=approved.get(id);
      if(!b) return null; // Free or not separately approved for this store.
      const e=current.get(id);
      if(request.operation==='CLAIM'&&e?.availability!=='AVAILABLE')return null;
      const scope=canonicalScope({channel,store:'GOOGLE_PLAY',storeAppId,productId:b.productId,
        kind:'NON_CONSUMABLE',packageId:b.packageId,occasionId:b.occasionId,entitlementId:b.entitlementId,
        installationKeyFingerprint:request.installationKeyFingerprint},channel);
      return Object.freeze({scope,purchaseOptionId:b.purchaseOptionId,correlation:checkoutCorrelation(scope)});
    }
  });
}
