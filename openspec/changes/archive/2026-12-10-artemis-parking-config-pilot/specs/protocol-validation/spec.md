# Spec Delta

## ADDED Requirements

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
