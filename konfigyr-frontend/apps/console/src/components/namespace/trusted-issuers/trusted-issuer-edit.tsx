import { FormattedMessage } from 'react-intl';
import { ShieldCheck } from 'lucide-react';
import { useGetTrustedIssuer, useUpdateTrustedIssuer } from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@konfigyr/ui/components/card';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import { TrustedIssuerForm } from './trusted-issuer-form';

import type { Namespace, TrustedIssuer } from '@konfigyr/hooks/types';

function EditStep({ namespace, issuer, onUpdated }: {
  namespace: Namespace;
  issuer: TrustedIssuer;
  onUpdated: () => void | Promise<void>;
}) {
  const { mutateAsync: update } = useUpdateTrustedIssuer(namespace.slug, issuer.id);

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex flex-col items-center gap-6 my-2">
          <ShieldCheck size={64} strokeWidth="1" className="text-secondary" />
          <p className="text-center text-lg lg:text-xl">
            <FormattedMessage
              defaultMessage="Edit {name}"
              description="Heading on the trusted issuer edit form"
              values={{ name: issuer.name }}
            />
          </p>
        </CardTitle>
        <CardDescription>
          <FormattedMessage
            defaultMessage="A change applies to the next token exchange. Tokens that were already exchanged stay valid until they expire."
            description="Description text that is shown when an admin edits a trusted issuer"
          />
        </CardDescription>
      </CardHeader>
      <CardContent>
        <TrustedIssuerForm
          issuer={issuer}
          handleSubmit={async (payload) => {
            await update(payload);
            await onUpdated();
          }}
        />
      </CardContent>
    </Card>
  );
}

/**
 * Loads the trusted issuer with the given identifier and lets the admin edit it.
 */
export function TrustedIssuerEdit({ namespace, id, onUpdated }: {
  namespace: Namespace;
  id: string;
  onUpdated: () => void | Promise<void>;
}) {
  const { data: issuer, error, isPending, isError } = useGetTrustedIssuer(namespace.slug, id);

  if (isPending) {
    return <Skeleton data-slot="trusted-issuer-edit-skeleton" className="w-full h-64 rounded-xl" />;
  }

  if (isError) {
    return <ErrorState error={error} />;
  }

  return <EditStep namespace={namespace} issuer={issuer} onUpdated={onUpdated} />;
}
