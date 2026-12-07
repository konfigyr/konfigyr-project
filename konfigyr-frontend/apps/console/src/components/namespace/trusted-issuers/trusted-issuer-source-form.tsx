import { FormattedMessage } from 'react-intl';
import { Cloud, ShieldCheck } from 'lucide-react';
import { useGetTrustedIssuerPresets } from '@konfigyr/hooks';
import { ErrorState, useErrorNotification } from '@konfigyr/components/error';
import { Button } from '@konfigyr/ui/components/button';
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardFooter,
  CardHeader,
  CardTitle,
} from '@konfigyr/ui/components/card';
import { useForm, useFormSubmit } from '@konfigyr/ui/components/form';
import { Label } from '@konfigyr/ui/components/label';
import { RadioGroup, RadioGroupItem } from '@konfigyr/ui/components/radio-group';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import { cn } from '@konfigyr/ui/lib/utils';
import { humanizeInputName } from './preset-input';

import type { ReactNode } from 'react';
import type { Namespace } from '@konfigyr/hooks/types';

/**
 * The chosen way to set up a trusted issuer: either a preset of the API or the manual setup.
 */
export interface TrustedIssuerSource {
  preset?: string;
  manual?: boolean;
}

/*
 * The values of the radio group. A preset is prefixed, so that no preset identifier can be mistaken for the manual setup.
 */
const MANUAL_VALUE = 'manual';
const PRESET_PREFIX = 'preset:';

const toSource = (value: string): TrustedIssuerSource => (
  value.startsWith(PRESET_PREFIX) ? { preset: value.slice(PRESET_PREFIX.length) } : { manual: true }
);

function SourceOption({ value, selected, icon, title, description }: {
  value: string;
  selected: boolean;
  icon: ReactNode;
  title: ReactNode;
  description: ReactNode;
}) {
  return (
    <Label
      className={cn(
        'cursor-pointer border gap-4 rounded-xl p-4 transition-colors',
        selected ? 'border-primary bg-primary/5 dark:bg-primary/10' : 'border-transparent hover:bg-muted/50',
      )}
    >
      <RadioGroupItem value={value} />
      <span className="flex items-start gap-3">
        <span className="mt-0.5 text-muted-foreground">{icon}</span>
        <span className="grid gap-1">
          <span className="font-medium">{title}</span>
          <span className="text-sm font-normal text-muted-foreground">{description}</span>
        </span>
      </span>
    </Label>
  );
}

/**
 * The first step of the trusted issuer creation: the admin picks one of the presets that the API
 * offers or the manual setup. The manual setup is always offered, even when the presets can't be loaded.
 */
export function TrustedIssuerSourceForm({ namespace, onSubmit }: {
  namespace: Namespace;
  onSubmit: (source: TrustedIssuerSource) => void | Promise<void>;
}) {
  const errorNotification = useErrorNotification();
  const { data: presets, error, isPending, isError, refetch } = useGetTrustedIssuerPresets(namespace.slug);

  const form = useForm({
    defaultValues: { source: MANUAL_VALUE },
    onSubmit: async ({ value }) => {
      try {
        await onSubmit(toSource(value.source));
      } catch (e) {
        errorNotification(e);
      }
    },
  });

  return (
    <form.AppForm>
      <form name="trusted-issuer-source-form" onSubmit={useFormSubmit(form)}>
        <Card className="border">
          <CardHeader>
            <CardTitle className="flex flex-col items-center gap-6 my-2">
              <ShieldCheck size={64} strokeWidth="1" />
              <p className="text-center text-lg lg:text-xl">
                <FormattedMessage
                  defaultMessage="How do you want to set up the trusted issuer?"
                  description="Heading on the trusted issuer source selection step"
                />
              </p>
            </CardTitle>
            <CardDescription className="text-center">
              <FormattedMessage
                defaultMessage="Pick your cloud provider to fill in the issuer, keys and audience for you, or configure every value yourself."
                description="Subtext on the trusted issuer source selection step"
              />
            </CardDescription>
          </CardHeader>
          <CardContent className="grid gap-4">
            {isError && (
              <div className="grid gap-2">
                <ErrorState error={error} />
                <Button type="button" variant="outline" size="sm" className="w-fit" onClick={() => refetch()}>
                  <FormattedMessage
                    defaultMessage="Try again"
                    description="Button label that retries loading the trusted issuer presets"
                  />
                </Button>
              </div>
            )}

            <form.AppField name="source" children={(field) => (
              <RadioGroup value={field.state.value} onValueChange={field.handleChange}>
                {isPending && (
                  <Skeleton data-slot="trusted-issuer-presets-skeleton" className="w-full h-16 rounded-xl" />
                )}

                {presets?.map(preset => (
                  <SourceOption
                    key={preset.id}
                    value={`${PRESET_PREFIX}${preset.id}`}
                    selected={field.state.value === `${PRESET_PREFIX}${preset.id}`}
                    icon={<Cloud size="1.25rem" />}
                    title={preset.label}
                    description={
                      <FormattedMessage
                        defaultMessage="Only needs your {inputs}."
                        description="Description of a trusted issuer preset that lists the values the admin has to enter"
                        values={{
                          inputs: preset.inputs.map(input => humanizeInputName(input.name)).join(', '),
                        }}
                      />
                    }
                  />
                ))}

                <SourceOption
                  value={MANUAL_VALUE}
                  selected={field.state.value === MANUAL_VALUE}
                  icon={<ShieldCheck size="1.25rem" />}
                  title={
                    <FormattedMessage
                      defaultMessage="Manual setup"
                      description="Title of the manual trusted issuer setup option"
                    />
                  }
                  description={
                    <FormattedMessage
                      defaultMessage="Enter the issuer, key URL, audiences and signing algorithms yourself."
                      description="Description of the manual trusted issuer setup option"
                    />
                  }
                />
              </RadioGroup>
            )} />
          </CardContent>
          <CardFooter>
            <CardAction>
              <form.Submit>
                <FormattedMessage
                  defaultMessage="Continue to issuer configuration"
                  description="Trusted issuer source selector form submit button label"
                />
              </form.Submit>
            </CardAction>
          </CardFooter>
        </Card>
      </form>
    </form.AppForm>
  );
}
