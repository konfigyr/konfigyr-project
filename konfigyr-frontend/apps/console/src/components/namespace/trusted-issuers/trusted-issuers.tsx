import { useCallback, useState } from 'react';
import { FormattedMessage } from 'react-intl';
import { Link } from '@tanstack/react-router';
import { EllipsisVerticalIcon, PlusIcon, ShieldOff } from 'lucide-react';
import { useGetTrustedIssuers, useUpdateTrustedIssuer } from '@konfigyr/hooks';
import { ErrorState, useErrorNotification } from '@konfigyr/components/error';
import { DeleteLabel, EditLabel } from '@konfigyr/components/messages';
import { PageResponsePagination } from '@konfigyr/components/pagination';
import { Badge } from '@konfigyr/ui/components/badge';
import { Button, buttonVariants } from '@konfigyr/ui/components/button';
import { EmptyState } from '@konfigyr/ui/components/empty';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@konfigyr/ui/components/dropdown-menu';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@konfigyr/ui/components/table';
import { toast } from '@konfigyr/ui/components/toast';
import { ConfirmTrustedIssuerDeleteDialog } from './confirm-trusted-issuer-delete';
import {
  CreateTrustedIssuerLabel,
  DisableTrustedIssuerLabel,
  EnableTrustedIssuerLabel,
  TrustedIssuerNameLabel,
  TrustedIssuerStatusLabel,
  TrustedIssuerUriLabel,
} from './messages';
import { TrustedIssuerFilters } from './trusted-issuer-filters';

import type { Namespace, TrustedIssuer, TrustedIssuerSearchQuery } from '@konfigyr/hooks/types';

export function TrustedIssuerStatusBadge({ active }: { active: boolean }) {
  return (
    <Badge variant={active ? 'success' : 'outline'}>
      <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 4 4" width="4" height="4">
        <circle cx="2" cy="2" r="1" fill="currentColor" />
      </svg>
      {active ? (
        <FormattedMessage
          defaultMessage="Active"
          description="Badge shown for a trusted issuer that is active"
        />
      ) : (
        <FormattedMessage
          defaultMessage="Inactive"
          description="Badge shown for a trusted issuer that is not active"
        />
      )}
    </Badge>
  );
}

function TrustedIssuerDropdownMenu({ namespace, issuer }: { namespace: Namespace, issuer: TrustedIssuer }) {
  const [deleting, setDeleting] = useState(false);
  const errorNotification = useErrorNotification();
  const { isPending, mutateAsync: updateTrustedIssuer } = useUpdateTrustedIssuer(namespace.slug, issuer.id);

  const onToggle = useCallback(async () => {
    try {
      await updateTrustedIssuer({
        name: issuer.name,
        description: issuer.description ?? undefined,
        issuerUri: issuer.issuerUri,
        jwksUri: issuer.jwksUri ?? undefined,
        allowedAudiences: issuer.allowedAudiences,
        allowedAlgorithms: issuer.allowedAlgorithms,
        maxTokenAge: issuer.maxTokenAge ?? undefined,
        claimConditions: issuer.claimConditions,
        active: !issuer.active,
      });
    } catch (error) {
      return errorNotification(error);
    }

    toast.add({
      type: 'success',
      title: issuer.active ? (
        <FormattedMessage
          defaultMessage="The {name} trusted issuer was successfully disabled."
          description="Success message for disabling of a trusted issuer"
          values={{ name: <strong>{issuer.name}</strong> }}
        />
      ) : (
        <FormattedMessage
          defaultMessage="The {name} trusted issuer was successfully enabled."
          description="Success message for enabling of a trusted issuer"
          values={{ name: <strong>{issuer.name}</strong> }}
        />
      ),
    });
  }, [issuer, errorNotification, updateTrustedIssuer]);

  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger
          render={
            <Button size="icon" variant="ghost" aria-label={`${issuer.name} actions`}>
              <EllipsisVerticalIcon size="1rem" />
            </Button>
          }
        />
        <DropdownMenuContent className="w-48">
          <DropdownMenuGroup>
            <DropdownMenuItem
              render={
                <Link
                  to="/namespace/$namespace/trusted-issuers/$id"
                  params={{ namespace: namespace.slug, id: issuer.id }}
                >
                  <EditLabel />
                </Link>
              }
            />
            <DropdownMenuItem disabled={isPending} onClick={onToggle}>
              {issuer.active ? <DisableTrustedIssuerLabel /> : <EnableTrustedIssuerLabel />}
            </DropdownMenuItem>
          </DropdownMenuGroup>
          <DropdownMenuSeparator />
          <DropdownMenuGroup>
            <DropdownMenuItem variant="destructive" onClick={() => setDeleting(true)}>
              <DeleteLabel />
            </DropdownMenuItem>
          </DropdownMenuGroup>
        </DropdownMenuContent>
      </DropdownMenu>

      <ConfirmTrustedIssuerDeleteDialog
        namespace={namespace}
        issuer={issuer}
        open={deleting}
        onOpenChange={setDeleting}
      />
    </>
  );
}

