export type VehicleProvider = 'rivian' | 'tesla' | 'volvo' | 'ble_obd2' | 'ble_ebike';
export type VehicleType = 'car' | 'motorcycle' | 'ebike';
export type VehiclePowertrain = 'ev' | 'ice' | 'phev' | 'hybrid';
export type VehicleConnectionMode = 'cloud' | 'client_push';

export interface VehicleCapabilityMatrix {
  has_hv_battery: boolean;
  has_fuel_tank: boolean;
  has_charging: boolean;
  has_phantom_drain: boolean;
  has_tpms: boolean;
  has_closures: boolean;
  supports_live_stream: boolean;
}

export interface ProviderDevPresetTesla {
  access_token: string;
  refresh_token: string;
  region_base_url: string;
  token_url: string;
  fleet_telemetry_ws_base: string;
  poll_interval_secs: number;
}

export interface ProviderDevPresetVolvo {
  access_token: string;
  refresh_token: string;
  vcc_api_key: string;
  api_base_url: string;
  token_url: string;
  poll_interval_secs: number;
}

export interface ProviderCapabilitiesResponse {
  providers: VehicleProvider[];
  oem_dev_api_enabled: boolean;
  oem_dev_api_base_url: string | null;
  tesla_oauth_enabled: boolean;
  volvo_oauth_enabled: boolean;
  dev_presets: {
    tesla: ProviderDevPresetTesla;
    volvo: ProviderDevPresetVolvo;
  } | null;
}

export interface DiscoveredProviderVehicle {
  provider_vehicle_id: string;
  vin: string | null;
  display_name: string;
  model: string;
  trim: string | null;
  color: string | null;
  year: number | null;
  vehicle_type: VehicleType;
  powertrain: VehiclePowertrain;
  battery_capacity_kwh: number | null;
  capabilities: VehicleCapabilityMatrix;
  state: string | null;
}

export interface DiscoverProviderResponse {
  connect_session_id: string;
  provider: 'tesla' | 'volvo';
  vehicles: DiscoveredProviderVehicle[];
}

export type ProviderCredentialsPayload =
  | {
      provider: 'tesla';
      access_token: string;
      refresh_token?: string;
      client_id?: string;
      client_secret?: string;
      region_base_url?: string;
      token_url?: string;
      fleet_telemetry_ws_url?: string;
      poll_interval_secs?: number;
    }
  | {
      provider: 'volvo';
      access_token: string;
      refresh_token?: string;
      vcc_api_key: string;
      client_id?: string;
      client_secret?: string;
      api_base_url?: string;
      token_url?: string;
      sandbox_demo?: boolean;
      poll_interval_secs?: number;
    };

export interface ConnectProviderVehicleInput {
  connect_session_id?: string;
  provider_vehicle_id: string;
  display_name?: string;
  vin?: string | null;
  model?: string;
  trim?: string | null;
  color?: string | null;
  vehicle_type?: VehicleType;
  powertrain?: VehiclePowertrain;
  battery_capacity_kwh?: number | null;
  credentials?: ProviderCredentialsPayload;
}

export interface ConnectProviderVehicleResponse {
  vehicle_id: string;
  provider: 'tesla' | 'volvo';
  display_name: string;
  telemetry_status: string;
}

export interface SyncNowResponse {
  ok: boolean;
  ingested: boolean;
  ts?: string;
  primary_energy_pct?: number | null;
  odometer_km?: number | null;
}
