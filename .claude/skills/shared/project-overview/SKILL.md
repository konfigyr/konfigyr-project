---
name: project-overview
description: Konfigyr system architecture, business domains, module responsibilities, and design decisions. Use when understanding the system structure or designing new features that span multiple modules.
---

# Konfigyr Project Overview

## System Architecture

Three independently deployed services:

```
┌─────────────────────────────────────────────────────────┐
│ Frontend (React/TanStack) - konfigyr-frontend          │
│ - SSR with Nitro                                        │
│ - OAuth2 Authorization Code + PKCE                      │
│ - Session in encrypted HTTP-only cookie                 │
└─────────┬───────────────────────────────────┬───────────┘
          │                                   │
    1. Auth Flow                      2. API Calls
          │                                   │
┌─────────▼─────────────────┐    ┌──────────▼─────────────┐
│ Identity Provider         │    │ REST API                │
│ konfigyr-identity         │    │ konfigyr-api            │
│ - Spring AuthServer       │    │ - Spring Boot 4.1       │
│ - OAuth2/OIDC broker      │    │ - Spring Modulith       │
│ - JWT issuance (PS256)    │    │ - jOOQ + Liquibase      │
│ - External IdP federation │    │ - @RequiresScope auth   │
└──────────────────────────┘    └────────────────────────┘
                                  │
                            ┌─────▼──────────────┐
                            │ PostgreSQL Database │
                            │ - Liquibase managed │
                            │ - Encrypted vaults  │
                            └────────────────────┘
```

### Identity Provider: Protocol Broker

The IdP is not a plain JWT issuer — it is an **identity broker and protocol translator**. It accepts
authentication from upstream external providers and translates those identities into a single,
standardized OIDC JWT issued by Konfigyr. Application code never needs to handle provider-specific
token formats.

Currently configured login providers: **GitHub** and generic **OIDC** (Keycloak-compatible). GitLab is
supported in code as a *trusted issuer* for token-exchange/workload-identity flows, not as a login
provider. Google and SAML are not implemented.

Key responsibilities:
- Delegates authentication to external providers; never stores credentials itself
- Maps external user identities to local `Account` records
- Stores OAuth2 authorizations as a principal reference (`ACCOUNT` or `CLIENT`) that is resolved again on read, never a
  serialized authentication (see `spring-security-oauth2`)
- Issues PS256-signed JWT access tokens and ID tokens (ES256 is only used to *verify* tokens from
  trusted external issuers, never for Konfigyr-issued tokens)
- Exposes standard OIDC endpoints: JWKS (`/oauth/jwks`), discovery (`.well-known`), userinfo
  (`/oauth/userinfo`), token introspection (`/oauth/introspect`), and revocation (`/oauth/revoke`)

## Business Domains (Modules)

| Module | Responsibility | Key Entities |
|--------|---|---|
| **namespace** | Multi-tenancy | Namespace, NamespaceRole (enum: ADMIN/USER), Service, NamespaceApplication (OAuth2 clients, created via NamespaceApplicationDefinition), NamespaceTrustedIssuer (Workload Identity), NamespaceFeatures (see dedicated section below) |
| **membership** | Namespace membership | Member, Invite (command), Invitation, InvitationState (see dedicated section below) |
| **vault** | Config management | Profile, ProfilePolicy, PropertyChange(s), ChangeRequest, ChangeHistory |
| **artifactory** | Metadata registry | ArtifactDefinition, VersionedArtifact, PropertyDefinition, ArtifactKey/ArtifactCoordinates, Owner, ArtifactVisibility (see dedicated section below) |
| **kms** | Encryption | KeysetMetadata, KeyMetadata |
| **audit** | Event logging | AuditEvent, AuditRecord, AuditFeatures (see *Audit Retention*) |
| **account** | User management | Account (from OAuth) |
| **dashboard** | Namespace overview | Dashboards, DashboardSummary (see *Service Catalog, Manifest & Dashboard Subsystems*) |
| **feature** | Feature flags | FeatureDefinition, FeatureValue (per-namespace limits, e.g. `NamespaceFeatures.MEMBERS_COUNT`, `NamespaceFeatures.API_RATE_LIMIT`, `KmsFeatures.KEYSETS_COUNT`, `ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT`, `AuditFeatures.AUDIT_RETENTION`, `VaultFeatures.CHANGE_HISTORY_RETENTION`, `VaultFeatures.PROFILES_COUNT`) |

## Key Design Decisions

### 1. Per-Service Vault Encryption

- Vault data is encrypted with one internal keyset per service (`vault/{serviceId}`, AES-256-GCM), created on first use
- A compromised service keyset doesn't expose the data of other services
- KMS keysets (`KeysetMetadata`) are separate: customers create and manage them for their own data, and they never
  encrypt vault data
- One master key (KEK) per deployment wraps every keyset, there is no KEK per namespace

### 2. JSON Schema for Property Metadata

- Property descriptors stored as JSON Schema (not Java types)
- Enables language-agnostic validation
- Rich UI rendering based on schema
- Version-to-version diff analysis

### 3. Property Metadata Deduplication

`PropertyDefinition` is a single entity (not a two-tier definition/occurrence split) keyed by a checksum
over its full contents (name, type, schema, description, deprecation). It belongs to an `ArtifactDefinition`
but is shared many-to-many across the artifact's versions, tracked via an `occurrences` count and
`firstSeen`/`lastSeen` version markers — so identical property definitions across many artifact versions
are still stored once.

### 4. Change Workflow

```
Submit Change Request → Review (approve/comment) → Merge
```

or, for `UNPROTECTED` profiles, skip straight to a direct `apply`. Profiles can be `UNPROTECTED` (direct
apply), `PROTECTED` (submit → review → merge required), or `IMMUTABLE` (no changes permitted).

### 5. Namespace OAuth2 Clients

Namespaces can register OAuth2 clients (`NamespaceApplicationDefinition`/`NamespaceApplication`, identified
by a `NamespaceClientId`) with scoped permissions for CI/CD pipelines, Gradle/Maven plugins, and other
automated integrations. These clients authenticate against the Identity Provider and receive access tokens
scoped to specific operations from the real `OAuthScope` enum, e.g. `artifactory:publish`, `profiles:write`.
This is the primary integration mechanism for build-time metadata ingestion.

## Module Dependencies

```
Frontend
  ├── Identity Provider (OAuth2 login)
  └── REST API (all domain operations)

REST API
  ├── namespace → artifactory (NamespaceOwnerResolver implements OwnerResolver), feature
  ├── membership → namespace (Member/Invitation carry NamespaceRole and a Namespace projection)
  ├── vault → namespace, crypto (konfigyr-core library, to encrypt vault data)
  ├── kms → namespace (NamespaceManager)
  ├── artifactory → (no outbound dependency on vault or kms)
  └── audit → (listens to all events via @TransactionalEventListener: account, namespace, service,
      invitation, vault, kms, artifactory)

Identity Provider
  └── Account provisioning (standalone)
```

Two deliberate exceptions to "modules communicate via events, never direct dependencies" exist today:

- `DefaultNamespaceManager.create()` inserts the initial administrator directly into the `NAMESPACE_MEMBERS`
  table (owned by `membership`) rather than calling `Memberships` — see the Data Flow example below.
- `Dashboards` (`dashboard`) reads `VAULT_CHANGE_REQUESTS`/`VAULT_PROPERTIES` (owned by `vault`),
  `ARTIFACTS` (owned by `artifactory`) and `KMS_KEYSET_METADATA` (owned by `kms`) directly via jOOQ to build a cross-module summary, rather than
  calling those modules' service interfaces.

## HTTP Module: Outbound Requests (`konfigyr-http`)

`konfigyr-http` is a Gradle module (not a business domain) that is used by both `konfigyr-api` and
`konfigyr-identity`. It owns the HTTP client dependencies (`api` scope) and all outbound HTTP configuration.

- The imperative HTTP client must be the **Apache HTTP client**. `HttpAutoConfiguration` fails application startup
  when another client factory is configured (e.g. `spring.http.clients.imperative.factory=jdk`). `RestClient` and
  `RestTemplate` built from Spring Boot builders share the client.
  Clients created with `RestClient.create()` or `RestClient.builder()` directly are **not** covered.
- Outbound policies (`OutboundPolicy`, `OutboundPolicyValidator`) protect against SSRF. Properties are bound to
  `HttpProperties` under `konfigyr.http.outbound`: `presets`, `schemas` (default `https` only),
  `allowed-addresses` and `blocked-addresses`. Defaults permit only external HTTPS addresses.
