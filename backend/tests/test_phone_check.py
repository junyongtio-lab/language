import base64
import io
import json
import secrets
import unittest
from contextlib import redirect_stdout
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.response import addinfourl

from phone_check import TURNS, verify
from server import RejectRedirects


class PhoneCheckTests(unittest.TestCase):
    url = "https://linguavoice-123.asia-southeast1.run.app"

    def setUp(self):
        self.token = secrets.token_urlsafe(32)
        self.calls = []
        self.replies = {}
        patcher = patch("phone_check.build_opener")
        self.factory = patcher.start()
        self.addCleanup(patcher.stop)
        self.factory.return_value.open.side_effect = self.reply

    def reply(self, request, timeout):
        self.assertGreater(timeout, 0)
        path = request.selector
        body = json.loads(request.data) if request.data else {}
        self.calls.append((path, body))
        status = 200
        if len(self.calls) < 3:
            self.assertIsNone(request.get_header("Authorization"))
        else:
            self.assertEqual(request.get_header("Authorization"), "Bearer " + self.token)
        if path == "/health":
            self.assertEqual(request.get_method(), "GET")
            data = {"status": "ok"}
        elif len(self.calls) == 2:
            status, data = 401, {"error": "Unauthorized"}
        elif path == "/v1/translate":
            data = {"translation": body["text"] if body["source"] == body["target"] else "answer"}
        else:
            self.assertEqual(path, "/v1/speak")
            data = {"format": "mp3", "audio": base64.b64encode(b"ID3" + bytes(512)).decode()}
        status, data = self.replies.get(len(self.calls), (status, data))
        response = io.BytesIO(json.dumps(data).encode())
        if status != 200:
            raise HTTPError(request.full_url, status, "ignored", {}, response)
        return addinfourl(response, {}, request.full_url, status)

    def run_check(self, *args):
        output = io.StringIO()
        with redirect_stdout(output):
            result = verify(*args)
        self.assertNotIn(self.token, output.getvalue())
        return result

    def test_free_checks_only(self):
        self.assertTrue(self.run_check("https://linguavoice-1-as.a.run.app/", self.token))
        self.assertIsInstance(self.factory.call_args.args[0], RejectRedirects)
        self.assertEqual(len(self.calls), 3)
        for path, body in self.calls[1:]:
            self.assertEqual(path, "/v1/translate")
            self.assertEqual(body["source"], body["target"])

    def test_live_checks_all_priority_codes_and_voice_locales(self):
        self.assertTrue(self.run_check(self.url, self.token, True))
        self.assertEqual(len(self.calls), 11)
        self.assertEqual([(body["source"], body["target"]) for _, body in self.calls[3::2]],
                         [("zh-CN", "en"), ("en", "zh-CN"), ("yue", "ms"), ("ms", "yue")])
        self.assertEqual([(body["locale"], body["text"]) for _, body in self.calls[4::2]],
                         list(zip(("cmn-CN", "en-US", "yue-HK", "ms-MY"),
                                  (text for _, _, text in TURNS))))

    def test_bad_addresses_and_tokens_send_nothing(self):
        for url in ("http://x.run.app", "https://run.app", "https://x.run.app.evil.com",
                    self.url + "/v1", self.url + "?x", "https://x@y.run.app"):
            self.assertFalse(self.run_check(url, self.token, True))
        self.assertFalse(self.run_check(self.url, "bad"))
        self.assertFalse(self.calls)

    def test_fail_closed_before_live_calls(self):
        for n, status, body in ((1, 302, {}), (2, 200, {}), (2, 401, {"error": self.token}),
                                (3, 401, {}), (3, 200, {"translation": "incorrect"})):
            with self.subTest(n=n, status=status):
                self.calls.clear()
                self.replies = {n: (status, body)}
                self.assertFalse(self.run_check(self.url, self.token, True))
                self.assertEqual(len(self.calls), n)

    def test_failing_language_or_audio_does_not_mask_other_results(self):
        for n, status, body in ((4, 502, {"error": self.token}), (4, 200, {"translation": " "}),
                                (5, 200, {"format": "mp3", "audio": "!!!"}),
                                (5, 200, {"format": "mp3", "audio": "YWJj"})):
            with self.subTest(n=n, status=status):
                self.calls.clear()
                self.replies = {n: (status, body)}
                self.assertFalse(self.run_check(self.url, self.token, True))
                self.assertEqual(len(self.calls), 11)

    def test_network_failures_do_not_log_sensitive_details(self):
        self.factory.return_value.open.side_effect = TimeoutError(self.token)
        self.assertFalse(self.run_check(self.url, self.token, True))
