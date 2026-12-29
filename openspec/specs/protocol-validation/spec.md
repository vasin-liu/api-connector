# protocol-validation Specification

## Purpose

Phase 0 follow-on gate for real vendor protocols: Canonical Definitions plus FakeTransport tests for Wenxin OAuth token-in-query and Gaode traffic sorted-query HMAC. Gaps must become OpenSpec updates, not implicit Runtime, Groovy, or Catalog code.

## Requirements

### Requirement: Wenxin OAuth token-in-query executes as a published definition
The system SHALL compile and execute a Canonical Definition for Baidu Wenxin client-credentials token exchange that stores the token in SESSION and attaches it as the `access_token` query parameter on the rebuilt business request. FakeTransport tests MUST NOT call the public internet. Secrets MUST be absent from DecisionTrace and exception messages.

#### Scenario: First business 401 then token then replay
- **WHEN** a Wenxin business request is sent without a session token and the FakeTransport returns 401
- **THEN** the authentication flow calls the token endpoint once, generation increments, and the replayed business request includes `access_token` in the query

#### Scenario: Valid session skips token endpoint
- **WHEN** a second execution reuses a still-valid Wenxin session
- **THEN** FakeTransport records zero token-endpoint calls and one business call

#### Scenario: Failed token exchange does not storm
- **WHEN** the token endpoint always fails
- **THEN** shared failure plus cooldown prevent a second token call from a follow-up execute during cooldown

### Requirement: Gaode traffic sorted-query HMAC rebuilds on replay
The system SHALL compile and execute a Canonical Definition for Gaode traffic HMAC over a canonical string of **sorted query parameters**. Replay and challenge (or timestamp refresh) MUST re-render the template and recompute HMAC; the second outbound query MUST NOT clone the first request bytes.

#### Scenario: Two sends differ in timestamp and digest
- **WHEN** FakeTransport returns a challenge or retry that triggers rebuild of the Gaode business request
- **THEN** the second outbound query string has a different timestamp (or equivalent freshness field) and a different HMAC digest than the first

#### Scenario: HMAC never runs in Flow
- **WHEN** the Gaode definition computes the digest
- **THEN** sorting, concat, and HMAC are pipeline nodes; Flow only assigns variables and chooses transitions

### Requirement: IDPS header AK/SK executes as a published definition
The system SHALL compile and execute a Canonical Definition for IDPS `aksk_hmac_sha256` that signs a seven-line envelope (algorithm, access key, ISO-offset timestamp, HTTP method, URI path, RFC3986 canonical query, client nonce) with HMAC-SHA256 and sends the digest plus freshness fields as `X-Auth-*` headers.

#### Scenario: The IDPS signed definition runs
- **WHEN** the IDPS signed definition runs
- **THEN** FakeTransport tests MUST NOT call the public internet. Secret key material MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The outbound query string MAY remain unencoded even when the canonical query is percent-encoded.

#### Scenario: Two sends differ in timestamp, nonce, and digest
- **WHEN** FakeTransport returns a status that triggers `RETRY_FLOW` of the IDPS business request
- **THEN** the second outbound request is a new instance (not a clone of the first bytes) and MUST differ in `X-Auth-Timestamp`, `X-Auth-SnowflakeID`, and `X-Auth-Signature`

#### Scenario: Canonical query is RFC3986 then sorted
- **WHEN** the IDPS definition signs a query map whose values include a character that RFC3986 percent-encodes
- **THEN** the HMAC envelope's query line contains the encoded form (for example space as `%20`) while the outbound URL query MAY still carry the unencoded value

#### Scenario: HMAC signs the envelope not the query substring
- **WHEN** the IDPS definition computes the digest
- **THEN** HMAC input bytes are the full seven-line envelope joined by U+000A, not the canonical query string alone, and Flow MUST NOT sort, encode, or HMAC

#### Scenario: Unknown vendor node is rejected
- **WHEN** a definition references a pipeline node type that is not in the built-in catalog (including any `canonicalizer.aksk-*` vendor type that is not catalogued)
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Huawei IVS cookie session executes as a published definition
The system SHALL compile and execute a Canonical Definition for Huawei IVS1800 login that posts JSON `userName` and `password` to the login path, treats JSONPath `$.resultCode` equal to `"0"` as authentication success, accepts `Set-Cookie` into the session cookie store, and attaches those cookies on the rebuilt business request.

#### Scenario: The IVS1800 login definition runs
- **WHEN** the IVS1800 login definition runs
- **THEN** The business request MUST NOT send an Authorization header or a session token query/header. FakeTransport tests MUST NOT call the public internet. Cookie values and password material MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git.

#### Scenario: First business 401 then login then cookie replay
- **WHEN** a Huawei business request is sent without a session cookie and FakeTransport returns 401
- **THEN** the authentication flow calls the login endpoint once, generation increments, and the replayed business request includes `Cookie` with `JSESSIONID` from the cookie store and MUST NOT include `Authorization`

#### Scenario: Valid cookie session skips login
- **WHEN** a second execution reuses a still-valid Huawei session
- **THEN** FakeTransport records zero login-endpoint calls and one business call that still carries `JSESSIONID` from the store

#### Scenario: Failed login does not storm
- **WHEN** login always returns HTTP 200 with `resultCode` other than `"0"`
- **THEN** shared failure plus cooldown prevent a second login call from a follow-up execute during cooldown, and no `JSESSIONID` is stored

#### Scenario: Cookie is not copied from the raw login body
- **WHEN** login succeeds with `Set-Cookie: JSESSIONID=…` and a JSON body that also contains some session-looking field
- **THEN** the outbound business `Cookie` header is built only from the cookie store and MUST NOT take a cookie value from the JSON body

### Requirement: DaHua nested-MD5 authorize executes as a published definition
The system SHALL compile and execute a Canonical Definition for 大华交警视频云 authorize.

