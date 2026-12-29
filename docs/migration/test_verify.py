import json
import unittest
from copy import deepcopy
from verify import coverage, contracts


class Verification(unittest.TestCase):
    def test_routes(self):
        get = dict(id="GET /a", revision="v1", unresolved=False, source="A")
        post = dict(get, id="POST /a")
        self.assertFalse(any(coverage([get, post], [post, get]).values()))
        result = coverage([get, dict(post, unresolved=True)],
                          [get, get, dict(post, revision="v2")])
        self.assertEqual(result["missing"], [("v1", "POST /a")])
        self.assertEqual(result["extra"], [("v2", "POST /a")])
        self.assertEqual(result["duplicates"], [("v1", "GET /a")])
        self.assertEqual(result["unresolved"], [("POST /a", "A")])

    def setUp(self):
        self.expected = dict(status=200, headers={"Content-Type": "json"},
                             body=dict(code=0, rows=[1, 2], optional=None, time=1))
        self.case = dict(id="GET /a", scenario="ok", request={}, expected=self.expected,
                         ignore=[dict(path="/body/time", reason="clock")])
        self.actual = dict(id="GET /a", scenario="ok", request={}, origin="candidate",
                           build="fixture", actual=deepcopy(self.expected))

    def check(self, candidates):
        return contracts([self.case], candidates, {"GET /a"})["GET /a"]

    def test_pending(self):
        self.assertEqual(self.check([])["state"], "pending")
        self.assertEqual(self.check([dict(self.actual, origin="mock")])["state"], "pending")
        cases = [self.case, dict(self.case, scenario="empty")]
        self.assertEqual(contracts(cases, [self.actual], {"GET /a"})["GET /a"]["state"], "pending")

    def test_dynamic(self):
        self.actual["actual"]["body"]["time"] = 2
        self.actual["actual"]["headers"] = {"content-type": "json", "Server": "x"}
        report = self.check([self.actual])
        self.assertEqual(report["state"], "passed")
        self.assertEqual(report["scenarios"]["ok"]["ignore"], {"/body/time": "clock"})

    def test_diffs(self):
        self.actual["actual"] = dict(status=400, headers={},
                                     body=dict(code="redacted-value", rows=[2, 1], time=1))
        report = self.check([self.actual])
        self.assertNotIn("redacted-value", json.dumps(report))
        self.assertEqual(report["state"], "failed")
        self.assertCountEqual(report["scenarios"]["ok"]["errors"], [
            ("/status", "value"), ("/headers/content-type", "missing"),
            ("/body/optional", "missing"), ("/body/code", "type"),
            ("/body/rows/0", "value"), ("/body/rows/1", "value")])
