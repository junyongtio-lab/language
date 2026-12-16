"""Gateway and Google wire-format checks, independent of ADC and billing."""

import io
import json
import secrets
import threading
import unittest
from http.client import HTTPConnection
from unittest.mock import Mock, patch
from urllib.error import HTTPError

from server import (
    CODES, MAX_BODY, MAX_RESPONSE, SPEECH, TRANSLATE, VOICES, ClientError, Gateway,
    GoogleProvider, RejectRedirects, make_server,
)


class GoogleProviderTests(unittest.TestCase):
    def setUp(self):
        # Exercise real request construction without acquiring any credentials.
        provider = GoogleProvider.__new__(GoogleProvider)
        provider.auth_request = Mock()
        provider.credentials = Mock()
        provider.project = "test-project"
        provider.lock = threading.Lock()
        provider.opener = Mock()
        self.provider = provider

    def reply(self, payload):
        self.provider.opener.open.return_value = io.BytesIO(json.dumps(payload).encode())

    def posted(self, url):
        self.provider.credentials.before_request.assert_called_once_with(
            self.provider.auth_request, "POST", url,
            {"Content-Type": "application/json; charset=utf-8", "x-goog-user-project": "test-project"},
        )
        request = self.provider.opener.open.call_args.args[0]
        self.assertEqual(request.full_url, url)
        self.assertEqual(request.method, "POST")
        return json.loads(request.data)

    def test_cantonese_to_malay(self):
        self.reply({"data": {"translations": [{"translatedText": "Terima kasih"}]}})
        self.assertEqual(self.provider.translate("多謝", "yue", "ms"), "Terima kasih")
        self.assertEqual(self.posted(TRANSLATE), {
            "q": ["多謝"], "source": "yue", "target": "ms", "format": "text", "model": "nmt"
        })

    def test_speech_is_plain_text_mp3(self):
        self.reply({"audioContent": "YWJj"})
        self.assertEqual(self.provider.speak("<speak>你好</speak>", "cmn-CN"), "YWJj")
        self.assertEqual(self.posted(SPEECH + "/text:synthesize"), {
            "input": {"text": "<speak>你好</speak>"},
            "voice": {"languageCode": "cmn-CN"},
            "audioConfig": {"audioEncoding": "MP3"},
        })

    def test_catalog_discovery_reports_unmatched_codes(self):
        with patch.object(self.provider, "call", side_effect=[
            {"data": {"languages": [{"language": "ms"}]}},
            {"voices": [{"languageCodes": ["en-US", "ms-MY"]}]},
        ]):
            report = self.provider.missing_languages()
        self.assertEqual(report["translation_codes_to_review"], sorted(CODES - {"ms"}))
        self.assertEqual(report["voice_locales_to_review"], sorted(VOICES - {"en-US", "ms-MY"}))

    def test_redirect_refused(self):
        handler = RejectRedirects()
        self.assertIsNone(handler.redirect_request(
            Mock(), None, 302, "Found", {}, "https://example.org/"
        ))

    def test_provider_error_sanitized(self):
        for status, expected in [(400, 400), (403, 502), (429, 429), (500, 502)]:
            with self.subTest(status=status):
                self.provider.opener.open.side_effect = HTTPError(
                    TRANSLATE, status, "private diagnostic", {}, io.BytesIO()
                )
                with self.assertRaises(ClientError) as raised:
                    self.provider.translate("private transcript", "en", "ms")
                self.assertEqual(raised.exception.status, expected)
                self.assertNotIn("private", raised.exception.message)

    def test_oversize_provider_response(self):
        self.provider.opener.open.return_value = io.BytesIO(b"x" * (MAX_RESPONSE + 1))
        with self.assertRaisesRegex(ValueError, "Oversized"):
            self.provider.translate("Hi", "en", "ms")


