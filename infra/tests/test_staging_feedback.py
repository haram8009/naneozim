"""Run from infra. Real Compose parser, synthetic targets, no actual Discord requests."""
import json
from pathlib import Path
import shutil
import tempfile
import unittest
from unittest.mock import patch

from deploy import staging


class FeedbackIsolation(unittest.TestCase):
    def setUp(self):
        root = tempfile.TemporaryDirectory()
        self.addCleanup(root.cleanup)
        self.prod = Path(root.name) / "prod"
        self.stage = Path(root.name) / "stage"
        for directory in (self.prod, self.stage):
            directory.mkdir()
            shutil.copy("docker-compose.yml", directory)
        shutil.copy("docker-compose.staging.yml", self.stage)
        self.configure(self.prod, "111", "live")
        self.configure(self.stage, "222", "test")
        mock = patch("http.client.HTTPSConnection")
        self.addCleanup(mock.stop)
        self.connection = mock.start()
        self.response = self.connection.return_value.getresponse.return_value
        self.response.status = 200
        self.response.read.side_effect = self.metadata
        self.channels = {"111": "91", "222": "92"}

    def configure(self, directory, webhook, token, enabled="true"):
        name = directory.name
        values = [
            f"PUBLIC_ORIGIN=https://{name}.example.test",
            f"DB_PASSWORD={name}-password",
            f"KAKAO_CLIENT_ID={name}-client",
            f"SHEETS_ID={name}-sheet",
            f"FEEDBACK_DISCORD_ENABLED={enabled}",
            f"FEEDBACK_DISCORD_WEBHOOK_URL=https://discord.com/api/webhooks/{webhook}/{token}-fixture",
        ]
        if directory == self.stage:
            values += [f"{s.upper()}_IMAGE=ghcr.io/haram8009/naneozim-{s}:staging-{'a'*40}"
                       for s in ("frontend", "backend")]
        file = ".env.staging" if directory == self.stage else ".env"
        (directory / file).write_text("\n".join(values) + "\n")

    def metadata(self, *args):
        method, path = self.connection.return_value.request.call_args.args[:2]
        self.assertEqual(method, "GET")
        self.assertRegex(path, r"^/api/v10/webhooks/(111/live|222/test)-fixture$")
        key = path.split("/")[-2]
        return json.dumps({"id": key, "channel_id": self.channels[key]}).encode()

    def check(self):
        staging.launch("check", self.prod, self.stage)

    def reject(self):
        with self.assertRaises(SystemExit) as error:
            self.check()
        self.assertNotIn("fixture", str(error.exception))

    def test_distinct_targets_reach_backend(self):
        self.check()
        api = staging.render(self.stage, True)["services"]["backend"]["environment"]
        self.assertEqual(api["SHEETS_ID"], "stage-sheet")
        self.assertEqual(api["FEEDBACK_DISCORD_ENABLED"], "true")
        self.assertEqual(api["FEEDBACK_DISCORD_WEBHOOK_URL"],
                         "https://discord.com/api/webhooks/222/test-fixture")
        self.assertEqual(self.connection.return_value.request.call_count, 2)

    def test_same_webhook_even_with_rotated_token(self):
        self.configure(self.stage, "111", "rotated")
        self.reject()
        self.connection.assert_not_called()

    def test_different_webhooks_same_channel(self):
        self.channels["222"] = self.channels["111"]
        self.reject()

    def test_disabled_webhook_still_cannot_share_a_channel(self):
        self.configure(self.stage, "222", "test", "false")
        self.channels["222"] = self.channels["111"]
        self.reject()

    def test_old_compose_cannot_silently_drop_new_settings(self):
        for directory in (self.prod, self.stage):
            compose = directory / "docker-compose.yml"
            before = compose.read_text()
            compose.write_text("\n".join(line for line in before.splitlines()
                                         if "SHEETS_ID:" not in line) + "\n")
            self.reject()
            compose.write_text(before)
        self.connection.assert_not_called()

    def test_unconfigured_targets_make_no_requests(self):
        for path in (self.prod / ".env", self.stage / ".env.staging"):
            path.write_text("\n".join(line for line in path.read_text().splitlines()
                                      if not line.startswith(("SHEETS_ID=", "FEEDBACK_"))) + "\n")
        self.check()
        self.connection.assert_not_called()

    def test_channel_must_be_known(self):
        self.channels["222"] = None
        self.reject()
        self.response.status = 302
        self.reject()
        self.response.status = 200
        self.response.read.side_effect = TimeoutError("test-fixture")
        self.reject()
        self.response.read.side_effect = None
        self.response.read.return_value = b"test-fixture"
        self.reject()
        self.response.read.return_value = b'{"id":"111","channel_id":"92"}'
        self.reject()

    def test_staging_must_not_contact_another_host(self):
        env = self.stage / ".env.staging"
        env.write_text(env.read_text().replace("discord.com/", "discord.com.example.test/"))
        self.reject()
        self.connection.assert_not_called()
