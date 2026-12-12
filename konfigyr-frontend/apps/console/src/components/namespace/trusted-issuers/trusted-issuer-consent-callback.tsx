import { useEffect, useRef, useState } from 'react';
import { FormattedMessage } from 'react-intl';
import { isHTTPError } from 'ky';
import { Link } from '@tanstack/react-router';
import { ShieldAlert } from 'lucide-react';
import { useCompleteTrustedIssuerConsent } from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import { buttonVariants } from '@konfigyr/ui/components/button';
import { EmptyState } from '@konfigyr/ui/components/empty';
import { Spinner } from '@konfigyr/ui/components/spinner';
import { toast } from '@konfigyr/ui/components/toast';

import type { ReactNode } from 'react';
import type { TrustedIssuerConsentCompleted } from '@konfigyr/hooks/types';

const STORAGE_PREFIX = 'konfigyr.trusted-issuer-consent.';

/**
 * Remembers the namespace that started the consent flow of the preset. The provider does not send it back,
 * and the console needs it to link back to the namespace when the consent fails.
 */
export const rememberConsentNamespace = (preset: string, namespace: string) => {
  window.sessionStorage.setItem(STORAGE_PREFIX + preset, namespace);
};

const recallConsentNamespace = (preset: string) => window.sessionStorage.getItem(STORAGE_PREFIX + preset);

const forgetConsentNamespace = (preset: string) => window.sessionStorage.removeItem(STORAGE_PREFIX + preset);

function ConsentFailed({ preset, namespace, title, description }: {
  preset: string;
  namespace: string | null;
  title: ReactNode;
  description: ReactNode;
}) {
  return (
    <EmptyState
      icon={<ShieldAlert />}
      size="lg"
      title={title}
      description={description}
    >
      {namespace ? (
        <div className="flex flex-wrap justify-center gap-2">
          <Link
            to="/namespace/$namespace/trusted-issuers/create"
            params={{ namespace }}
            search={{ preset }}
            className={buttonVariants()}
          >
            <FormattedMessage
              defaultMessage="Start again"
              description="Link label that restarts the trusted issuer creation after a failed consent"
            />
          </Link>
          <Link
            to="/namespace/$namespace/trusted-issuers"
            params={{ namespace }}
            className={buttonVariants({ variant: 'outline' })}
          >
            <FormattedMessage
              defaultMessage="Back to trusted issuers"
              description="Link label that returns to the trusted issuers of the namespace after a failed consent"
            />
          </Link>
        </div>
      ) : (
        <Link to="/" className={buttonVariants({ variant: 'outline' })}>
          <FormattedMessage
            defaultMessage="Go to your namespaces"
            description="Link label that returns to the console home page after a failed consent of an unknown namespace"
          />
        </Link>
      )}
    </EmptyState>
  );
}

/**
 * Describes why the API rejected the consent with the given status, or returns `undefined` for a status
 * that the generic error state should explain.
 */
const describeRejection = (status: number): { title: ReactNode, description: ReactNode } | undefined => {
  switch (status) {
    case 400:
      return {
        title: <FormattedMessage
          defaultMessage="This setup link is no longer valid"
          description="Title shown when the trusted issuer consent state is invalid, expired or already used"
        />,
        description: <FormattedMessage
          defaultMessage="The link expires after 10 minutes and works only once, for the administrator who started the setup. Start the setup again to continue."
          description="Explanation shown when the trusted issuer consent state is invalid, expired or already used"
        />,
      };
    case 403:
      return {
        title: <FormattedMessage
          defaultMessage="Only namespace administrators can finish this setup"
          description="Title shown when a user without the admin role completes a trusted issuer consent"
        />,
        description: <FormattedMessage
          defaultMessage="Ask an administrator of the namespace to add the trusted issuer."
          description="Explanation shown when a user without the admin role completes a trusted issuer consent"
        />,
      };
    case 404:
      return {
        title: <FormattedMessage
          defaultMessage="This setup is not available"
          description="Title shown when the trusted issuer preset of a consent is not available"
        />,
        description: <FormattedMessage
          defaultMessage="The provider of this trusted issuer can't be set up this way anymore. Create the trusted issuer from the namespace instead."
          description="Explanation shown when the trusted issuer preset of a consent is not available"
        />,
      };
    case 409:
      return {
        title: <FormattedMessage
          defaultMessage="This trusted issuer already exists"
          description="Title shown when the trusted issuer of a consent already exists in the namespace"
        />,
        description: <FormattedMessage
          defaultMessage="The namespace already trusts this issuer. You can find it in the list of trusted issuers."
          description="Explanation shown when the trusted issuer of a consent already exists in the namespace"
        />,
      };
    default:
      return undefined;
  }
};

