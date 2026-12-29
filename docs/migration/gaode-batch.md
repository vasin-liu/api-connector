# B2 高德交通只读查询

基于 suntek-system 4c16abd 的 GaodeTrafficInfoController、GaodeTrafficService、GaodeTrafficClient、GaodeTrafficResult 及 system-sdk 的 VO/DTO。本批实现 16 条，累计候选 43/427（10.07%），剩余 384 条。生产切流 0 条。

## 兼容入口

入口统一 POST /gaode/traffic/ 加下表后缀，Content-Type 为 application/json。上游统一 GET。保留旧拼写，包括 Lis 和 /lis。字段及投影见[分组配置](../../api-connector-web/src/main/resources/operations/gaode.json)。

| 后缀 | 上游路径 | 读取位置 | 额外注入 userKey |
|---|---|---|---|
| customAreaFromOrToObjList | /support/survey/out/routeflow/v2/customArea/fromOrToObj/list | 根对象 | 是 |
| customAreaQueryCurrent | /support/survey/out/custom/area/queryCurrent | 根对象 | 是 |
| customAreaRouteflowList | /support/survey/out/routeflow/v2/customArea/list | 根对象 | 是 |
| flowVehicleAreaRealtime | /support/survey/out/flow/vehicle/area/realtime | 根对象 | 是 |
| index/districtRanking | /index/districtRanking | data | 否 |
| index/historyDistrictRanking | /index/historyDistrictRanking | data | 否 |
| index/indexDistrictRanking | /index/historyDistrictQuery | 根对象 | 否 |
| index/roadRanking | /index/roadRanking | data | 否 |
| listInter | /diagnosis/statics/listInter | 根对象 | 否 |
| peopleflowAreaInsight | /support/survey/out/peopleflow/area/insight | 根对象 | 是 |
| peopleflowAreaQuery | /support/survey/out/peopleflow/area/query | 根对象 | 是 |
| peopleflowGridQueryList | /support/survey/out/peopleflow/grid/queryList | 根对象 | 是 |
| poiFromOrToObjLis | /support/survey/out/routeflow/v2/poi/fromOrToObj/lis | 根对象 | 是 |
| poiFromOrToObjRouteTypeDeList | /support/survey/out/routeflow/v2/poi/fromOrToObj/routeTypeDe/list | 根对象 | 是 |
| predict/roadPredict | /predict/roadPredict | data | 否 |
| queryLinksShapeByIds | /index/queryLinksShapeByIds | 根对象 | 否 |

## 契约与边界

按 VO 选取非 null 字段。以毫秒时间戳、clientKey、业务参数以及适用的 userKey 按键名自然排序，依序拼接原值，使用运行时 HmacSha256 计算小写十六进制 digest，再编码查询参数。调用方不能覆盖认证字段。与早期 rectangleTraffic 示例的签名输入不同。禁止自动重放和记录完整请求串。

数字 code 为 0 返回业务码 200，其余为 400。优先 msg，缺失或 null 时读取 errmsg。4 条 data 包装查询按旧服务错误分支去掉 data，其他查询按 DTO 投影。缺少有效状态或消息的响应按异常处理。逐路由测试见 [GaodeBatchTest](../../api-connector-web/src/test/java/com/suntek/apiconnector/web/GaodeBatchTest.java)。

本批共用一个签名适配，16 份协议，无逐接口控制器。其余 14 条保留原服务，包括开放平台矩形查询、事件类型加工、拥堵查询及回放、状态查询、区域创建、城市流量、网格计算、数组参数、坐标搜索和日期特殊转换。禁止对创建接口双发。

## 投放与回退

默认 GAODE_ENABLED=false。单独运行时设 PILOT_ENABLED=false、GAODE_ENABLED=true，GAODE_BASE 为无路径、无尾斜线的 HTTPS 源站。分别注入 GAODE_TOKEN、GAODE_CLIENT_KEY、GAODE_APP_SECRET，三者不得相同。网关覆盖 Authorization 为 Bearer 令牌。GAODE_TIMEOUT_MS 默认 5000 毫秒。检查机器时钟、出口白名单和调用配额。

本地桩不证明生产等价。切流前核对真实旧响应、日期和空值序列化、数字类型、分页及网关异常，按[迁移计划](migration-roadmap.md)逐条放量。异常时先将该入口路由切回旧服务，确认恢复并等待在途请求结束，再关闭整批开关并重启。配置与 JAR 同步回退。
