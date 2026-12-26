// Public SQL for one fresh, independently inspected D1. No execution here.
import {IDENTITY_SQL,identityInsert,RUNTIME_SUBJECT} from './d1-wire.mjs';
if(process.argv.length!==3)throw Error('Supply the verified new D1 ID');
console.log([...IDENTITY_SQL,identityInsert(process.argv[2],RUNTIME_SUBJECT)].join(';\n')+';');