#### Scenario: The Dahua authorization definition runs
- **WHEN** the Dahua authorization definition runs
- **THEN** The system SHALL compile and execute a Canonical Definition for 大华交警视频云 authorize that: (1) posts `{userName, clientType}` with frozen `clientType=web` and login headers `Content-Type: application/json;charset=UTF-8` plus `X-Api-Version: V1.0` to `/videoService/accounts/authorize`, using two `type: secret` credentials for username and password, treats HTTP **401** when `$.randomKey` and `$.realm` exist and `$.encryptType` equals `MD5` as challenge hop (`CONTINUE`), then binds `realm` / `randomKey` / `encryptType` in **following EXTRACT steps**; (2) computes signature with nested MD5 for the **no-`method`-key** branch from `TrafficDaHuaUtils.calculateSign` inside Pipeline (`canonicalizer.concat` with `HASH` for both secrets + `hasher.md5` on bytes); (3) posts the signed body including `signature`, `randomKey`, `encryptType`, and `expiredTime=86400` to the same authorize path; (4) stores `$.token` in `session.token` and attaches it as header `X-Subject-Token` with sink `HEADER` on the rebuilt business request. FakeTransport tests MUST NOT call the public internet. Password, username, and token material MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. RSA and `method=simple` / blank-method branches are out of scope. Challenge fixture `realm` MUST be non-blank.

#### Scenario: First business 401 then two-hop auth then token replay
- **WHEN** a DaHua business request is sent without a session token and FakeTransport returns 401
- **THEN** authentication performs exactly one challenge authorize (HTTP 401 body) and one token authorize (HTTP 200 with token), generation increments, and the replayed business request includes `X-Subject-Token` equal to the stored token

#### Scenario: Valid session skips authorize
- **WHEN** a second execution reuses a still-valid DaHua session
- **THEN** FakeTransport records zero authorize-endpoint calls and one business call that still carries `X-Subject-Token`

#### Scenario: Failed challenge hop does not storm
- **WHEN** the challenge authorize always returns 401 without `randomKey`
- **THEN** shared failure plus cooldown prevent a second authorize storm from a follow-up execute during cooldown, and no token is stored

#### Scenario: Signature matches nested MD5 fixture
- **WHEN** FakeTransport challenge returns fixed non-blank `realm` / `randomKey` / `encryptType=MD5` without a `method` key and credentials are the published fixtures
- **THEN** the token authorize request body `signature` equals the lowercase nested-MD5 digest published in the protocol table

#### Scenario: MD5 never runs in Flow
- **WHEN** the DaHua definition computes the signature
- **THEN** nested MD5 steps are pipeline concat + `hasher.md5` nodes; Flow only assigns, extracts, and chooses transitions

### Requirement: Hikvision Artemis GET AK/SK executes as a published definition
The system SHALL compile and execute a Canonical Definition for Hikvision Artemis GET that signs `SignUtil` StringToSign with HMAC-SHA256 and sends the Base64 digest plus freshness fields as `X-Ca-*` headers.

#### Scenario: The Artemis GET definition runs
- **WHEN** the Artemis GET definition runs
- **THEN** StringToSign for this gate is the frozen GET shape: `METHOD` uppercase, then `Accept` value, then `Content-Type` value (no `Content-MD5`, no `Date`), then signed-header lines `X-Ca-Key:{ak}`, `X-Ca-Nonce:{nonce}`, `X-Ca-Timestamp:{epochMillis}` each `Name:value` plus U+000A, then resource `path?` plus query pairs sorted by key with encoding `none`. HMAC MUST use encoding `base64`. Canonicalization and HMAC MUST be pipeline nodes (`canonicalizer.sorted-query`, `canonicalizer.concat`, `signer.hmac-sha256`); Flow only assigns, binds credentials, and chooses transitions. FakeTransport tests MUST NOT call the public internet. Secret **key** material MUST be absent from DecisionTrace, exception messages, and outbound query/headers. Production secrets MUST NOT appear in git. The definition MUST NOT depend on `artemis-http-client` or a vendor `canonicalizer.artemis-*` node.

#### Scenario: Two sends differ in timestamp, nonce, and signature
- **WHEN** FakeTransport returns a status that triggers `RETRY_FLOW` of the Artemis GET
- **THEN** the second outbound request is a new instance (not a clone of the first bytes) and MUST differ in `X-Ca-Timestamp`, `X-Ca-Nonce`, and `X-Ca-Signature`

#### Scenario: Signature matches the published Base64 vector
- **WHEN** FakeTransport first GET uses the published fixtures (AK/SK, nonce, timestamp, path, query)
- **THEN** `X-Ca-Signature` equals the Base64 digest published in the protocol table and `X-Ca-Key` equals the fixture AK

#### Scenario: HMAC signs StringToSign not the query substring
- **WHEN** the Artemis definition computes the digest
- **THEN** HMAC input bytes are the full StringToSign (method, Accept, Content-Type, signed `X-Ca-*` lines, resource), not the canonical query string alone, and the digest is Base64 not hex

#### Scenario: SK never appears on the wire
- **WHEN** the Artemis GET is sent
- **THEN** no query, header, or body field contains the secret key, and DecisionTrace MUST NOT contain SK plaintext

#### Scenario: Unknown vendor Artemis node is rejected
- **WHEN** a definition references `canonicalizer.artemis-string-to-sign` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Hikvision Artemis POST Content-MD5 executes as a published definition
The system SHALL compile and execute a Canonical Definition, distinct from the Artemis GET definition, for Hikvision Artemis POST that signs `SignUtil` StringToSign with HMAC-SHA256 and sends the Base64 digest plus freshness fields as `X-Ca-*` headers.

#### Scenario: The Artemis POST definition runs
- **WHEN** the Artemis POST definition runs
- **THEN** The HTTP body MUST be the UTF-8 bytes of one published JSON literal. `Content-MD5` MUST be RFC 4648 Base64 of the raw MD5 of those same body bytes. StringToSign for this gate is the frozen POST shape: `METHOD` uppercase, then `Accept` value, then the `Content-MD5` value, then `Content-Type` value (no `Date`), then signed-header lines `X-Ca-Key:{ak}`, `X-Ca-Nonce:{nonce}`, `X-Ca-Timestamp:{epochMillis}` each `Name:value` plus U+000A, then resource `path?` plus query pairs sorted by key with encoding `none`. The body MUST NOT be merged into that resource. HMAC MUST use encoding `base64`. Canonicalization, MD5, and HMAC MUST be pipeline nodes (`canonicalizer.sorted-query`, `canonicalizer.concat`, `hasher.md5`, `signer.hmac-sha256`); Flow only assigns, binds credentials, and chooses transitions. The signed body MUST NOT be the JSON encoding of the execution-variable object. FakeTransport tests MUST NOT call the public internet. Secret **key** material MUST be absent from DecisionTrace, exception messages, and outbound query, headers, or body. Production secrets MUST NOT appear in git. The definition MUST NOT depend on `artemis-http-client` or a vendor `canonicalizer.artemis-*` node. The existing Artemis GET definition MUST keep compiling and MUST keep its published GET signature.

