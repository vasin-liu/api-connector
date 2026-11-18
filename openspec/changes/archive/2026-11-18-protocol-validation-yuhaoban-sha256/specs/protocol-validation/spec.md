# Spec Delta

## ADDED Requirements

### Requirement: Yuhaoban signature matches the published SHA-256
The system SHALL POST the published Yuhaoban user path so that header `x-yhb-signature` is the uppercase hexadecimal SHA-256 of the timestamp, the app secret, the nonce, and that same timestamp, joined with an empty separator. Flow MUST NOT hash. FakeTransport MUST NOT call the public internet.

#### Scenario: First POST carries the frozen signature
- **WHEN** the clock instant is `1700000000000` ms and the nonce source yields `1`
- **THEN** the request is `POST https://yuhaoban.example/webservice/api/auth/getExteriorAuthUserInfo` with body `{}`, headers `Content-Type` `application/json`, `Authorization` `Bearer test-yhb-token`, `x-yhb-passid` `test-pass`, `x-yhb-timestamp` `1700000000`, `x-yhb-nonce` `1`, and `x-yhb-signature` `4E574356C4D24FBE53ED0CAE9CFDAE4BB4B9405F95778A4C87EDBBF31E32E367`

### Requirement: Yuhaoban hash stays inside the pipeline catalog
The signature MUST be `hasher.sha256` with encoding `hex-upper`, over `canonicalizer.concat` with an empty separator. The concat parts are the timestamp, the app secret admitted with sink `HASH`, the nonce, and the timestamp again. Flow MUST only assign and choose transitions.

#### Scenario: Catalog nodes produce the signature
- **WHEN** the definition builds the Yuhaoban signature
- **THEN** the digest comes from `hasher.sha256` and Flow does not compute SHA-256

### Requirement: Yuhaoban bearer is a separate header
Header `Authorization` MUST be `Bearer test-yhb-token`. That token MUST NOT be an input of the SHA-256.

#### Scenario: Bearer is not the digest secret
- **WHEN** the signed POST is sent
- **THEN** `Authorization` is `Bearer test-yhb-token` and the SHA-256 input is the app secret, not `test-yhb-token`

### Requirement: Yuhaoban retry rebuilds timestamp, nonce, and signature
HTTP 503 MUST select `RETRY_FLOW`. The authentication flow MUST assign a new epoch-second timestamp and a new nonce, MUST recompute the signature, and MUST NOT send HTTP. The following POST MUST differ in `x-yhb-timestamp`, `x-yhb-nonce`, and `x-yhb-signature`. The URL, `Authorization`, `x-yhb-passid`, `Content-Type`, and body MUST stay unchanged.

#### Scenario: Second POST uses the next second and nonce
- **WHEN** the first POST returns 503 and the next clock instant is `1700000002000` ms with nonce `2`
- **THEN** authentication sends no HTTP, and the following POST keeps the URL, body `{}`, `Content-Type` `application/json`, `Authorization` `Bearer test-yhb-token`, and `x-yhb-passid` `test-pass`, with `x-yhb-timestamp` `1700000002`, `x-yhb-nonce` `2`, and `x-yhb-signature` `B326E9234DB9ADBA8FC3E44FBE44D838EBE301C3D9E0A4D7631F7583122173D9`

### Requirement: Yuhaoban success leaves the response bytes
HTTP 200 MUST select SUCCESS. The response body MUST remain the bytes FakeTransport returned.

#### Scenario: Success body is not rewritten
- **WHEN** FakeTransport returns 200 with body `{"ok":true}`
- **THEN** the outcome is SUCCESS and the result body equals those bytes

### Requirement: Yuhaoban app secret stays off the wire
The app secret MUST be absent from outbound headers, body, and query, and from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: App secret never appears on the wire
- **WHEN** the signed POST is sent
- **THEN** no query, header, or body contains `test-yhb-secret`, and DecisionTrace and exception messages do not contain it

### Requirement: Yuhaoban bearer stays out of the trace
`test-yhb-token` MUST appear only in `Authorization`. It MUST be absent from every other header, the body, the query, DecisionTrace, and exception messages.

#### Scenario: Bearer is only the Authorization value
- **WHEN** the signed POST is sent
- **THEN** `Authorization` is `Bearer test-yhb-token`, no other header, query, or body contains `test-yhb-token`, and DecisionTrace and exception messages do not contain it

### Requirement: Yuhaoban pass id stays out of the trace
`test-pass` MUST appear as `x-yhb-passid` and MUST be absent from DecisionTrace and exception messages.

#### Scenario: Pass id is only the pass header
- **WHEN** the signed POST is sent
- **THEN** `x-yhb-passid` is `test-pass`, and DecisionTrace and exception messages do not contain `test-pass`
