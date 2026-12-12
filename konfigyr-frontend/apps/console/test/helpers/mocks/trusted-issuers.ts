import type { TrustedIssuer, TrustedIssuerPreset } from '@konfigyr/hooks/types';

export const azurePreset: TrustedIssuerPreset = {
  id: 'azure',
  label: 'Microsoft Azure',
  inputs: [{ name: 'tenantId', type: 'GUID', claim: 'tid', conditionTypes: ['value'] }],
};

export const consentingAzurePreset: TrustedIssuerPreset = {
  ...azurePreset,
  links: [{
    rel: 'consent',
    href: 'http://localhost/namespaces/konfigyr/trusted-issuers/presets/azure/consent',
    method: 'POST',
  }],
};

export const gitlabPreset: TrustedIssuerPreset = {
  id: 'gitlab',
  label: 'GitLab CI/CD',
  inputs: [
    { name: 'instance_url', type: 'TEXT', conditionTypes: [] },
    { name: 'namespace_path', type: 'TEXT', claim: 'namespace_path', conditionTypes: ['value', 'pattern'] },
    { name: 'audience', type: 'TEXT', conditionTypes: [] },
  ],
};

export const azureIssuer: TrustedIssuer = {
  id: 'azure-issuer-id',
  name: 'Azure production',
  description: null,
  issuerUri: 'https://login.microsoftonline.com/5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41/v2.0',
  jwksUri: 'https://login.microsoftonline.com/5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41/discovery/v2.0/keys',
  active: true,
  allowedAudiences: ['b7f2c1d4-3a5e-4c68-9d10-27e8a4f0b913'],
  claimConditions: [],
  maxTokenAge: null,
  allowedAlgorithms: ['RS256'],
};

export const inactiveIssuer: TrustedIssuer = {
  id: 'inactive-issuer-id',
  name: 'Legacy issuer',
  description: 'Not used anymore',
  issuerUri: 'https://issuer.example.com',
  jwksUri: null,
  active: false,
  allowedAudiences: ['konfigyr'],
  claimConditions: [{ type: 'value', claim: 'groups', value: 'backend' }],
  maxTokenAge: 'PT1H',
  allowedAlgorithms: ['RS256', 'ES384'],
};
