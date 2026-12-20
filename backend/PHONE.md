# Test LinguaVoice on your Android phone

Use this walkthrough with the [0.3.0 app](https://github.com/junyongtio-lab/language/raw/main/download/LinguaVoice_AI_v0.3.0.apk). The eight-minute trial starts on the first microphone session or submitted translation. Configure the connection first. Existing deployments need no changes. Keep all Google credentials on Google Cloud.

## 1. Check the project

Sign into Google with the account that owns your dedicated, billing-enabled test project. Find its **Project ID** in the [project selector](https://console.cloud.google.com/cloud-resource-manager). On a managed project an administrator may need to grant access for service enablement, service account creation, IAM policies, Secret Manager, source builds and Cloud Run deployment.

Set a low [billing budget alert](https://console.cloud.google.com/billing/budgets) and review [API quotas](https://console.cloud.google.com/iam-admin/quotas). Alerts do not stop spending. Deployment, storage, requests and provider usage may cost money even during a short trial.

## 2. Deploy from Google Cloud Shell

On a computer, open [Cloud Shell](https://shell.cloud.google.com/) and authorize the account if prompted. Paste this command into the terminal once.

```sh
git clone --depth 1 https://github.com/junyongtio-lab/language.git linguavoice && cd linguavoice && python3 backend/deploy.py
```

Already cloned? In that same folder run `git pull --ff-only origin main && python3 backend/deploy.py`. The script asks for the project ID and checks billing before making changes. Check the displayed project and region, then type **DEPLOY**. Allow several minutes, including a two-minute wait after a new builder role grant. If you prefer another Cloud Run region, add `--region REGION_NAME` to the command and use that region for later checks.

The [setup script](deploy.py) uses Singapore (`asia-southeast1`) by default. It enables the APIs, creates dedicated builder and runtime identities, generates a random tester token inside Cloud Shell and pipes it into Secret Manager. It uploads only the four backend runtime files. The builder receives the Cloud Run Builder role. The runtime account gets Service Usage Consumer, Cloud Translation API User and access to the single trial secret. No service account keys are downloaded.

The Cloud Run HTTPS URL is publicly reachable so Android can use its own bearer token. The health check is public. Both paid routes check the tester token. Anyone with the token can spend your quota. The service scales to zero and has a configured maximum of one instance. The gateway limits requests to 20 per minute and 100 per day per process. These counters reset if the process restarts. The deployment region does not restrict where external providers process data.

## 3. Check the service and copy the two connection fields

The script tests the health endpoint, rejection of missing authorization and an authenticated echo. These checks do not call Translation or Text-to-Speech. It then prints the **Android gateway URL** and a private **Secret Manager link**. The link opens the Google console and does not contain the token.

- Answer **y** to the optional live prompt to make four short translation requests and four speech requests. These can incur charges. Success means the API returned changed text and plausible MP3 data. Check meaning and pronunciation on the phone.
- Open the Secret Manager link on the phone in the same Google account. Under **linguavoice-phone-token**, find **version 1**, use the actions menu and choose **View secret value**. Copy the token privately. Do not send it in chat or paste it into source code.
- Open LinguaVoice, tap the **sliders icon** at the top right, enter the HTTPS URL ending in `.run.app` and paste the copied value into **Private tester token**. Leave off any path, quotes and the word Bearer. Tap **Connect**. Scroll below **Phrasebook** and turn **Offline only** off. Turn on **Speak translations aloud** for automatic audio in manual mode. The app keeps the connection in memory, so reconnect after the app process closes.

To repeat the checks without rebuilding, use the following from the repository directory.

```sh
python3 backend/deploy.py --check
```

If your Cloud Shell session has closed, open Cloud Run in your project and select **linguavoice-gateway**. Copy the service URL ending in `.run.app`. You can also retrieve the URL in Cloud Shell with the correct project selected.

```sh
gcloud run services describe linguavoice-gateway --region=asia-southeast1 --format='value(status.url)'
```

The Hokkien, Teochew, Hakka and Hainanese phrasebooks work on the phone. They do not send translation or speech requests to this gateway. Use the regular non-dialect language pairs below to check the cloud connection.

## 4. Try two conversations

Choose the left and right languages in the table. Allow microphone access. Tap **Speak** for the left side, wait for playback, then tap **Reply** for the right side. These sentences are outside the built-in phrasebook. An ordinary successful server turn shows **Cloud translation** after speech. **Try sample** uses local text. For automatic turns, tap **Start hands-free**, speak in the left language and wait for each listening prompt. Tap **Stop hands-free** when finished. Every cloud turn may incur charges.

| Left → right | Speak | Reply |
| --- | --- | --- |
| Mandarin (Malaysia) → English (Malaysia) | 明天早上九点我们在吉隆坡车站见面。 | The blue train arrives at eleven tomorrow. |
| Cantonese (Malaysia) → Bahasa Malaysia | 聽日朝早九點喺吉隆坡車站等我。 | Esok pagi kita berjumpa di stesen pada pukul sembilan. |

Android handles microphone recognition. If it struggles with a locale, try Cantonese (Hong Kong) or Mandarin (China), or type the sentence to test the gateway separately. The app prefers installed voices. Cloud fallback locales are cmn-CN, yue-HK, en-US and ms-MY. Regional accents and language support vary by device and provider. A successful speech API check does not guarantee a specific Malaysian accent.

## If deployment fails while reading the source ZIP

If Cloud Shell shows **PERMISSION_DENIED** with **could not resolve source** and a `run-sources-` bucket, the builder could not read the uploaded archive. In the original clone, run this read-only check with the same project ID and deployment region.

```sh
cd ~/linguavoice && git pull --ff-only origin main && python3 backend/deploy.py --diagnose
```

- If Cloud Run reports **Ready = True**, run `python3 backend/deploy.py --check` to test the existing service.
- If the service is missing and both permission checks say **present**, allow several minutes after the first grant for Google Cloud to apply it. Retry once with `python3 backend/deploy.py`. The setup reuses the trial accounts and tester secret.
- If the builder grant is **missing**, the same setup command restores it with your approval. For a **conditional** grant, review the condition with your project administrator first.
- If the role lacks `storage.objects.get` or the same denial persists, stop retrying. The check reports declared grants only. Use [IAM Policy Troubleshooter](https://console.cloud.google.com/iam-admin/troubleshooter) to check the `linguavoice-build` service account for `storage.objects.get` on the exact source object in the error. Check for deny policies and access restrictions before changing permissions. Avoid granting project-wide Owner, Editor or Storage Admin.

## If a check fails

- **Billing or permissions** — Check the signed-in account and project ID. Use [Billing](https://console.cloud.google.com/billing) to verify that the intended project is linked. If the CLI names a disabled API, review the Google activation link and retry after activation. If a new IAM grant has not propagated, wait a few minutes and rerun the script. Do not change an organization policy to force deployment.
- **Build failure** — Open [Cloud Build history](https://console.cloud.google.com/cloud-build/builds) and inspect the failed step. If Cloud Run rejected public invocation, the existing phone client cannot use a service restricted to Google ID tokens. Ask your project administrator about a permitted public gateway.
- **401 or 403** — Verify that the phone has the base service URL and the value of secret version 1. Do not enter the Secret Manager link itself. A 403 on health can indicate Cloud Run access restrictions.
- **400, 429 or 502** — Check the reported language pair or voice, quota, API status and service account access. A single failed language row can indicate provider coverage. Do not substitute Mandarin speech for Cantonese. If you need help, share only the failed step and its error code. Redact credentials and personal data.

## End the trial

To stop the phone endpoint, select the test project in [Cloud Run](https://console.cloud.google.com/run), select **linguavoice-gateway** in the deployment region and delete that service. To revoke a leaked token promptly, stop the service and disable the secret version. A running instance can retain a previously loaded token. Review **Secret Manager**, **Artifact Registry**, **Cloud Storage** build sources, service accounts and billing for remaining test resources. Remove only trial resources you no longer need. Deleting a service alone does not remove all stored images or build files.
