import { FormattedMessage } from 'react-intl';
import { ChevronRightIcon } from 'lucide-react';
import { Link } from '@tanstack/react-router';
import { useGetDashboard } from '@konfigyr/hooks';
import { ErrorState } from '@konfigyr/components/error';
import { Skeleton } from '@konfigyr/ui/components/skeleton';
import { CounterStat, StatsCard } from './stats';

import type { Namespace } from '@konfigyr/hooks/types';

function SkeletonStat() {
  return (
    <div data-slot="skeleton-stat" className="col-span-1 flex flex-col gap-2 border-r last:border-none">
      <Skeleton className="h-4 w-28" />
      <Skeleton className="h-6 w-6" />
    </div>
  );
}

export function DashboardStats({ namespace }: { namespace: Namespace }) {
  const { data, error, isPending } = useGetDashboard(namespace);

  if (error) {
    return (
      <ErrorState error={error} />
    );
  }

  if (isPending) {
    return (
      <StatsCard size={3}>
        <SkeletonStat />
        <SkeletonStat />
        <SkeletonStat />
      </StatsCard>
    );
  }

  return (
    <>
      <StatsCard size={3}>
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="Active services"
              description="Title of the active services stat tile on the namespace dashboard"
            />
          )}
          counter={data.services.limit === null ? data.services.count : `${data.services.count} / ${data.services.limit}`}
          footer={(
            <FormattedMessage
              defaultMessage="Deployed here"
              description="Footer label of the active services stat tile on the namespace dashboard"
            />
          )}
        />
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="Active configurations"
              description="Title of the active configurations stat tile on the namespace dashboard"
            />
          )}
          counter={data.activeConfigurations}
          footer={(
            <FormattedMessage
              defaultMessage="{count, plural, =0 {No services created} one {Across # service} other {Across # services}}"
              description="Footer label of the active configurations stat tile on the namespace dashboard"
              values={{ count: data.services.count }}
            />
          )}
        />
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="Open change requests"
              description="Title of the open change requests stat tile on the namespace dashboard"
            />
          )}
          counter={data.openChangeRequests}
          footer={(
            <FormattedMessage
              defaultMessage="{count, plural, =0 {All caught up} other {Awaiting review}}"
              description="Footer label of the open change requests stat tile on the namespace dashboard"
              values={{ count: data.openChangeRequests }}
            />
          )}
        />
      </StatsCard>
      <StatsCard size={3}>
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="Artifacts owned"
              description="Title of the artifacts owned stat tile on the namespace dashboard"
            />
          )}
          counter={data.artifactsOwned}
          cta={(
            <Link
              to="/namespace/$namespace/artifactory/registry"
              params={{ namespace: namespace.slug }}
              className="flex items-center justify-between gap-1"
            >
              <FormattedMessage
                defaultMessage="Browse artifacts"
                description="Link label in the artifacts owned stat tile on the namespace dashboard"
              />
              <ChevronRightIcon/>
            </Link>
          )}
        />
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="KMS keysets"
              description="Title of the KMS keysets stat tile on the namespace dashboard"
            />
          )}
          counter={data.keysets.limit === null ? data.keysets.count : `${data.keysets.count} / ${data.keysets.limit}`}
          cta={(
            <Link
              to="/namespace/$namespace/kms"
              params={{ namespace: namespace.slug }}
              className="flex items-center justify-between gap-1"
            >
              <FormattedMessage
                defaultMessage="Manage keysets"
                description="Link label in the KMS keysets stat tile on the namespace dashboard"
              />
              <ChevronRightIcon />
            </Link>
          )}
        />
        <CounterStat
          title={(
            <FormattedMessage
              defaultMessage="Active members"
              description="Title of the active members stat tile on the namespace dashboard"
            />
          )}
          counter={data.members.limit === null ? data.members.count : `${data.members.count} / ${data.members.limit}`}
          cta={(
            <Link
              to="/namespace/$namespace/members"
              params={{ namespace: namespace.slug }}
              className="flex items-center justify-between gap-1"
            >
              <FormattedMessage
                defaultMessage="Manage members"
                description="Link label in the active members stat tile on the namespace dashboard"
              />
              <ChevronRightIcon />
            </Link>
          )}
        />
      </StatsCard>
    </>
  );
}
