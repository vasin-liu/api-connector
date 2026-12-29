"""Generate local Spring route evidence from a committed system-thirdpart tree."""
from collections import Counter
from pathlib import Path
from zipfile import ZipFile
import argparse
import io
import json
import re
import subprocess

from tree_sitter_language_pack import get_parser


def txt(node):
    return node.text.decode("utf-8")


def modifiers(node):
    return next((c.named_children for c in node.named_children if c.type == "modifiers"), [])


def mapping(node):
    for item in modifiers(node):
        match = re.match(r"@(Get|Post|Put|Delete|Patch|Request)Mapping\b", txt(item))
        if not match:
            continue
        paths, conditions, unknown = [""], [], False
        args = item.child_by_field_name("arguments")
        for arg in args.named_children if args else []:
            if arg.type in {"line_comment", "block_comment"}:
                continue
            key = arg.child_by_field_name("key")
            name = txt(key) if key else "path"
            value = arg.child_by_field_name("value") or arg
            if name in {"value", "path"}:
                paths = re.findall(r'"([^"]*)"', txt(value))
                if not paths or re.sub(r'"[^"]*"|[\s{},]', "", txt(value)):
                    paths, unknown = [txt(value)], True
            elif name != "name":
                conditions.append(name + "=" + txt(value))
                unknown |= name == "method"
        method = match[1].upper()
        return ("*" if method == "REQUEST" else method, paths, conditions, unknown)


def operation_ids(group):
    resource = Path(__file__).resolve().parents[2] / "api-connector-web/src/main/resources/operations"
    return {item["method"] + " " + item["path"]
            + (" produces=MediaType.TEXT_EVENT_STREAM_VALUE" if group == "pcistream" else "")
            for item in json.loads((resource / (group + ".json")).read_text(encoding="utf8"))}