#### Scenario: Two sends differ in timestamp, nonce, and signature only
- **WHEN** FakeTransport returns a status that triggers `RETRY_FLOW` of the Artemis POST
- **THEN** the second outbound request is a new instance (not a clone of the first bytes) and MUST differ in `X-Ca-Timestamp`, `X-Ca-Nonce`, and `X-Ca-Signature`, while the body bytes and `Content-MD5` stay equal to the first send

#### Scenario: Signature and Content-MD5 match the published vectors
- **WHEN** FakeTransport first POST uses the published fixtures (AK/SK, nonce, timestamp, path, query, body)
- **THEN** `X-Ca-Signature` equals the Base64 digest published in the protocol table, `Content-MD5` equals the published Base64 MD5, and `X-Ca-Key` equals the fixture AK

#### Scenario: Content-MD5 is the MD5 of the wire body
- **WHEN** the Artemis POST is sent
- **THEN** the outbound body equals the published JSON literal, `Content-MD5` equals RFC 4648 Base64 of the raw MD5 of those body bytes, and the lowercase hex MD5 MUST NOT be sent as `Content-MD5`

#### Scenario: HMAC signs StringToSign including Content-MD5
- **WHEN** the Artemis POST definition computes the digest
- **THEN** HMAC input bytes are the full StringToSign (method, Accept, Content-MD5, Content-Type, signed `X-Ca-*` lines, resource) and the digest is Base64 not hex; the digest MUST NOT equal HMAC of the query string alone or of the body alone

#### Scenario: MD5 never runs in Flow
- **WHEN** the Artemis POST definition computes `Content-MD5`
- **THEN** the hash is a `hasher.md5` node with encoding `base64` over concat bytes of the body literal; Flow MUST NOT compute MD5

#### Scenario: SK never appears on the wire
- **WHEN** the Artemis POST is sent
- **THEN** no query, header, or body field contains the secret key, and DecisionTrace MUST NOT contain SK plaintext

#### Scenario: Unknown vendor Artemis node is rejected
- **WHEN** a definition references `canonicalizer.artemis-string-to-sign` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Hikvision PMS download token executes as a published definition
The system SHALL compile and execute a Canonical Definition, distinct from the Artemis definitions, for Hikvision PMS 下行 token: the `token` query parameter is the **uppercase** hexadecimal MD5 over the concatenation of the request URI path (no host, no query), the exact wire body bytes, and the secret key.

#### Scenario: The PMS download definition runs
- **WHEN** the PMS download definition runs
- **THEN** The hashed body bytes MUST be the bytes actually sent. The MD5 MUST be a `hasher.md5` node with encoding `hex-upper` fed by `canonicalizer.concat`; Flow MUST NOT compute MD5 or uppercase strings. The body MUST be the UTF-8 bytes of compact JSON `{"appkey":"<appkey>"}`, where `<appkey>` is credential material for this api and MUST NOT be stored as a definition literal. FakeTransport tests MUST NOT call the public internet. Secret key material MUST be absent from DecisionTrace, exception messages, and outbound query, headers, or body. The appkey credential MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor `canonicalizer.*` node. The existing Artemis GET and POST definitions MUST keep compiling and MUST keep their published signatures.

#### Scenario: Token and body match the published vectors
- **WHEN** FakeTransport first POST uses the published fixtures (appkey credential, secret key, path)
- **THEN** the outbound query `token` equals `EDAA4B3136EA75DF9A435C95B920DD9E` and the outbound body equals `{"appkey":"test-ak"}`

#### Scenario: Token is the uppercase MD5 of the wire material
- **WHEN** the PMS request is sent
- **THEN** `token` equals uppercase hex MD5 of URI-path + wire body bytes + secret, and MUST NOT be the lowercase hex digest or any Base64 form

#### Scenario: Deterministic replay keeps token and body
- **WHEN** FakeTransport returns 503 and the replay policy re-sends the PMS request
- **THEN** the second outbound request is a new instance whose body bytes and `token` equal the first send, with no freshness rebuild (the token is a deterministic function of URI path and body)

#### Scenario: MD5 never runs in Flow
- **WHEN** the PMS definition computes the token
- **THEN** the digest is a `hasher.md5` `encoding: hex-upper` node over concat bytes of path + the exact wire body bytes + secret key, the secret key is admitted via sink `HASH`, the appkey is admitted via sink `BODY` on the body producer, and Flow only assigns variables and chooses transitions

#### Scenario: Appkey is a credential, not a literal
- **WHEN** the PMS body is built
- **THEN** the `appkey` field equals the resolved credential `test-ak` and the definition does not contain that material as a plain JSON literal

#### Scenario: SK never appears on the wire
- **WHEN** the PMS request is sent
- **THEN** no query, header, or body field contains the secret key, and DecisionTrace MUST NOT contain SK plaintext

#### Scenario: Unknown vendor PMS node is rejected
- **WHEN** a definition references `canonicalizer.pms-token` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Keytop body key matches the published MD5
The system SHALL send the published Keytop POST so that JSON field `key` is the uppercase hexadecimal MD5 of the signed material. That material is the published fields as unescaped `key=value` pairs, sorted by key, joined with `&`, omitting `appId` and `key`, then `&` and the secret. Flow MUST NOT sort or hash. FakeTransport MUST NOT call the public internet.

#### Scenario: Body key matches the published vector
- **WHEN** FakeTransport receives the first Keytop POST
- **THEN** the path is `/api/wec/GetFreeSpaceNum`, the body contains the published fields including `appId`, and JSON field `key` equals `B19F7863ADCC8B5442A757AC7B90F6AC`

