# Spec Delta

## ADDED Requirements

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