BATCHES = {
    "idpsdetails": ("B12-IDPS明细", "IdpsBatchTest"),
    "idpssuggestions": ("B13-IDPS建议", "IdpsBatchTest"),
    "monitor": ("B14-监控统计", "MonitorBatchTest"),
    "publicread": ("B15-公共服务", "PublicReadBatchTest"),
    "hikread": ("B16-海康读取", "HikReadBatchTest"),
    "mapread": ("B17-路口统计", "MapReadBatchTest"),
    "navprocess": ("B18-处置信息", "NavProcessTest"),
    "keytop": ("B20-科拓停车", "ParkingReadTest"),
    "shuyun": ("B21-数运事件", "EventBatchTest"),
    "hikmore": ("B22-海康终端截图", "HikMoreBatchTest"),
    "publicmore": ("B23-公共服务校验", "PublicMoreBatchTest"),
    "mapmore": ("B24-高德读取", "MapMoreBatchTest"),
    "metro": ("B25-地铁进出站", "MetroReadTest"),
    "directory": ("B26-统一目录", "DirectoryReadTest"),
    "vehicles": ("B27-大华车辆", "VehicleReadTest"),
    "vehiclepages": ("B28-大华分页", "VehicleReadTest"),
    "vehicledevices": ("B29-大华设备统计", "VehicleReadTest"),
    "vehiclewrites": ("B30-大华写入", "VehicleWriteTest"),
    "hikwrite": ("B31-海康订阅", "HikWriteBatchTest"),
    "gaodeextra": ("B32-高德扩展", "GaodeExtraBatchTest"),
    "hdmap": ("B33-花都地图", "HdmapBatchTest"),
    "jsonwrites": ("B34-区域与信号写入", "JsonWriteTest"),
    "gaodefinal": ("B35-高德网格和区域", "GaodeFinalBatchTest"),
    "hikpms": ("B36-海康停车", "HikPmsBatchTest"),
    "fleet": ("B37-小马智行", "FleetReadTest"),
    "respost": ("B39-资源平台补充", "ResPostBatchTest"),
    "idpsindex": ("B41-IDPS指数", "IdpsIndexTest"),
    "qyhuav": ("B42-全运会无人机", "UavPageTest"),
    "trafficgeo": ("B43-交通基座路段", "TrafficGeoTest"),
    "trafficmeiya": ("B44-交通美亚卡口", "TrafficMeiyaTest"),
    "videoapp": ("B45-视频平台", "VideoApplicationTest"),
    "ivsp": ("B46-IVSP事件", "IvspEventsTest"),
    "qyhsupport": ("B47-全运会保障", "SupportPageTest"),
    "pyzhbc": ("B48-番禺智慧泊车", "ParkingAccessTest"),
    "pciflow": ("B49-PCI流量算法", "FlowAlgorithmTest"),
    "jingyi": ("B50-警翼查询", "UnitReadTest"),
    "changchun": ("B51-长春路网", "RoadNetTest"),
    "omof": ("B52-OMOF设备", "OmofReadTest"),
    "xinshiqi": ("B53-新石器车辆", "VehicleAccessTest"),
    "tuqiang": ("B54-途强定位", "PositionFormTest"),
    "xinyue": ("B55-芯跃智联", "TrackBodyTest"),
    "idpsnv": ("B56-非机动车", "NonVehicleTest"),
    "yhb": ("B79-禹好办身份查询", "YhbTest"),
    "netvideo": ("B78-联网平台播放地址", "NetVideoTest"),
    "uccreads": ("B77-UCC 核验和分页", "UccReadsTest"),
    "dike": ("B76-迪科违法上报", "DikeTest"),
    "cetc": ("B75-中电科事件上报", "CetcEventTest"),
    "agits": ("B74-百度路段预测", "AgitsTest"),
    "idpspark": ("B73-虚拟停车场", "IdpsBatchTest"),
    "fusionpage": ("B72-视频融合分页", "FusionPageTest"),
    "huadu": ("B71-花都设备状态", "HuaduTest"),
    "gzgateway": ("B70-广州网关登录和预报", "GzGatewayTest"),
    "gzpark": ("B69-广州停车查询", "GzParkTest"),
    "resshare": ("B68-资源共享更新", "ResourceShareTest"),
    "goldmsg": ("B67-高新兴文件分页", "GoldmsgTest"),
    "dococr": ("B66-文档识别", "DocOcrTest"),
    "viewreads": ("B65-视图库结构化查询", "ViewReadsTest"),
    "timetable": ("B63-运行计划", "TimetableTest"),
    "utcsplan": ("B62-信控方案详情", "UtcsPlanTest"),
    "utcsphase": ("B61-信控相位指标", "UtcsPhaseTest"),
    "utcssite": ("B60-统一信控路口", "UtcsSiteTest"),
    "qyhgps": ("B59-保障车辆GPS", "SupportGpsTest"),
    "embedding": ("B58-文本向量化", "EmbeddingTest"),
    "hikimage": ("B57-海康图片", "ImageReadTest"),
    "hpgovsms": ("B80-黄埔政务短信", "HpSmsTest"),
    "publicsso": ("B81-公服票据查询", "PublicSsoTest"),
    "publicpassword": ("B82-公服密码写入", "PublicPasswordTest"),
    "resdownload": ("B83-资源表下载", "ResPlatformBatchTest"),
    "resdevice": ("B84-资源设备列表", "ResPlatformBatchTest"),
    "viewdetail": ("B85-视图库档案详情", "ViewReadsTest"),
    "identitysearch": ("B86-美亚档案检索", "IdentitySearchTest"),
    "huaweiivs": ("B87-华为IVS多源会话", "HuaweiIvsTest"),
    "idpsuser": ("B88-IDPS当前用户", "IdpsUserTest"),
    "publicuser": ("B89-公服账户写入", "PublicUserTest"),
    "publiclog": ("B90-公服操作日志", "PublicLogTest"),
    "pcistream": ("B91-PCI检索流", "PciStreamTest"),
    "tcplalive": ("B92-大华TCPL保活", "TcplAliveTest"),
    "keda": ("B40-科达特权车辆", "KedaBatchTest"),
    "resplatform": ("B38-资源平台", "ResPlatformBatchTest"),
    "meiya": ("B11-美亚资源", "ResourceBatchTest"),
    "unify": ("B10-方纬读取", "UnifyBatchTest"),
    "pilot": ("试点", "PilotTest"),
    "fangwei": ("试点", "PostMappingTest"),
    "artemis": ("试点", "ArtemisWebTest"),
    "jiushi": ("试点", "SessionWebTest"),
    "traffic": ("B1-百度交通", "TrafficBatchTest"),
    "gaode": ("B2-高德交通", "GaodeBatchTest"),
    "autonavi": ("B3-AutoNavi", "GaodeBatchTest"),
    "gci": ("B4-GCI", "GciBatchTest"),
    "crossing": ("B5-路口概览", "CrossingBatchTest"),
    "gaodetyped": ("B6-高德扩展", "GaodeBatchTest"),
    "navinfo": ("B7-Navinfo", "NavinfoBatchTest"),
    "idps": ("B8-IDPS", "IdpsBatchTest"),
    "signal": ("B9-信号优化", "SignalBatchTest"),
}
BY_ROUTE = {route: batch for group, batch in BATCHES.items() for route in operation_ids(group)}

