"""Private fixture readiness; identity token is read from stdin, never printed."""
import json
import re
import sys
import urllib.error
import urllib.request


def valid_fixture_url(url, project_number):
    return bool(re.fullmatch(r"[0-9]+", project_number)) and url == (
        "https://syriac-commerce-read-fixture-" + project_number + ".europe-west1.run.app"
    )


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def main():
    try:
        url, project_number = sys.argv[1:]
        token = sys.stdin.read(16384).strip()
        if not valid_fixture_url(url, project_number):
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
        return 0
    except urllib.error.HTTPError as exc:
        print(f"STOP: authenticated readiness HTTP {exc.code}; no purchase attempted.", file=sys.stderr)
        return 2
    except Exception:
        print("STOP: authenticated readiness unavailable; no purchase attempted.", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
