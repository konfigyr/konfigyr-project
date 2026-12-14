export interface DashboardSummary {
  services: {
    count: number;
    limit: number | null;
  };
  members: {
    count: number;
    limit: number | null;
  };
  keysets: {
    count: number;
    limit: number | null;
  };
  openChangeRequests: number;
  activeConfigurations: number;
  artifactsOwned: number;
}