EVIDENCE = {
    "Hikvision": "TrafficHikvisionArtemisProtocolTest TrafficHikvisionPmsProtocolTest",
    "GaodeTrafficInfo": "GaodeTrafficProtocolTest",
    "Huawei": "HuaweiIvsProtocolTest",
    "Idps": "IdpsAkskProtocolTest",
    "Cetc": "TrafficCetcProtocolTest",
    "TrafficDaHua": "TrafficDaHuaProtocolTest",
    "DahuaTcpl": "TrafficDahuaTcplProtocolTest",
    "Keytop": "TrafficKeytopProtocolTest",
    "Qyh": "TrafficQyhGpsProtocolTest TrafficQyhMetroProtocolTest",
    "Shuyun": "TrafficShuyunProtocolTest",
    "Yuhaoban": "TrafficYuhaobanProtocolTest",
}


def effects(route_id, local, candidate):
    if route_id in {"POST /dahuaTcpl/keepAlive", "POST /publicService/newUserOplog", "POST /publicService/addNewSysManageUser", "POST /publicService/updateSysManageUserInfo", "POST /publicService/modifyPassword", "POST /publicService/resetPassword", "POST /hpgovsms/sendSMS", "POST /dike/nonVehicleIllegal/report", "POST /cetc/detect/third/traffic/event/collect"}:
        return "事件写入，禁止双发"
    if route_id == "POST /gz/parking/loginV2":
        return "申请登录票据，禁止重放"
    if BY_ROUTE.get(route_id) == BATCHES["resshare"]:
        return "资源共享更新，禁止双发"
    if BY_ROUTE.get(route_id) == BATCHES["idpsnv"] and route_id.startswith("POST "):
        return "非机动车记录写入，禁止双发"
    if BY_ROUTE.get(route_id) == BATCHES["ivsp"] and route_id.endswith(("/regSubscribe","/delSubscribe")):
        return "事件订阅变更，禁止双发"
    if BY_ROUTE.get(route_id) == BATCHES["videoapp"] and not route_id.endswith(("/getCat", "/get-progress", "/get-record-list")):
        return "视频调阅或设备控制，禁止双发"
    if route_id.startswith("POST /keda/") and not route_id.endswith("/queryFromOut"):
        return "特权车写入，禁止双发"
    if local:
        return "本地只读，无外部调用"
    if route_id == "POST /hikvision/publishTerminalScreenshot":
        return "可能触发设备截图，禁止双发和记录链接"
    if BY_ROUTE.get(route_id) == BATCHES["hikwrite"]:
        return "订阅状态变更，禁止双发"
    if BY_ROUTE.get(route_id) == BATCHES["jsonwrites"]:
        return "区域创建或信号控制，禁止双发"
    if BY_ROUTE.get(route_id) == BATCHES["vehiclewrites"]:
        return "收藏或删除，禁止双发"
    if route_id == "POST /gaode/traffic/customAreaCreate":
        return "新增区域，禁止双发"
    if route_id == "POST /shuyun/event/complete":
        return "事件处置写入，禁止双发"
    if route_id == "POST /pciAlgorithm/signal/site/apply":
        return "推送写入，禁止双发"
    return "只读候选，计费待核实" if candidate else "未排除，禁止双发"


