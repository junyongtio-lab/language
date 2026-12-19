"""Run the Java gateway against the Python server over loopback HTTPS with fake Google responses.

From the repository root run ./gradlew testDebugUnitTest then python tools/https/check.py.
Alternatively pass the path to an org.json JAR as the first argument.
Requires Python 3.11+, JDK 17 tools and OpenSSL 1.1.1+ on PATH.
"""

import argparse
import base64
import os
from pathlib import Path
import re
import secrets
import ssl
import subprocess
import sys
import tempfile
import threading

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
APP = ROOT / "app" / "src" / "main"
sys.path.insert(0, str(ROOT / "backend"))
from server import Gateway, make_server


class FakeProvider:
    def __init__(self):
        self.calls = 0

    def translate(self, text, source, target):
        self.calls += 1
        if text == "Provider failure":
            raise ValueError("Simulated provider failure")
        return {
            ("你好", "zh-CN", "en"): "Hello",
            ("Hi", "en", "zh-CN"): "您好",
            ("多謝", "yue", "ms"): "Terima kasih",
            ("Terima kasih", "ms", "yue"): "多謝",
        }[text, source, target]

    def speak(self, text, locale):
        self.calls += 1
        if (text, locale) != ("多謝", "yue-HK"):
            raise ValueError("Unexpected speech request")
        return base64.b64encode(b"ID3-test").decode()


def cached_jar():
    gradle = Path(os.getenv("GRADLE_USER_HOME", Path.home() / ".gradle"))
    cache = gradle / "caches/modules-2/files-2.1/org.json/json"
    build = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    version = re.search(r"org\.json:json:(\d+)", build)
    if version:
        return next(cache.glob(f"{version[1]}/*/json-{version[1]}.jar"), None)


def check(tmp, jar):
    java_src = APP / "java/com/linguavoice/ai"
    subprocess.run([
        "javac", "-encoding", "UTF-8", "-cp", jar, "-d", tmp,
        java_src / "Gateway.java", java_src / "Language.java", java_src / "VoiceLocale.java",
        HERE / "GatewayCheck.java",
    ], check=True)
    cert, key, store = tmp / "server.crt", tmp / "server.key", tmp / "trust.p12"
    env = dict(os.environ, TEST_GATEWAY_TOKEN=secrets.token_urlsafe(32),
               TEST_STORE_PASS=secrets.token_urlsafe(18))
    subprocess.run([
        "openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
        "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost,IP:127.0.0.1",
        "-days", "1", "-keyout", key, "-out", cert,
    ], check=True, stderr=subprocess.PIPE)
    subprocess.run([
        "keytool", "-importcert", "-alias", "loopback", "-keystore", store, "-file", cert,
        "-storepass:env", "TEST_STORE_PASS", "-noprompt",
    ], check=True, env=env)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    provider = FakeProvider()
    gateway = Gateway(env["TEST_GATEWAY_TOKEN"], provider, per_minute=6)
    with make_server(gateway, port=0) as server:
        server.socket = context.wrap_socket(server.socket, server_side=True)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        command = [
            "java", "-cp", f"{tmp}{os.pathsep}{jar}", "com.linguavoice.ai.GatewayCheck",
            f"https://127.0.0.1:{server.server_port}", APP / "assets/languages.json",
        ]
        try:
            subprocess.run(command, check=True, env=env)
            subprocess.run([*command, store], check=True, env=env)
            if provider.calls != 6:
                raise AssertionError(f"Expected 6 provider calls, got {provider.calls}")
            print("PASS exactly six permitted provider calls")
        finally:
            server.shutdown()
            thread.join()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", nargs="?", type=Path, help="Path to org.json JAR")
    jar = parser.parse_args().jar or cached_jar()
    if not jar or not jar.is_file():
        parser.error("Run ./gradlew testDebugUnitTest or pass the org.json JAR path")
    with tempfile.TemporaryDirectory() as directory:
        check(Path(directory), jar)
