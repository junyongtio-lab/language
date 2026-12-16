"""LinguaVoice's private tester gateway. Run behind managed HTTPS."""

import argparse
import base64
import hmac
import json
import os
import re
import threading
import time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import HTTPRedirectHandler, Request, build_opener

CATALOG = Path(__file__).with_name("languages.json")
LANGUAGES = json.loads(CATALOG.read_text(encoding="utf-8"))
CODES = {row["code"] for row in LANGUAGES}
VOICES = {row["cloudVoice"] for row in LANGUAGES if row["cloudVoice"]}
MAX_BODY = 24_000
MAX_RESPONSE = 5_000_000
TRANSLATE = "https://translation.googleapis.com/language/translate/v2"
SPEECH = "https://texttospeech.googleapis.com/v1"


class ClientError(Exception):
    """Only public, transcript-free messages belong here."""

    def __init__(self, status, message):
        super().__init__(message)
        self.status = status
        self.message = message


class RejectRedirects(HTTPRedirectHandler):
    # ADC authorization headers must never follow a redirect.
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class GoogleProvider:
    def __init__(self, project):
        import google.auth
        from google.auth.transport.requests import Request as AuthRequest

        self.credentials, _ = google.auth.default(
            scopes=["https://www.googleapis.com/auth/cloud-platform"]
        )
        self.auth_request = AuthRequest()
        self.project = project
        self.lock = threading.Lock()
        self.opener = build_opener(RejectRedirects())

    def call(self, url, payload=None):
        headers = {
            "Content-Type": "application/json; charset=utf-8",
            "x-goog-user-project": self.project,
        }
        data = None if payload is None else json.dumps(payload, ensure_ascii=False).encode()
        method = "GET" if data is None else "POST"
        with self.lock:
            self.credentials.before_request(self.auth_request, method, url, headers)
        request = Request(url, data=data, headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=20) as response:
                data = response.read(MAX_RESPONSE + 1)
        except HTTPError as error:
            error.close()
            if error.code == 429:
                raise ClientError(429, "Cloud quota exceeded") from None
            if error.code == 400:
                raise ClientError(400, "Provider rejected text, language or voice") from None
            raise ClientError(502, "Translation or voice provider unavailable") from None
        if len(data) > MAX_RESPONSE:
            raise ValueError("Oversized provider response")
        return json.loads(data)

    def translate(self, text, source, target):
        result = self.call(TRANSLATE, {
            "q": [text], "source": source, "target": target, "format": "text", "model": "nmt"
        })
        return result["data"]["translations"][0]["translatedText"]

    def speak(self, text, locale):
        result = self.call(SPEECH + "/text:synthesize", {
            "input": {"text": text},
            "voice": {"languageCode": locale},
            "audioConfig": {"audioEncoding": "MP3"},
        })
        return result["audioContent"]

    def missing_languages(self):
        """List catalog codes absent from Google's live discovery responses."""
        translation = self.call(TRANSLATE + "/languages?model=nmt")
        voices = self.call(SPEECH + "/voices")
        supported = {row["language"] for row in translation["data"]["languages"]}
        spoken = {tag for voice in voices["voices"] for tag in voice["languageCodes"]}
        return {
            "translation_codes_to_review": sorted(CODES - supported),
            "voice_locales_to_review": sorted(VOICES - spoken),
        }


class DemoProvider:
    """For local tests only."""

    def translate(self, text, source, target):
        raise ClientError(503, "Cloud provider not configured")

    def speak(self, text, locale):
        raise ClientError(503, "Cloud provider not configured")