#### Scenario: Signed material excludes appId and key
- **WHEN** the Keytop signature is computed
- **THEN** the signed material is `amount=100&freeDetail=[{"code":"","money":100,"time":0,"type":0}]&freeMoney=100&freeTime=0&orderNo=闽C12345&outOrderNo=T20200306124536001&parkId=1000001&payMethod=6&paySource=85d15350778b11e9bbaa506b4b2f6421&payTime=2020-03-06 10:57:22&payType=1006&payableAmount=200&paymentExt={"deviceNo":"123456"}&reqId=5be4e3e6d5704a7d91ccbd9731d970f5&ts=1583744086841&EED96C219E83450A` and `key` MUST NOT be the lowercase hex digest

#### Scenario: Fixed fields replay with the same body
- **WHEN** FakeTransport returns 503 and the replay policy re-sends the Keytop request
- **THEN** the second body bytes equal the first, including the same `key`

### Requirement: Keytop MD5 stays inside the pipeline catalog
The MD5 MUST be `hasher.md5` with encoding `hex-upper`, over `canonicalizer.concat` of a `canonicalizer.sorted-query` result (`encoding: none`, excluding `appId` and `key`) and the secret admitted with sink HASH.

#### Scenario: Catalog nodes produce the digest
- **WHEN** the Keytop definition computes `key`
- **THEN** the digest is that `hasher.md5` node and Flow only assigns variables and chooses transitions

#### Scenario: Unknown vendor Keytop node is rejected
- **WHEN** a definition references `canonicalizer.keytop-sign` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Keytop secret stays off the wire
The Keytop secret MUST be absent from the outbound body, headers, and query, and from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Secret never appears on the wire
- **WHEN** the Keytop request is sent
- **THEN** no query, header, or body field contains the secret, and DecisionTrace MUST NOT contain the secret plaintext

### Requirement: Shuyun list signature matches the published SM3
The system SHALL send the published Shuyun POST so that header `signature` is the lowercase hexadecimal SM3 of the UTF-8 concatenation of app id, app secret, timestamp, and nonce with an empty separator. Flow MUST NOT hash. FakeTransport MUST NOT call the public internet.

#### Scenario: First send matches the published vector
- **WHEN** FakeTransport receives the first Shuyun POST
- **THEN** the path is `/sznszhddpt/rest/event/list`, `x-app-id` is `test-app-id`, `timestamp` is `1000`, `nonce` is `n1`, and `signature` equals `bce0b91e9ba1e45aae2ccd3341c7f5bcf0889e2b08d12ed7b3cd6dc9744c05cb`

#### Scenario: Signature is lowercase hex of the four-part string
- **WHEN** the signature is computed for timestamp `1000` and nonce `n1`
- **THEN** the hashed UTF-8 string is `test-app-idtest-app-secret1000n1` and `signature` MUST NOT equal `BCE0B91E9BA1E45AAE2CCD3341C7F5BCF0889E2B08D12ED7B3CD6DC9744C05CB`

#### Scenario: Operation headers are present and unsigned
- **WHEN** the first Shuyun POST is sent
- **THEN** the headers include `operationUserId` `1`, `operationUserName` `idps`, `operationUserCode` `idps`, and `operationAppCode` `jtdn`, and `signature` remains the four-part digest above

### Requirement: Shuyun SM3 stays inside the pipeline catalog
The SM3 digest MUST be `hasher.sm3` with encoding `hex`, over `canonicalizer.concat` with an empty separator whose parts are the app id, the app secret admitted with sink `HASH`, the timestamp, and the nonce.

#### Scenario: Catalog nodes produce the digest
- **WHEN** the Shuyun definition computes `signature`
- **THEN** the digest is that `hasher.sm3` node and Flow only assigns variables and chooses transitions

#### Scenario: Unknown vendor Shuyun node is rejected
- **WHEN** a definition references `hasher.shuyun-sm3` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Shuyun retry rebuilds timestamp, nonce, and signature
HTTP 503 MUST select `RETRY_FLOW`. The authentication flow MUST assign a new timestamp and a new nonce and MUST NOT send HTTP. The following business request MUST be a new instance whose `timestamp`, `nonce`, and `signature` differ from the first.

#### Scenario: Second send uses the next timestamp and nonce
- **WHEN** FakeTransport returns 503 and then 200
- **THEN** authentication performs zero HTTP calls, and the second business request has `timestamp` `1001`, `nonce` `n2`, and `signature` `c6261c5b5b0eb59b92993bcb8954aec24e5436e1c50b8246d80765e9733aa882`

#### Scenario: Body bytes stay fixed across the rebuild
- **WHEN** the second business request is sent
- **THEN** its body bytes equal the first body and the request instance is not the first request

### Requirement: Shuyun secret stays off the wire
The Shuyun app secret MUST be absent from the outbound headers, body, and query, and from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Secret never appears on the wire
- **WHEN** the Shuyun request is sent
- **THEN** no query, header, or body field contains `test-app-secret`, and DecisionTrace MUST NOT contain that plaintext

### Requirement: CETC collect body matches the published SM4
The system SHALL POST `/detect/third/traffic/event/collect` whose body is the compact object `{"data":"<base64>"}`. That base64 MUST be SM4/ECB/PKCS5Padding of the frozen UTF-8 plaintext. Flow MUST NOT encrypt. FakeTransport MUST NOT call the public internet.

#### Scenario: First send matches the published vector
- **WHEN** FakeTransport receives the CETC POST
- **THEN** the path is `/detect/third/traffic/event/collect`, `Content-Type` is `application/json;charset=UTF-8`, and the body equals `{"data":"ieP0Z+CKWzAf5dy1uj3EY2FPwwZbx7DOjMmmKpVCXKMYpAwXedm8DC90DHaOKE1Wyo6ohUZC405x1+UEOX8Otm1ViHmaVxXMBwKuxymJGN+q+offL+rjEC95bML/Ft41XqC/ytDCXvFPXMqkReaxNRkKTJ49FYwmwe24hp+4v6FNdDb5L5U7VGYmFm/RbdDQocEAlh+zzRK7mYVuS3edjOLrAaLF8MXjsRa/0n2q87g="}`

