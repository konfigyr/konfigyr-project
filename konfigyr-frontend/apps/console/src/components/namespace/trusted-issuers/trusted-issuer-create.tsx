import { FormattedMessage } from 'react-intl';
import { Link } from '@tanstack/react-router';
import { ChevronDown, ShieldCheck } from 'lucide-react';
import {
  useApplyTrustedIssuerPreset,
  useCreateTrustedIssuer,
  useGetTrustedIssuerPresets,
  useStartTrustedIssuerConsent,
} from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import { Button, buttonVariants } from '@konfigyr/ui/components/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@konfigyr/ui/components/card';
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@konfigyr/ui/components/collapsible';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import { TrustedIssuerConsentForm } from './trusted-issuer-consent-form';
import { TrustedIssuerForm } from './trusted-issuer-form';
import { TrustedIssuerPresetForm } from './trusted-issuer-preset-form';
import { TrustedIssuerSourceForm } from './trusted-issuer-source-form';

import type { TrustedIssuerSource } from './trusted-issuer-source-form';

import type { ReactNode } from 'react';
import type { Namespace, TrustedIssuerPreset } from '@konfigyr/hooks/types';

function ConfigurationCard({ description, children }: { description: ReactNode, children: ReactNode }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex flex-col items-center gap-6 my-2">
          <ShieldCheck size={64} strokeWidth="1" className="text-secondary" />
          <p className="text-center text-lg lg:text-xl">
            <FormattedMessage
              defaultMessage="Configure your trusted issuer"
              description="Heading on the trusted issuer creation form step"
            />
          </p>
        </CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent>
        {children}
      </CardContent>
    </Card>
  );
}

function ManualStep({ namespace, onCreated }: { namespace: Namespace, onCreated: () => void | Promise<void> }) {
  const { mutateAsync: create } = useCreateTrustedIssuer(namespace.slug);

  return (
    <ConfigurationCard
      description={
        <FormattedMessage
          defaultMessage="Workloads that present a token from this issuer can exchange it for a Konfigyr token, as long as the token passes every check below."
          description="Description text that is shown when an admin creates a trusted issuer manually"
        />
      }
    >
      <TrustedIssuerForm
        handleSubmit={async (payload) => {
          await create(payload);
          await onCreated();
        }}
      />
    </ConfigurationCard>
  );
}

/**
 * Callback that receives the provider page where the admin grants the consent of a preset.
 */
export type ConsentStartedHandler = (preset: TrustedIssuerPreset, consentUri: string) => void | Promise<void>;

/**
 * Checks whether the preset supports the consent flow of its provider.
 */
const isConsenting = (preset: TrustedIssuerPreset) => preset.links?.some(link => link.rel === 'consent') ?? false;

function ConsentStep({ namespace, preset, onCreated, onConsentStarted }: {
  namespace: Namespace;
  preset: TrustedIssuerPreset;
  onCreated: () => void | Promise<void>;
  onConsentStarted: ConsentStartedHandler;
}) {
  const { mutateAsync: start } = useStartTrustedIssuerConsent(namespace.slug, preset.id);
  const { mutateAsync: apply } = useApplyTrustedIssuerPreset(namespace.slug, preset.id);

  return (
    <ConfigurationCard
      description={
        <FormattedMessage
          defaultMessage="Konfigyr sends you to {provider} to grant access. Once you approve it, you are brought back and the trusted issuer is created for you."
          description="Description text that is shown when an admin creates a trusted issuer through the consent flow of a preset"
          values={{ provider: preset.label }}
        />
      }
    >
      <div className="grid gap-6">
        <TrustedIssuerConsentForm
          preset={preset}
          handleSubmit={async (payload) => {
            const { consentUri } = await start(payload);
            await onConsentStarted(preset, consentUri);
          }}
        />

        <Collapsible className="group/consent grid gap-4 border-t pt-4">
          <CollapsibleTrigger
            className="flex items-center gap-2 text-sm text-muted-foreground hover:text-foreground w-fit"
          >
            <ChevronDown size={16} className="transition-transform group-data-open/consent:rotate-180" />
            <FormattedMessage
              defaultMessage="Enter the values yourself instead"
              description="Toggle that shows the preset form, for admins who already granted access to the provider"
            />
          </CollapsibleTrigger>
          <CollapsibleContent className="grid gap-4">
            <p className="text-sm text-muted-foreground">
              <FormattedMessage
                defaultMessage="Use this if access to {provider} was already granted, for example from its command line."
                description="Help text of the preset form that is shown as an alternative to the consent flow"
                values={{ provider: preset.label }}
              />
            </p>
            <TrustedIssuerPresetForm
              preset={preset}
              handleSubmit={async (payload) => {
                await apply(payload);
                await onCreated();
              }}
            />
          </CollapsibleContent>
        </Collapsible>
      </div>
    </ConfigurationCard>
  );
}

