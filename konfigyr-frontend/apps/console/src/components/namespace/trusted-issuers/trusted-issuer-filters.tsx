import { useForm, useFormSubmit } from '@konfigyr/ui/components/form';
import { ActiveTrustedIssuersOnlyLabel } from './messages';

import type { TrustedIssuerSearchQuery } from '@konfigyr/hooks/types';

export function TrustedIssuerFilters({ query, onQueryChange }: {
  query: TrustedIssuerSearchQuery,
  onQueryChange: (query: TrustedIssuerSearchQuery) => void,
}) {
  const form = useForm({
    defaultValues: {
      term: query.term || '',
      active: query.active === true,
    },
    listeners: {
      onChangeDebounceMs: 200,
      onChange: ({ formApi }) => formApi.handleSubmit(),
    },
    onSubmit: ({ value }) => onQueryChange({
      term: value.term ? value.term : undefined,
      active: value.active ? true : undefined,
    }),
  });

  const onSubmit = useFormSubmit(form);

  return (
    <form.AppForm>
      <form name="trusted-issuer-filters" className="flex items-center gap-4 grow" onSubmit={onSubmit}>
        <form.AppField
          name="term"
          children={(field) => (
            <field.Control
              className="grow"
              render={
                <field.SearchInput
                  placeholder="Search trusted issuers..."
                  aria-label="Search trusted issuers"
                />
              }
            />
          )}
        />

        <form.AppField
          name="active"
          children={(field) => (
            <field.Control
              className="w-auto"
              render={
                <div className="flex items-center gap-2 text-sm whitespace-nowrap">
                  <field.Switch aria-label="Active only" />
                  <ActiveTrustedIssuersOnlyLabel />
                </div>
              }
            />
          )}
        />
      </form>
    </form.AppForm>
  );
}