#### Scenario: Ciphertext is not the plaintext
- **WHEN** the body is built from the frozen plaintext
- **THEN** the UTF-8 plaintext is `{"alarmNo":"a1","alarmTime":"2026-01-01 00:00:00","deviceCode":"dev-1","factory":"test","picPath":"https://cetc.example/p","type":"98","videoPath":"https://cetc.example/v"}` and the body MUST NOT equal that plaintext

### Requirement: CETC SM4 stays inside the pipeline catalog
The ciphertext MUST be `cipher.sm4-ecb` with encoding `base64`. Its bytes input MUST be a concat of the frozen plaintext. Its key edge MUST admit the app secret with sink `ENCRYPT`. The HTTP body MUST be a concat of `{"data":"`, that base64, and `"}`, and that concat MUST be the body pipeline's bytes output.

#### Scenario: Catalog nodes produce the body
- **WHEN** the CETC definition builds the request body
- **THEN** the ciphertext comes from `cipher.sm4-ecb` and Flow only assigns variables and chooses transitions

#### Scenario: Unknown vendor CETC node is rejected
- **WHEN** a definition references `cipher.cetc-sm4` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: CETC secret stays off the wire
The CETC app secret MUST be absent from the outbound headers, body, and query, and from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Secret never appears on the wire
- **WHEN** the CETC request is sent
- **THEN** no query, header, or body field contains `test-cetc-secret`, and DecisionTrace MUST NOT contain that plaintext

### Requirement: CETC success leaves the response plaintext
HTTP 200 MUST select SUCCESS. The response body MUST remain the bytes FakeTransport returned. The runtime MUST NOT decrypt that body.

#### Scenario: Plaintext 200 succeeds
- **WHEN** FakeTransport returns 200 and `{"code":200,"msg":"ok"}`
- **THEN** the outcome is SUCCESS and the response bytes still equal `{"code":200,"msg":"ok"}`

### Requirement: Dahua TCPL login password decrypts to the published digest
The system SHALL GET `/jg/AuthPlatform/accounts/publicKey` and then POST `/jg/AuthPlatform/accounts/login`. The login `password` field MUST be unchunked Base64 of RSA/ECB/PKCS1Padding over the UTF-8 of `s2`. `s1` MUST be the lowercase MD5 of the password, and `s2` MUST be the lowercase MD5 of `userName` concatenated with `s1`. Flow MUST NOT hash or encrypt. FakeTransport MUST NOT call the public internet.

#### Scenario: Login password decrypts to s2
- **WHEN** FakeTransport returns the published SPKI and `subjectSessionId` of `test-session-id`, and the credentials are `test-user` / `test-pass`
- **THEN** `s1` is `380e5dc89564f30713ad54bf06aacea8`, `s2` is `cb2cb0b9f11b040b2a169e768d266db8`, the login path is `/jg/AuthPlatform/accounts/login`, `Content-Type` is `application/json;charset=UTF-8`, header `X-Subject-SessionId` is `test-session-id`, and the JSON fields in order are `userName`, `password`, `publicKey`, `subjectSessionId` with `userName` `test-user`, `publicKey` equal to `MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAxHBkVG6VHkLn9MZyY+/2agpxbCtJpyCo9K1tVVNXLGDS1Wtx6UyR66nsCUyJiC4pYxu4JDWm4/LsccBhupazJbIA78NV2tO1201dfJaRBfYekyQHjDONEKku6ns4c8pN4qIdUU/GwKlffWA2T3L3znAvJWozMXTy+ojiTNTrgWZDLGPr2Tg/AH6NiGGjFpQIaF/iozoU09YqNDz1/LHnPgtJsFOYI3eswvB0J6CCudjWA5jTxQ1khSqvlO5ZRI5EUogkgmb5FedMT9EJQwu7L5c99jGo2yvPwVKNVYe1Q9YslRZEpLD4W4VQNICNPt3JojQ+wMqhpWKu1uCNHZTquQIDAQAB`, and `subjectSessionId` `test-session-id`
- **THEN** Base64-decoding `password` and decrypting with RSA/ECB/PKCS1Padding and PKCS#8 private key `MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQDEcGRUbpUeQuf0xnJj7/ZqCnFsK0mnIKj0rW1VU1csYNLVa3HpTJHrqewJTImILiljG7gkNabj8uxxwGG6lrMlsgDvw1Xa07XbTV18lpEF9h6TJAeMM40QqS7qezhzyk3ioh1RT8bAqV99YDZPcvfOcC8lajMxdPL6iOJM1OuBZkMsY+vZOD8Afo2IYaMWlAhoX+KjOhTT1io0PPX8sec+C0mwU5gjd6zC8HQnoIK52NYDmNPFDWSFKq+U7llEjkRSiCSCZvkV50xP0QlDC7svlz32MajbK8/BUo1Vh7VD1iyVFkSksPhbhVA0gI0+3cmiND7AyqGlYq7W4I0dlOq5AgMBAAECggEAQW+LDFEV3VG+QNyGKGI7/FDkPXsh+sk3XuIShJTRehf6w1saQ/Pcu9sLpIFZYwK1iK0oJu+0W0SFnNLP+z7OCGWGSFgSVmWls5rO5HynbIvy3WLoHLzjZcRlu3g2cuPWFAOaroZbl7wT8gjFrquGfr8CBX2d9gCWG/zTHXLjzGN135ldMrxboDGp3iG2njHBOdX0/OJGAk8aj5n2xHx5CtTr27lCnp1s+Pxhzmjr+2BE1G+2afaem++V2gMTAgnWleuterL1q/UOQkseqlN+lxU7byhHlollnFNv/M+LIJnEDtTV9MvzSQCw78z69fOoJawuxKyPGYqqD4rKxi3XPQKBgQDhIlm8xCdNN+aZLZwdthZRn/FG5Rn7KRKYIRDB2eTk/oUlmDDpnHdAtjhXL6HcpLvWsWTE16aKDUJQT0eiFhr32NKveCwXZ6Mfqk4yZgO1IPjEuUaBlNkQHSTn11wXt7jjy2PyQSxNDn9JhdiRbpYS635MdsevmEOewEzexQbJewKBgQDfXum6PSQB5qUiYh4C/d4Hs0CAhwgP82JuJgXLk+NIZ2TyctyQuF6UGjZQylLLCm1zN430ee5bguqjSki3VSNCKLMPcAiqIi92hN84gRgaAjztTT7BFLV1x5pz1BV0ArSGNzkJp2daIYfKqRlMkAwSZh9rrtTl/stdOOnj4KIkWwKBgDyDzzs+PpIzBHkIGX6jAzzNkT1NN76bO7RIrwhsWWp0P7XrQrqIpEVwtZQ56Xg1j4gWBtAiZ1GUXs7XgJnA917HmVoxIyjnYqGQVZSWd0iopDW814bdS7tZGiJ3cPmvGLOiaCsl+ZJ84xoQMDZnU0+inUBQbTx14Tc62W7H5xshAoGAGg2b/Vj8Rix8vlHrZjXuG7/Qmi0lx5Z/uJE+w8vwCpXktFKpX0fh4CxegXXXyk7hDTtBl25RWuMeMwWLDbckcacFm5tZp15tYsmEr7Z+9SmlqZgE5chgkehCH5hxGCLoo271fCbGa0DV8dFfXgq/HbZDm++8bUcWuTzWKvocb1kCgYEAkFxsYjhpIYpWX6uO9xK5Hu40Ra8mYd28OA2xjh2e4tRRmIAngnDkCTnb82tI+OQwbH1ze5mDbGvLu3DQ6JwBVDNToVphkFBtRFO1g239nZ1X0RNbSJ8ns1mK2JvAxrkCEDFunlxnTqV0FRJE05bPGwaH8DwGq2MvX3xg2IDA3+Q=` yields the UTF-8 of `s2`

