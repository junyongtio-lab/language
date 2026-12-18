"""Offline trial deployment checks. No Google credentials or cloud resources are used."""

import io
import json
from pathlib import Path
import subprocess
import unittest
from contextlib import redirect_stdout
from unittest.mock import call, patch

import deploy


class DeploymentTests(unittest.TestCase):
    project = "phone-trial-123"
    url = "https://linguavoice-123.asia-southeast1.run.app"

    def setUp(self):
        self.billing = True
        self.service = None
        self.secret = None
        self.accounts = []
        self.bindings = []
        self.permissions = ["storage.objects.get"]
        self.token = None
        self.commands = []
        self.output = io.StringIO()
        self.enterContext(patch("deploy.shutil.which", return_value="/mock/gcloud"))
        self.enterContext(patch("deploy.subprocess.run", side_effect=self.gcloud))
        self.sleep = self.enterContext(patch("deploy.time.sleep"))
        self.enterContext(redirect_stdout(self.output))
        self.verify = self.enterContext(patch("deploy.verify", return_value=True))

    def gcloud(self, command, **options):
        self.assertEqual(command[0], "gcloud")
        if command[1:4] == ["iam", "roles", "describe"]:
            self.assertEqual(command[4], "roles/run.builder")
            self.assertFalse(any(arg.startswith("--project") for arg in command))
        else:
            self.assertIn("--project=" + self.project, command)
        self.assertTrue(options["check"])
        args = command[1:]
        self.commands.append(args)
        flags = dict(arg.split("=", 1) for arg in args if arg.startswith("--") and "=" in arg)
        response = ""
        if args[:3] == ["billing", "projects", "describe"]:
            response = str(self.billing)
        elif args[:2] == ["projects", "get-iam-policy"]:
            self.assertEqual(args[2], self.project)
            response = json.dumps({"bindings": self.bindings})
        elif args[:2] == ["projects", "add-iam-policy-binding"]:
            self.bindings.append({"role": flags["--role"], "members": [flags["--member"]]})
        elif args[:3] == ["iam", "roles", "describe"]:
            response = json.dumps({"includedPermissions": self.permissions})
        elif args[:3] == ["run", "services", "list"]:
            response = deploy.SERVICE if self.service else ""
        elif args[:3] == ["run", "services", "describe"]:
            response = json.dumps(self.service)
        elif args[:2] == ["secrets", "list"]:
            response = json.dumps([self.secret] if self.secret else [])
        elif args[:2] == ["secrets", "describe"]:
            response = json.dumps(self.secret)
        elif args[:3] == ["iam", "service-accounts", "list"]:
            response = json.dumps(self.accounts)
        elif args[:3] == ["iam", "service-accounts", "create"]:
            self.accounts.append({"email": f"{args[3]}@{self.project}.iam.gserviceaccount.com",
                                  "displayName": flags["--display-name"]})
        elif args[:2] == ["secrets", "create"]:
            self.assertEqual(flags["--data-file"], "-")
            self.token = options["input"]
            self.assertRegex(self.token, r"^[A-Za-z0-9_-]{32,}$")
            self.secret = {"name": f"projects/123/secrets/{args[2]}",
                           "labels": dict([flags["--labels"].split("=")])}
        elif args[:3] == ["secrets", "versions", "access"]:
            self.assertEqual(options["stdout"], subprocess.PIPE)
            response = self.token
        elif args[:2] == ["run", "deploy"]:
            source = Path(flags["--source"])
            self.assertNotIn("COPY --chmod", (source / "Dockerfile").read_text())
            self.assertEqual({p.name for p in source.iterdir()},
                             {"server.py", "Dockerfile", "requirements.txt", "languages.json"})
            self.assertEqual(flags["--set-secrets"], f"TESTER_TOKEN={deploy.SECRET}:1")
            self.assertNotIn(flags["--service-account"], flags["--build-service-account"])
            self.service = {"metadata": {"labels": dict([flags["--labels"].split("=")])},
                            "status": {"url": self.url}}
        elif args[:2] != ["services", "enable"] and args[1] != "add-iam-policy-binding":
            self.fail(f"Unexpected gcloud operation {args[:2]}")
        return subprocess.CompletedProcess(command, 0, stdout=response)

    def invoke(self, *args, answers=()):
        with patch("sys.argv", ["deploy.py", "--project", self.project, *args]), \
                patch("builtins.input", side_effect=answers):
            deploy.main()

    def test_invalid_project_and_region_stop_before_gcloud(self):
        for args in (("--project", "Project Name"), ("--project", "123456789"),
                     ("--region=--other-flag",), ("--region", "bad")):
            with self.subTest(args=args), self.assertRaises(deploy.TrialError):
                self.invoke(*args)
        self.assertFalse(self.commands)

    def test_disabled_billing_stops_before_setup(self):
        self.billing = False
        with self.assertRaises(deploy.TrialError):
            self.invoke()
        self.assertEqual([c[:2] for c in self.commands], [["billing", "projects"]])

    def test_no_changes_without_deploy_confirmation(self):
        self.invoke(answers=["yes"])
        self.assertEqual([c[:2] for c in self.commands], [["billing", "projects"]])
        self.verify.assert_not_called()

    def test_trial_scopes_secret_and_keeps_token_out_of_output_and_arguments(self):
        self.invoke(answers=["DEPLOY", ""])
        self.verify.assert_called_once_with(self.url, self.token)
        self.assertIn(self.url, self.output.getvalue())
        self.assertNotIn(self.token, self.output.getvalue())
        self.assertNotIn(self.token, str(self.commands))
        bindings = [c for c in self.commands if "--role=roles/secretmanager.secretAccessor" in c]
        self.assertEqual(len(bindings), 1)
        self.assertEqual(bindings[0][:3], ["secrets", "add-iam-policy-binding", deploy.SECRET])
        self.assertIn(f"--member=serviceAccount:linguavoice-runtime@{self.project}.iam.gserviceaccount.com",
                      bindings[0])

    def test_redeploy_keeps_existing_accounts_and_token(self):
        self.invoke(answers=["DEPLOY", "n"])
        self.sleep.assert_called_once_with(120)
        self.sleep.reset_mock()
        original = self.token
        self.commands.clear()
        self.invoke(answers=["DEPLOY", "n"])
        self.assertFalse(any("create" in command for command in self.commands))
        self.assertFalse(any("--role=roles/run.builder" in command for command in self.commands))
        self.sleep.assert_not_called()
        self.assertEqual(original, self.token)
        self.verify.assert_called_with(self.url, original)

    def test_missing_grant_after_wait_stops_before_build(self):
        with patch.object(deploy.Trial, "builder_grant", return_value="missing"), \
                self.assertRaisesRegex(deploy.TrialError, "--diagnose"):
            self.invoke(answers=["DEPLOY"])
        self.sleep.assert_called_once_with(120)
        self.assertFalse(any(c[:2] == ["run", "deploy"] for c in self.commands))

    def test_diagnosis_of_failed_build_uses_only_read_only_metadata(self):
        self.bindings = [{"role": "roles/run.builder", "members": [
            f"serviceAccount:linguavoice-build@{self.project}.iam.gserviceaccount.com"]}]
        self.invoke("--diagnose")
        self.assertEqual([c[:2] for c in self.commands],
                         [["projects", "get-iam-policy"], ["iam", "roles"], ["run", "services"]])
        self.assertIn("trial builder present", self.output.getvalue())
        self.assertIn("storage.objects.get in Cloud Run Builder present", self.output.getvalue())
        self.assertIn("Cloud Run service not found", self.output.getvalue())
        self.assertNotIn("@", self.output.getvalue())
        self.verify.assert_not_called()

    def test_other_principals_do_not_count_as_grants(self):
        self.bindings = [{"role": "roles/run.builder", "members": ["serviceAccount:other@example.invalid"]}]
        self.permissions = []
        self.invoke("--diagnose")
        self.assertIn("trial builder missing", self.output.getvalue())
        self.assertIn("storage.objects.get in Cloud Run Builder missing", self.output.getvalue())

    def test_conditional_access_is_not_broadened(self):
        self.bindings = [{"role": "roles/run.builder", "members": [
            f"serviceAccount:linguavoice-build@{self.project}.iam.gserviceaccount.com"],
            "condition": {"expression": "false"}}]
        self.invoke("--diagnose")
        self.assertIn("trial builder conditional", self.output.getvalue())
        with self.assertRaisesRegex(deploy.TrialError, "conditional"):
            self.invoke(answers=["DEPLOY"])
        self.assertFalse(any("add-iam-policy-binding" in command for command in self.commands))

    def test_check_is_read_only_and_live_calls_require_opt_in(self):
        self.invoke(answers=["DEPLOY", "n"])
        self.commands.clear()
        self.verify.reset_mock()
        self.invoke("--check", answers=["y"])
        self.assertTrue(all(any(op in cmd for op in ("list", "describe", "access"))
                            for cmd in self.commands))
        self.assertEqual(self.verify.call_args_list, [
            call(self.url, self.token), call(self.url, self.token, live=True)])

    def test_conflicting_service_or_secret_is_never_overwritten(self):
        for resource in ("service", "secret"):
            with self.subTest(resource=resource):
                self.commands.clear()
                self.service = {"metadata": {"labels": {}}} if resource == "service" else None
                self.secret = {"name": deploy.SECRET, "labels": {"app": "unrelated"}}
                with self.assertRaises(deploy.TrialError):
                    self.invoke(answers=["DEPLOY"])
                self.assertFalse(any("deploy" in c or "create" in c or "add-iam-policy-binding" in c
                                     for c in self.commands))

    def test_failed_gateway_check_stops_before_live_requests(self):
        self.verify.return_value = False
        with self.assertRaises(deploy.TrialError):
            self.invoke(answers=["DEPLOY"])
        self.verify.assert_called_once_with(self.url, self.token)
