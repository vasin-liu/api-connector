# artemis-parking-cli Specification

## Purpose

Provides an independently runnable Artemis parking availability example that exercises a published parking definition and reports a result suitable for local verification.

## Requirements

### Requirement: Run the Artemis parking query from the command line
The example SHALL accept a definition path, a gateway URL, and a parking identifier. It SHALL require explicit access and signing credentials supplied through environment configuration before sending.

#### Scenario: Query two parking identifiers with one definition
- **WHEN** the command runs for two different identifiers using the same definition and local simulator
- **THEN** each process exits with code 0 and prints a JSON result containing the requested parking identifier and its corresponding available space count

#### Scenario: Required input is missing
- **WHEN** an invocation omits a required option or credential
- **THEN** it exits with code 2 and sends no request

### Requirement: Report parking execution failures safely
The example SHALL report execution failures through a documented nonzero exit code and a redacted diagnostic on stderr.

#### Scenario: Signature is rejected
- **WHEN** the simulator rejects a signature
- **THEN** the command exits with code 3 and reports the rejection without exposing credentials or signing data

#### Scenario: Outcome remains unknown after response timeout
- **WHEN** the simulator receives the request and the response times out
- **THEN** the command exits with code 4 and the simulator observes one send

#### Scenario: Other execution failure
- **WHEN** the gateway returns another error or the response cannot be parsed as a parking result
- **THEN** the command exits with code 1 and emits a redacted diagnostic
