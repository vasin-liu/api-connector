# DataSync 主动拉取接入基线

只读核对 `traffic-brain-datasync@cdd7e6806c4f0408fc5756aca0ef3de04d83653a`。文件均相对该仓库，行号对应工作树中的跟踪文件。此次未启动服务或运行跨仓库联调。接口草案见[产品架构](../design/product-architecture.md)。

## 已有行为与证据

Java 路径以各模块的 `src/main/java/com/suntek/datasync/` 为起点。

| 问题 | 来源 | 结论 |
|---|---|---|
| HTTP Reader 如何取数 | datasync-plugin-http 的 `plugin/http/HttpReader.java:29–113` | 注册接收路径，读取 HttpInboundRecordIterator。split 按入站线程拆分，写入回调按记录令牌确认入站事件。没有对远端查询翻页的循环。 |
| 写入何时确认 | datasync-engine 的 `engine/runner/JobRunner.java:161,262–285` | 注册批写回调。正常完成先 finishWriters，再记录成功，随后推进增量值。单条入站确认不能证明查询页已经持久化。 |
| 增量如何开启 | 同模块 `engine/job/IncrementalWatermarkHelper.java:13–29` 和 `engine/runner/JobRunner.java:188–189,400` | 非流式任务配置 syncMode=incremental 和 incrementColumn 后跟踪读取记录的最大值。 |
| 断点如何保存 | 同模块 `engine/job/IncrementalWatermarkTracker.java:31–43`、`engine/runner/JobRunner.java:473–483`、`engine/state/JobStateManager.java:165–201` | 有最大值才尝试推进配置快照中的 incrementValue。该值无法同时描述固定窗口两端与页游标。任务成功和水位写入之间存在重启重读的可能。 |

现有测试入口包括 datasync-plugin-http 的 `HttpEndpointRegistryTest.java:25,59,95,137` 与 `HttpWriterTest.java:87`。入站读取和 HTTP 写出需要保留。上述证据尚不能证明主动分页及断点恢复可用。

## 首批拟议实现

1. DataSync 增加独立批式 Reader，通过标准查询入口传入实例、操作、参数和分页信息。首批单分片顺序读取，避免多个分片从同一游标出发。Web 校验权限和操作能力，屏蔽厂商签名、会话与游标转换。未知能力或错误响应立即失败。
2. FULL 从第一页开始。INCREMENTAL 固定 UTC 窗口 [start,end)，按上游精度转换，必要时向前重叠。每次仅发一页，依照 hasNext 翻页。缺少后续游标、游标循环、超出页数上限均视为失败。空页仍应检查 hasNext。
3. DataSync 按任务、实例、操作、过滤条件版本保存窗口和已确认的下一页游标。页可跨多个写批次。只有所有目标均已持久提交、所有记录有明确处理结果且前序页已确认，才能推进页进度。若 Writer 只在任务结束才提交，重启必须重读整个窗口。首批建议先用此方式，要求目标端幂等。
4. 游标失效时清除页进度，沿用原窗口重读。仅在末页和所有目标成功后提交窗口终点，空窗口同样处理。新增窗口状态与现有最大值机制二选一，禁止同时写水位。水位写入失败需可见且可重试。没有稳定键、快照或可复现排序时，单独记录漏读风险并阻止无损切换声明。

## 联调验收

| 样例 | 验证 |
|---|---|
| 全量跨三页，末页为空 | 主键集合与固定源一致，最后一页停止 |
| 时间边界相同、迟到记录、空窗口 | 相邻窗口合并无漏读，重叠记录幂等，空窗口成功后推进 |
| 页面跨写批次，第二目标写入失败 | 不推进未确认页或窗口，重启补齐后各目标一致 |
| 游标失效或写完后未保存状态即重启 | 固定窗口回放，验证重复输入不会产生重复业务结果 |
| 返回重复游标、超时、认证或解密错误 | 任务明确失败，保留上次已提交进度 |
