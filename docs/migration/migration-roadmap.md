# system-thirdpart 分批替换计划

当前阶段为离线候选验收。参见[覆盖与证据](README.md)、[分批操作](../../spec/ops/batches.md)和[待确认事项](../../spec/ops/README.md)。下方首批选择记录保留原始评估依据。

## 第一批只读试点

选取 `GET /map/suggestion`。有 SDK 契约、请求无写入、返回列表，能同时检验中文编码、鉴权参数隔离和上游状态转换。查询可能计费，离线验收期间禁止联网，生产环境不做双发。SDK 声明不能证明具体部署的活跃调用方。

依据为 suntek-system 的 `4c16abd0f037ecfe12cd0f070336a6f7c5aa8d30`。下列路径相对于对应模块 `src/main/java/com/suntek/system/thirdpart/`。

| 模块与文件 | Web 宿主必须保持的行为 |
|---|---|
| system-sdk 的 `provider/BaiduMapProvider.java` 和 system-thirdpart 的 `client/baidu/apimap/BaiduMapController.java` | 接收必填 query、region，返回 Result 包装的 PlaceSuggestionDTO 列表。路径以应用内映射为准，部署前复核网关前缀。 |
| system-thirdpart 的 `client/baidu/apimap/BaiduMapInvokeService.java` | BAIDU_MAP 实例。依次校验 query、region 非空，使用 GET /place/v2/suggestion，透传两个参数，追加 city_limit=true 和 output=json。 |
| system-thirdpart 的 `client/baidu/BaiduClient.java` | 从实例配置注入 ak，禁止调用方覆盖，日志中不得出现凭据或完整查询串。 |
| system-thirdpart 的 `client/baidu/BaiduResult.java`、`client/base/BaseResult.java` | status 为整数 0 时业务码为字符串 200，否则为字符串 400。message 和 result 交给 Result.inst。业务码与 HTTP 状态分别验证。 |

首个 Web 变更将该路由绑定到候选操作 `baidu-map.suggestion`，实例由宿主按已授权的调用方确定。先用桩服务检查出站参数和中文、空格、加号的编码，补测缺参、空字符串、凭据失效、上游超时和取消。参数校验失败时出站请求数必须为零。

## 离线样例边界

[cases.json](cases.json) 全部为源码推导的合成样例，未采集生产数据，未提供候选结果。每个请求都使用虚构地点。桩响应按下表构造，固定时钟为 1700000000000 毫秒，不忽略动态字段。headers 为空表示本轮未约定响应头，正式放行前须核实实际序列化、Content-Type 和网关行为。

| 场景 | 桩输入及假设 |
|---|---|
| success | status 为 0，message 为 ok，result 取样例 data 两项，保留顺序。假设未赋值的 DTO 字段不输出。 |
| empty | status 为 0，message 为 ok，result 为空数组。 |
| invalid | query 为空字符串，假设 AssertSuntek 抛出 IllegalArgumentException，走默认异常处理。不得调用厂商。 |
| vendor-error | status 为 1，message 为模拟上游拒绝，result 为 null。 |

包装及异常映射参考本地 suntek-common 的 `fdc791ebba1ca740b1372c957176b3d748139483`，包括 common-core 的 Result.inst、Result.error、FAIL_CODE、data 的 NON_NULL 注解及 common-web 的 DefaultGlobalExceptionHandlerAdvice。未确认部署依赖版本及异常处理优先级。真实旧服务与本组假设若有差异，先用同一桩重新取证并更新契约，再比较候选。

## 批次与依赖

| 批次 | 纳入范围 | 放行前要求 |
|---|---|---|
| 0 | 全量台账核对 | 逐条处理重复与动态映射，记录环境前缀、消费方、限额和回退地址引用。 |
| 1 | 上述地点提示操作 | 完成下文各项验证后按调用方切流。 |
| 2 | 同厂商 /map/driving 和其余简单只读操作 | 每个操作单独核对 DTO、空值、错误及费用，禁止沿用前一操作的通过结论。 |
| 3 | 分页及增量读取、签名、登录和会话类操作 | 先验证凭据隔离、过期刷新、稳定排序、边界重复与中断恢复，再按厂商和消费方推进。 |
| 4 | 特殊 SDK、聚合、写操作和其他未归类映射 | 专项适配，明确幂等与未知结果处置。未验证的映射继续留在旧服务。 |

## 灰度及回切

建议以下门槛作为试点起点。上线单必须填写真实负责人、观察窗口、限额及旧路由版本，确认旧服务容量并演练回切。没有活跃消费方证据、真实旧响应或候选实现的操作禁止放行。

1. 测试负责人对比同一脱敏输入下旧服务与候选服务的响应，逐项核验 HTTP 状态、约定响应头、字段类型、业务码和数组顺序。必测样例全部通过，无未解释差异。
2. 服务负责人收集旧服务可比时段的错误率与 P95。运维负责人选择一个获准调用方，按 5%、25%、100% 逐档切流，每个请求只走一个服务。每档至少观察 30 分钟且满 100 次自然请求，低流量延长观察，禁止为了凑样本发起额外查询。
3. 若发现凭据外泄、结果不兼容或越权，立即回切。连续两个 5 分钟窗口错误率比基线上升 1 个百分点或 P95 超基线 30% 时也回切。运维负责人恢复该调用方对应的旧路由版本，确认旧实例健康及新路由不再接收请求，保留脱敏关联 ID。禁止自动重放在途调用。
4. 服务负责人核对异常结果，涉及同步时由 DataSync 负责人核对最后已提交的窗口和目标库主键。修复并重新验收后再灰度。全部批次完成，覆盖完整任务周期且旧服务无剩余调用及调度依赖，才可申请下线。
