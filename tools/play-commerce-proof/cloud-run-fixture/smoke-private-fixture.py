"""Private service health check. Access token is from stdin, never printed."""
import json
import re
import sys
import urllib.request

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None

try:
    url = sys.argv[1]
    token = sys.stdin.read(16384).strip()
    if not re.fullmatch(r"https://[a-z0-9-]+\.run\.app", url):
        raise ValueError()
    if not re.fullmatch(r"[A-Za-z0-9_\-\.]{1,16383}", token):
        raise ValueError()
    opener = urllib.request.build_opener(NoRedirect())
    req = urllib.request.Request(url + "/ready", headers={"Authorization": "Bearer " + token})
    with opener.open(req, timeout=35) as res:
        value = json.loads(res.read(8192))
        if res.status != 200 or value != {
            "status": "KEYLESS_SCOPED_RUNTIME_READY",
            "grantsRealEntitlement": False,
            "permitsAcknowledgement": False,
            "permitsOccasionDownload": False,
        }:
            raise ValueError()
    print("AUTHENTICATED KEYLESS SCOPED RUNTIME OK")
except Exception:
    print("STOP: authenticated readiness unavailable; no purchase attempted.", file=sys.stderr)
    sys.exit(2)