class Gateway:
    def __init__(self, token, provider, per_minute=20, per_day=200):
        if not re.fullmatch(r"[!-~]{24,}", token):
            raise ValueError("Use a random ASCII token (24+ characters)")
        if not 1 <= per_minute <= 120 or not 1 <= per_day <= 10_000:
            raise ValueError("Invalid quota")
        self.token = ("Bearer " + token).encode()
        self.provider = provider
        self.per_minute = per_minute
        self.per_day = per_day
        self.calls = deque()
        self.lock = threading.Lock()

    def authorized(self, header):
        return hmac.compare_digest(header.encode("utf-8"), self.token)

    def quota(self):
        with self.lock:
            now = time.monotonic()
            while self.calls and self.calls[0] <= now - 86400:
                self.calls.popleft()
            if len(self.calls) >= self.per_day or (
                len(self.calls) >= self.per_minute and self.calls[-self.per_minute] > now - 60
            ):
                raise ClientError(429, "Tester quota exceeded")
            self.calls.append(now)

    def process(self, path, body):
        if not isinstance(body, dict):
            raise ClientError(400, "JSON object required")
        text = body.get("text")
        if (not isinstance(text, str) or not text.strip() or len(text) > 2000
                or re.search(r"[\ud800-\udfff]", text) or len(text.encode()) > 4800):
            raise ClientError(400, "Use 1–2000 characters and at most 4800 UTF-8 bytes")
        if path == "/v1/translate":
            source, target = body.get("source"), body.get("target")
            if (not isinstance(source, str) or not isinstance(target, str)
                    or source not in CODES or target not in CODES):
                raise ClientError(400, "Unsupported language code")
            if source == target:
                return {"translation": text}
            self.quota()
            translated = self.provider.translate(text, source, target)
            if (not isinstance(translated, str) or not translated.strip()
                    or re.search(r"[\ud800-\udfff]", translated)):
                raise ClientError(502, "Invalid provider translation")
            return {"translation": translated}
        if path == "/v1/speak":
            locale = body.get("locale")
            if not isinstance(locale, str) or locale not in VOICES:
                raise ClientError(400, "Unsupported voice locale")
            self.quota()
            audio = self.provider.speak(text, locale)
            if not isinstance(audio, str) or not audio or len(audio) > MAX_RESPONSE - 100:
                raise ClientError(502, "Invalid provider audio")
            try:
                base64.b64decode(audio, validate=True)
            except ValueError:
                raise ClientError(502, "Invalid provider audio") from None
            return {"audio": audio, "format": "mp3"}
        raise ClientError(404, "Not found")


def make_server(gateway, host="127.0.0.1", port=8080):
    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            super().setup()
            self.connection.settimeout(15)

        def log_message(self, *args):
            pass  # Suppress request details including paths and headers.

        def respond(self, code, data):
            raw = json.dumps(data, ensure_ascii=False).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def do_GET(self):
            if self.path == "/health":
                self.respond(200, {"status": "ok"})
            else:
                self.respond(404, {"error": "Not found"})

        def read_request(self):
            auth = self.headers.get_all("Authorization", [])
            if len(auth) != 1 or not gateway.authorized(auth[0]):
                raise ClientError(401, "Unauthorized")
            if self.path not in ("/v1/translate", "/v1/speak"):
                raise ClientError(404, "Not found")
            if self.headers.get_content_type() != "application/json":
                raise ClientError(415, "JSON required")
            lengths = self.headers.get_all("Content-Length", [])
            if ("Transfer-Encoding" in self.headers or len(lengths) != 1
                    or not re.fullmatch("[0-9]{1,10}", lengths[0])):
                raise ClientError(400, "One Content-Length required")
            size = int(lengths[0])
            if not 0 < size <= MAX_BODY:
                raise ClientError(413, "Invalid request size")
            try:
                raw = self.rfile.read(size)
                if len(raw) != size:
                    raise ValueError("Incomplete body")
                return json.loads(raw.decode("utf-8"))
            except (ValueError, RecursionError, TimeoutError):
                raise ClientError(400, "Malformed request") from None

        def do_POST(self):
            try:
                response = gateway.process(self.path, self.read_request())
                status = 200
            except ClientError as error:
                status, response = error.status, {"error": error.message}
            except Exception:
                # Provider errors may contain transcripts, project IDs or credentials.
                status, response = 502, {"error": "Translation or voice provider unavailable"}
            try:
                self.respond(status, response)
            except ConnectionError:
                pass  # The client cancelled the turn.

    return ThreadingHTTPServer((host, port), Handler)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check-languages", action="store_true",
                        help="Compare the catalog to both Google APIs and exit")
    args = parser.parse_args()
    project = os.getenv("GOOGLE_CLOUD_PROJECT")
    if not project:
        raise SystemExit("GOOGLE_CLOUD_PROJECT is required")
    if not args.check_languages and not os.getenv("TESTER_TOKEN"):
        raise SystemExit("TESTER_TOKEN is required")
    try:
        provider = GoogleProvider(project)
        if args.check_languages:
            print(json.dumps(provider.missing_languages(), indent=2))
            return
    except Exception:
        raise SystemExit("Check Google ADC, project, API access and network settings") from None
    gateway = Gateway(
        os.environ["TESTER_TOKEN"], provider,
        int(os.getenv("REQUESTS_PER_MINUTE", "20")),
        int(os.getenv("REQUESTS_PER_DAY", "200")),
    )
    make_server(gateway, os.getenv("HOST", "127.0.0.1"), int(os.getenv("PORT", "8080"))).serve_forever()


if __name__ == "__main__":
    main()
