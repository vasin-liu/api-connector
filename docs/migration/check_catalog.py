"""Compare packaged candidates with the static route baseline. No network or vendor credentials."""
from collections import Counter
from pathlib import Path
from zipfile import ZipFile
import argparse
import json

HERE = Path(__file__).resolve().parent
RESOURCES = HERE.parents[1] / "api-connector-web/src/main/resources"


# Confirmed credential-returning contracts remain part of the baseline.
DEFERRED_CREDENTIALS = frozenset({
    "GET /dataMarket/getToken",
    "POST /hikvision/cas/token",
    "GET /gz/ucc/offlineAppToken",
    "GET /gz/ucc/offlineUserToken",
    "GET /gz/ucc/queryAppToken",
    "GET /gz/ucc/queryUserToken",
    "GET /gz/ucc/renewAppToken",
    "GET /gz/ucc/renewUserToken",
    "GET /pony/login",
    "GET /gz/ucc/zeroTrust",
    "POST /gz/ucc/tokenChangeNotice",
    "GET /netplatform/publicService/autoLogin",
    "GET /publicService/autoLogin",
    "POST /trafficDaHua/videoService/accounts/authorize",
    "POST /publicService/doLogin",
    "GET /tuqiang/login",
    "GET /xinshiqi/login",
    "POST /dahuaTcpl/login",
    "POST /gz/unifyUSser/getAccessToken",
    "POST /qyh/supportVehicle/login",
    "POST /video-application-service/v1/getToken",
})


def check(jar=None):
    catalog = json.loads((RESOURCES / "operations.json").read_bytes())
    paths = ["operations.json", "auth-profiles.json", "application.properties"]
    routes = {row["id"]: row for row in json.loads((HERE / "inventory.json").read_bytes())}
    seen = set()
    counts = Counter()
    for group in catalog["groups"]:
        paths.append(group.lstrip("/"))
        for op in json.loads((RESOURCES / group.lstrip("/")).read_bytes()):
            route = op["method"] + " " + op["path"]
            if op["instance"] == "PCI_STREAM":
                route += " produces=MediaType.TEXT_EVENT_STREAM_VALUE"
            if route in seen or route not in routes:
                raise ValueError("Duplicate or unknown route " + route)
            seen.add(route)
            entry = routes[route]
            if entry["batch"] == "待排期" or not entry["protocolEvidence"]:
                raise ValueError("Missing migration evidence for " + route)
            counts[entry["batch"]] += 1
            if op["id"] == "timetable.daily":
                paths.append("timetable/weekly.yaml")
            if op["id"] == "huaweiivs.usersLogout":
                paths.append("huaweiivs/login.yaml")
            if op["id"] == "utcsplan.plans":
                paths.append("utcsplan/stages.yaml")
            paths.append(op["protocol"].lstrip("/"))
    local = {"GET /healthz": "LocalHealthTest", "GET /huawei/getCode3rdList": "HuaweiSourcesTest"}
    for route, test in local.items():
        if route in seen or routes[route]["protocolEvidence"] != test:
            raise ValueError("Missing or duplicate local route " + route)
        seen.add(route)
        counts[routes[route]["batch"]] += 1
    assigned = {key for key, row in routes.items() if row["batch"] != "待排期"}
    if assigned != seen:
        raise ValueError("Catalog mismatch " + str(sorted(assigned ^ seen)))
    if not DEFERRED_CREDENTIALS <= routes.keys() - seen:
        raise ValueError("Review deferred credential contracts before changing coverage")
    pending = json.loads((HERE / "pending-decisions.json").read_bytes())
    decisions = [route for group in pending for route in group["routes"]]
    if len(decisions) != len(set(decisions)) or set(decisions) != routes.keys() - seen - DEFERRED_CREDENTIALS:
        raise ValueError("Review decision list against remaining contracts")
    if jar:
        with ZipFile(jar) as archive:
            registry = archive.read("BOOT-INF/classes/com/suntek/apiconnector/web/OperationRegistry.class")
            if any(route.split()[1].encode() not in registry for route in local):
                raise ValueError("Missing packaged local route")
            for path in paths:
                if archive.read("BOOT-INF/classes/" + path) != (RESOURCES / path).read_bytes():
                    raise ValueError("Stale resource " + path)
    else:
        for path in paths:
            if not (RESOURCES / path).is_file():
                raise FileNotFoundError(path)
    return {"baseline": len(routes), "configured": len(seen) - len(local), "local": len(local), "covered": len(seen), "remaining": len(routes) - len(seen),
            "deferredCredentials": len(DEFERRED_CREDENTIALS), "pendingDecisions": len(decisions), "jarChecked": bool(jar), "groups": dict(sorted(counts.items()))}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    print(json.dumps(check(parser.parse_args().jar), ensure_ascii=False, indent=2))