#### Scenario: Two logins do not share a ciphertext
- **WHEN** authentication runs twice with the same plaintext `s2` and the same public key
- **THEN** each `password` decrypts to the same `s2`, and the two `password` strings are not required to be equal

### Requirement: Dahua TCPL RSA stays inside the pipeline catalog
The login ciphertext MUST come from `cipher.rsa-pkcs1` with encoding `base64`. Its bytes input MUST be a concat of the `s2` hex. Its key MUST be a concat of the extracted SPKI Base64 and MUST NOT be a `secretRef`. Nested MD5 MUST be `canonicalizer.concat` plus `hasher.md5`. Flow MUST only assign, extract, and choose transitions.

#### Scenario: Catalog nodes produce the ciphertext
- **WHEN** the Dahua TCPL definition builds the login password
- **THEN** the ciphertext comes from `cipher.rsa-pkcs1` and the digests come from `hasher.md5`

#### Scenario: Unknown vendor RSA node is rejected
- **WHEN** a definition references `cipher.dahua-rsa` or another pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Dahua TCPL password stays off the wire
The password secret MUST be absent from outbound headers, body, and query, and from DecisionTrace and exception messages. The username MUST be absent from DecisionTrace and exception messages and MUST appear as the login JSON field `userName`. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Password never appears on the wire
- **WHEN** the Dahua TCPL login is sent
- **THEN** no query, header, or body field contains `test-pass`, DecisionTrace MUST NOT contain `test-pass` or `test-user`, and the body field `userName` is `test-user`

### Requirement: Dahua TCPL session replays the subject token
A business GET without a token MUST authenticate, store `$.token` as `session.token`, and replay with header `X-Subject-Token` and sink `HEADER`. A later execute with a valid session MUST NOT call the public-key or login paths. A public-key response without `publicKey` MUST fail the session and MUST NOT storm login.

#### Scenario: First business 401 then public key, login, and token replay
- **WHEN** a Dahua TCPL business GET to `/jg/tcpl/stub` is sent without a session token and FakeTransport returns 401
- **THEN** authentication performs exactly one public-key GET and one login POST, the login response token is `test-token`, generation increments, and the replayed business request includes `X-Subject-Token` equal to `test-token`

#### Scenario: Valid session skips public key and login
- **WHEN** a second execution reuses a still-valid Dahua TCPL session
- **THEN** FakeTransport records zero public-key calls, zero login calls, and one business call that still carries `X-Subject-Token`

#### Scenario: Missing public key does not storm
- **WHEN** the public-key response is HTTP 200 without a `publicKey` field
- **THEN** shared failure plus cooldown prevent a login storm from a follow-up execute during cooldown, and no token is stored

### Requirement: Protocol gaps become spec changes
If a vendor rule cannot be expressed with Canonical YAML plus the built-in pipeline catalog, implementation MUST stop and update OpenSpec rather than adding implicit orchestrator behavior, Groovy, or Java Catalog endpoints.

#### Scenario: Missing node type fails compile
- **WHEN** a definition references a pipeline node type that is not in the built-in catalog
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Qyh GPS login sign matches the published SM3
The system SHALL POST getToken so that `sign` is the lowercase SM3 of `test-user`, the login epoch millis, and the agreed key concatenated with an empty separator. Flow MUST NOT hash. FakeTransport MUST NOT call the public internet.

#### Scenario: Login body carries the frozen sign
- **WHEN** the login epoch is `1700000001000`
- **THEN** the path is `/zhjt/sportservice/basic-api/gzqyh/open/api/getToken`, the query contains `app_id=test-token-app` and `api_key=test-token-key`, `Content-Type` is `application/json;charset=UTF-8`, and the body equals `{"sign":"1a625df0ea71ff8731a498b38638987d0ad71e0bcfe1cb79e987de599a29c86f","t":1700000001000,"sysId":"test-sys"}`

### Requirement: Qyh GPS login hash stays inside the pipeline catalog
The login SM3 MUST be `hasher.sm3` with encoding `hex`, over `canonicalizer.concat` of the username, the login epoch, and the agreed key admitted with sink `HASH`. Flow MUST only assign, extract, and choose transitions.

#### Scenario: Catalog nodes produce the login sign
- **WHEN** the definition builds the getToken sign
- **THEN** the digest comes from `hasher.sm3` and Flow does not compute SM3

