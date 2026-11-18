# Yuhaoban SHA-256 header sign — protocol table

Canonical Definition: [`yuhaoban.yaml`](yuhaoban.yaml).  
Sources: `system-thirdpart` `com.suntek.system.thirdpart.client.yuhaoban.YuhaobanClient.withHeader`, `SignUtils.getSignature`, and `YuhaobanClientExtendParam` (`apiVersion=v1.2`). Old Java Catalog/AuthProvider is gone.

**No production secrets.** Tests use `test-yhb-token` / `test-yhb-secret` / `test-pass` only. Do not copy the host, app id, app secret, or caller token from live config.

## Endpoint

| Field | Value |
|-------|--------|
| Base URL | `https://yuhaoban.example` (FakeTransport only) |
| Method | `POST` |
| Path | `/webservice/api/auth/getExteriorAuthUserInfo` |
| Auth profile (YAML) | `yuhaoban-sha256-v1` |
| Body | `{}` |
| Content-Type | `application/json` |

## Headers

| Name | In SHA-256 material? | Source | Fixture r1 / r2 |
|------|----------------------|--------|-----------------|
| `Content-Type` | **no** | literal | `application/json` |
| `Authorization` | **no** | caller token + `Bearer ` prefix | `Bearer test-yhb-token` |
| `x-yhb-passid` | **no** | literal | `test-pass` |
| `x-yhb-timestamp` | **yes** | `{ now: epochSeconds }` | `1700000000` then `1700000002` |
| `x-yhb-nonce` | **yes** | `{ generate: nonce }` | `1` then `2` |
| `x-yhb-signature` | **NO — digest** | `hasher.sha256` uppercase hex | see vector |

`appSecret` is HASH material only. It MUST NOT appear as a header, query, or body field. The Bearer token is a separate credential and MUST NOT enter the SHA-256 preimage.

## Signed material

1. Concatenate UTF-8 strings with an **empty** separator: `timestamp` + `appSecret` + `nonce` + `timestamp`.
2. SHA-256 over those bytes (JDK `MessageDigest` SHA-256, same call shape as `SignUtils.getSHA256Str`).
3. Emit **uppercase** hexadecimal (32 bytes → 64 hex chars).

Pipeline: `canonicalizer.concat` (`separator: ""`, secret part sink `HASH`) then `hasher.sha256` (`encoding: hex-upper`). Flow MUST NOT hash.

### Known test vector (FakeTransport only)

| Send | Preimage | `x-yhb-signature` |
|------|----------|-------------------|
| r1 | `1700000000test-yhb-secret11700000000` | `4E574356C4D24FBE53ED0CAE9CFDAE4BB4B9405F95778A4C87EDBBF31E32E367` |
| r2 | `1700000002test-yhb-secret21700000002` | `B326E9234DB9ADBA8FC3E44FBE44D838EBE301C3D9E0A4D7631F7583122173D9` |

Lowercase of the r1 digest MUST NOT be `x-yhb-signature`.

Clock: `1700000000000` then `1700000002000` (epoch millis). Seconds are those values divided by 1000, truncated toward zero. Nonce: `1` then `2`.

## Replay / freshness

No Session login hop. YAML uses **timestamp + nonce refresh + `RETRY_FLOW`**:

1. Business: bind Bearer → stamp → nonce → sign pipeline → POST (already signed).
2. FakeTransport returns **503**.
3. `RETRY_FLOW` runs authentication, which re-stamps, generates a new nonce, and re-SHA-256s with **zero** authentication HTTP; the Bearer on EXECUTION is kept; the business template is rebuilt (not a byte clone of send 1).
4. Second POST differs in `x-yhb-timestamp`, `x-yhb-nonce`, and `x-yhb-signature`. URL, `Authorization`, `x-yhb-passid`, `Content-Type`, and body stay unchanged.

## Assumptions

| Topic | Frozen here | Unverified vs live Yuhaoban |
|-------|-------------|-----------------------------|
| Version | Explicit `v1.2` (signs) | Default extParam is `v2` (no signature) |
| Timestamp unit | Epoch seconds | Same as `now / 1000L` for v1.2 |
| Nonce | Injectable `generate: nonce` | Live `RandomUtil.randomInt(1, 99)` |
| Body | UTF-8 `{}` | Same as JSON of empty map |
| Response | Body bytes unchanged | Live nested user DTO parsing |

## Out of scope

Default v2 (millis timestamp, 10-digit nonce, no signature), response user parsing, `RandomUtil.randomInt` nonce, copying production host / app id / app secret / caller token, Host / Catalog / Groovy, 讯飞 WebSocket, public internet, production secrets.

## FakeTransport script (acceptance)

| Send | Freshness | SHA-256 |
|------|-----------|---------|
| r1 | `x-yhb-timestamp=1700000000`, `x-yhb-nonce=1` | r1 digest above |
| r2 (after 503 + `RETRY_FLOW`) | `x-yhb-timestamp=1700000002`, `x-yhb-nonce=2` | r2 digest above |

r2 is a new `RawHttpRequest` instance; r1 bytes are not cloned. Authentication HTTP count is zero. HTTP 200 with body `{"ok":true}` returns SUCCESS and those same bytes.
