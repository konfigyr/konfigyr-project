import { FormattedMessage } from 'react-intl';
import { Link } from '@tanstack/react-router';
import { ChevronRightIcon, PlusIcon, ShieldCheck, ShieldOff } from 'lucide-react';
import { useGetTrustedIssuers } from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import { PageResponsePagination } from '@konfigyr/components/pagination';
import { Badge } from '@konfigyr/ui/components/badge';
import { buttonVariants } from '@konfigyr/ui/components/button';
import {
  Card,
  CardAction,
  CardContent,
  CardHeader,
  CardIcon,
  CardTitle,
} from '@konfigyr/ui/components/card';
import { EmptyState } from '@konfigyr/ui/components/empty';
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemMedia,
  ItemTitle,
} from '@konfigyr/ui/components/item';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import { CreateTrustedIssuerLabel, TrustedIssuersTitle } from './messages';

import type { Namespace, Pageable, TrustedIssuer } from '@konfigyr/hooks/types';

export function TrustedIssuerArticle({ namespace, issuer }: { namespace: Namespace, issuer: TrustedIssuer }) {
  return (
    <Item
      className="-mx-2"
      data-slot="trusted-issuer"
      render={
        <Link
          to="/namespace/$namespace/trusted-issuers/$id"
          params={{ namespace: namespace.slug, id: issuer.id }}
        >
          <ItemMedia>
            <ShieldCheck size="1.25rem" />
          </ItemMedia>
          <ItemContent>
            <ItemTitle>
              {issuer.name}
              {!issuer.active && (
                <Badge variant="secondary">
                  <FormattedMessage
                    defaultMessage="Inactive"
                    description="Badge shown next to a trusted issuer that is not active"
                  />
                </Badge>
              )}
            </ItemTitle>
            <ItemDescription className="break-all">
              {issuer.issuerUri}
            </ItemDescription>
          </ItemContent>
          <ItemActions>
            <ChevronRightIcon className="size-4" />
          </ItemActions>
        </Link>
      }
    />
  );
}

export function TrustedIssuers({ namespace, pageable }: { namespace: Namespace, pageable?: Pageable }) {
  const { data: response, error, isPending, isError } = useGetTrustedIssuers(namespace.slug, pageable);
  const issuers = response?.data;

  return (
    <>
      <Card className="border">
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <CardIcon>
              <ShieldCheck size="1.25rem" />
            </CardIcon>
            <TrustedIssuersTitle />
          </CardTitle>
          <CardAction>
            <Link
              to="/namespace/$namespace/trusted-issuers/create"
              params={{ namespace: namespace.slug }}
              className={buttonVariants()}
            >
              <PlusIcon size="1rem" />
              <CreateTrustedIssuerLabel />
            </Link>
          </CardAction>
        </CardHeader>
        <CardContent>
          {isPending && (
            <article data-slot="trusted-issuer-skeleton" className="space-y-3 p-4">
              <Skeleton className="w-48 h-4" />
              <Skeleton className="w-64 h-4" />
            </article>
          )}

          {isError && (
            <ErrorState error={error} className="border-none" />
          )}

          {issuers?.length === 0 && (
            <EmptyState
              title={
                <FormattedMessage
                  defaultMessage="Your namespace has no trusted issuers yet."
                  description="Title for the empty state component in the namespace trusted issuers page."
                />
              }
              description={
                <FormattedMessage
                  defaultMessage="Add a trusted issuer to let workloads from your cloud provider or CI/CD platform exchange their tokens."
                  description="Description for the empty state component in the namespace trusted issuers page."
                />
              }
              icon={<ShieldOff />}
            />
          )}

          {issuers && issuers.length > 0 && (
            <ItemGroup>
              {issuers.map(issuer => (
                <TrustedIssuerArticle key={issuer.id} namespace={namespace} issuer={issuer} />
              ))}
            </ItemGroup>
          )}
        </CardContent>
      </Card>

      <PageResponsePagination
        page={pageable?.page}
        size={pageable?.size}
        response={response}
        className="mt-4"
      />
    </>
  );
}