#### Scenario: Unknown vendor cipher is rejected
- **WHEN** a definition references `cipher.qyh-sm4`
- **THEN** compile fails with an unknown-node validation code and zero HTTP

### Requirement: Qyh GPS query sign matches the published SM3
The system SHALL POST queryGps whose body is `{"plateNo":"A12345"}`. `X-Sign` MUST be the lowercase SM3 of the percent-encoded canonical string for that request's `X-Time`. `X-Access-Token`, `X-Username`, `X-System`, and `X-Time` MUST be `test-token`, `test-user`, `test-sys`, and that epoch. Flow MUST NOT encrypt, percent-encode, or hash.

#### Scenario: Replay after login matches the published sign
- **WHEN** the business epoch is `1700000000000` and getToken has stored token `test-token`
- **THEN** the path is `/zhjt/sportservice/basic-api/gzqyh/open/api/queryGps`, the query contains `app_id=test-gps-app` and `api_key=test-gps-key`, the body equals `{"plateNo":"A12345"}`, `X-Time` is `1700000000000`, and `X-Sign` is `8da4c1ef6d160c49f7e5494c8caa76b02c677f0d795e77a914a74b81029a3647`

#### Scenario: Probe before login has no token
- **WHEN** the first queryGps is sent before a token exists
- **THEN** that request does not include `X-Access-Token` and FakeTransport's 401 selects authentication

### Requirement: Qyh GPS sign stays inside the pipeline catalog
`X-Sign` MUST be `hasher.sm3` over `canonicalizer.percent-encode` of a concat of `{"plateNo":"A12345"}&_t=`, the business epoch, `&symKey=`, and the decrypt output. The decrypt MUST be `cipher.sm4-ecb-decrypt` of the stored `result.str` with the agreed key admitted with sink `ENCRYPT`. The decrypt plaintext MUST be admitted to that concat with sink `HASH`.

#### Scenario: Catalog nodes produce X-Sign
- **WHEN** the definition builds the queryGps signature
- **THEN** the plaintext comes from `cipher.sm4-ecb-decrypt`, the encoded preimage comes from `canonicalizer.percent-encode`, and the digest comes from `hasher.sm3`

### Requirement: Qyh GPS session stores ciphertext
A token response with `success` true MUST store `$.result.token` and `$.result.str` in the session. The session MUST NOT store the decrypted symKey. The runtime MUST NOT read `timeOut`.

#### Scenario: Token response keeps the ciphertext
- **WHEN** getToken returns 200 with `success` true, `result.token` `test-token`, and `result.str` `8cd2182b020f1d459a719234394e2f06`
- **THEN** the session contains that token and that ciphertext and does not contain `symkey-fixture`

### Requirement: Qyh GPS session replays without another login
A later execute with a valid session MUST NOT call getToken. It MUST send one queryGps with token `test-token`, a new `X-Time`, and the `X-Sign` for that new epoch.

#### Scenario: Second execute skips getToken
- **WHEN** a second execute uses business epoch `1700000002000`
- **THEN** getToken is not called, queryGps is sent once, `X-Time` is `1700000002000`, and `X-Sign` is `9b4464d0f66c0b9de9d640bcfe9a5fc8126772f4533985198b85b88ea6f1675c`

### Requirement: Qyh GPS missing ciphertext fails the session
HTTP 200 whose `success` is not true, or whose `result.str` is missing, MUST fail the session and MUST NOT send a signed queryGps. A follow-up during cooldown MUST send no getToken and no queryGps.

#### Scenario: Success false does not query GPS
- **WHEN** getToken returns 200 with `success` false
- **THEN** the outcome is failure, queryGps is not signed, and a follow-up during cooldown sends no HTTP

#### Scenario: Missing str does not query GPS
- **WHEN** getToken returns 200 with `success` true and no `result.str`
- **THEN** the session stores no token and a follow-up during cooldown does not call getToken

### Requirement: Qyh GPS secrets stay off the wire
The agreed key and the decrypted symKey MUST be absent from outbound headers, body, and query, and from DecisionTrace and exception messages. `test-user` MUST appear as `X-Username` and MUST be absent from DecisionTrace and exception messages. `test-token` MUST appear as `X-Access-Token` and MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Agreed key and symKey never appear on the wire
- **WHEN** getToken and queryGps are sent
- **THEN** no query, header, or body contains `0123456789abcdeffedcba9876543210` or `symkey-fixture`, and DecisionTrace and exception messages do not contain them

#### Scenario: Username and token stay out of the trace
- **WHEN** the signed queryGps is sent
- **THEN** `X-Username` is `test-user`, `X-Access-Token` is `test-token`, and DecisionTrace and exception messages contain neither value

### Requirement: Qyh metro signature matches the published SHA-256
The system SHALL GET the published metro path so that header `signature` is the uppercase hexadecimal SHA-256 of the timestamp, the token, the nonce, and that same timestamp, joined with an empty separator. Flow MUST NOT hash. FakeTransport MUST NOT call the public internet.

#### Scenario: First GET carries the frozen signature
- **WHEN** the clock instant is `1700000000000` ms and the nonce source yields `1`
- **THEN** the request is `GET https://qyh-metro.example/jtj/in-out` with query `start_time=2026-01-01T00:00:00&end_time=2026-01-01T00:10:00`, headers `x-tif-paasid` `test-pass`, `timestamp` `1700000000`, `nonce` `1`, and `signature` `F299939FA500E157E6EBD2899F6CE9FF926D0DF0996AC73D6643C501E62317E5`, and it has no body

### Requirement: Qyh metro hash stays inside the pipeline catalog
The signature MUST be `hasher.sha256` with encoding `hex-upper`, over `canonicalizer.concat` with an empty separator. The concat parts are the timestamp, the token admitted with sink `HASH`, the nonce, and the timestamp again. Flow MUST only assign and choose transitions.

#### Scenario: Catalog nodes produce the signature
- **WHEN** the definition builds the metro signature
- **THEN** the digest comes from `hasher.sha256` and Flow does not compute SHA-256