export function TrustedIssuerRow({ namespace, issuer }: { namespace: Namespace, issuer: TrustedIssuer }) {
  return (
    <TableRow data-slot="trusted-issuer">
      <TableCell className="whitespace-normal">
        <Link
          to="/namespace/$namespace/trusted-issuers/$id"
          params={{ namespace: namespace.slug, id: issuer.id }}
          className="block font-medium underline-offset-2 text-primary hover:underline"
        >
          {issuer.name}
        </Link>
        {issuer.description && (
          <p className="text-sm text-muted-foreground">{issuer.description}</p>
        )}
      </TableCell>
      <TableCell className="break-all whitespace-normal" title={issuer.issuerUri}>
        {issuer.issuerUri}
      </TableCell>
      <TableCell>
        <TrustedIssuerStatusBadge active={issuer.active} />
      </TableCell>
      <TableCell>
        <TrustedIssuerDropdownMenu namespace={namespace} issuer={issuer} />
      </TableCell>
    </TableRow>
  );
}

function LoadingSkeleton() {
  return (
    <TableRow data-slot="trusted-issuer-skeleton">
      <TableCell className="flex flex-col gap-2">
        <Skeleton className="w-24 h-4" />
        <Skeleton className="w-46 h-4" />
      </TableCell>
      <TableCell>
        <Skeleton className="w-48 h-4" />
      </TableCell>
      <TableCell colSpan={2}>
        <Skeleton className="w-24 h-4" />
      </TableCell>
    </TableRow>
  );
}

export function TrustedIssuers({ namespace, query, onQueryChange }: {
  namespace: Namespace,
  query: TrustedIssuerSearchQuery,
  onQueryChange: (query: TrustedIssuerSearchQuery) => void,
}) {
  const { data: response, error, isPending, isError } = useGetTrustedIssuers(namespace.slug, query);
  const issuers = response?.data;
  const filtered = !!query.term || query.active !== undefined;

  return (
    <div className="w-full space-y-6 px-4">
      <div className="flex justify-between items-center gap-4">
        <TrustedIssuerFilters query={query} onQueryChange={onQueryChange} />

        <Link
          to="/namespace/$namespace/trusted-issuers/create"
          params={{ namespace: namespace.slug }}
          className={buttonVariants()}
        >
          <PlusIcon data-icon="inline-start" />
          <CreateTrustedIssuerLabel />
        </Link>
      </div>

      <Table variant="card">
        <TableHeader>
          <TableRow>
            <TableHead className="min-w-64">
              <TrustedIssuerNameLabel />
            </TableHead>
            <TableHead>
              <TrustedIssuerUriLabel />
            </TableHead>
            <TableHead className="w-32">
              <TrustedIssuerStatusLabel />
            </TableHead>
            <TableHead className="w-6"></TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {isPending && (
            <>
              <LoadingSkeleton />
              <LoadingSkeleton />
              <LoadingSkeleton />
            </>
          )}

          {isError && (
            <tr>
              <td colSpan={4} className="p-6">
                <ErrorState error={error} />
              </td>
            </tr>
          )}

          {issuers?.length === 0 && (
            <tr>
              <td colSpan={4}>
                <EmptyState
                  icon={<ShieldOff size="2rem" />}
                  title={filtered ? (
                    <FormattedMessage
                      defaultMessage="No trusted issuers found"
                      description="Title for the empty state component when no trusted issuers match the filters."
                    />
                  ) : (
                    <FormattedMessage
                      defaultMessage="Your namespace has no trusted issuers yet."
                      description="Title for the empty state component in the namespace trusted issuers page."
                    />
                  )}
                  description={filtered ? (
                    <FormattedMessage
                      defaultMessage="We could not find any trusted issuers matching your search criteria."
                      description="Description for the empty state component when no trusted issuers match the filters."
                    />
                  ) : (
                    <FormattedMessage
                      defaultMessage="Add a trusted issuer to let workloads from your cloud provider or CI/CD platform exchange their tokens."
                      description="Description for the empty state component in the namespace trusted issuers page."
                    />
                  )}
                />
              </td>
            </tr>
          )}

          {issuers?.map(issuer => (
            <TrustedIssuerRow key={issuer.id} namespace={namespace} issuer={issuer} />
          ))}
        </TableBody>
      </Table>

      <PageResponsePagination
        page={query.page}
        size={query.size}
        response={response}
      />
    </div>
  );
}
