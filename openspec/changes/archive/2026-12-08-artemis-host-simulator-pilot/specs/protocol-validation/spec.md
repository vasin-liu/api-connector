# Spec Delta

## ADDED Requirements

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
