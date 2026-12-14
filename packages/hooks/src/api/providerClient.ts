import type {
  ConnectProviderVehicleInput,
  ConnectProviderVehicleResponse,
  DiscoverProviderResponse,
  ProviderCapabilitiesResponse,
  ProviderCredentialsPayload,
  SyncNowResponse,
} from '@odometrix/types';
import { transport } from './transport';

const json = <T>(response: Response) => response.json() as Promise<T>;

export const providerClient = {
  async getCapabilities(): Promise<ProviderCapabilitiesResponse> {
    return json(await transport.requestResponse('GET', '/v1/providers/capabilities'));
  },
  async discover(
    provider: 'tesla' | 'volvo',
    credentials: ProviderCredentialsPayload,
  ): Promise<DiscoverProviderResponse> {
    return json(
      await transport.requestResponse('POST', `/v1/providers/${provider}/discover`, credentials),
    );
  },
  async getDiscoverSession(
    provider: 'tesla' | 'volvo',
    sessionId: string,
  ): Promise<DiscoverProviderResponse> {
    return json(
      await transport.requestResponse('GET', `/v1/providers/${provider}/sessions/${sessionId}`),
    );
  },
  async connect(
    provider: 'tesla' | 'volvo',
    input: ConnectProviderVehicleInput,
  ): Promise<ConnectProviderVehicleResponse> {
    return json(
      await transport.requestResponse('POST', `/v1/providers/${provider}/connect`, input),
    );
  },
  async updateConnection(
    vehicleId: string,
    credentials: ProviderCredentialsPayload,
  ): Promise<{ ok: boolean; telemetry_status: string }> {
    return json(
      await transport.requestResponse('PUT', `/v1/vehicles/${vehicleId}/connection`, credentials),
    );
  },
  async syncNow(vehicleId: string): Promise<SyncNowResponse> {
    return json(
      await transport.requestResponse('POST', `/v1/vehicles/${vehicleId}/sync-now`),
    );
  },
  async startOAuth(
    provider: 'tesla' | 'volvo',
    options?: { region_base_url?: string; use_dev_emulator?: boolean },
  ): Promise<{ authorize_url: string }> {
    const params = new URLSearchParams();
    if (options?.region_base_url) params.set('region_base_url', options.region_base_url);
    if (options?.use_dev_emulator) params.set('use_dev_emulator', 'true');
    const qs = params.toString();
    const path = qs
      ? `/v1/providers/${provider}/oauth/start?${qs}`
      : `/v1/providers/${provider}/oauth/start`;
    return json(await transport.requestResponse('GET', path));
  },
};
