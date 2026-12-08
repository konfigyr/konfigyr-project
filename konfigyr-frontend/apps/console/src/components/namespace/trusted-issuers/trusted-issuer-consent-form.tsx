import { z } from 'zod';
import { useRef } from 'react';
import { FormattedMessage } from 'react-intl';
import { useErrorNotification } from '@konfigyr/components/error';
import { FormControl, FormInput, useForm, useFormSubmit } from '@konfigyr/ui/components/form';
import { toServerFormErrors } from './errors';

import type { StartTrustedIssuerConsent, TrustedIssuerPreset } from '@konfigyr/hooks/types';

const schema = z.object({
  name: z.string().trim()
    .min(3, 'Name must have at least 3 characters')
    .max(30, 'Name cannot have more than 30 characters'),
});

/**
 * Form that starts the consent flow of a preset. The admin only names the trusted issuer, the provider
 * supplies the remaining values when the consent is granted.
 */
export function TrustedIssuerConsentForm({ preset, handleSubmit }: {
  preset: TrustedIssuerPreset;
  handleSubmit: (payload: StartTrustedIssuerConsent) => void | Promise<void>;
}) {
  const errorNotification = useErrorNotification();
  const pending = useRef(false);

  const form = useForm({
    defaultValues: { name: '' },
    validators: {
      onSubmit: schema,
      onSubmitAsync: async ({ value }) => {
        if (pending.current) {
          return undefined;
        }

        pending.current = true;

        try {
          await handleSubmit({ name: value.name.trim() });
        } catch (error) {
          // the form stays blocked after a successful start, while the browser leaves for the provider
          pending.current = false;

          const mapped = toServerFormErrors(error, pointer => (pointer === 'name' ? pointer : undefined));
          if (mapped) {
            return mapped;
          }

          errorNotification(error);
        }

        return undefined;
      },
    },
  });

  return (
    <form.AppForm>
      <form name="trusted-issuer-consent-form" className="grid gap-4" onSubmit={useFormSubmit(form)}>
        <form.AppField name="name" children={() => (
          <FormControl
            label={<FormattedMessage
              defaultMessage="Name"
              description="Label for the trusted issuer name form field"
            />}
            description={<FormattedMessage
              defaultMessage="Enter a name to recognize this trusted issuer by."
              description="Help text for the trusted issuer name field"
            />}
            render={<FormInput />}
          />
        )} />

        <form.Submit>
          <FormattedMessage
            defaultMessage="Continue to {provider}"
            description="Button label that sends the admin to the provider to grant the consent for a trusted issuer"
            values={{ provider: preset.label }}
          />
        </form.Submit>
      </form>
    </form.AppForm>
  );
}
