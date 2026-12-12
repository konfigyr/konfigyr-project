import { FormattedMessage } from 'react-intl';
import { Link } from '@tanstack/react-router';
import { ChevronRightIcon, MonitorCloud, PlusIcon, ScreenShareOff } from 'lucide-react';
import { useGetNamespaceApplications } from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import { PageResponsePagination } from '@konfigyr/components/pagination';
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
import {
  CreateExpirationDateLabel,
  CreateNamespaceApplicationLabel,
  NamespaceApplicationTitle,
} from './messages';
import { ApplicationTypeBadge, ApplicationTypeIcon } from './application-type';

import type { Namespace, NamespaceApplication, Pageable } from '@konfigyr/hooks/types';

function SkeletonArticle() {
  return (
    <article data-slot="namespace-application-skeleton" className="flex justify-between items-center p-4 gap-4">
      <div className="grow space-y-3">
        <Skeleton className="w-48 h-4" />
        <Skeleton className="w-64 h-4" />
      </div>
      <Skeleton className="w-2 h-4 mr-2" />
    </article>
  );
}

export function NamespaceApplicationArticle({ application, namespace }: {
  namespace: Namespace,
  application: NamespaceApplication;
}) {
  return (
    <Item
      className="-mx-2"
      render={
        <Link
          to="/namespace/$namespace/applications/$id"
          params={{
            namespace: namespace.slug,
            id: application.id,
          }}>
          <ItemMedia>
            <ApplicationTypeIcon type={application.type} />
          </ItemMedia>
          <ItemContent>
            <ItemTitle>
              {application.name}
              <ApplicationTypeBadge type={application.type} />
            </ItemTitle>
            <ItemDescription>
              <CreateExpirationDateLabel expiresAt={application.expiresAt} />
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

export function NamespaceApplications({ namespace, pageable }: { namespace: Namespace, pageable?: Pageable }) {
  const { data: response, error, isPending, isError } = useGetNamespaceApplications(namespace.slug, pageable);
  const applications = response?.data;

  return (
    <>
      <Card className="border">
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <CardIcon>
              <MonitorCloud size="1.25rem"/>
            </CardIcon>
            <NamespaceApplicationTitle />
          </CardTitle>
          <CardAction>
            <Link
              to="/namespace/$namespace/applications/create"
              params={{ namespace: namespace.slug }}
              className={buttonVariants()}
            >
              <PlusIcon size="1rem"/>
              <CreateNamespaceApplicationLabel />
            </Link>
          </CardAction>
        </CardHeader>
        <CardContent>
          {isPending && (
            <SkeletonArticle />
          )}

          {isError && (
            <ErrorState error={error} className="border-none" />
          )}

          {applications?.length === 0 && (
            <EmptyState
              title={
                <FormattedMessage
                  defaultMessage="Your namespace has no applications yet."
                  description="Title for the empty state component in the namespace applications page."
                />
              }
              description={
                <FormattedMessage
                  defaultMessage="Create an application in this namespace to get started."
                  description="Description for the empty state component in the namespace applications page."
                />
              }
              icon={<ScreenShareOff />}
            />
          )}

          {applications && (
            <ItemGroup>
              {applications.map(app => (
                <NamespaceApplicationArticle
                  key={app.id}
                  application={app}
                  namespace={namespace}
                />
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