def assess(route, method):
    vendor = route["controller"].removesuffix("Controller")
    evidence = EVIDENCE.get(vendor)
    pilot = route["id"] == "GET /map/suggestion"
    batch = BY_ROUTE.get(route["id"])
    local = route["id"] == "GET /healthz"
    if route["id"] == "GET /huawei/getCode3rdList":
        batch = ("B64-华为源清单","HuaweiSourcesTest")
        evidence = batch[1]
        gap = "本地实例编码清单，待核对现场部署顺序"
    elif local:
        batch = ("B19-本地探针","LocalHealthTest")
        evidence = batch[1]
        gap = "本地存活探针，待旧环境样本核对"
    elif batch:
        evidence = batch[1]
        gap = "已实现候选，待核对真实旧响应及网关"
    elif vendor in {"Ftp", "Kafka"}:
        gap = "Java 适配，复核非 HTTP 依赖"
    elif "STREAM" in route["id"] or "MULTIPART" in route["id"]:
        gap = "引擎缺口待验证，核对流式或文件传输"
    elif vendor in {"AgentCron", "SchedulePlan"}:
        gap = "业务处理，隔离任务调度"
    elif pilot:
        gap = "配置及 Web 适配，核对请求参数、Result 包装和异常"
    elif evidence:
        gap = "配置候选，逐操作补签名、会话与响应样例"
    else:
        gap = "待核实，追踪委托调用并区分配置、SDK 和业务加工"
    calls = sorted(set(re.findall(r"\b(\w+\.\w+)\s*\(", txt(method))))
    return {
        "revision": route["revision"], "id": route["id"], "source": route["source"],
        "input": " ".join(txt(method.child_by_field_name("parameters")).split()),
        "output": txt(method.child_by_field_name("type")),
        "delegates": calls, "caller": "待核实", "errors": "待核对全局异常及厂商错误",
        "sideEffects": effects(route["id"], local, pilot or batch),
        "protocolEvidence": evidence, "gap": gap,
        "batch": batch[0] if batch else "试点" if pilot else "待排期",
    }


def scan(files, revision):
    parser = get_parser("java")
    for filename in sorted(files.namelist()):
        if not filename.endswith(".java"):
            continue
        tree = parser.parse(files.read(filename))
        for cls in tree.root_node.named_children:
            if cls.type != "class_declaration":
                continue
            if not any(re.match(r"@(?:Rest)?Controller\b", txt(a)) for a in modifiers(cls)):
                continue
            if tree.root_node.has_error:
                raise ValueError("Java parse failed: " + filename)
            _, prefixes, common, unknown = mapping(cls) or ("*", [""], [], False)
            for fn in cls.child_by_field_name("body").named_children:
                if fn.type != "method_declaration" or not (op := mapping(fn)):
                    continue
                verb, paths, local, dynamic = op
                conditions = sorted(common + local)
                for prefix in prefixes:
                    for path in paths:
                        full = "/" + (prefix.rstrip("/") + "/" + path.lstrip("/")).lstrip("/")
                        if not path and prefix:
                            full = "/" + prefix.lstrip("/")
                        route = dict(revision=revision, id=" ".join([verb, full, *conditions]),
                                     method=verb, path=full, conditions=conditions,
                                     source=f"{filename}:{fn.start_point.row + 1}",
                                     controller=txt(cls.child_by_field_name("name")),
                                     handler=txt(fn.child_by_field_name("name")),
                                     unresolved=unknown or dynamic or "$" in full or "#{" in full)
                        yield route, assess(route, fn)


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("module", type=Path)
    args.add_argument("--revision", default="HEAD")
    args.add_argument("--out", type=Path, required=True)
    options = args.parse_args()
    git = ["git", "-C", str(options.module)]
    revision = subprocess.check_output(git + ["rev-parse", options.revision]).decode().strip()
    data = subprocess.check_output(git + ["archive", "--format=zip", revision, "src/main/java"])
    with ZipFile(io.BytesIO(data)) as files:
        routes, inventory = zip(*sorted(scan(files, revision), key=lambda pair: pair[0]["id"]))
    print(len(routes), Counter(r["method"] for r in routes), Counter(r["controller"] for r in routes))
    print("Unresolved", [r["id"] for r in routes if r["unresolved"]])
    print("Duplicates", [k for k, n in Counter(r["id"] for r in routes).items() if n > 1])
    options.out.mkdir(parents=True, exist_ok=True)
    for name, rows in [("routes", routes), ("inventory", inventory)]:
        lines = [json.dumps(row, ensure_ascii=False) for row in rows]
        (options.out / (name + ".json")).write_text("[\n" + ",\n".join(lines) + "\n]\n",
                                                  encoding="utf8", newline="\n")


if __name__ == "__main__":
    main()
