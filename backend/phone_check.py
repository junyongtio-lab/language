"""Cloud Run checks for the private Android trial. Only live=True calls paid APIs."""

import base64
import json
import re
from http.client import HTTPException
from urllib.error import HTTPError
from urllib.request import Request, build_opener

if __package__:
    from .server import LANGUAGES, MAX_RESPONSE, RejectRedirects
else:
    from server import LANGUAGES, MAX_RESPONSE, RejectRedirects


# The first four app choices each map to a distinct voice. Use original sentences
# so the same inputs on the phone won't be answered by its local phrasebook.
TURNS = (
    ("zh-CN", "en", "明天早上九点我们在吉隆坡车站见面。"),
    ("en", "zh-CN", "The blue train arrives at eleven tomorrow."),
    ("yue", "ms", "聽日朝早九點喺吉隆坡車站等我。"),
    ("ms", "yue", "Esok pagi kita berjumpa di stesen pada pukul sembilan."),
)
VOICES = {row["code"]: row["cloudVoice"] for row in LANGUAGES[:4]}
LABEL = r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"


def _has_audio(reply):
    if reply.get("format") != "mp3" or not isinstance(reply.get("audio"), str):
        return False
    data = base64.b64decode(reply["audio"], validate=True)
    # Sanity check only. Pronunciation and playback still need a listener.
    return len(data) >= 256 and (data.startswith(b"ID3") or
                                 (data[0] == 0xff and data[1] & 0xe0 == 0xe0))


def verify(url: str, token: str, live: bool = False) -> bool:
    """Check the origin returned by gcloud. Never print credentials or provider data."""
    if not re.fullmatch(rf"https://{LABEL}(?:\.{LABEL})*\.run\.app/?", url):
        print("FAIL  Expected a Cloud Run HTTPS service origin.")
        return False
    if not re.fullmatch(r"[!-~]{24,512}", token):
        print("FAIL  Tester token is missing or malformed.")
        return False

    opener = build_opener(RejectRedirects())

    def check(label, path, body, valid, *, auth=True, expected=200):
        headers = {"Content-Type": "application/json"}
        if auth:
            headers["Authorization"] = "Bearer " + token
        request = Request(url.rstrip("/") + path,
                          data=json.dumps(body).encode() if body is not None else None,
                          headers=headers)
        try:
            try:
                response = opener.open(request, timeout=45)
            except HTTPError as error:
                response = error
            with response:
                if response.getcode() != expected:
                    print(f"FAIL  {label} (HTTP {response.getcode()}, expected {expected})")
                    return False
                raw = response.read(MAX_RESPONSE + 1)
            if len(raw) > MAX_RESPONSE:
                raise ValueError()
            data = json.loads(raw)
            if not isinstance(data, dict) or not valid(data):
                raise ValueError()
        except (OSError, HTTPException):
            print(f"FAIL  {label} (connection, TLS or timeout)")
            return False
        except (ValueError, RecursionError):
            print(f"FAIL  {label} (unexpected response)")
            return False
        print(f"PASS  {label}")
        return True

    echo = {"source": "en", "target": "en", "text": "Connection check"}
    if not check("Service health", "/health", None,
                 lambda data: data.get("status") == "ok", auth=False):
        return False
    if not check("Reject missing token", "/v1/translate", echo,
                 lambda data: data.get("error") == "Unauthorized", auth=False, expected=401):
        return False
    if not check("Tester access", "/v1/translate", echo,
                 lambda data: data.get("translation") == echo["text"]):
        return False
    if not live:
        return True

    passed = True
    for source, target, text in TURNS:
        passed &= check(f"Translation {source} → {target}", "/v1/translate",
                        {"source": source, "target": target, "text": text},
                        lambda data: isinstance(data.get("translation"), str)
                        and data["translation"].strip() not in ("", text))
        locale = VOICES[source]
        passed &= check(f"Speech {locale}", "/v1/speak",
                        {"locale": locale, "text": text}, _has_audio)
    return passed