- Pool properties are bound under `konfigyr.http.pool`: `max-connections` (25) and `max-connections-per-route` (5),
  which match the Apache defaults, and the optional `time-to-live`, `validate-after-inactivity` and
  `evict-idle-after` durations. The values are validated (limits 1–1000, per-route not above total, durations
  within 1s–24h) and out-of-bounds values fail startup. Each injected `RestClient.Builder` still gets its own pool with these settings.
- Address policy is enforced by the client's DNS resolver (`InetAddressFilter`) on every connection, so it covers
  redirects and DNS rebinding. A filtered host fails with `FilteredHostException`, an unchecked exception.
- Scheme policy is enforced by an Apache `ExecChainHandler` registered before the connect step, so it also
  covers every redirect hop. A rejected request fails with a `ProtocolException`, which `RestClient` surfaces as a
  `ResourceAccessException`.
- Use `OutboundPolicyValidator` for save-time checks of user supplied URLs. It resolves the host, so it is a
  point-in-time check and does not replace the connection-time enforcement.
- `DefaultNamespaceManager` validates the `issuerUri` and `jwksUri` of a trusted issuer definition on create and
  update (also for presets) and throws the unchecked `BindingResultException` (`hateoas`), which is returned
  as a `400` with field errors. JWKS keys are fetched through the policed `RestClient` of the identity registry.

## KMS Domain: Key Hierarchy and Lifecycle