### Requirement: Qyh metro retry rebuilds timestamp, nonce, and signature
HTTP 503 MUST select `RETRY_FLOW`. The authentication flow MUST assign a new epoch-second timestamp and a new nonce, MUST recompute the signature, and MUST NOT send HTTP. The following GET MUST differ in `timestamp`, `nonce`, and `signature`. The query MUST stay unchanged.

#### Scenario: Second GET uses the next second and nonce
- **WHEN** the first GET returns 503 and the next clock instant is `1700000002000` ms with nonce `2`
- **THEN** authentication sends no HTTP, and the following GET keeps the same query, with `timestamp` `1700000002`, `nonce` `2`, and `signature` `0B3FF5CB28670D23AA4266EF97AF9512DBB7463BE874501E10800789CF45033E`

### Requirement: Qyh metro success leaves the response bytes
HTTP 200 MUST select SUCCESS. The response body MUST remain the bytes FakeTransport returned.

#### Scenario: Success body is not rewritten
- **WHEN** FakeTransport returns 200 with body `{"ok":true}`
- **THEN** the outcome is SUCCESS and the result body equals those bytes

### Requirement: Qyh metro token stays off the wire
The metro token MUST be absent from outbound headers, body, and query, and from DecisionTrace and exception messages. `test-pass` MUST appear as `x-tif-paasid` and MUST be absent from DecisionTrace and exception messages. Production secrets MUST NOT appear in git. The definition MUST NOT depend on a vendor SDK or a vendor pipeline node.

#### Scenario: Token never appears on the wire
- **WHEN** the signed GET is sent
- **THEN** no query, header, or body contains `test-metro-token`, and DecisionTrace and exception messages do not contain it

#### Scenario: Pass id stays out of the trace
- **WHEN** the signed GET is sent
- **THEN** `x-tif-paasid` is `test-pass`, and DecisionTrace and exception messages do not contain `test-pass`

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

### Requirement: Reproducible Artemis protocol package
The Artemis protocol package SHALL provide a documented command usable locally and in CI with checked-in GET and raw JSON POST fixtures, deterministic timestamps and nonces, and synthetic credentials.

#### Scenario: Known vectors pass offline
- **WHEN** the command runs the GET and POST fixtures without a vendor connection
- **THEN** both requests and signatures match their checked-in expectations and the command exits successfully

#### Scenario: Signing mismatch produces a redacted diagnosis
- **WHEN** a negative fixture introduces a signing mismatch
- **THEN** the command exits unsuccessfully and identifies the first mismatched checkpoint without exposing the signing secret or raw signing input

### Requirement: Artemis HTTP transport verification
The protocol verification suite SHALL exercise the selected Java HTTP client through the runtime transport contract against a loopback service and verify the request observed by that service.

#### Scenario: GET and POST arrive as expected
- **WHEN** the normal runtime entry point submits the GET and raw JSON POST fixtures through the HTTP client
- **THEN** the service observes the expected method, raw path and query encoding, signed headers, and body bytes

#### Scenario: Explicit retry rebuilds a signed request
- **WHEN** the service returns a configured retryable response and the flow selects a retry that rebuilds the request
- **THEN** the service observes the expected new timestamp, nonce, and signature with the same signed payload bytes

#### Scenario: Unknown outcome respects replay policy
- **WHEN** the service receives a side-effecting request and withholds the response until the client times out
- **THEN** the runtime reports the failure and sends no second request when replay is forbidden for unknown outcomes

#### Scenario: Cancellation stops further sends
- **WHEN** the caller cancels an in-flight execution while the service holds the response
- **THEN** the runtime reports cancellation according to its existing contract and the service observes no subsequent send for the execution

### Requirement: Artemis host simulator comparison
The pilot SHALL provide a repeatable local comparison of Artemis SDK 1.1.3 and api-connector against the same simulated vendor endpoints for parking availability and monitoring point search, using synthetic fixtures.

#### Scenario: Both clients satisfy a shared endpoint contract
- **WHEN** each client invokes each of the two endpoints with the same business inputs
- **THEN** the simulator validates the target, body and signed request against the same endpoint contract
- **AND** both paths yield equivalent business results from the same response fixture

#### Scenario: Invalid signature is rejected
- **WHEN** a request has a mismatched signature or no longer matches its signed body
- **THEN** the simulator rejects the request and reports the failed check without outputting credentials or the raw signing input

### Requirement: Artemis host simulator fault verification
The pilot SHALL let callers exercise explicit retry, response timeout after receipt, and cancellation with deterministic simulator scenarios.

#### Scenario: Explicit retry generates a fresh signature
- **WHEN** the simulator sends a configured retryable response and api-connector selects a rebuild retry
- **THEN** the simulator observes a second correctly signed request with fresh timestamp and nonce and unchanged business payload

#### Scenario: Timeout and cancellation prevent an extra send
- **WHEN** the simulator records a request and holds the response while the api-connector execution times out with replay disabled or is cancelled
- **THEN** the execution reports the corresponding outcome and the simulator observes exactly one send for that execution

### Requirement: Configured Artemis parking availability query
The parking pilot SHALL load a standalone Artemis definition through the normal configuration and execution entry points. The definition SHALL accept a caller-supplied parking identifier and resolve credentials by reference.

#### Scenario: One definition serves different parking identifiers
- **WHEN** the caller loads the definition once and queries two different parking identifiers
- **THEN** the simulator validates the signed body for each identifier and the caller receives the corresponding parsed availability result

#### Scenario: Missing required configuration prevents sending
- **WHEN** the gateway configuration or required credential reference is missing
- **THEN** the entry point reports a configuration failure without sending a vendor request or disclosing credentials

### Requirement: Configured Artemis parking failures are diagnosable
The local acceptance command SHALL verify the outcomes of a simulator signature rejection and a response timeout after request receipt, using synthetic credentials.

#### Scenario: Signature failure produces a redacted result
- **WHEN** the simulator rejects the request signature
- **THEN** the result identifies the rejection without showing credentials, the raw signing input, or the signature

#### Scenario: Timeout preserves the replay policy
- **WHEN** the simulator receives the request and withholds the response while replay is disabled
- **THEN** execution reports an unknown outcome and the simulator observes one send
