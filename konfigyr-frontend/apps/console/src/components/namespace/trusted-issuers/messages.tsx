import { FormattedMessage } from 'react-intl';

export function TrustedIssuersTitle() {
  return (
    <FormattedMessage
      defaultMessage="Trusted issuers"
      description="Namespace trusted issuers page title"
    />
  );
}

export function CreateTrustedIssuerLabel() {
  return (
    <FormattedMessage
      defaultMessage="Create trusted issuer"
      description="Create trusted issuer label text"
    />
  );
}

export function UpdateTrustedIssuerLabel() {
  return (
    <FormattedMessage
      defaultMessage="Update trusted issuer"
      description="Update trusted issuer label text"
    />
  );
}

export function TrustedIssuerNameLabel() {
  return (
    <FormattedMessage
      defaultMessage="Name"
      description="Column header for the name of a trusted issuer in the trusted issuers table"
    />
  );
}

export function TrustedIssuerUriLabel() {
  return (
    <FormattedMessage
      defaultMessage="Issuer URI"
      description="Column header for the issuer URI of a trusted issuer in the trusted issuers table"
    />
  );
}

export function TrustedIssuerStatusLabel() {
  return (
    <FormattedMessage
      defaultMessage="Status"
      description="Column header for the status of a trusted issuer in the trusted issuers table"
    />
  );
}

export function EnableTrustedIssuerLabel() {
  return (
    <FormattedMessage
      defaultMessage="Enable"
      description="Menu item label that enables an inactive trusted issuer"
    />
  );
}

export function DisableTrustedIssuerLabel() {
  return (
    <FormattedMessage
      defaultMessage="Disable"
      description="Menu item label that disables an active trusted issuer"
    />
  );
}

export function ActiveTrustedIssuersOnlyLabel() {
  return (
    <FormattedMessage
      defaultMessage="Active only"
      description="Label of the toggle that limits the trusted issuers list to the active ones"
    />
  );
}