class GatewayBoundaryTests(unittest.TestCase):
    def test_reject_short_or_multiline_tester_tokens(self):
        for value in ("", "x" * 23, "x" * 32 + "\n", "lots of spaces " * 2):
            with self.assertRaises(ValueError):
                Gateway(value, Mock())

    def test_sliding_quota(self):
        gateway = Gateway(secrets.token_urlsafe(32), Mock(), per_minute=1, per_day=2)
        with patch("server.time.monotonic", side_effect=[0, 59.99, 60, 86_399, 86_400]):
            gateway.quota()
            with self.assertRaises(ClientError):
                gateway.quota()
            gateway.quota()
            with self.assertRaises(ClientError):
                gateway.quota()
            gateway.quota()

    def test_invalid_quota(self):
        for minute, day in ((0, 10), (121, 200), (1, 0), (1, 10001)):
            with self.assertRaises(ValueError):
                Gateway(secrets.token_urlsafe(32), Mock(), minute, day)


class GatewayHttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.token = secrets.token_urlsafe(32)
        cls.provider = Mock()
        cls.server = make_server(Gateway(cls.token, cls.provider), port=0)
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join()

    def setUp(self):
        self.provider.reset_mock()
        self.provider.translate.side_effect = None
        self.provider.translate.return_value = "Hello"
        self.provider.speak.return_value = "YWJj"

    def send(self, body, expected, path="/v1/translate", content_type="application/json",
             extra=None):
        if not isinstance(body, bytes):
            body = json.dumps(body).encode()
        connection = HTTPConnection(*self.server.server_address, timeout=5)
        try:
            connection.putrequest("POST", path)
            connection.putheader("Authorization", "Bearer " + self.token)
            connection.putheader("Content-Type", content_type)
            connection.putheader("Content-Length", str(len(body)))
            if extra:
                connection.putheader(*extra)
            connection.endheaders(body)
            response = connection.getresponse()
            self.assertEqual(response.status, expected)
            self.assertEqual(response.headers.get("Cache-Control"), "no-store")
            return json.load(response)
        finally:
            connection.close()

    def test_voice_round_trip(self):
        reply = self.send({"text": "早晨", "locale": "yue-HK"}, 200, "/v1/speak")
        self.assertEqual(reply, {"audio": "YWJj", "format": "mp3"})
        self.provider.speak.assert_called_once_with("早晨", "yue-HK")

    def test_malformed_or_incorrect_type(self):
        for raw in (b"{", b"[", b"\xff", [], {"text": "\ud800"}, {"text": "   "}):
            self.send(raw, 400)
        self.send({}, 415, content_type="text/plain")
        self.send({}, 404, path="/unknown")
        self.provider.translate.assert_not_called()

    def test_ambiguous_headers(self):
        self.send({}, 401, extra=("Authorization", "Bearer " + self.token))
        self.send({}, 400, extra=("Content-Length", "2"))
        self.send({}, 400, extra=("Transfer-Encoding", "chunked"))

    def test_request_size_limit(self):
        self.send(b"", 413)
        self.send(b"x" * (MAX_BODY + 1), 413)

    def test_text_byte_boundaries(self):
        self.send({"text": "你" * 1600, "source": "zh-CN", "target": "en"}, 200)
        self.send({"text": "你" * 1601, "source": "zh-CN", "target": "en"}, 400)
        self.provider.translate.assert_called_once()

    def test_private_provider_errors_never_returned(self):
        self.provider.translate.side_effect = ValueError("private transcript " + self.token)
        response = self.send({"text": "private transcript", "source": "en", "target": "ms"}, 502)
        self.assertNotIn("private", response["error"])
        self.assertNotIn(self.token, response["error"])

    def test_invalid_provider_audio(self):
        self.provider.speak.return_value = "invalid base64"
        self.send({"text": "Hello", "locale": "en-US"}, 502, "/v1/speak")

    def test_empty_translation(self):
        self.provider.translate.return_value = " "
        self.send({"text": "Hello", "source": "en", "target": "ms"}, 502)
