# Design

## Context

See `proposal.md` for why. Truth source is `YuhaobanClient.withHeader`, `SignUtils.getSignature`, and `YuhaobanClientExtendParam` (read-only; no dependency). `useSignature()` is true only for `apiVersion` `v1.2`. That path uses epoch seconds and `timestamp + appSecret + nonce + timestamp`. The default version is `v2`: epoch millis, a 10-digit nonce, and no signature. The Bearer is the caller argument `token`. The digest key is `getAppSecret()`. `post` sends `Collections.emptyMap()` as JSON and sets `Content-Type` to Hutool `ContentType.JSON` (`application/json`).

`hasher.sha256`, `{ now: epochSeconds }`, `{ generate: nonce }`, header `prefix`, and sink `AUTHORIZATION` already exist. `RETRY_FLOW` clears FLOW and does not clear EXECUTION. It does not re-run earlier business steps. Metro already recomputes this digest shape inside authentication.

## Goals / Non-Goals

**Goals:**

- One FakeTransport POST whose first signature and post-503 signature equal the published vectors.
- Send the caller token as `Authorization: Bearer test-yhb-token` without putting it into the digest.
- Keep `test-yhb-secret` off the wire and out of DecisionTrace.

**Non-Goals:**

- A v2 definition, a response user parser, or a new pipeline node.
- Copying `RandomUtil.randomInt(1, 99)` or any production app id, secret, or token.

## Decisions

### D1. Fixture identities

**Choice:** Host `https://yuhaoban.example`, path `/webservice/api/auth/getExteriorAuthUserInfo`. `Content-Type` `application/json`. Body UTF-8 `{}`. Pass id literal `test-pass`. Caller token credential `test-yhb-token`. App secret credential `test-yhb-secret`. Both credentials use `apiId` `yuhaoban`.

**Why:** The live client splits the on-wire Bearer from the digest key. Production values stay out of git. v1.2 is the only version that signs.

**Alternatives:** Gate default v2. That POST has no signature, so it does not exercise `hasher.sha256`. Rejected.

### D2. Published vectors and clock order

The business flow assigns `{ now: epochSeconds }` and `{ generate: nonce }` before the first send. Authentication assigns both again only after 503. One scripted clock and one scripted nonce therefore yield the first pair on the business steps.

| Item | Value |
|------|--------|
| First instant | `1700000000000` ms → timestamp `1700000000`, nonce `1` |
| First preimage | `1700000000test-yhb-secret11700000000` |
| First `x-yhb-signature` | `4E574356C4D24FBE53ED0CAE9CFDAE4BB4B9405F95778A4C87EDBBF31E32E367` |
| Second instant | `1700000002000` ms → timestamp `1700000002`, nonce `2` |
| Second preimage | `1700000002test-yhb-secret21700000002` |
| Second `x-yhb-signature` | `B326E9234DB9ADBA8FC3E44FBE44D838EBE301C3D9E0A4D7631F7583122173D9` |

Both digests are JDK SHA-256 over those UTF-8 bytes, then uppercase hex. Do not edit a vector to fit a failing test. The Bearer is not part of either preimage.

**Why:** `RETRY_FLOW` does not re-enter the business assign steps. The second pair has to come from authentication.

**Alternatives:** Stamp only inside authentication and force an auth hop before the first POST. The live call signs the first request directly.

### D3. Reuse the metro digest nodes

**Choice:** No new hasher. Empty-separator concat parts, in order: `execution.timestamp`, the app-secret `secretRef` with sink `HASH`, `execution.nonce`, `execution.timestamp` again. `hasher.sha256` with `encoding: hex-upper`. Bind `flow.signature` from `hasher.out`. Do not bind `hasher.hex`.

**Why:** Metro already froze this node, this encoding, and this bind. The Yuhaoban preimage is the same shape with a different secret.

**Alternatives:** Add `hasher.yuhaoban-sha256`. The catalog rule forbids a vendor node when `hasher.sha256` already matches.

### D4. Bearer is EXECUTION, signature is FLOW

**Choice:** Business flow assigns `execution.userToken` from `{ credential: userToken }` before the POST. The `Authorization` header uses `secretVar: execution.userToken`, `prefix: "Bearer "`, and sink `Authorization`. Authentication does not assign the token again. It repeats the epoch-second assign, the nonce, the sign pipeline, and `flow.signed`, and sends no HTTP. HTTP 503 selects `RETRY_FLOW`. Limits match metro: `maxAuthAttempts: 2`, `maxAuthDepth: 1`, `transitionLimit: 16`. The request is `CONDITIONALLY_SAFE`, `allowAutomaticReplay: true`, `maxAttempts: 2`. Body bytes come from `canonicalizer.concat` of the literal `{}`. No session block.

**Why:** `RETRY_FLOW` clears FLOW, which drops `flow.signature`, and leaves EXECUTION, which keeps the Bearer. Re-binding the token only inside FLOW would drop `Authorization` on the second POST.

**Alternatives:** One credential used both as Bearer and as the digest key. That contradicts `withHeader`: the header token and `getAppSecret()` are different arguments.

### D5. Body is the empty JSON object

**Choice:** The POST body is the two characters `{}` and nothing else. `Content-Type` is the literal `application/json`.

**Why:** `postHttpRequest` JSON-serializes `Collections.emptyMap()` and sets Hutool `ContentType.JSON`.

**Alternatives:** Omit the body. The live call sends `{}`.

## Risks / Trade-offs

- [Binding `hasher.hex` when encoding is `hex-upper`] → Bind `hasher.out`.
- [Bearer assigned only in FLOW] → Assign it on EXECUTION in the business flow, before the POST. Authentication does not repeat that assign.
- [Digest uses `test-yhb-token`] → The concat `secretRef` is `appSecret` only.
- [Scripted clock order] → Business consumes `1700000000000` ms and nonce `1`. Authentication consumes `1700000002000` ms and nonce `2`.
- [Gating the unsigned default] → The protocol table states that v2 is out of this definition.

## Migration Plan

One new definition and one FakeTransport test. No runtime catalog change and no stored data. Rollback is reverting the change.
