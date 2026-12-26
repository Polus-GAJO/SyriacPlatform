#!/usr/bin/env bash
# Local public asset repair only. Original files, private keys, and cloud state stay intact.
set -euo pipefail
umask 077
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
DIR="$HOME/.syriac-network-library-v1"
HOST=syriac-commerce-network-library-686953482788.europe-west1.run.app
OLD=6a000a49e525af09bda36437a0c0408528f2d85dc9873b24c286d4b1bd749791
NEW=6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc
OUT="$DIR/corrected-public-v2"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 0 && -d "$DIR/public/app-assets/commerce-network" && -f "$DIR/decision-spki.hex" && -f "$DIR/decision.pem" && -f "$DIR/source-key.hex" && -f "$DIR/r2-account-id" ]] || die 'Original fixture required.'
ACCOUNT="$(cat "$DIR/r2-account-id")"
[[ "$ACCOUNT" =~ ^[a-f0-9]{32}$ ]] || die 'Invalid original account ID.'
# Check exact original catalog, public configuration and retained authority key.
node --input-type=module - "$DIR" "$HOST" "$ACCOUNT" "$OLD" <<'JS'
import {readFileSync as read} from 'node:fs';
import {createHash,createPublicKey,verify} from 'node:crypto';
const [dir,host,account,old]=process.argv.slice(2), root=dir+'/public/app-assets/commerce-network/';
const cfg=JSON.parse(read(root+'config.json')),cat=read(root+'catalog.json'),sig=read(root+'catalog-signature.hex','utf8');
const spki=createPublicKey(read(dir+'/decision.pem')).export({type:'spki',format:'der'}).toString('hex');
if(cfg.authorityHost!==host||cfg.r2Host!==account+'.r2.cloudflarestorage.com'||cfg.bucket!=='syriacplatform-sandbox'||
   cfg.catalogSha256!==old||createHash('sha256').update(cat).digest('hex')!==old||cfg.decisionKeyId!=='network-library-authority-v1'||
   cfg.decisionSpki!==spki||read(dir+'/decision-spki.hex','utf8').trim()!==spki||!(/^[a-f0-9]{64}$/).test(read(dir+'/source-key.hex','utf8').trim())||
   !verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+cfg.publisherKeyId+'\n'),cat]),
      createPublicKey({key:Buffer.from(cfg.publisherSpki,'hex'),type:'spki',format:'der'}),Buffer.from(sig,'hex')))throw Error('Original fixture refused');
JS
verify_new(){
  local public="$1"
  node "$HERE/verify-public.mjs" "$public" | node -e '
    const fs=require("node:fs"),v=JSON.parse(fs.readFileSync(0,"utf8")),dir=process.argv[1];
    if(v.catalogSha256!==process.argv[2]||v.accountId!==process.argv[3]||
       v.decisionSpki!==fs.readFileSync(dir+"/decision-spki.hex","utf8").trim())process.exit(1);' "$DIR" "$NEW" "$ACCOUNT"
}
if [[ -e "$OUT" ]]; then
  [[ -d "$OUT/public" && -f "$OUT/public-fixture.zip" ]] || die 'Incomplete corrected assets; do not overwrite.'
  verify_new "$OUT/public"
  echo "CORRECTED PUBLIC ASSETS ALREADY PREPARED: $OUT/public-fixture.zip"
  exit 0
fi
STAGE="$(mktemp -d "$DIR/.corrected-public.XXXXXXXX")"
trap 'rm -rf -- "$STAGE"' EXIT
node "$HERE/../prepare-network-library-fixture.mjs" "$STAGE/public" "$HOST" "$ACCOUNT" network-library-authority-v1 "$DIR/decision-spki.hex"
verify_new "$STAGE/public"
(cd "$STAGE/public" && zip -q -r "$STAGE/public-fixture.zip" app-assets occasion-990012-*.zip)
[[ ! -e "$OUT" ]] || die 'Corrected directory already exists.'
mv -T -- "$STAGE" "$OUT"
trap - EXIT
echo "CORRECTED PUBLIC ASSETS READY: $OUT/public-fixture.zip"
echo "CATALOG SHA256: $NEW"
echo 'ORIGINAL ASSETS AND ALL PRIVATE KEYS RETAINED / NO CLOUD WRITE'
echo 'STOP: wait for reviewed test-only trust migration before uploading or building.'
