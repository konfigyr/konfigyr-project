import type { DashboardSummary } from '@konfigyr/hooks/types';

export const konfigyrSummary: DashboardSummary = {
  services: {
    count: 4,
    limit: 10,
  },
  members: {
    count: 12,
    limit: 25,
  },
  openChangeRequests: 3,
  activeConfigurations: 128,
  artifactsOwned: 7,
};

export const johnDoeSummary: DashboardSummary = {
  services: {
    count: 9,
    limit: null,
  },
  members: {
    count: 5,
    limit: null,
  },
  openChangeRequests: 2,
  activeConfigurations: 41,
  artifactsOwned: 6,
};