/**
 * Completes the consent flow of a preset when the provider sends the admin back to the console.
 *
 * The parameters are the query parameters of the provider redirect. When the provider reports an error,
 * the consent is not completed and the admin is told that access was not granted. Otherwise, the state and
 * the remaining parameters are sent to the API exactly once, as the state can only be used once.
 */
export function TrustedIssuerConsentCallback({ preset, parameters, onCompleted }: {
  preset: string;
  parameters: Record<string, string>;
  onCompleted: (result: TrustedIssuerConsentCompleted) => void | Promise<void>;
}) {
  const { mutateAsync: complete, error, isError } = useCompleteTrustedIssuerConsent(preset);
  const [namespace, setNamespace] = useState<string | null>(null);
  const started = useRef(false);

  const { state, error: providerError, ...rest } = parameters;

  useEffect(() => {
    setNamespace(recallConsentNamespace(preset));
  }, [preset]);

  useEffect(() => {
    if (started.current || providerError || !state) {
      return;
    }

    started.current = true;

    complete({ state, parameters: rest }).catch(() => {
      // the error is rendered from the mutation state
      return undefined;
    }).then(async (result) => {
      if (!result) {
        return;
      }

      forgetConsentNamespace(preset);

      toast.add({
        type: 'success',
        title: <FormattedMessage
          defaultMessage="The {name} trusted issuer was successfully created."
          description="Success message for a trusted issuer that was created through a consent flow"
          values={{ name: <strong>{result.issuer.name}</strong> }}
        />,
      });

      await onCompleted(result);
    });
  }, []);

  if (providerError) {
    return (
      <ConsentFailed
        preset={preset}
        namespace={namespace}
        title={<FormattedMessage
          defaultMessage="Access was not granted"
          description="Title shown when the provider returned an error instead of the consent"
        />}
        description={providerError === 'access_denied' ? (
          <FormattedMessage
            defaultMessage="The consent was cancelled or declined, so no trusted issuer was created. Start the setup again to grant access."
            description="Explanation shown when the admin cancelled or declined the consent at the provider"
          />
        ) : (
          <FormattedMessage
            defaultMessage="The provider could not complete the consent, so no trusted issuer was created. Try again later."
            description="Explanation shown when the provider returned an error other than a declined consent"
          />
        )}
      />
    );
  }

  if (!state) {
    return (
      <ConsentFailed
        preset={preset}
        namespace={namespace}
        {...describeRejection(400)!}
      />
    );
  }

  if (isError) {
    const rejection = isHTTPError(error) ? describeRejection(error.response.status) : undefined;

    if (!rejection) {
      return <ErrorState error={error} />;
    }

    return <ConsentFailed preset={preset} namespace={namespace} {...rejection} />;
  }

  return (
    <div className="flex flex-col items-center gap-4 py-12 text-muted-foreground">
      <Spinner className="size-8" />
      <p>
        <FormattedMessage
          defaultMessage="Finishing the trusted issuer setup..."
          description="Message shown while the console completes the trusted issuer consent"
        />
      </p>
    </div>
  );
}
