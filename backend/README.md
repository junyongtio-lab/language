# LinguaVoice private tester gateway

For a guided setup in a dedicated Google Cloud project, follow the [Android phone trial](PHONE.md). It automates service setup and includes connection and live language checks. The manual alternative below uses separate secret settings.

The Android client sends text and language codes to an operator-controlled HTTPS origin. Google Application Default Credentials (ADC) stay on the server. The tester bearer token grants access to this gateway only. Anyone who knows it can spend the gateway's quota. Use a separate test project with conservative API quotas and billing alerts, and rotate the token after testing.

## Run the tests

Use Python 3.11 or newer in the `backend` directory. These tests use a simulated provider and local HTTP connections. They run without a Google account or external service.

```sh
python -m unittest discover -s tests -v
```

To install the live integration, create a virtual environment and install the server dependencies.

```sh
python -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python -m pip check
```

## Configure Google Cloud

1. Choose a billed Google Cloud project, enable the [Cloud Translation API](https://cloud.google.com/translate/docs/setup) and [Cloud Text-to-Speech API](https://cloud.google.com/text-to-speech/docs/authentication), and set low usage quotas. API calls may incur charges.
2. Grant only the access needed for translation, speech synthesis, and service usage on this project. For local development use user ADC. For Cloud Run attach a dedicated service account. Do not copy key files into the repository, container, APK, or app settings.
3. For a local check, set `GOOGLE_CLOUD_PROJECT` to the project ID in your shell, then run the following commands.

```sh
gcloud auth application-default login
gcloud auth application-default set-quota-project "$GOOGLE_CLOUD_PROJECT"
python server.py --check-languages
```

The check lists catalog codes missing from the live Translation Basic NMT and Text-to-Speech discovery responses. Review aliases and regional variants manually. A listed language still needs translation-pair, pronunciation and device tests. A failure to query either service should prompt checks of authentication, billing, network and API permissions.

For a local HTTPS-terminating development proxy, inject a random `TESTER_TOKEN` from a secret manager (at least 24 printable ASCII characters without spaces, ideally 32 random bytes encoded as base64url). Run `PORT=8090 python server.py`. It listens on loopback by default. Check `curl -fsS http://127.0.0.1:8090/health`. The response `{"status":"ok"}` indicates HTTP availability only. Keep the HTTP listener private and verify TLS at the proxy.

## Deploy for a limited phone trial

Use [Cloud Run source deployment](https://cloud.google.com/run/docs/deploying-source-code) with the supplied Dockerfile or an equivalent managed HTTPS platform.

- Enable Cloud Run, Cloud Build, Artifact Registry and Secret Manager, and configure deployer and build service permissions. Set `REGION`, `RUNTIME_SA` (the dedicated service account email) and `GOOGLE_CLOUD_PROJECT` in the operator's shell.
- Store the tester token as secret `linguavoice-tester` in [Secret Manager](https://cloud.google.com/run/docs/configuring/services/secrets). Give the runtime service account the Secret Accessor role on this secret only. Use the intended version number below.
- The following example permits unauthenticated Cloud Run invocation so Android can send its gateway bearer token. This exposes the service URL to the internet. Only use this option after reviewing that exposure, quotas and platform rate limits. The gateway enforces the token on both paid routes. A private Cloud Run service requires a front end that handles IAM separately and preserves the gateway authorization header.

```sh
staging=$(mktemp -d)
cp Dockerfile requirements.txt server.py languages.json "$staging/"
gcloud run deploy linguavoice-gateway \
  --source "$staging" --project "$GOOGLE_CLOUD_PROJECT" --region "$REGION" \
  --service-account "$RUNTIME_SA" --set-env-vars "GOOGLE_CLOUD_PROJECT=$GOOGLE_CLOUD_PROJECT" \
  --set-secrets TESTER_TOKEN=linguavoice-tester:1 \
  --max-instances 1 --concurrency 8 --timeout 40s --allow-unauthenticated
```

Check the HTTPS health route and verify an unauthenticated translation returns HTTP 401. In the Android connection settings enter the HTTPS service origin and the tester token distributed through a secure channel. Use non-sensitive free-form text outside the built-in phrasebook for a metered translation test. Check both conversation directions and confirm that a target without a matching device voice can receive cloud speech when a cloud locale is configured.

## API and operational limits

- `POST /v1/translate` accepts `{"source":"yue","target":"ms","text":"多謝"}` and returns a `translation` string.
- `POST /v1/speak` accepts `{"locale":"ms-MY","text":"Terima kasih"}` and returns a base64 `audio` string and `format` equal to `mp3`.
- Both routes require `Authorization: Bearer <tester token>`, UTF-8 `application/json`, and one `Content-Length`. Request bodies are limited to 24,000 bytes and text fields to 2,000 Unicode code points and 4,800 UTF-8 bytes. Send unescaped UTF-8 where practical. The gateway accepts language and voice codes in `languages.json`.
- HTTP 400 indicates malformed or unsupported input, 401 authentication, 413 body size, 415 content type, 429 tester or provider quota and 502 a provider failure. Request details and raw provider errors are excluded from application logs. Review infrastructure retention separately.
- The default limits are 20 calls per rolling minute and 200 per rolling day per process, including failed provider attempts. Adjust with `REQUESTS_PER_MINUTE` (1–120) and `REQUESTS_PER_DAY` (1–10,000). A translation followed by cloud audio consumes two calls. Counters reset on restart. Instance caps and billing alerts cannot guarantee a spending ceiling.
- Before public use replace the shared token with per-user authentication, enforce durable quotas and abuse controls across instances, deploy a production HTTP stack, and review service logs, data processing terms and privacy disclosures.
