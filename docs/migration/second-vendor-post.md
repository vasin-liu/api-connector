# 方纬统一信控只读 POST 契约

本页记录旧服务源码证据，供对照 [迁移台账](inventory.json) 和本地 HTTP 桩。基线为 suntek-system `4c16abd0f037ecfe12cd0f070336a6f7c5aa8d30` 和 suntek-common `fdc791ebba1ca740b1372c957176b3d748139483`。未访问现场或厂商。以下路径相对于 suntek-system 对应模块的 `src/main/java/com/suntek/system/thirdpart/`。

## 路口调度查询

| 位置 | 可核对的行为 |
|---|---|
| system-thirdpart 的 `controller/UnifySignalController.java` | POST /unify/signal/scheduleList，接收 JSON 请求体 UnifyScheduleVO，返回 Result 包装的调度数组。 |
| system-sdk 的 `model/vo/utcs/UnifyScheduleVO.java` | siteCode、dayTime、timeInterval 均为字符串。siteCode 标注 NotNull，其他两个可省略。旧 Controller 未标注 Valid，不能凭注解推断现场缺参状态码。 |
| system-thirdpart 的 `client/utcs/UnifySignalClient.java` 和 `client/base/BaseClient.java` | 向实例相对路径 /utcs/basscheduleinfo/getschedulelist 发 POST，BaseClient.postHttpRequest 序列化 VO，使用 application/json 与 UTF-8。conn 为空，该操作未传专用认证头、查询参数或签名。 |
| system-thirdpart 的 `client/utcs/UnifySignalBaseResult.java` 和 `client/base/BaseResult.java` | code 读取为字符串，与 common-core 的 Result.SUCCESSFUL_CODE 即字符串 200 相等时返回业务码 200，其他值返回业务码 400。msg 映射为 message，obj 映射为 data，备用字段为 data。 |
| system-thirdpart 的 `client/utcs/UnifySignalInvokeService.java` | 实例代码 UNIFY_SIGNAL_SERVICE。成功且列表非空时，逐项以请求 siteCode 覆盖厂商 siteCode。失败时不补值。 |

common-core 的 `com/suntek/common/core/base/Result.java` 中，Result.inst 仅在成功且消息为空时使用“处理成功”。失败仍传递原列表，data 为 null 时通过 NON_NULL 省略。

### 脱敏对照

请求示例仅包含必填字段，另可指定 dayTime 和 timeInterval（如 07:30）。

```json
{"siteCode":"demo-01"}
```

模拟上游返回下列内容时，消费方应看到 data 首项的 siteCode 为 demo-01。

```json
{"code":"200","msg":"ok","obj":[{"siteCode":"upstream","scheduleName":"示例调度","seqNo":1,"isScheduleRun":true,"dayPlanList":[]}]}
```

字段依据为 system-sdk 的 `model/dto/utcs/UnifyScheduleDTO.java`。其余字段包括 scheduleWeeks、scheduleDays、scheduleMonths、scheduleNameTxt、dayPlanCode 和 scheduleCode。dayPlanList 的元素对应 UnifyDayPlanDTO，含 dayPlanCode、controlName、dayPlanName、planCode、dayPlanTime、cycleTime、isDayPlanRun 和 cycleConfig。后者的 UnifyCycleConfigDTO 含原拼写 minCycleTimie1、minCycleTimie2、minCycleTimie3。切流前需核实嵌套字段默认值、空值和布尔字段命名。

## 同厂商可选对照

同一 Controller 的 POST /unify/signal/planInfoList 使用 UnifyPlanInfoVO，仅包含 siteCode。UnifySignalClient 请求 POST /utcs/basplan/getplaninfo，仍使用上述响应封装。UnifySignalInvokeService 直接返回结果，不执行调度列表的 siteCode 补值。两条查询均不应与控制类操作 changeStatusControl 混用。
