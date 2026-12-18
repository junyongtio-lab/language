"""Deploy a private LinguaVoice phone trial from the project owner's Google Cloud Shell."""

import argparse
import json
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import time

if __package__:
    from .phone_check import verify
else:
    from phone_check import verify

ROOT = Path(__file__).resolve().parent
SERVICE = "linguavoice-gateway"
SECRET = "linguavoice-phone-token"
LABEL = "linguavoice-phone"
BUILDER = "linguavoice-build"
BUILDER_ROLE = "run.builder"
FILES = ("Dockerfile", "requirements.txt", "server.py", "languages.json")
APIS = (
    "run.googleapis.com", "cloudbuild.googleapis.com", "artifactregistry.googleapis.com",
    "secretmanager.googleapis.com", "iam.googleapis.com", "cloudresourcemanager.googleapis.com",
    "translate.googleapis.com", "texttospeech.googleapis.com",
)


class TrialError(Exception):
    pass


class Trial:
    def __init__(self, project, region):
        if not re.fullmatch(r"[a-z][a-z0-9-]{4,28}[a-z0-9]", project):
            raise TrialError("Copy the project ID from Google Cloud, not the project name or number.")
        if not re.fullmatch(r"[a-z]+-[a-z]+[0-9]+", region):
            raise TrialError("Choose a Cloud Run region such as asia-southeast1.")
        self.project = project
        self.region = region

    def gcloud(self, *args, payload=None, stream=False):
        # Secret data travels through pipes only. Do not use --log-http or echo stdout.
        command = ["gcloud", *args, "--project=" + self.project, "--quiet"]
        result = subprocess.run(command, input=payload, text=True, check=True,
                                stdout=None if stream else subprocess.PIPE)
        return (result.stdout or "").strip()

    def billing(self):
        active = self.gcloud("billing", "projects", "describe", self.project,
                             "--format=value(billingEnabled)")
        if active.lower() != "true":
            raise TrialError("Link this project to an active billing account and rerun. "
                             "https://console.cloud.google.com/billing/linkedaccount?project=" + self.project)

    def account(self, name, purpose, existing):
        email = f"{name}@{self.project}.iam.gserviceaccount.com"
        display = f"LinguaVoice phone trial {purpose}"
        if email in existing:
            if existing[email].get("displayName") != display or existing[email].get("disabled"):
                raise TrialError(f"An unrelated or disabled account uses {email}. Choose a new test project.")
        else:
            self.gcloud("iam", "service-accounts", "create", name, "--display-name=" + display)
        return email

    def bind(self, email, role, *, secret=False):
        target = ("secrets", "add-iam-policy-binding", SECRET) if secret else (
            "projects", "add-iam-policy-binding", self.project)
        # Newly created service accounts can take time to appear in IAM.
        for delay in (0, 5, 15, 30):
            if delay:
                print(f"Waiting {delay}s for IAM propagation…")
                time.sleep(delay)
            try:
                self.gcloud(*target, "--member=serviceAccount:" + email, "--role=roles/" + role,
                            "--condition=None", "--format=none")
                return
            except subprocess.CalledProcessError:
                if delay == 30:
                    raise

    def builder_grant(self):
        member = f"serviceAccount:{BUILDER}@{self.project}.iam.gserviceaccount.com"
        policy = json.loads(self.gcloud("projects", "get-iam-policy", self.project,
                                       "--format=json(bindings)"))
        status = "missing"
        for binding in policy.get("bindings", []):
            if binding.get("role") == "roles/" + BUILDER_ROLE and member in binding.get("members", []):
                if not binding.get("condition"):
                    return "present"
                status = "conditional"
        return status

    def diagnose(self):
        """Check the declared build permissions without reading secrets or changing IAM."""
        grant = self.builder_grant()
        # A predefined role is global. gcloud rejects --project for this command.
        result = subprocess.run(["gcloud", "iam", "roles", "describe", "roles/" + BUILDER_ROLE,
                                 "--format=json(includedPermissions)", "--quiet"],
                                text=True, check=True, stdout=subprocess.PIPE)
        readable = "storage.objects.get" in json.loads(result.stdout).get("includedPermissions", [])
        print("Direct Cloud Run Builder grant to the trial builder", grant)
        print("storage.objects.get in Cloud Run Builder", "present" if readable else "missing")
        if grant == "conditional":
            print("Ask the project administrator to check the condition on the builder role.")
        elif grant == "missing":
            print("Run the normal setup to grant the builder role to the trial account.")
        elif readable:
            print("The role includes source reads. IAM changes can take several minutes to apply.")
            print("If the source is still denied, check effective access with IAM Policy Troubleshooter.")
        else:
            print("Check the source bucket policy with your project administrator before retrying.")
        service = self.service()
        ready = next((c.get("status") for c in (service or {}).get("status", {}).get("conditions", [])
                      if c.get("type") == "Ready"), "unknown")
        print("Cloud Run service", "not found" if not service else f"Ready = {ready}")

    def service(self):
        names = self.gcloud("run", "services", "list", "--region=" + self.region,
                            "--format=value(metadata.name)").splitlines()
        if SERVICE not in names:
            return None
        data = json.loads(self.gcloud("run", "services", "describe", SERVICE,
                                      "--region=" + self.region, "--format=json"))
        self.require_label(data["metadata"], SERVICE)
        return data

    @staticmethod
    def require_label(resource, name):
        if resource.get("labels", {}).get("app") != LABEL:
            raise TrialError(f"{name} already exists without the trial label. "
                             "Choose a separate project to avoid overwriting it.")

    def install(self):
        print("Enabling the Google services required by the gateway and its build…")
        self.gcloud("services", "enable", *APIS, stream=True)
        self.service()  # Refuse to replace another service with the same name.
        known = json.loads(self.gcloud("secrets", "list", "--format=json"))
        existing = next((item for item in known if item["name"].split("/")[-1] == SECRET), None)
        if existing:
            self.require_label(existing, SECRET)
        accounts = json.loads(self.gcloud("iam", "service-accounts", "list", "--format=json"))
        by_email = {item["email"]: item for item in accounts}
        build = self.account(BUILDER, "builder", by_email)
        runtime = self.account("linguavoice-runtime", "runtime", by_email)
        grant = self.builder_grant()
        if grant == "conditional":
            raise TrialError("Builder access is conditional. Check the condition with your administrator.")
        new_grant = grant == "missing"
        if new_grant:
            self.bind(build, BUILDER_ROLE)
        else:
            print("The trial builder already has the Cloud Run Builder role.")
        self.bind(runtime, "serviceusage.serviceUsageConsumer")
        self.bind(runtime, "cloudtranslate.user")
        if not existing:
            self.gcloud("secrets", "create", SECRET, "--replication-policy=automatic",
                        "--labels=app=" + LABEL, "--data-file=-", payload=secrets.token_urlsafe(32))
        self.bind(runtime, "secretmanager.secretAccessor", secret=True)
        if new_grant:
            # A successful policy write can precede enforcement in Cloud Storage.
            print("Waiting two minutes for the new builder grant to reach Cloud Storage…")
            time.sleep(120)
            if self.builder_grant() != "present":
                raise TrialError("Builder grant is still missing. Run with --diagnose before retrying.")
        # Keep the APK, developer credentials, tests and local config out of the uploaded source.
        print("Building the backend and deploying to Cloud Run. This can take several minutes.")
        with tempfile.TemporaryDirectory() as staging:
            for name in FILES:
                shutil.copyfile(ROOT / name, Path(staging) / name)
            self.gcloud("run", "deploy", SERVICE, "--source=" + staging,
                        "--region=" + self.region, "--labels=app=" + LABEL,
                        f"--build-service-account=projects/{self.project}/serviceAccounts/{build}",
                        "--service-account=" + runtime, "--no-invoker-iam-check",
                        f"--set-secrets=TESTER_TOKEN={SECRET}:1",
                        f"--set-env-vars=GOOGLE_CLOUD_PROJECT={self.project},"
                        "REQUESTS_PER_MINUTE=20,REQUESTS_PER_DAY=100",
                        "--min=0", "--max=1", "--concurrency=8", "--timeout=40s",
                        "--memory=512Mi", "--port=8080", stream=True)

    def check(self):
        service = self.service()
        if not service or not service.get("status", {}).get("url"):
            raise TrialError("No trial service URL yet. Check Cloud Run revisions and rerun deployment.")
        url = service["status"]["url"]
        secret = json.loads(self.gcloud("secrets", "describe", SECRET, "--format=json"))
        self.require_label(secret, SECRET)
        token = self.gcloud("secrets", "versions", "access", "1", "--secret=" + SECRET)
        if not verify(url, token):
            raise TrialError("Gateway checks failed. Check Cloud Run access and secret version 1, "
                             "then rerun with --check.")
        print(f"\nAndroid gateway URL   {url}")
        print(f"Private tester token  https://console.cloud.google.com/security/secret-manager/secret/"
              f"{SECRET}/versions?project={self.project}")
        print("Open version 1 → View secret value. Copy only to LinguaVoice → settings → Connect.")
        print("Do not paste the token in chat. The app forgets it after the process closes.")
        if input("\nRun 4 translations and 4 speech requests now? Google may charge for usage [y/N] ").strip().lower() in ("y", "yes"):
            if not verify(url, token, live=True):
                raise TrialError("Some checks failed. Review the failed rows and backend/PHONE.md.")
            print("All four language directions and four speech responses passed.")
        else:
            print("Skipped translation and speech requests. Use --check to test later.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", help="ID of a dedicated billing-enabled test project")
    parser.add_argument("--region", default="asia-southeast1", help="Cloud Run region (default Singapore)")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Check an existing trial without redeploying")
    mode.add_argument("--diagnose", action="store_true", help="Inspect builder IAM and Cloud Run status only")
    args = parser.parse_args()
    if not shutil.which("gcloud"):
        raise TrialError("Run this in Google Cloud Shell at https://shell.cloud.google.com/")
    project = args.project or input("Paste the Google Cloud project ID for this trial: ").strip()
    trial = Trial(project, args.region)
    if args.diagnose:
        print(f"Inspecting {project} in {args.region}. No changes will be made.")
        trial.diagnose()
        return
    trial.billing()
    if not args.check:
        print(f"\nProject {project}  |  Region {args.region}  |  Cloud Run service {SERVICE}")
        print("This enables Google APIs, sets up two service accounts, IAM roles and a tester secret,")
        print("then builds and deploys a publicly reachable HTTPS endpoint. Paid routes require the token.")
        print("Builds, storage, traffic and API usage can cost money. The trial limits are not billing caps.")
        if input("Type DEPLOY to proceed: ").strip() != "DEPLOY":
            print("Cancelled without changes.")
            return
        trial.install()
    trial.check()


if __name__ == "__main__":
    try:
        main()
    except (TrialError, subprocess.CalledProcessError, KeyboardInterrupt, EOFError) as error:
        if isinstance(error, TrialError):
            print(error, file=sys.stderr)
        else:
            print("Stopped. Check the last Google Cloud message. Existing resources may remain.",
                  file=sys.stderr)
        sys.exit(1)