The KMS module is built on the **konfigyr-crypto** library
(GitHub: https://github.com/konfigyr/konfigyr-crypto), a Spring-compatible abstraction over Google Tink
that enforces a two-tier key architecture and clean key lifecycle management.

### Two-Tier Key Hierarchy

```
KEK (Key Encryption Key) — master key, NEVER stored in the database
  └── wraps ↓
      DEK (Data Encryption Key) — stored in DB as eDEK (encrypted DEK)
        └── encrypts ↓
            vault entries, sensitive fields
```

- The KEK is provided to the application via `CryptoProperties.MasterKey` — a base64-encoded value, or a
  set of Shamir secret shares — typically delivered as a Kubernetes Secret. There is currently no AWS KMS
  or GCP KMS provider implementation in the codebase; SaaS and on-premise deployments use the same
  config-provided master key mechanism today.
- **DEKs** are stored in the database only in their encrypted (wrapped) form

### Key Components (konfigyr-crypto)

| Component | Role |
|-----------|------|
| `Keyset` | The collection of DEKs performing cryptographic operations; has one primary key for new operations, others for decryption/verification only |
| `KeysetStore` | Primary interface — creates, rotates, and drives lifecycle transitions |
| `KeysetFactory` | Bridges the API to an underlying crypto library (Tink, Nimbus JOSE) |
| `Algorithm` | Immutable value object declaring algorithm identity (e.g. `tink:AES256_GCM`, `jose:ES256`) |

### Key Purposes

Each `KeysetMetadata` is assigned exactly one `KeysetPurpose` at creation. Purpose cannot be changed.

| Purpose | Operations | Algorithms (`KeysetMetadataAlgorithm`) |
|---------|-----------|------------|
| `ENCRYPTION` | `encrypt(plaintext)` / `decrypt(ciphertext)` | AES128/256-GCM, ECIES-P256 |
| `SIGNING` | `sign(data)` / `verify(signature)` — exposes public key | ED25519, ECDSA-P256/384/521, RSA-SSA-PKCS1 |

There is no third "key encapsulation"/wrap-only purpose and no post-quantum (ML-KEM/ML-DSA) algorithm
support today.

### Key Lifecycle States

Two related but distinct enums exist — don't conflate them:

- **`KeyStatus`** (per-key, library-level, `com.konfigyr.crypto`): `INITIALIZING`, `INITIALIZATION_FAILED`,
  `ENABLED`, `DISABLED`, `COMPROMISED`, `PENDING_DESTRUCTION`, `DESTRUCTION_FAILED`, `DESTROYED`.
- **`KeysetMetadataState`** (per-keyset, app-level, `com.konfigyr.kms`): `ACTIVE`, `INACTIVE`,
  `PENDING_DESTRUCTION`, `DESTROYED` — a coarser view that buckets the underlying keys' `KeyStatus` values.

```
ENABLED → DISABLED → PENDING_DESTRUCTION → DESTROYED
    ↘ COMPROMISED → PENDING_DESTRUCTION → DESTROYED
```

- `ENABLED` — active; primary key is used for new crypto operations
- `DISABLED` — inactive; excluded from new operations, still readable for decrypt/verify
- `COMPROMISED` — emergency state; triggers immediate rotation
- `PENDING_DESTRUCTION` — grace period before material is wiped (scheduled task runs hourly by default,
  `KeysetTaskAutoConfiguration.KeysetDestructionTask`, configurable via
  `konfigyr.crypto.tasks.keyset-destruction.interval`)
- `DESTROYED` — key material deleted (`data()` set to null); record retained for audit

### Keyset Limit

`DefaultKeysetManager.create` enforces `KmsFeatures.KEYSETS_COUNT` (`kms.keysets_count`, a `LimitedFeatureValue`) before
the keyset is generated, so a rejected request creates no key material and publishes no event:

- No value in the plan fails with `KeysetLimitReachedException` (`NOT_ALLOWED`).
- An unlimited value never blocks.
- A keyset count at or above the limit fails with `KeysetLimitReachedException` (`LIMIT_REACHED`).

Both codes respond with a 400 and the `code` problem property, and have their own title and detail in
`problem-detail.properties`. Every row of `kms_keyset_metadata` of the namespace counts, whatever the state of the keyset
is, so a `DESTROYED` keyset still holds its slot. Only `delete` frees a slot. Rotation, key transitions (deactivate,
reactivate, compromise, restore, destroy), `delete`, `update` and the keyset operations (encrypt, decrypt, sign, verify)
do not check the limit, so a namespace at its limit can still handle a compromised key. The count and the insert are not
atomic, so concurrent creates can exceed the limit by one. `BetaFeatureValuesProvider` returns an unlimited value.

### Business Rules (invariants to never violate)

1. **Purpose consistency** — a `KeyMetadata`'s algorithm must be compatible with the parent keyset's `KeysetPurpose`
2. **Immutability of material** — once generated, key material can never be altered
3. **Single primary key** — a keyset should have exactly one primary `KeyMetadata` for crypto operations
4. **Soft-deletion** — `KeysetMetadata` cannot be destroyed while it has active `KeyMetadata` records; keys must be scheduled for destruction first

## Artifactory Domain: Two Distinct Layers

The Artifactory domain has two layers that must not be conflated:

1. **konfigyr-artifactory SDK** — a separate, standalone library
   (GitHub: https://github.com/konfigyr/konfigyr-artifactory, Maven: `com.konfigyr:konfigyr-artifactory`)
   used by Gradle/Maven build plugins to model and serialize artifact metadata. It ships **no HTTP client
   and no wire route of its own** — it's a pure domain-model + Jackson-serialization library. Its types
   are consumed on the `konfigyr-api` side as the payload shape for publish requests.
2. **`com.konfigyr.artifactory`** in `konfigyr-api` — the REST API's own persisted domain and service
   layer, built by ingesting the SDK's `ArtifactMetadata`. This is where namespace ownership, visibility,
   search, and the REST endpoints actually live.

### SDK Entities (`com.konfigyr.artifactory` in the konfigyr-artifactory library)

Each entity is a `public interface` backed by a `Default<Interface>` record implementation.

| Entity | Description |
|--------|-------------|
| `Artifact` (+ `ArtifactDescriptor`) | Unique component identified by Maven coordinates (`groupId:artifactId:version`). |
| `PropertyDescriptor` | Configuration property metadata: name, type, description, default, JSON Schema, deprecation. |
| `ArtifactMetadata` | Upload envelope — aggregates all `PropertyDescriptor`s for one artifact version, plus a checksum. This is the publish payload uploaded by build plugins. |
| `Publication` | A version-change/upload event. Lifecycle via `PublicationState`: `PENDING → PUBLISHED → FAILED`. |
| `Manifest` / `ManifestEntry` | A Konfigyr service's current artifact snapshot — used to detect metadata drift across environments. |
| `ServiceRelease` / `ServiceReleaseCandidate` / `ServiceReleaseEntry` | Transient publish/build-attempt report for a service, separate from the content-only `Manifest`. Lifecycle via `ReleaseState`: `PENDING → RELEASED → FAILED` (note: `RELEASED`, not `PUBLISHED` — distinct from `PublicationState`). |

There is no SDK type linking a namespace-owned service to artifact versions — that concept exists only
on the `konfigyr-api` side.

### `konfigyr-api` Domain & Service Layer (`com.konfigyr.artifactory`)

Persisted entities:

| Entity | Description |
|--------|-------------|
| `ArtifactDefinition` | Aggregate root for an artifact identity (`groupId:artifactId`) — owner, visibility, name/description/links. |
| `VersionedArtifact` | Aggregate root for one published version — coordinates, `PublicationState`, checksum, publish timestamp. |
| `PropertyDefinition` | A persisted configuration property for a given artifact/version. |
| `ArtifactKey` / `ArtifactCoordinates` | `ArtifactKey` = `groupId:artifactId` identity pair; `ArtifactCoordinates` extends it with `version`. |
| `Owner` | Minimal namespace projection (`EntityId id`, `String slug`) resolved via `OwnerResolver`. |
| `ArtifactVisibility` | Enum: `PUBLIC` (visible to any caller) / `PRIVATE` (visible only to the owning namespace). |

Two service interfaces — don't conflate their semantics:

- **`Artifactory`** (impl `DefaultArtifactory`) — visibility-based **reads only**: `get`/`exists`/`existing`.
  `PUBLIC` artifacts are visible to any caller; `PRIVATE` artifacts only to their owning namespace (a
  `null` `Owner` sees only `PUBLIC`). Used by machine/OAuth clients via `ArtifactoryController`, routes
  `/artifacts/{groupId}/{artifactId}[/{version}]`, scope `READ_ARTIFACTS` (mutations `PUBLISH_ARTIFACTS`).
- **`Publications`** (impl `DefaultPublications`) — strict **per-namespace ownership**, no visibility
  branching: search (`artifacts`/`versions`), `get`/`exists` at both `ArtifactKey` and `ArtifactCoordinates`
  level, `publish`, `retract` (remove one version), `deregister` (remove an artifact + all versions),
  `changeVisibility`. Used by the namespace registry via `PublicationsController`, routes
  `/namespaces/{namespace}/artifacts/{groupId}/{artifactId}[/{version}]`, authorized via
  `isMember`/`isAdmin` SpEL + `PUBLISH_ARTIFACTS` scope for mutations.
- **`ArtifactoryQueries`** — package-private shared class centralizing jOOQ query building and row
  mapping, used by both `DefaultArtifactory` and `DefaultPublications`.

Related controllers in the same package: `ArtifactOwnershipTransfersController` and
`GroupVerificationsController` (both under `/namespaces/{namespace}/...`, `isAdmin` + `READ_NAMESPACES`/
`WRITE_NAMESPACES` scopes).

Domain events — `ArtifactoryEvent` is a sealed hierarchy, every event carries the artifact's `Owner`:

- `ArtifactEvent` (keyed by `ArtifactCoordinates`): `PublicationCreated`, `PublicationCompleted`,
  `PublicationFailed`, `PublicationRetracted`.
- `DefinitionEvent` (keyed by `ArtifactKey`): `Deregistered`, `VisibilityChanged`.
- `OwnershipTransferEvent` (carries `groupId` + `from`/`to` `Owner`s): `OwnershipTransferAccepted`,
  `OwnershipTransferRejected`, `OwnershipTransferCancelled`.

All of the above are consumed by `AuditEventListener` and have matching message templates in
`audit.properties`.

### Private Artifact Limit

`ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT` (`artifactory.private_artifacts_count`, a `LimitedFeatureValue`) limits the
`PRIVATE` artifacts that a namespace owns. Public artifacts never count. `ArtifactLimits.assertPrivateCapacity(owner, additional)`
enforces it and counts the `ARTIFACTS` rows of the owner with a `PRIVATE` visibility:

- No value in the plan fails with `ArtifactLimitReachedException` (`NOT_ALLOWED`).
- An unlimited value never blocks, and neither does `additional` of zero.
- A count plus `additional` above the limit fails with `ArtifactLimitReachedException` (`LIMIT_REACHED`).

Both codes respond with a 400 and the `code` problem property, and have their own title and detail in
`problem-detail.properties`. The limit applies where a private artifact comes into existence:

- `DefaultPublications.publish` checks it only when the `groupId`/`artifactId` has no definition yet, because a new
  definition is always inserted as `PRIVATE`. A build that publishes a new artifact at the limit fails, and nothing is
  created. A new version of an existing artifact is never checked.
- `DefaultPublications.changeVisibility` checks it when an artifact changes from `PUBLIC` to `PRIVATE`. Keeping a private
  artifact private is not checked, and changing to `PUBLIC` frees a slot.
- `DefaultArtifactOwnershipTransfers.request` and `accept` check it for the private artifacts of the transfer against the
  receiving namespace. `request` rejects early, and `accept` repeats the check because the counts can change while the
  transfer is `PENDING`. The check at accept runs after the pending-state guard and before the transition. Both fail with the
  `TRANSFER_NOT_ALLOWED` or `TRANSFER_LIMIT_REACHED` code, whose detail speaks about the receiving namespace because the
  sender accepts the transfer. A rejected request creates no transfer, and a rejected accept leaves it `PENDING`. A transfer of public artifacts is never blocked.
- A `PENDING` transfer reserves the private artifacts it would move for the receiving namespace. `request` adds the private
  artifacts of the other `PENDING` transfers to the same receiver to its count, and fails with `TRANSFER_LIMIT_REACHED`
  when the sum exceeds the limit. A pending transfer for the same sender and `groupId` is not counted, so a duplicate is
  still reported as already requested. The reservation is evaluated live and ends when the transfer is accepted,
  rejected or cancelled. `accept` stays authoritative and counts only its own transfer, so every pending transfer that fits on its
  own can still be accepted. `ArtifactOwnershipTransfer.privateArtifacts` exposes the reserved count of a pending transfer
  and is `null` once it is resolved.

Deregistering an artifact frees its slot. A namespace that is already above its limit keeps its artifacts, only new private
ones are rejected. The count and the write are not atomic, so concurrent requests can exceed the limit by one.
`BetaFeatureValuesProvider` returns an unlimited value.

### Metadata Ingestion Flow

```
Build (Gradle/Maven plugin)
  1. Extract spring-configuration-metadata.json from classpath
  2. Translate property types → JSON Schema, build an SDK ArtifactMetadata payload
  3. POST /namespaces/{namespace}/artifacts/{groupId}/{artifactId}/{version}
     (authenticated as a namespace OAuth2 client with PUBLISH_ARTIFACTS scope)
  ↓
konfigyr-api Publications.publish(Owner, ArtifactMetadata)
  4. Persist/update ArtifactDefinition (groupId:artifactId) and PropertyDefinition rows
  5. Create a new VersionedArtifact, state PENDING → PUBLISHED
  6. Publish PublicationCreated / PublicationCompleted (or PublicationFailed) events
```

## Namespace & Membership Domain: Applications, Services, Trusted Issuers & Invitations

`com.konfigyr.namespace` owns far more than the `Namespace` aggregate itself. `com.konfigyr.membership`
is a separate module that depends on it (`Member`/`Invitation` both carry a `NamespaceRole` and a
namespace projection) — grouped here because both are covered by the "Namespaces & Accounts" area in
CLAUDE.md's top-level domain table.

### Namespace-Owned Entities

| Entity | Description |
|--------|-------------|
| `Namespace` | Aggregate root — `id`, `slug`, `name`, `description`, `avatar`, `createdAt`, `updatedAt`. No status/lifecycle field. |
| `Service` | Aggregate root **within** the `namespace` bounded context (per its own Javadoc) — a deployable Spring Boot app owned by a namespace: `id`, `namespace`, `slug`, `name`, `description`. Other modules may reference it but don't own it. |
| `NamespaceApplication` | Persisted OAuth2 client — `id`, `namespace`, `type` (`NamespaceClientType`), `name`, `clientId`, `clientSecret` (nullable), `settings`, `scopes` (`OAuthScopes`), `expiresAt`. Created via the `NamespaceApplicationDefinition` command. |
| `NamespaceTrustedIssuer` | A trusted OIDC issuer for Workload Identity token exchange — `issuerUri`, `jwksUri` (nullable, falls back to OIDC discovery), `active`, `allowedAudiences` (required, at least one), `claimConditions` (list of `ClaimCondition`, enforced by the IdP during token exchange, see *Trusted Issuer Claim Conditions*), `maxTokenAge` (nullable `Duration`, see *Trusted Issuer Token Age*), `allowedAlgorithms` (non-empty set of Spring `SignatureAlgorithm`, default `RS256`, see *Trusted Issuer Signature Algorithms*). Created via `NamespaceTrustedIssuerDefinition`. |
| `NamespaceFeatures` | Three `FeatureDefinition`s: `MEMBERS_COUNT` and `SERVICES_COUNT`, both `LimitedFeatureValue` (per-namespace limits), and `API_RATE_LIMIT` (`namespace.api_rate_limit`, a `RateLimitFeatureValue`). `MEMBERS_COUNT` is enforced when inviting, `SERVICES_COUNT` when creating a service (see *Service Limit*), `API_RATE_LIMIT` on every request of a machine client (see *API Rate Limit*). |

### Trusted Issuer Audiences

Every namespace trusted issuer must have at least one allowed audience. `TrustedIssuersController` rejects a missing,
empty or blank `allowedAudiences` with a 400 on create and update, and `NamespaceTrustedIssuerDefinition` asserts it.
`NamespaceTrustedIssuerRepository` (`konfigyr-identity`) fails closed for stored issuers without an audience: the
lookup throws `invalid_client`. A token whose `aud` matches none of the allowed audiences is reported as
`invalid_request`.

### Trusted Issuer Token Age

A trusted issuer may limit the age of the subject tokens it accepts through the nullable `maxTokenAge`, stored in seconds
in `namespace_trusted_issuers.max_token_age`. `null` means no limit, which is the default for existing issuers. The REST API accepts and returns it as an ISO-8601 duration (for example `PT24H`) and
rejects a non-positive value with a 400.

`NimbusTrustedIssuerRegistry.buildDecoder` adds a `TokenAgeValidator` only when the registration has a `maxTokenAge`.
The registration is read on each lookup, so a change applies without a restart. The validator measures the age from `iat`:

- A token without `iat` is rejected.
- A token whose `iat` lies more than 60 seconds in the future is rejected, up to 60 seconds is tolerated.
- A token older than `maxTokenAge` is rejected.

A failure is reported as `invalid_request`, like every other subject token validation failure, and never includes the
maximum age or the timestamps of the token. Azure caches managed identity tokens for about 24 hours, Google for about an
hour and AWS for minutes, so choose the limit per issuer accordingly.

### Trusted Issuer Signature Algorithms

A trusted issuer lists the JWS algorithms its subject tokens may be signed with in `allowedAlgorithms`, stored as a jsonb
array in `namespace_trusted_issuers.allowed_algorithms` (not null, default `["RS256"]`). Only the values of Spring's
`SignatureAlgorithm` are accepted (RS, PS and ES with 256, 384 or 512 bits), so `none`, HMAC algorithms and unknown names
can't be stored. The REST API accepts and returns it as an array of algorithm names, for example `["RS256","ES384"]`.
It is required on create and update: a missing or empty array, a `null` element and an unsupported name are rejected with a 400.

`NimbusTrustedIssuerRegistry.buildDecoder` passes the algorithms to the JWT decoder, so only keys that match one of
them can verify a token. A token signed with any other algorithm, including `none` and HMAC, is rejected as
`invalid_request`. The registration is read on each lookup, so a change applies without a restart. AWS, for example, can sign
with `ES384`, so such an issuer needs it added explicitly.

### Trusted Issuer Claim Conditions

A trusted issuer restricts the subject tokens it accepts with a list of `ClaimConditionDefinition`s, the same type that workload
applications use (see *Workload Client Claim Conditions*). They are stored as a jsonb array in
`namespace_trusted_issuers.claim_conditions` and all of them must be satisfied. The REST API accepts and returns them as
`claimConditions`, for example `{"claimConditions":[{"type":"value","claim":"environment","value":"production"}]}`, with at
most 20 conditions. The registered claims `iss`, `exp`, `nbf` and `iat` (`ClaimCondition.RESERVED_CLAIMS`) can't be used:
the JWT decoder converts them to non-text types and the default validators already verify them. `aud` stays allowed, but
`allowedAudiences` is the intended way to constrain audiences.

Unlike an application, an issuer may have several conditions on the same claim. To require several values of one claim use
a `CompositeClaimCondition` with the `all` operator, and to accept one of several values use the `any` operator.

An invalid condition is rejected by Bean Validation of the `ClaimConditionDefinition`, as a 400 whose error points to the
field, for example `claimConditions[1].pattern`. The definition is the only JSON form of a condition, the `ClaimCondition`
classes are created from it with `toCondition()`.

`konfigyr-identity` reads the definitions and creates the conditions of the `TrustedIssuerRegistration` and
`NimbusTrustedIssuerRegistry.buildDecoder` validates them with the conditions of the client in one
`ClaimConditionValidator`. A failure is reported as `invalid_request` with the description
`Invalid subject_token: Subject token claim '{claim}' does not satisfy the required condition`.
It names the claim and never includes the expected value. An issuer without conditions is not affected.
The conditions of the issuer do **not** count for the rule that every workload client needs a condition of its own.

### Trusted Issuer Presets

Registering a trusted issuer for a cloud provider means knowing its issuer, key URL and the audience to use. A preset
(`com.konfigyr.namespace.preset`) lets an admin enter only the provider-specific values, for example the Azure tenant,
and creates a regular trusted issuer from them. It is a shortcut for the normal create, so the usual rules still
apply, such as the required audience. Presets live in the API so that on-premise installs get them too.

A preset declares its inputs as `TrustedIssuerPreset.Input`s. An input that is a condition on a claim names that `claim`
and the `conditionTypes` (`value`, `pattern`) that its value can become, so the console can offer the right controls. An
input without a claim, such as the audience, is used by the preset for something else. The apply request sends a
`{value, type}` per input and `TrustedIssuerPresets` rejects a type that the input does not allow with a 400.
`InputValue.toClaimConditionDefinition(claim)` creates the value or pattern `ClaimConditionDefinition` for the supplied value.

A preset is only available when the properties it needs are set (`TrustedIssuerPresetProperties`). Otherwise it is
not listed and applying it responds with a 404. The endpoints are in `TrustedIssuersController`. The behavior of a
preset, such as what it validates and which issuer it creates, is in its own class, for example
`AzureTrustedIssuerPreset`. Adding a provider means adding a `TrustedIssuerPreset` and its properties.

For Azure, the Konfigyr app registration must issue v2.0 tokens. That is configured in Azure and not by Konfigyr.

The GitHub Actions preset (`GitHubTrustedIssuerPreset`) needs no configuration. It limits the issuer to workflows of the
entered owner through the `repository_owner` claim, and a restriction to one repository is a condition of the workload client.
The GitLab preset (`GitLabTrustedIssuerPreset`) needs no configuration either. Its inputs are the instance URL, the namespace
path and the audience, and it limits the issuer to pipelines of that group through the `namespace_path` claim. It is the only
preset whose claim input also allows a `pattern`, which lets one issuer cover several groups or subgroups. A pattern is
only checked for being a valid regular expression. The GitHub and Azure inputs stay exact values: the GitHub audience is
derived from the owner, so it can't be a pattern.

The console creates trusted issuers at `/namespace/$namespace/trusted-issuers/create`, where the search params are the
chosen step: none for the selection, `manual=true` for the full form, or `preset=<id>` for a preset. The preset cards and the
preset form come only from `GET .../presets`, so a new provider needs no frontend change. The only input type the console
validates is `GUID`, and only for an exact value; any other type is a plain text input checked by the API. An input that
allows both condition types gets a type selector. The API reports an invalid preset input as a
400 without a pointer, which the console shows next to the preset's only input. The trusted issuer and application lists
are paged through the `page` and `size` search params. Editing at `.../trusted-issuers/$id` uses the manual form for every
issuer, including one that was created from a preset, and the maximum token age is entered in minutes (the API stores an
ISO-8601 duration). Deleting a trusted issuer is not in the console yet.

The trusted issuer form and the workload application form share one conditions editor
(`components/namespace/conditions/claim-conditions-field.tsx`). A row is an exact value, a pattern, or an `all` or `any`
row with a list of entries. The editor enforces no rule about which claims must be present: the application form adds the
required `sub` condition, the duplicate claim rule and the at least one condition rule, while the issuer form allows any
number of conditions, even none.

#### Trusted Issuer Consent

A preset that implements `ConsentingTrustedIssuerPreset<C, P>` can create its issuer through a consent flow of
its provider. `C` is the consent (`TrustedIssuerConsent`: `namespace`, `account`, `name`) that is stored while the
customer is at the provider, and `P` is the type of the parameters that the provider sends back. The preset has
three steps: `prepare` creates the consent, `start` returns the consent page URI for the state, and `complete`
turns the returned parameters into a `NamespaceTrustedIssuerDefinition`.

`ConsentingTrustedIssuerController` runs the flow around those steps:

- `POST /namespaces/{slug}/trusted-issuers/presets/{preset}/consent` (`isAdmin` and `WRITE_NAMESPACES`, user
  accounts only) takes the issuer `name`, stores the consent in the `TokenStore` (type
  `trusted-issuer-consent:{preset}`, 10 minutes, single use) and returns the `consentUri`.
- The provider redirects to a fixed console page, which sends `{state, parameters}` to
  `POST /trusted-issuers/presets/{preset}/consent` with the user's token. The path has no namespace, because the
  redirect URI must be fixed. The namespace comes from the consent.
- The callback reads the state without using it up, checks that the payload is the consent type `C` of the
  preset, that the caller started the flow and is still a namespace admin. Only then it redeems the state, so a
  leaked state can't be used up by another account. The redeem and the issuer creation share one transaction, so a
  failed attempt keeps the state usable. Any state problem responds with a 400. It converts `parameters` to `P`, calls `complete` and creates an active issuer (409 if it already
  exists). It returns the issuer with the namespace slug.
- A preset that does not implement the interface responds with a 404. `TrustedIssuersController` adds a `consent`
  link to the descriptor of every preset that does.
- Nothing is stored before the consent is granted, so an abandoned flow leaves only an unused state token.

The Azure preset supports the flow through `ConsentingAzureTrustedIssuerPreset`. Azure accepts tokens for the
Konfigyr application only after its service principal exists in the customer tenant, and the admin consent creates
it. `TrustedIssuerPresets` registers it instead of the plain Azure preset when
`konfigyr.namespace.presets.azure.consent-redirect-uri` is set; that URI must be registered on the Konfigyr Azure
application. The consent page is `konfigyr.namespace.presets.azure.consent-endpoint` (default
`https://login.microsoftonline.com/organizations/adminconsent`), so the admin picks the tenant there, and Microsoft
Entra ID returns the `tenant` or an `error`. Only standard OAuth 2.0 error codes are repeated in the 400 message;
any other value is reported as an unknown error. Without the redirect URI, the customer runs
`az ad sp create --id <clientId>` and uses the plain preset.

The console offers the flow on the preset step of `/namespace/$namespace/trusted-issuers/create` when the preset
has a `consent` link: a name field and a "Continue to {provider}" button, with the preset form in a collapsed
section as a fallback. Before the redirect it stores the namespace slug in `sessionStorage`
(`rememberConsentNamespace`), because the provider does not send it back. The redirect URI is the console page
`/trusted-issuers/presets/$preset/consent`. It reads the raw query string, shows a provider `error` without calling
the API, and otherwise posts `state` and the other parameters once (`useCompleteTrustedIssuerConsent`). On success it
replaces the history entry with the namespace's trusted issuer list. A 400, 403, 404 or 409 gets its own message,
with links back to the stored namespace when it is known.

### Workload Client Claim Conditions

`NamespaceApplicationSettings.WorkloadSettings` (`konfigyr-core`) binds a `WORKLOAD` client to its trusted issuer
(`issuerUri`) and to a list of `ClaimCondition`s on the claims of the subject token. All the conditions must be satisfied.
The former `subjectPattern` setting was removed: a restriction on the subject is a `PatternClaimCondition` on `sub`.

The applications API (`ApplicationsController`) accepts and returns the `conditions` as part of `settings`. The rules
for them are in `NamespaceApplicationValidator`, which `DefaultNamespaceManager` runs on every create and update.

`ClaimCondition` (`com.konfigyr.security`) is a small interface: `claim()` is the claim path and `matches(Collection<String>)`
tests the text values that the claim carries. `ValueClaimCondition` (exact, case-sensitive), `PatternClaimCondition`
(regular expression that must match the whole value, case-sensitive unless `(?i)` is used) and `CompositeClaimCondition`
are registered for JSON (`type`: `value`, `pattern` or `composite`), so only they can be stored or submitted by clients.
The reserved claims (`iss`, `exp`, `nbf`, `iat`) can't be used.

`CompositeClaimCondition` combines value and pattern conditions on one claim with the `all` or `any` operator. It is flat:
it holds 1 to 20 conditions, each of them must apply to the claim of the composite, and it can't contain another composite.
With `all` an array claim must satisfy every condition through one of its elements, which is how a token must carry
all of several values. With `any` one satisfied condition is enough.

`ClaimConditionValidator<T extends ClaimAccessor & OAuth2Token>` is an `OAuth2TokenValidator` that resolves each path and
tests the value:

- The path is first looked up as a claim name, so names with dots, such as URLs, work as they are. Otherwise it is
  resolved through nested claims, where each claim name along the path may contain dots,
  for example `https://sts.amazonaws.com/.principal_tags.team`.
- A claim that the token doesn't carry never satisfies its condition.
- The resolved claim is converted to the text values that it carries, once, by the validator: a string, number,
  boolean, URI or URL claim carries its text, an array claim carries the text of its scalar elements and any other value
  is ignored. A claim without such a value never satisfies a condition.
- A value or pattern condition on an array claim is satisfied when one of its values matches.
- A failure is an `invalid_request` error that names the claim and never includes the expected value.

`RegisteredNamespaceClientRepository` stores `conditions()` in the client settings under
`NamespaceClientSettingNames.WORKLOAD_CONDITIONS`. `TrustedIssuerRegistry.get(RegisteredClient)` reads the namespace,
issuer URI and conditions from the client, and `NimbusTrustedIssuerRegistry` adds the client conditions and the issuer
conditions to the decoder. It fails with `invalid_client` when the client has no condition, whatever the issuer defines.

There are no built-in issuers. A workload client is trusted only through an active issuer that its namespace registered,
so an issuer URI without one, including GitHub Actions and GitLab, fails with `invalid_client`.

### NamespaceClientType: Three OAuth2 Client Shapes

Encoded as a single byte inside every `NamespaceClientId` (so the type is derivable from `client_id` alone,
no DB lookup needed):

| Type | Grant | Has `clientSecret`? | Used by |
|------|-------|---------------------|---------|
| `SERVICE_ACCOUNT` | Client Credentials (RFC 6749 §4.4) | Yes — HKDF-derived, Argon2id-hashed, shown once | Backend services/scripts that can't do an interactive/federated flow |
| `AGENT` | Authorization Code + PKCE (RFC 7636), loopback redirect | No — public client | AI agents/coding assistants (Claude Code, MCP tools) acting on behalf of a verified member |
| `WORKLOAD` | Token Exchange (RFC 8693) against a `NamespaceTrustedIssuer` | No — public client, the external OIDC token is the sole credential | CI/CD, cloud runtimes, Kubernetes pods, build tooling |

`NamespaceClientType.requiresSecret()` is the single source of truth — only `SERVICE_ACCOUNT` returns
`true`. (Note: `NamespaceApplication`'s own field Javadoc says `WORKLOAD` also carries a secret — that's
stale relative to `requiresSecret()`'s actual behavior and the class's own class-level Javadoc.)

### Service Limit

`DefaultServices.create` enforces `NamespaceFeatures.SERVICES_COUNT` before the insert, in the `service-create`
transaction. It resolves the namespace through `NamespaceManager.findById`, because `Features.get` takes the slug,
and then reads the value:

- No value in the plan fails with `ServiceLimitReachedException` (`NOT_ALLOWED`), the upgrade hint.
- An unlimited value never blocks.
- A service count at or above the limit fails with `ServiceLimitReachedException` (`LIMIT_REACHED`).

Both codes respond with a 400 and the `code` problem property, and have their own title and detail in
`problem-detail.properties`. `update` and `delete` do not check the limit, so a namespace that is over its limit can
still change or remove services. The count and the insert are not atomic, so concurrent creates can exceed the limit
by one, as with the member limit. `BetaFeatureValuesProvider` returns an unlimited value for `SERVICES_COUNT`.

### API Rate Limit

API requests of a namespace are rate limited according to `NamespaceFeatures.API_RATE_LIMIT`, see the
`com.konfigyr.security.ratelimit` package and the rate limit section of `spring-security-oauth2`.

### Service Catalog, Manifest & Dashboard Subsystems

Two subpackages under `namespace/` back functionality that isn't a simple CRUD entity, and the dashboard has a module of its own:

- **`namespace/catalog`** — `ConfigurationCatalogService`/`ServiceCatalog` materialize a per-service
  configuration-property catalog into a Postgres table partitioned per-service
  (`service_configuration_catalog_{id}`). Rebuilt asynchronously by a database-backed debounced worker
  queue (`ServiceCatalogWorker`/`ServiceCatalogQueueListener`) reacting to
  `ArtifactoryEvent.PublicationCompleted` and `ServiceEvent.Released`.
- **`namespace/manifest`** — `ServiceManifests`/`DefaultServiceManifests` implement the resolve → upload
  artifacts → complete protocol behind the `POST /releases/{service}...` REST contract (documented below),
  built on the SDK's `ServiceRelease` (`PENDING → RELEASED/FAILED`, see the Artifactory SDK table above).
- **`dashboard`** (its own module, so it can depend on `namespace` and other modules without a cycle) — `Dashboards`/`DashboardSummary` back `GET /namespaces/{slug}/dashboard`, a
  read-only cross-module aggregation (service count/limit, member count/limit, keyset count/limit, open change requests, active
  properties, owned artifacts) computed via direct jOOQ reads spanning `namespace`, `membership`, `kms`, `vault`,
  and `artifactory` tables — a documented exception to event-only cross-module communication.

### NamespaceOwnerResolver

`namespace` supplies the `namespace` module's implementation of the Artifactory bounded context's
`OwnerResolver` SPI (see "Artifactory Domain" above) — `NamespaceOwnerResolver.resolve(EntityId|String)`
looks up a `Namespace` via `NamespaceManager` and projects it into an `Owner(id, slug)`.

### Membership: Invite → Invitation → Member

| Type | Description |
|------|-------------|
| `Invite` | Value object / command — `sender` (`EntityId`), `recipient` (email), `role` (`NamespaceRole`). Triggers creation of an `Invitation`. |
| `Invitation` | Entity, identified by a single-use `key` string (not an `EntityId`) — `organization` (a self-contained `Namespace` projection), `sender` (nullable — absent if the sender account was later deleted), `recipient`, `role`, `state` (`InvitationState`), `createdAt`, `expiryDate`. |
| `InvitationState` | `PENDING` → `ACCEPTED` \| `EXPIRED` \| `REVOKED`. **In practice only `PENDING`/`EXPIRED` are ever observed on a live row** — `DefaultInvitations` computes `EXPIRED` dynamically from `expiryDate` at read time, and `accept()`/`decline()`/`cancel()` all `DELETE FROM INVITATIONS` rather than transitioning state, so `ACCEPTED`/`REVOKED` never actually persist. |
| `Member` | Entity — `id`, `namespace`, `account`, `role` (`NamespaceRole`), `email`, `fullName` (nullable), `avatar`, `since`. Has real behavior methods: `displayName()` (falls back to email when no name is set), `isMemberOf(Namespace)`, `firstName()`/`lastName()`. |

**Invariant:** a namespace must always retain at least one `ADMIN` member. `DefaultMemberships` checks
`isLastRemainingAdministrator()` before demoting (`update`) or removing (`remove`) a member and throws
`UnsupportedMembershipOperationException` (400) if the operation would leave the namespace without one.

**`InvitationException`** carries 7 `ErrorCode`s: `INVITATION_NOT_FOUND` (404), `INVITATION_EXPIRED` (400),
`RECIPIENT_NOT_FOUND` (500 — indicates a bug, not a client error), `ALREADY_INVITED` (500),
`INSUFFICIENT_PERMISSIONS` (403), `NOT_ALLOWED` (400 — `MEMBERS_COUNT` feature disabled for the plan),
`MEMBER_LIMIT_REACHED` (400).

### Domain Events

`NamespaceEvent` is a sealed hierarchy with three flat events plus three nested sealed sub-hierarchies:

```
NamespaceEvent
├── Created, Renamed (from/to Slug), Deleted
├── MembershipEvent      (abstract, carries the affected account's EntityId)
│   ├── MemberAdded (+ role)       — NOT published for the initial admin created during Namespace.create()
│   ├── MemberUpdated (+ new role)
│   └── MemberRemoved
├── ApplicationEvent      (abstract, carries the NamespaceApplication)
│   ├── ApplicationCreated, ApplicationUpdated, ApplicationReset, ApplicationRemoved
└── TrustedIssuerEvent    (abstract, carries the NamespaceTrustedIssuer)
    ├── TrustedIssuerCreated, TrustedIssuerUpdated, TrustedIssuerRemoved
```

`ServiceEvent` is a separate sealed hierarchy (services are a distinct aggregate root, even though they
live in the same module): `Created`, `Renamed` (from/to `Slug`), `Released` (carries the artifactory
`Manifest`), `ReleaseFailed` (carries a list of error strings), `Deleted`.

`InvitationEvent` (in `com.konfigyr.membership`) is its own sealed hierarchy, keyed by the invitation's
`key` string rather than an `EntityId`: `Created`, `Accepted` (carries the recipient `Account`),
`Declined` (carries the recipient `Account`), `Canceled`. Published by `Invitations` and consumed by
`InvitationSender` for the async, `@Retryable`, `@TransactionalEventListener`-based invitation emails.

## API Contracts

### Namespace Endpoints

The namespace bounded context exposes far more than basic CRUD — ~30 endpoints across 7 controllers.

```
GET      /namespaces                                    @RequiresScope(READ_NAMESPACES)   search/list, scoped to caller (account or OAuth client)
HEAD     /namespaces/{slug}                              @RequiresScope(READ_NAMESPACES)
GET      /namespaces/{slug}                              isMember,  @RequiresScope(READ_NAMESPACES)
POST     /namespaces                                     @RequiresScope(WRITE_NAMESPACES)
PUT      /namespaces/{slug}                              isAdmin,   @RequiresScope(WRITE_NAMESPACES)
DELETE   /namespaces/{slug}                               isAdmin,   @RequiresScope(DELETE_NAMESPACES)
```

`ApplicationsController` — OAuth2 client applications, all `@RequiresScope(READ_NAMESPACES)` class-level,
mutations additionally require `isAdmin` + `WRITE_NAMESPACES`; reads only require `isAdmin`:

```
GET/POST /namespaces/{slug}/applications
GET      /namespaces/{slug}/applications/{id}
PUT      /namespaces/{slug}/applications/{id}
PUT      /namespaces/{slug}/applications/{id}/reset       regenerate client secret (SERVICE_ACCOUNT only)
DELETE   /namespaces/{slug}/applications/{id}
```

`TrustedIssuersController` — same auth shape as applications (`isAdmin` for reads, `isAdmin` +
`WRITE_NAMESPACES` for mutations):

```
GET/POST /namespaces/{slug}/trusted-issuers
GET      /namespaces/{slug}/trusted-issuers/{id}
PUT      /namespaces/{slug}/trusted-issuers/{id}
DELETE   /namespaces/{slug}/trusted-issuers/{id}
GET      /namespaces/{slug}/trusted-issuers/presets        available presets
GET      /namespaces/{slug}/trusted-issuers/presets/{id}   one preset
POST     /namespaces/{slug}/trusted-issuers/presets/{id}   create an issuer from a preset
```

`ConsentingTrustedIssuerController` — `WRITE_NAMESPACES`, user accounts only; the callback checks the admin role
against the namespace of the stored consent:

```
POST     /namespaces/{slug}/trusted-issuers/presets/{id}/consent   start the consent of a consenting preset
POST     /trusted-issuers/presets/{id}/consent                     complete the consent, creates the issuer
```

`DashboardController`:

```
GET      /namespaces/{slug}/dashboard                    isMember, @RequiresScope(READ_NAMESPACES)
```

`ServicesController` — class-level `@RequiresScope(READ_NAMESPACES)`; note mutations (`create`/`update`/
`delete`) do **not** require `WRITE_NAMESPACES`, only `isMember` (`isAdmin` for delete) — worth
double-checking if this is intentional when touching this controller:

```
GET/HEAD /namespaces/{namespace}/services[/{slug}]        isMember
POST     /namespaces/{namespace}/services                 isMember   (400 when the services limit is reached)
PUT      /namespaces/{namespace}/services/{slug}           isMember
DELETE   /namespaces/{namespace}/services/{slug}            isAdmin
GET      /namespaces/{namespace}/services/{slug}/manifest        isMember
GET      /namespaces/{namespace}/services/{slug}/releases/{id}   isMember
GET      /namespaces/{namespace}/services/{slug}/catalog          isMember
GET      /namespaces/{namespace}/services/{slug}/catalog/search   isMember
```

### Membership / Invitations Endpoints

`MembersController` — class-level `@RequiresScope(INVITE_MEMBERS)` covers reads too, not just inviting:

```
GET      /namespaces/{slug}/members            isMember, @RequiresScope(INVITE_MEMBERS)
GET      /namespaces/{slug}/members/{member}   isMember, @RequiresScope(INVITE_MEMBERS)
PUT      /namespaces/{slug}/members/{member}   isAdmin,  @RequiresScope(INVITE_MEMBERS)
DELETE   /namespaces/{slug}/members/{member}   isAdmin,  @RequiresScope(INVITE_MEMBERS)
```

`InvitationsController` splits into an admin view (namespace-scoped) and a recipient view (account-scoped,
mirroring the frontend's `/namespace/$namespace/invitations` vs `/invitations` split):

```
GET/POST /namespaces/{slug}/invitations         isAdmin, @RequiresScope(INVITE_MEMBERS)
GET      /namespaces/{slug}/invitations/{key}   isAdmin, @RequiresScope(INVITE_MEMBERS)
DELETE   /namespaces/{slug}/invitations/{key}   isAdmin, @RequiresScope(INVITE_MEMBERS)   (cancel)

GET      /account/invitations         no @RequiresScope — session-authenticated USER_ACCOUNT principal only
GET      /account/invitations/{key}   no @RequiresScope
POST     /account/invitations/{key}   no @RequiresScope   (accept)
DELETE   /account/invitations/{key}   no @RequiresScope   (decline)
```

The `/account/invitations` endpoints deliberately carry no OAuth scope — they're for the invited human,
not a machine client, and `lookupAccount()` rejects any principal that isn't a `USER_ACCOUNT`.

### Vault Endpoints

There is no `/vaults` resource — profiles and change requests are scoped under a namespace's service.
Scopes are `READ_PROFILES`/`WRITE_PROFILES`, not `READ_VAULT`.

```
GET    /namespaces/{namespace}/services/{service}/profiles                          @RequiresScope(READ_PROFILES)
POST   /namespaces/{namespace}/services/{service}/profiles                          @RequiresScope(WRITE_PROFILES)  (400 when the profiles limit is reached)
GET    /namespaces/{namespace}/services/{service}/profiles/{profileName}            @RequiresScope(READ_PROFILES)
POST   /namespaces/{namespace}/services/{service}/profiles/{profileName}/submit     @RequiresScope(WRITE_PROFILES)
POST   /namespaces/{namespace}/services/{service}/profiles/{profileName}/apply      (UNPROTECTED profiles only)
POST   /namespaces/{namespace}/services/{service}/changes/{number}/review           (approve/comment)
POST   /namespaces/{namespace}/services/{service}/changes/{number}/merge            (apply an approved change request)
```

`ProfilePolicy` has three values, not two: `UNPROTECTED` (direct `apply`), `PROTECTED` (requires
`submit` → `review`/approve → `merge`), and `IMMUTABLE` (no changes permitted at all). Note the workflow
direction: it's the direct **apply** step that's skipped for `PROTECTED` profiles — `merge` is what makes
an approved change request authoritative, and is always required to actually apply a submitted change.

### Config Endpoint

```
GET    /configs/{service}/{profiles}[/{label}]    READ_PROFILES, Basic or Bearer
```

`VaultEnvironmentController` serves the Spring Cloud Config compatible environment. The route has no namespace,
so it comes from the principal's `NamespacedPrincipal.getNamespaceId()`. Basic clients are namespace
applications (`client_id` and secret). Bearer clients present a Konfigyr JWT with a `kfg-` subject and the
`namespace` claim, for example a workload token. Both need `READ_PROFILES`, and user-account tokens are refused
with 403 by `PrincipalTypeAuthorizationManager`. A service slug that exists only in another namespace returns 404.

### Audit Endpoints

There is no top-level `/audit` resource or single-record lookup — audit records are only listed nested
under a namespace, scoped `READ_NAMESPACES` (not a `READ_AUDIT` scope, which doesn't exist).

```
GET    /namespaces/{slug}/audit    @RequiresScope(READ_NAMESPACES), @PreAuthorize("isMember(#slug)")
```

### Audit Retention

`AuditFeatures.AUDIT_RETENTION` (`audit.retention`, a `LimitedFeatureValue`) is the number of days that the audit
records of a namespace are kept. `BetaFeatureValuesProvider` returns 180 days. An unlimited or a missing value keeps
the records forever.

Retention is enforced by deleting records, not by filtering reads, so the audit listing and the dashboard activity
card show whatever has not been purged yet. A purged record can't come back when the retention is raised later.

- `AuditEventRepository.schedulePurge` (cron `konfigyr.audit.retention.purge-cron`, default `0 30 2 * * *`, `-` disables
  it) adds one `audit.retention-purge` worker queue task per namespace, keyed by the namespace id. A namespace whose
  task is already pending is not added twice, and one whose task is running is purged again afterwards.
- `AuditRetentionPurger` is the queue processor. It resolves the cutoff from the namespace slug and calls
  `AuditEventRepository.purge` until a batch comes back short. `konfigyr.audit.retention.purge-batch-size` (default 1000,
  at least 1) sets the batch size. Each batch is its own transaction. The same `konfigyr.audit.retention.purge-timeout`
  (default `PT10M`) is the queue task timeout and the deadline of the loop, which stops after it and leaves the rest for
  the next purge. The queue does not interrupt a task that times out, so the loop has to stop itself.
- Records are deleted per namespace, because a monthly partition holds the events of every namespace. Dropping a partition
  is only possible when all namespaces have a bounded retention, which is not the case today.

### Profile Limit

`DefaultProfileManager.create` enforces `VaultFeatures.PROFILES_COUNT` (`vault.profiles_count`, a `LimitedFeatureValue`) before
the insert. The limit applies to each service on its own, so the profiles of one service never count for another one of the
same namespace. The service is checked first, an unknown service still fails with `ServiceNotFoundException`. The namespace
slug is resolved from the service, because `Features.get` takes the slug:

- No value in the plan fails with `ProfileLimitReachedException` (`NOT_ALLOWED`), the upgrade hint.
- An unlimited value never blocks.
- A profile count of the service at or above the limit fails with `ProfileLimitReachedException` (`LIMIT_REACHED`).

Both codes respond with a 400 and the `code` problem property, and have their own title and detail in
`problem-detail.properties`. Every profile of the service counts, whatever its `ProfilePolicy` is, so an `IMMUTABLE` profile holds
its slot and only `delete` frees one. `update`, `delete` and applying changes do not check the limit, so a service that is over
its limit keeps working. The count and the insert are not atomic, so concurrent creates can exceed the limit by one.
`BetaFeatureValuesProvider` returns an unlimited value.

### Vault History Retention

`VaultFeatures.CHANGE_HISTORY_RETENTION` (`vault.change_history_retention`, a `LimitedFeatureValue`) is the number of days
that the change history of a namespace is kept. `BetaFeatureValuesProvider` returns 365 days. An unlimited or a missing
value keeps the history forever.

Retention is enforced by deleting rows, not by filtering reads, so `fetchHistory`, `examine` and `traceProperty` show whatever
has not been purged yet. Purged history can't come back when the retention is raised later. Only `vault_change_history` and
`vault_property_history` are purged, the change request trail (`ChangeRequestHistory`) is not.

- `ChangeHistoryService.schedulePurge` (cron `konfigyr.vault.history-retention.purge-cron`, default `0 30 3 * * *`, `-` disables
  it) adds one `vault.history-retention-purge` worker queue task per namespace, keyed by the namespace id. The default
  differs from the audit purge so that the two per-namespace backlogs do not stack in the shared queue. A namespace whose
  task is already pending is not added twice, and one whose task is running is purged again afterwards.
- `ChangeHistoryRetentionPurger` is the queue processor, registered by `ChangeHistoryConfiguration`. It resolves the cutoff
  from the namespace slug and calls `ChangeHistoryService.purge` until a batch comes back short.
  `konfigyr.vault.history-retention.purge-batch-size` (default 1000, at least 1) sets the batch size. Each batch is its own
  transaction. `konfigyr.vault.history-retention.purge-timeout` (default `PT10M`) is the queue task timeout and the deadline of
  the loop, which stops after it and leaves the rest for the next purge. At least one batch always runs. The queue does not
  interrupt a task that times out, so the loop has to stop itself.
- Rows are deleted per namespace, because a monthly partition holds the history of every namespace. The batch limit counts
  `vault_change_history` rows, the `vault_property_history` rows go with them through the `ON DELETE CASCADE` foreign key.
- Recording new history (`ChangeHistoryListener`) does not look at the retention.
- Queue throughput is shared: `WorkerQueue.consume()` claims at most 20 tasks per second across all queues and the default
  executor is unbounded, so a large first purge can run many deletes at once.

### Artifactory / Publications Endpoints

```
GET/HEAD /artifacts/{groupId}/{artifactId}[/{version}]                              @RequiresScope(READ_ARTIFACTS)
POST     /artifacts/{groupId}/{artifactId}/{version}                                @RequiresScope(PUBLISH_ARTIFACTS)  (400 for a new artifact when the private artifact limit is reached)
PUT      /artifacts/{groupId}/{artifactId}/visibility                               @RequiresScope(PUBLISH_ARTIFACTS)  (400 when the private artifact limit is reached)

GET/HEAD /namespaces/{namespace}/artifacts[/{groupId}[/{artifactId}[/{version}]]]    isMember, @RequiresScope(READ_ARTIFACTS)
PUT      /namespaces/{namespace}/artifacts/{groupId}/{artifactId}/visibility        isAdmin, @RequiresScope(PUBLISH_ARTIFACTS)  (400 when the private artifact limit is reached)
DELETE   /namespaces/{namespace}/artifacts/{groupId}/{artifactId}                   isAdmin, @RequiresScope(PUBLISH_ARTIFACTS)  (deregister)
DELETE   /namespaces/{namespace}/artifacts/{groupId}/{artifactId}/{version}         isAdmin, @RequiresScope(PUBLISH_ARTIFACTS)  (retract)
```

### KMS Endpoints

```
GET      /namespaces/{namespace}/kms                              isMember, @RequiresScope(READ_NAMESPACES)
GET      /namespaces/{namespace}/kms/{id}                         isMember
POST     /namespaces/{namespace}/kms                              isAdmin,  @RequiresScope(WRITE_NAMESPACES)   (400 when the keysets limit is reached)
PUT      /namespaces/{namespace}/kms/{id}/rotate                  isAdmin,  @RequiresScope(WRITE_NAMESPACES)
DELETE   /namespaces/{namespace}/kms/{id}                         isAdmin,  @RequiresScope(WRITE_NAMESPACES)
PUT      /namespaces/{namespace}/kms/{id}/keys/{key}/{deactivate|reactivate|compromised|restore}
                                                                   isAdmin,  @RequiresScope(WRITE_NAMESPACES)
POST     /namespaces/{namespace}/kms/{id}/{encrypt|decrypt|sign|verify}   isMember, @RequiresScope(WRITE_NAMESPACES)
```

### Service Manifest / Release Endpoints

Split by audience into two controllers, each with a different auth model — there is no shared
namespace-scoped `/releases` path used by both:

`ServiceManifestController` — plugin-only, namespace-free. Authenticated as a namespace OAuth2 client
(`NamespaceClientId`, `kfg-` prefixed `client_id`); the owning namespace is resolved from the `namespace`
JWT claim (`KonfigyrClaimNames.NAMESPACE`) via `NamespacedPrincipal`, never from a path variable. No
`isMember`/`isAdmin` check — namespace isolation comes from the trusted claim plus `Services.get(ns, slug)`
scoping the service lookup to that namespace.

```
POST   /releases/{service}                  @RequiresScope(PUBLISH_RELEASES)   resolve/open a release
GET    /releases/{service}/{id}             @RequiresScope(PUBLISH_RELEASES)
POST   /releases/{service}/{id}/artifacts   @RequiresScope(PUBLISH_RELEASES)   upload artifact metadata
POST   /releases/{service}/{id}/complete    @RequiresScope(PUBLISH_RELEASES)
```

`ServicesController` — UI-only, namespace-path-scoped, session-authenticated, unchanged `isMember` +
`READ_NAMESPACES` pattern used by the rest of this controller. Read-only: no resolve/upload/complete.

```
GET    /namespaces/{namespace}/services/{slug}/manifest        isMember, @RequiresScope(READ_NAMESPACES)
GET    /namespaces/{namespace}/services/{slug}/releases/{id}   isMember, @RequiresScope(READ_NAMESPACES)
```

Root is `/releases`, matching the `ServiceRelease` aggregate — deliberately not `/publish` (reserved for
the Artifactory bounded context: `PublicationsController`/`Publications`) and not nested under a generic
`/services` wrapper.

## Frontend Routes

File-based TanStack Start routing under `konfigyr-frontend/src/routes`. Most app routes sit under a
pathless `_authenticated` layout; `/auth/*`, `/api/$`, and `/error` do not.

```
/                                                          Dashboard
/account                                                   User account page
/invitations                                               Pending invitations across all namespaces
/join/$key                                                 Invitation acceptance
/namespace/provision                                       Namespace onboarding
/namespace/$namespace                                      Namespace detail
/namespace/$namespace/settings                             Namespace settings
/namespace/$namespace/members                              Member management
/namespace/$namespace/groups[/create|/$groupId[/edit]]     RBAC groups
/namespace/$namespace/invitations                          Pending invitations
/namespace/$namespace/applications[/create|/$id]           OAuth2 client applications
/namespace/$namespace/trusted-issuers[/create|/$id]         Workload identity trusted issuers (list, create from a preset or manually, edit)
/namespace/$namespace/audit                                Audit log
/namespace/$namespace/kms[/create|/$keyset]                Keysets
/namespace/$namespace/services/$service                    Service detail/settings/create-profile
/namespace/$namespace/services/$service/manifest[/artifacts]   Service manifest / artifact metadata
/namespace/$namespace/services/$service/profiles/$profile[/history]   Vault profile access
/namespace/$namespace/services/$service/requests[/$number]      Change requests
/auth/code                                                 OAuth2 callback
/auth/scopes                                               OAuth scopes
```

## Documentation App

`konfigyr-frontend/apps/docs` (`@konfigyr/docs`) is the customer documentation, built with Fumadocs on TanStack Start.
It runs as its own Node.js server and doesn't call the REST API or the IdP.

```
/                  Start page
/docs/$            Guides, MDX files in content/docs
/docs/api/$        API reference, one page per operation in openapi.json
```

- `openapi.json` is imported, not read by path, so the build output needs no files from the repository. It is a
  handwritten placeholder, not the real Konfigyr API.
- `src/components/api` replaces the default Fumadocs schema and response views. The defaults render nested fields and
  other response statuses only after a click, which leaves them out of the server's HTML.

## Frontend Docker Images

`konfigyr-frontend/Dockerfile` builds one app per image. The build argument `APP` names the folder under `apps` and
defaults to `console`. The image contains only the app's `.output`, without `node_modules`.

## Data Flow Example: Creating a Namespace

```
Frontend
  1. User submits form: { slug, name, description }
  2. POST /namespaces (with @RequiresScope(WRITE_NAMESPACES))
  ↓
REST API - namespace module
  3. Validate input (slug unique, format valid)
  4. Create Namespace aggregate in database
  5. Insert the owner as an ADMIN Member directly into NAMESPACE_MEMBERS (a documented direct-table
     exception to the "events only" rule — no NamespaceEvent.MemberAdded is published for this initial
     admin, unlike members added later through an accepted Invitation)
  6. Publish NamespaceEvent.Created
  ↓
REST API - audit module
  7. @TransactionalEventListener catches event
  8. Insert audit record
  ↓
Frontend
  9. Receive 201 Created response
  10. Redirect to /namespace/$namespace
  11. Load namespace data (already cached server-side from loader)
```

## Environment-Specific Deployments

### Development
- Single database (PostgreSQL local or Docker)
- Single IdP (local Spring AuthServer)
- Frontend + API + IdP all local
- KEK typically provided as a local secret

### SaaS (Multi-tenant)
- Shared database (PostgreSQL managed service)
- Shared IdP (konfigyr-identity)
- KEK provided via `CryptoProperties.MasterKey`, typically delivered as a Kubernetes Secret
- CDN for static assets, load-balanced API instances

### On-Premise
- Isolated database per deployment
- On-premise IdP (konfigyr-identity)
- KEK provided via `CryptoProperties.MasterKey`, typically delivered as a Kubernetes Secret
- Behind customer firewall, per-deployment SSL certificates

## Namespace Access Control

Two `NamespaceRole` values, namespace-scoped, enforced via `@PreAuthorize("isMember(#namespace)")` /
`@PreAuthorize("isAdmin(#namespace)")` SpEL (backed by `KonfigyrMethodSecurityExpressionRoot`), combined
with `@RequiresScope` for OAuth-scope checks:

| Role | Permissions |
|------|-------------|
| `ADMIN` | Manage members, billing, services, all configurations |
| `USER` | Manage configurations and deployments only |

OAuth2 clients registered by a namespace (`NamespaceApplication`, created from a `NamespaceApplicationDefinition`
command) authenticate as that namespace and carry permission scopes from the real `OAuthScope` enum —
`namespaces:read/write/delete/invite/publish-releases`, `artifactory:read/publish`,
`profiles:read/write/delete`, `openid` — rather than a user role. See "Namespace & Membership Domain"
above for the `NamespaceClientType` (`SERVICE_ACCOUNT`/`AGENT`/`WORKLOAD`) that governs how each
application authenticates.

## Verification Checklist

- [ ] Understand namespace = tenant boundary
- [ ] Know which module owns each domain entity
- [ ] Understand cross-module event flow
- [ ] Aware of per-service vault encryption (KEK/DEK two-tier model)
- [ ] Know KMS key purposes and lifecycle states
- [ ] Know REST API contracts
- [ ] Understand frontend-to-API communication
- [ ] Aware of OAuth2 scope hierarchy
- [ ] Understand IdP as a protocol broker (not just a JWT issuer)
- [ ] Can trace data through all layers
