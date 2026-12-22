// Diagnostic-only wire format shared by Cloud Shell exporter and loopback
// Worker. No app identity, actual license, acknowledgement or download.
export const audience='syriacplatform-commerce-live-proof';
export const pkg='org.syriacplatform.commerce.fixture';
export const sku='fixture_occasion_370';
export const option='fixture-buy';
export const hex64=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
export const uuid=v=>typeof v==='string'&&/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/.test(v);
export const unhex=v=>Uint8Array.from(v.match(/../g),n=>parseInt(n,16));
export const hex=v=>Array.from(new Uint8Array(v),n=>n.toString(16).padStart(2,'0')).join('');
export const validSpki=v=>typeof v==='string'&&/^3059301306072a8648ce3d020106082a8648ce3d03010703420004[a-f0-9]{128}$/.test(v);
const fields=['version','audience','databaseId','nonce','issuer','packageName','productId','optionId','source','order','observedAt','state','testOnly'];
export function evidenceBytes(e){
  if(!e||typeof e!=='object'||Array.isArray(e)||Object.keys(e).length!==fields.length||
    !fields.every(k=>Object.hasOwn(e,k))||e.version!==1||e.audience!==audience||
    !uuid(e.databaseId)||!hex64(e.nonce)||!hex64(e.issuer)||e.packageName!==pkg||
    e.productId!==sku||e.optionId!==option||!hex64(e.source)||!hex64(e.order)||
    !Number.isSafeInteger(e.observedAt)||e.observedAt<=0||
    !['ACKNOWLEDGED_TEST','CANCELLED_TEST'].includes(e.state)||e.testOnly!==true)
    throw new Error('invalid fixture evidence');
  return new TextEncoder().encode(['SyriacPlatform/Commerce/OperatorD1Evidence/v1',
    ...fields.map(k=>String(e[k]))].join('\n'));
}
export const parseChallenge=s=>{
  if(typeof s!=='string')throw new Error('invalid challenge');
  const parts=s.split(':');
  if(parts.length!==2||!uuid(parts[0])||!hex64(parts[1]))throw new Error('invalid challenge');
  return {databaseId:parts[0],nonce:parts[1]};
};
