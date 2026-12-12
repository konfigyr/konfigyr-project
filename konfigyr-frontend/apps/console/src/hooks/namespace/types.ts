import type { Pageable, RepresentationModel } from '@konfigyr/hateoas';
import type { Artifact, PropertyDescriptor } from '@konfigyr/hooks/artifactory/types';

export interface Namespace {
  id: string;
  name: string;
  slug: string;
  description?: string;
  avatar?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface NamespaceOAuthScope {
  name: string;
  description?: string;
}

export interface CreateNamespace {
  name?: string;
  slug?: string;
  description?: string;
}

export interface Service {
  id: string;
  namespace: string;
  name: string;
  slug: string;
  description?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface CreateService {
  name?: string;
  slug?: string;
  description?: string;
}

export interface Manifest {
  id: string;
  name: string;
  checksum?: string;
  artifacts: Array<Artifact>;
}

export interface ServiceCatalogProperty extends PropertyDescriptor {
  artifact: string,
}

export interface ServiceCatalog {
  service: Service,
  version?: string,
  properties: Array<ServiceCatalogProperty>
}

export type NamespaceApplicationType = 'SERVICE_ACCOUNT' | 'AGENT' | 'WORKLOAD';

export interface AgentApplicationSettings {
  type: 'agent';
  redirectUris: Array<string>;
}

export interface ValueClaimCondition {
  type: 'value';
  claim: string;
  value: string;
}

export interface PatternClaimCondition {
  type: 'pattern';
  claim: string;
  pattern: string;
}

export interface CompositeClaimCondition {
  type: 'composite';
  operator: 'all' | 'any';
  claim: string;
  conditions: Array<ValueClaimCondition | PatternClaimCondition>;
}

export type ClaimCondition = ValueClaimCondition | PatternClaimCondition | CompositeClaimCondition;

export interface WorkloadApplicationSettings {
  type: 'workload';
  issuerUri: string;
  conditions: Array<ClaimCondition>;
}

export type NamespaceApplicationSettings = AgentApplicationSettings | WorkloadApplicationSettings | null;

export interface NamespaceApplication {
  id: string,
  name: string;
  clientId: string;
  clientSecret?: string;
  scopes: string;
  expiresAt?: string;
  type: NamespaceApplicationType;
  settings: NamespaceApplicationSettings;
}

export interface CreateNamespaceApplication {
  name: string;
  type: NamespaceApplicationType;
  scopes?: string;
  expiresAt?: string;
  settings: NamespaceApplicationSettings;
}

export type SignatureAlgorithm = 'RS256' | 'RS384' | 'RS512' | 'PS256' | 'PS384' | 'PS512' | 'ES256' | 'ES384' | 'ES512';

export interface TrustedIssuer {
  id: string;
  name: string;
  description?: string | null;
  issuerUri: string;
  jwksUri?: string | null;
  active: boolean;
  allowedAudiences: Array<string>;
  claimConditions: Array<ClaimCondition>;
  maxTokenAge?: string | null;
  allowedAlgorithms: Array<SignatureAlgorithm>;
  createdAt?: string;
  updatedAt?: string;
}

export interface TrustedIssuerSearchQuery extends Pageable {
  term?: string;
  active?: boolean;
}

export interface CreateTrustedIssuer {
  name: string;
  description?: string;
  issuerUri: string;
  jwksUri?: string;
  allowedAudiences: Array<string>;
  claimConditions?: Array<ClaimCondition>;
  maxTokenAge?: string;
  allowedAlgorithms: Array<SignatureAlgorithm>;
  active?: boolean;
}

/**
 * The type of value that a trusted issuer preset needs from the admin. Unknown types are rendered as text.
 */
export type TrustedIssuerPresetInputType = 'GUID' | (string & {});

/**
 * The type of claim condition that the value of a preset input can become.
 */
export type TrustedIssuerPresetConditionType = 'value' | 'pattern';

/**
 * A value that a trusted issuer preset needs from the admin. An input that is a condition on a claim
 * names that claim and the condition types that it allows, any other input has neither.
 */
export interface TrustedIssuerPresetInput {
  name: string;
  type: TrustedIssuerPresetInputType;
  claim?: string | null;
  conditionTypes: Array<TrustedIssuerPresetConditionType>;
}

/**
 * A preset that creates a trusted issuer for a provider. A preset that supports the consent flow of its
 * provider carries a `consent` link.
 */
export interface TrustedIssuerPreset extends RepresentationModel {
  id: string;
  label: string;
  inputs: Array<TrustedIssuerPresetInput>;
}

export interface ApplyTrustedIssuerPresetInput {
  value: string;
  type?: TrustedIssuerPresetConditionType;
}

export interface ApplyTrustedIssuerPreset {
  name: string;
  inputs: Record<string, ApplyTrustedIssuerPresetInput>;
}

export interface StartTrustedIssuerConsent {
  name: string;
}

/**
 * The provider page where the admin grants the consent.
 */
export interface TrustedIssuerConsentStarted {
  consentUri: string;
}

/**
 * The state and the remaining query parameters that the provider sends back to the console.
 */
export interface CompleteTrustedIssuerConsent {
  state: string;
  parameters: Record<string, string>;
}

/**
 * The trusted issuer that the consent created, and the slug of its namespace.
 */
export interface TrustedIssuerConsentCompleted {
  namespace: string;
  issuer: TrustedIssuer;
}