function PresetStep({ namespace, preset, onCreated, onConsentStarted }: {
  namespace: Namespace;
  preset: TrustedIssuerPreset;
  onCreated: () => void | Promise<void>;
  onConsentStarted: ConsentStartedHandler;
}) {
  const { mutateAsync: apply } = useApplyTrustedIssuerPreset(namespace.slug, preset.id);

  if (isConsenting(preset)) {
    return <ConsentStep namespace={namespace} preset={preset} onCreated={onCreated} onConsentStarted={onConsentStarted} />;
  }

  return (
    <ConfigurationCard
      description={
        <FormattedMessage
          defaultMessage="Konfigyr fills in the issuer, keys and audience for {provider}. You only need to name the trusted issuer and enter the values below."
          description="Description text that is shown when an admin creates a trusted issuer from a preset"
          values={{ provider: preset.label }}
        />
      }
    >
      <TrustedIssuerPresetForm
        preset={preset}
        handleSubmit={async (payload) => {
          await apply(payload);
          await onCreated();
        }}
      />
    </ConfigurationCard>
  );
}

function SelectedPreset({ namespace, preset: id, onCreated, onConsentStarted }: {
  namespace: Namespace;
  preset: string;
  onCreated: () => void | Promise<void>;
  onConsentStarted: ConsentStartedHandler;
}) {
  const { data: presets, error, isPending, isError, refetch } = useGetTrustedIssuerPresets(namespace.slug);

  if (isPending) {
    return <Skeleton data-slot="trusted-issuer-preset-skeleton" className="w-full h-64 rounded-xl" />;
  }

  if (isError) {
    return (
      <div className="grid gap-2">
        <ErrorState error={error} />
        <Button type="button" variant="outline" size="sm" className="w-fit" onClick={() => refetch()}>
          <FormattedMessage
            defaultMessage="Try again"
            description="Button label that retries loading the trusted issuer presets"
          />
        </Button>
      </div>
    );
  }

  const preset = presets.find(it => it.id === id);

  if (!preset) {
    return (
      <div className="grid gap-4 justify-items-start">
        <p>
          <FormattedMessage
            defaultMessage="This trusted issuer preset is not available."
            description="Message shown when the selected trusted issuer preset does not exist"
          />
        </p>
        <Link
          to="/namespace/$namespace/trusted-issuers/create"
          params={{ namespace: namespace.slug }}
          className={buttonVariants({ variant: 'outline' })}
        >
          <FormattedMessage
            defaultMessage="Choose another option"
            description="Link label that returns to the trusted issuer source selection step"
          />
        </Link>
      </div>
    );
  }

  return <PresetStep namespace={namespace} preset={preset} onCreated={onCreated} onConsentStarted={onConsentStarted} />;
}

/**
 * The trusted issuer creation flow. Without a source, the admin chooses between the presets of the API and
 * the manual setup. The chosen source is kept by the caller, so that it survives a page reload.
 *
 * A preset that supports the consent flow of its provider offers it first. The caller receives the provider
 * page and sends the admin there.
 */
export function TrustedIssuerCreate({ namespace, source, onSourceSelect, onCreated, onConsentStarted }: {
  namespace: Namespace;
  source?: TrustedIssuerSource;
  onSourceSelect: (source: TrustedIssuerSource) => void | Promise<void>;
  onCreated: () => void | Promise<void>;
  onConsentStarted: ConsentStartedHandler;
}) {
  if (source?.manual) {
    return <ManualStep namespace={namespace} onCreated={onCreated} />;
  }

  if (source?.preset) {
    return (
      <SelectedPreset
        namespace={namespace}
        preset={source.preset}
        onCreated={onCreated}
        onConsentStarted={onConsentStarted}
      />
    );
  }

  return <TrustedIssuerSourceForm namespace={namespace} onSubmit={onSourceSelect} />;
}
