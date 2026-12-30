// Exact first-free SQL adapter, no provisioning or private credentials.
import {production as p} from './deployment-identity.mjs';
import {PRODUCTION_INSTALLATION_SQL as I} from '../../services/occasion-commerce/production-installation-admission.mjs';
import {FREE_DOWNLOAD_SQL as F} from '../../services/occasion-commerce/free-download.mjs';

const permitted=new Set([I.expireChallenges,I.issue,I.consume,I.expireAdmissions,I.upsert,I.read,F.expire,F.issue,F.consume]);
// Only these nine statements, no schema, paid, ledger mode or authority
// operations. This host-side fence supplements (not replaces) the remote
// authenticated primary gate. Handles from other clients cannot be batched.
export function restrictFreeLibraryDatabase(db){
  if(db?.databaseId!==p.databaseId||typeof db.prepare!=='function'||typeof db.batch!=='function')
    throw Error('Free library primary refused.');
  const handles=new WeakMap();
  return Object.freeze({databaseId:p.databaseId,prepare(sql){
    if(!permitted.has(sql))throw Error('Free library SQL refused.');
    return Object.freeze({bind(...args){
      const handle=Object.freeze({});
      handles.set(handle,db.prepare(sql).bind(...args));return handle;
    }});
  },async batch(batch){
    if(!Array.isArray(batch)||batch.length<1||batch.length>3||batch.some(h=>!handles.has(h)))
      throw Error('Free library batch refused.');
    return db.batch(batch.map(h=>handles.get(h)));
  }});
}
