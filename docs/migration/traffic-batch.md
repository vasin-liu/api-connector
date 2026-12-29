# B1 百度交通迁移

基于 system-thirdpart 4c16abd 的 BaiduJiaotongController、BaiduJiaotongInvokeService、BaiduClient 和响应 DTO。22 条 GET 均为本地候选。加上原有 5 条，覆盖 27/427（6.32%），剩余 400 条。本批生产切流 0 条。

## 路由核对

左列统一加前缀 `/baiduJiaotong`。DTO 表示 Web 允许省略，厂商仍可拒绝。字段、类型和响应投影见[操作配置](../../api-connector-web/src/main/resources/operations/traffic.json)，独立核对数据见[契约清单](../../api-connector-web/src/test/resources/traffic-contracts.txt)。

| 旧入口后缀 | 上游路径 | 参数 |
|---|---|---|
| /event/alarmlist | /openapi/v2/event/alarmlist | DTO nodeId、roadType、eventSource、minIndex、minMileage、minDuration、retCoordType、returnType、originType |
| /event/alarmdetail | /openapi/v2/event/alarmdetail | 必填 nodeId=undefined、eventId=undefined |
| /event/alarmcurve | /openapi/v2/event/alarmcurve | 必填 nodeId=undefined、eventId=undefined |
| /base/levelnodesinfo | /openapi/v2/base/levelnodesinfo | 必填 nodeId=undefined、nodeLevel=undefined、retCoordType=undefined |
| /jurisdiction/realdatatime | /openapi/v2/jurisdiction/realdatatime | 必填 nodeId=undefined、nodeType=undefined |
| /jurisdiction/reallist | /openapi/v2/jurisdiction/reallist | DTO nodeId、nodeType、roadType、indexType、nodeLevel、orderBy |
| /jurisdiction/realindex | /openapi/v2/jurisdiction/realindex | DTO nodeId、nodeType、roadType、indexType、withHis |
| /jurisdiction/realcurve | /openapi/v2/jurisdiction/realcurve | DTO nodeId、nodeType、roadType、indexType |
| /jurisdiction/hislist | /openapi/v2/jurisdiction/hislist | DTO nodeId、nodeType、roadType、indexType、nodeLevel、orderBy、searchType、timeType、dateType、anaDate、comDate |
| /jurisdiction/hisindex | /openapi/v2/jurisdiction/hisindex | DTO nodeId、nodeType、roadType、indexType、searchType、timeType、dateType、anaDate、comDate |
| /jurisdiction/hiscurve | /openapi/v2/jurisdiction/hiscurve | DTO nodeId、nodeType、roadType、indexType、searchType、timeType、dateType、anaDate、comDate |
| /keyroad/info | /openapi/v2/keyroad/info | DTO nodeId、roadNetworkLevel、roadId、roadsegId |
| /keyroad/roadsegrank | /openapi/v2/keyroad/roadsegrank | DTO nodeId、roadNetworkLevel、orderBy、searchType、datetime、dateType、timeType、id、pageindex、pagecount |
| /keyroad/roadrank | /openapi/v2/keyroad/roadrank | DTO nodeId、roadNetworkLevel、orderBy、searchType、datatime、datetype、timetype、hour、id、pageindex=1、pagecount=10 |
| /keyroad/roadsegdetail | /openapi/v2/keyroad/roadsegdetail | DTO nodeId、roadsegId、analyzeDate、analyzeDatetype、compareDate、compareDatetype、granularity、encode |
| /keyroad/roaddetail | /openapi/v2/keyroad/roaddetail | DTO nodeId、roadId、analyzeDate、analyzeDatetype、compareDate、compareDatum、granularity、encode |
| /openapi/v4/lukuang/linklist | /openapi/v4/lukuang/linklist | 必填 nodeId=undefined、page=undefined |
| /lukuang/realtimelinktraffic | /openapi/v4/lukuang/realtimelinktraffic | 必填 nodeId=undefined |
| /ledger/getRoadseg | /openapi/v2/ledger/getRoadseg | DTO nodeId、ledgerId、crossId、coordtrans |
| /ledger/roadsegIndex | /openapi/v2/ledger/roadsegIndex | DTO nodeId、ledgerId、roadsegId、datatime |
| /static/arterylist | /tesopenapi/v1/static/arterylist | DTO userCode、areaCode |
| /green/detailindex | /tesopenapi/v1/green/detailindex | DTO userCode、areaCode、arteryId、date、hourStr |

仅 roadrank 使用表中分页默认值。分页结果将 dataList 映射为 list。按白名单发送查询参数，调用方不能覆盖 AK。缺失值省略，显式空字符串由协议选择保留。

## 实施成本与验收

22 条操作对应 22 份协议。修改 3 个 Web 生产源码文件和 1 个运行时文件以支持分组、参数与响应映射及空字符串。共用能力就绪后 22/22 通过配置接入，新增专用 Java 处理器 0 个，新增认证类型 0 个。未计量工时，不能推算复杂厂商的迁移成本。

TrafficBatchTest 使用本地 HTTP 桩校验入口凭证、参数、路径、响应和厂商错误。上线前逐条比对旧服务脱敏样本，特别检查日期格式、数字与字符串转换、空字段序列化、分页和全局异常。候选按白名单投影，保留上游标量类型并省略 null。核实网关、调用方、配额与计费后才可放行。禁止双发。

## 部署与回退

默认关闭。单独启动时设 PILOT_ENABLED=false、TRAFFIC_ENABLED=true、TRAFFIC_BASE 为无路径和尾斜线的 HTTPS 源站。独立注入 TRAFFIC_TOKEN（网关 Bearer）和 TRAFFIC_AK（厂商），两者须不同。TRAFFIC_TIMEOUT_MS 默认 5000 毫秒，需按现场时延复核。与地图共用 map-key 模板，凭据按实例隔离。

按[迁移计划](migration-roadmap.md)逐路径灰度。异常时先将该路径切回旧服务并验证恢复，待在途请求结束后可设 TRAFFIC_ENABLED=false 重启关闭整批。回滚版本时连同配置资源恢复旧 JAR。
