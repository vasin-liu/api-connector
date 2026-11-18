# Proposal

## Why

禹好办 `YuhaobanClient.getExteriorAuthUser` 还没有协议门禁。v1.2 的 `x-yhb-signature` 是 `timestamp + appSecret + nonce + timestamp` 的 SHA-256 大写十六进制，`timestamp` 是 epoch 秒；`Authorization` 另带调用方传入的 Bearer。默认扩展参数是 v2，不签名。地铁门禁已经有 `hasher.sha256` 和 `{ now: epochSeconds }`，这条要证明同一条摘要能和明文 Bearer 头一起发出，且签名密钥不上线。

## What Changes

- 协议门禁：协议表 + Canonical YAML + FakeTransport 测试。冻结 `POST https://yuhaoban.example/webservice/api/auth/getExteriorAuthUserInfo`。请求头为 `Content-Type` `application/json`、`Authorization` `Bearer test-yhb-token`、`x-yhb-passid` `test-pass`、`x-yhb-timestamp`、`x-yhb-nonce`、`x-yhb-signature`。body 是 `{}`。`timestamp` 来自已有的 `{ now: epochSeconds }`。`nonce` 来自已有的 `{ generate: nonce }`。`signature` 是上述拼接的大写十六进制 SHA-256，密钥是合成 `test-yhb-secret`。Flow 不算 SHA-256。
- 无登录。Bearer 在业务 Flow 里从 credential 赋到 EXECUTION，请求头用已有的 `prefix: "Bearer "` 与 sink `AUTHORIZATION`。HTTP 503 选择 `RETRY_FLOW`。认证 Flow 不发 HTTP，只重新取秒级时间戳和 nonce 并重算签名。下一次 POST 的 `timestamp`、`nonce`、`signature` 必须与第一次不同；URL、`Authorization`、`x-yhb-passid`、`Content-Type` 和 body 保持不变。HTTP 200 选择 SUCCESS，响应体保持 FakeTransport 返回的字节。
- 不新增 pipeline 节点，不改 `{ now: epochSeconds }`。签名原文由已有的 `canonicalizer.concat` 提供，`test-yhb-secret` 以 sink `HASH` 进入该 concat。`hasher.sha256` 使用已有的 `hex-upper`。
- `test-yhb-secret` 不出现在 header、query、body、DecisionTrace 和异常里。`test-yhb-token` 只出现在 `Authorization`。`test-pass` 只出现在 `x-yhb-passid`。后两者不出现在 DecisionTrace 和异常里。
- **不做**：默认 v2（毫秒时间戳、10 位数字 nonce、不签名）；响应用户解析；`RandomUtil.randomInt` 的 nonce；抄录 appId、appSecret、调用方 token 和生产 URL；Host / Catalog / Groovy；讯飞 WebSocket；真外网；生产密钥入库。

## Capabilities

### New Capabilities

- （无。）

### Modified Capabilities

- `protocol-validation`: 禹好办 v1.2 取当前用户的 Canonical Definition + FakeTransport 门禁（epoch 秒、可注入 nonce、无密钥 SHA-256 大写十六进制、Bearer 上线、签名密钥不上线、503 后重建签名）。

## Impact

- Runtime: 不改目录。复用 `hasher.sha256`、`canonicalizer.concat`、`{ now: epochSeconds }`、`{ generate: nonce }`，以及 header 的 `secretVar` / `prefix` / sink `AUTHORIZATION`。
- Docs: `docs/design/v2.7-protocols/yuhaoban.md` 与 `yuhaoban.yaml`。真相源是 `YuhaobanClient.withHeader`、`SignUtils.getSignature` 和 `YuhaobanClientExtendParam`（`apiVersion=v1.2` 才签名）。考古引用，不引入该客户端。
- Tests: 新 FakeTransport 协议测试。既有文心、高德、IDPS、华为、大华、Artemis、PMS、科拓、数运、中电科、大华 TCPL、全运会 GPS、全运会地铁门禁保持全绿。
- Credentials: 夹具使用合成 Bearer、合成 appSecret 与合成 pass id。生产主机和密钥不入库。
