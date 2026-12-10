# Artemis 剩余车位查询配置试点

在仓库根目录使用 JDK 21 执行。

```powershell
mvn -pl api-connector-runtime -am '-Dtest=ArtemisParkingConfigTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

验收命令读取同目录的 `hikvision-artemis-parking.yaml`，用 `Phase0ApiClient.loadPublished` 发布定义，通过 `ApiClient.execute` 查询本地模拟器。测试使用合成凭据，无需 Artemis SDK。

调用入口提供网关基址 `baseUrl`，使用 `JsonBytes` 将调用参数 `parkSyscode` 编码为含该字段的 JSON，再将编码结果作为执行变量 `bodyJson`。定义从 `secret/hikvision-artemis-parking/access-key` 和 `secret/hikvision-artemis-parking/secret-key` 解析凭据。发送与摘要管道读取同一份 `bodyJson`，结果从厂商响应的 `data` 解析。

验收覆盖两个停车场编号，其中一个包含引号。试点入口在装载定义前要求显式提供签名密钥，在执行前检查网关基址，缺失时零发送。显式检查适用于试点入口，因为 Phase 0 客户端会为未设置的凭据填入测试默认值。验签失败返回 HTTP 401 和脱敏诊断。响应超时返回 `UNKNOWN_OUTCOME`，模拟器只收到一次请求。

真实网关仍需抽验 HTTPS 证书链、网关验签和 `Content-MD5` 兼容性。
