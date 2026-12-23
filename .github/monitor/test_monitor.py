import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import monitor as m


class MonitorTest(unittest.TestCase):
    def test_incident_once_until_recovery(self):
        down = {"HTTPS /": "HTTP 502", "HTTPS /api/actuator/health": "not UP"}
        state, alerts = m.evaluate({}, 0, down, None, None)
        self.assertEqual(len(alerts), 2)
        self.assertEqual(m.evaluate(state, 600, down, None, None), (state, []))
        state, alerts = m.evaluate(state, 1200, {"HTTPS /": None}, None, None)
        self.assertEqual(alerts, ["🟢 HTTPS / 복구"])
        self.assertEqual(len(state), 1)

    def test_disk_threshold_duration_and_reset(self):
        state, alerts = m.evaluate({}, 0, {}, None, 9)
        self.assertFalse(alerts)
        self.assertEqual(m.evaluate(state, 599, {}, None, 9), (state, []))
        self.assertEqual(m.evaluate(state, 599, {}, None, 10), ({}, []))
        state, alerts = m.evaluate(state, 600, {}, None, 9)
        self.assertEqual(len(alerts), 1)
        self.assertEqual(m.evaluate(state, 1200, {}, None, 1), (state, []))
        self.assertEqual(m.evaluate(state, 1800, {}, None, 10), ({}, [f"🟢 {m.DISK} 복구"]))

    def test_expiry_boundary_and_renewal(self):
        self.assertEqual(m.evaluate({}, 0, {}, 15*m.DAY, None), ({}, []))
        state, alerts = m.evaluate({}, 0, {}, 14*m.DAY, None)
        self.assertIn("14.00일", alerts[0])
        self.assertEqual(m.evaluate(state, 600, {}, 14*m.DAY, None), (state, []))
        self.assertEqual(m.evaluate(state, 601, {}, 90*m.DAY, None), ({}, [f"🟢 {m.CERT} 복구"]))

    @patch("monitor.check_http", return_value=None)
    @patch("monitor.disk_free", return_value=50)
    @patch("monitor.expiry", return_value=90*m.DAY)
    @patch.dict(os.environ, DEPLOY_SSH_KEY="fake", DEPLOY_KNOWN_HOSTS="fake", TARGET="test")
    @patch("monitor.subprocess.run")
    def test_backup_alert_once_until_successful_run(self, run, *_):
        def poll(previous, active, result, exited=100, status=0):
            run.return_value.stdout = (
                f"LoadState=loaded\nActiveState={active}\nResult={result}\n"
                f"ExecMainExitTimestampMonotonic={exited}\nExecMainStatus={status}\n"
            )
            return m.evaluate(previous, 0, *m.measurements())

        state, alerts = poll({}, "failed", "exit-code", status=1)
        self.assertEqual(len(alerts), 1)
        self.assertIn("PostgreSQL 백업", alerts[0])
        self.assertIn("naneozim-postgres-backup.service", run.call_args.args[0][-1])
        self.assertEqual(poll(state, "failed", "exit-code", status=1), (state, []))
        self.assertEqual(poll(state, "activating", "success"), (state, []))
        self.assertEqual(poll(state, "inactive", "success", exited=0), (state, []))
        self.assertEqual(poll(state, "inactive", "success", status=1), (state, []))
        self.assertEqual(poll(state, "inactive", "success"), ({}, ["🟢 PostgreSQL 백업 복구"]))
        self.assertEqual(poll({}, "inactive", "success"), ({}, []))
        self.assertEqual(len(poll({}, "failed", "timeout")[1]), 1)

    @patch("monitor.check_http", return_value=None)
    @patch("monitor.disk_free", return_value=50)
    @patch("monitor.expiry", return_value=90*m.DAY)
    @patch.dict(os.environ, DEPLOY_SSH_KEY="fake", DEPLOY_KNOWN_HOSTS="fake", TARGET="test")
    @patch("monitor.subprocess.run")
    def test_unavailable_backup_status_preserves_incident_and_hides_output(self, run, *_):
        previous = {"PostgreSQL 백업": {"since": 0, "sent": True}}
        for output in ("", "LoadState=not-found\n", "sensitive output"):
            run.return_value.stdout = output
            state, alerts = m.evaluate(previous, 600, *m.measurements())
            self.assertIn("PostgreSQL 백업", state)
            self.assertEqual(len(alerts), 1)
            self.assertIn("백업 조회", alerts[0])
            self.assertNotIn("sensitive", alerts[0])

    @patch("monitor.check_http", return_value=None)
    @patch("monitor.read_host", side_effect=m.subprocess.TimeoutExpired("ssh", 25))
    @patch("monitor.expiry", side_effect=OSError())
    def test_missing_readings_do_not_clear_incidents(self, *_):
        state, _ = m.evaluate({}, 0, {}, m.DAY, 5)
        state, _ = m.evaluate(state, 600, {}, m.DAY, 5)
        state, alerts = m.evaluate(state, 1200, *m.measurements())
        self.assertEqual(len(state), 5)
        self.assertEqual(len(alerts), 3)
        self.assertTrue(all("조회" in line for line in alerts))

    @patch("monitor.time.sleep")
    @patch("monitor.http.client.HTTPSConnection")
    def test_health_json_and_retry(self, connection, sleep):
        res = connection.return_value.getresponse.return_value
        res.status = 200
        res.read.side_effect = [b"bad", b'{"status":"DOWN"}', b'{"status":"UP"}']
        self.assertIsNone(m.check_http(m.HEALTH))
        self.assertEqual(sleep.call_count, 2)
        res.status = 302
        self.assertEqual(m.check_http("/"), "HTTP 302")

    @patch.dict(os.environ, DEPLOY_SSH_KEY="fake", DEPLOY_KNOWN_HOSTS="fake", TARGET="test")
    @patch("monitor.subprocess.run")
    def test_disk_uses_lowest_free_ratio_and_pinned_host(self, run):
        run.return_value.stdout = "1K-blocks Avail\n100 50\n200 10\n"
        self.assertEqual(m.disk_free(), 5)
        self.assertIn("StrictHostKeyChecking=yes", run.call_args.args[0])
        self.assertNotIn("WEBHOOK", run.call_args.kwargs["env"])

    @patch.dict(os.environ, WEBHOOK="https://example.invalid/secret")
    @patch("monitor.urlopen")
    def test_discord_simulation_is_isolated(self, send):
        send.return_value.__enter__.return_value.status = 204
        with patch("sys.argv", ["monitor.py", "--test-discord"]), patch("monitor.STATE") as state:
            m.run()
            state.exists.assert_not_called()
            state.write_text.assert_not_called()
        alerts, recovery = [json.loads(c.args[0].data) for c in send.call_args_list]
        self.assertIn("모의 시험", alerts["content"])
        self.assertEqual(alerts["content"].count("🔴"), 4)
        self.assertIn("PostgreSQL 백업", alerts["content"])
        self.assertEqual(recovery["content"].count("복구"), 4)
        self.assertEqual(alerts["allowed_mentions"]["parse"], [])

    @patch.dict(os.environ, WEBHOOK="https://example.invalid/secret")
    @patch("monitor.measurements", return_value=({"HTTPS /": "HTTP 503"}, None, None))
    @patch("monitor.urlopen")
    def test_failed_delivery_retries_next_run(self, send, _):
        with tempfile.TemporaryDirectory() as folder, patch("monitor.STATE", Path(folder)/"state"), \
                patch.dict(os.environ, GITHUB_OUTPUT=str(Path(folder)/"out")):
            send.side_effect = OSError("secret")
            with self.assertRaises(SystemExit) as error:
                m.run()
            self.assertNotIn("secret", str(error.exception))
            self.assertFalse(m.STATE.exists())
            send.side_effect = None
            send.return_value.__enter__.return_value.status = 204
            m.run()
            m.run()
            self.assertEqual(send.call_count, 2)
            self.assertTrue(json.loads(m.STATE.read_text())["HTTPS /"]["sent"])
