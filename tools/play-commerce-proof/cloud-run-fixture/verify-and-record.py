"""One operator-authenticated fixture read; no tokens in argv, logs, or output."""
import getpass
import json
import os
import re
import sys
import urllib.error
import urllib.request
import warnings

# Load shared URL restriction and redirect guard without executing its main.
from importlib import util
from pathlib import Path

spec = util.spec_from_file_location("smoke", Path(__file__).with_name("smoke-private-fixture.py"))
smoke = util.module_from_spec(spec)
spec.loader.exec_module(smoke)

STATUSES = {
    'RUNTIME_TEST_EVIDENCE_RECORDED', 'NO_AUTHORITATIVE_READ',
    'NO_ELIGIBLE_TEST_OBSERVATION', 'RUNTIME_IDENTITY_UNAVAILABLE',
    'D1_NOT_CONFIRMED', 'BRIDGE_NOT_CONFIGURED', 'INDETERMINATE', 'REJECTED_REQUEST',
}
CLASSIFICATIONS = {
    'PENDING', 'CANCELLED', 'API_OBSERVED_PURCHASED_UNACKNOWLEDGED',
    'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED', 'REJECTED_NOT_TEST_CARD',
    'REJECTED_LINE_ITEMS', 'REJECTED_FIXTURE_SCOPE', 'REJECTED_COMPLETION_EVIDENCE',
    'INDETERMINATE_PURCHASE_STATE', 'INDETERMINATE_ACKNOWLEDGEMENT',
    'INDETERMINATE_RESPONSE', 'INDETERMINATE_TRANSPORT', 'REJECTED_INPUT',
}
RIGHTS = ('grantsRealEntitlement', 'permitsAcknowledgement', 'permitsOccasionDownload')


def main():
    try:
        url, project_number = sys.argv[1:]
        token = sys.stdin.read(16384).strip()
        if not smoke.valid_fixture_url(url, project_number) or project_number != '686953482788':
            raise ValueError()
        if not re.fullmatch(r"[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+", token):
            raise ValueError()
        # No terminal -> no fallback to an echoing stdin. The piped stdin
        # is reserved for the Cloud Run identity token.
        fd = os.open('/dev/tty', os.O_RDWR | os.O_NOCTTY)
        os.close(fd)
        warnings.simplefilter('error', getpass.GetPassWarning)
        purchase = getpass.getpass('Paste EXISTING acknowledged test order purchase token (hidden): ')
        if not re.fullmatch(r"[\x21-\x7e]{1,4096}", purchase) or purchase in ('.', '..') or purchase.startswith('GPA.'):
            raise ValueError()
        req = urllib.request.Request(url + '/verify-and-record',
            data=json.dumps({'purchaseToken': purchase}, separators=(',', ':')).encode('utf-8'),
            headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'},
            method='POST')
        del token, purchase
        opener = urllib.request.build_opener(smoke.NoRedirect())
        try:
            res = opener.open(req, timeout=110)
        except urllib.error.HTTPError as exc:
            if exc.code not in (400, 409, 503):
                print(f'STOP: Cloud Run HTTP {exc.code}; report only this status.', file=sys.stderr)
                return 2
            res = exc
        with res:
            http = res.status
            raw = res.read(8193)
        if len(raw) > 8192:
            raise ValueError()
        value = json.loads(raw)
        if value['status'] not in STATUSES or any(value.get(k) is not False for k in RIGHTS):
            raise ValueError()
        clean = {'status': value['status'], 'cloudRunHttpStatus': http}
        if value.get('classification') in CLASSIFICATIONS:
            clean['classification'] = value['classification']
        if type(value.get('playHttpStatus')) is int and 100 <= value['playHttpStatus'] <= 599:
            clean['playHttpStatus'] = value['playHttpStatus']
        if value.get('observedState') in ('NONE', 'ACKNOWLEDGED_TEST', 'CANCELLED_TEST'):
            clean['observedState'] = value['observedState']
        if type(value.get('evidenceCount')) is int and value['evidenceCount'] >= 0:
            clean['evidenceCount'] = value['evidenceCount']
        clean.update({k: False for k in RIGHTS})
        print(json.dumps(clean, indent=2))
        return 0 if http == 200 and clean['status'] == 'RUNTIME_TEST_EVIDENCE_RECORDED' else 2
    except (Exception, KeyboardInterrupt):
        print('STOP: bridge result not confirmed. No credentials or provider response printed; inspect before retrying.', file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
