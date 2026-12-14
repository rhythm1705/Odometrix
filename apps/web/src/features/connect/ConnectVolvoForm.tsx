import React, { useEffect, useState } from 'react';
import { providerClient } from '@odometrix/hooks';
import type {
  DiscoveredProviderVehicle,
  ProviderCapabilitiesResponse,
} from '@odometrix/types';
import { Badge, Button, Input, Switch } from '@odometrix/ui/primitives';
import { Car, ExternalLink, KeyRound, Sparkles, Zap } from 'lucide-react';
import { connectErrorMessage } from '../../components/connect/connectError';

interface ConnectVolvoFormProps {
  capabilities: ProviderCapabilitiesResponse | undefined;
  initialSessionId?: string | undefined;
  refreshVehicleId?: string | undefined;
  refreshProviderVehicleId?: string | null | undefined;
  onSuccess: (vehicleId: string, displayName: string, waitingMessage: string | null) => void;
  onError: (message: string) => void;
}

const DEFAULT_VOLVO_API_BASE = 'https://api.volvocars.com/connected-vehicle/v2';

export function ConnectVolvoForm({
  capabilities,
  initialSessionId,
  refreshVehicleId,
  refreshProviderVehicleId,
  onSuccess,
  onError,
}: ConnectVolvoFormProps) {
  const [accessToken, setAccessToken] = useState('');
  const [refreshToken, setRefreshToken] = useState('');
  const [vccApiKey, setVccApiKey] = useState('');
  const [apiBaseUrl, setApiBaseUrl] = useState(DEFAULT_VOLVO_API_BASE);
  const [tokenUrl, setTokenUrl] = useState('');
  const [sandboxDemo, setSandboxDemo] = useState(false);
  const [pollIntervalSecs, setPollIntervalSecs] = useState<number | undefined>(undefined);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [sessionId, setSessionId] = useState<string | null>(initialSessionId ?? null);
  const [vehicles, setVehicles] = useState<DiscoveredProviderVehicle[]>([]);

  useEffect(() => {
    if (!initialSessionId) return;
    setLoading(true);
    providerClient
      .getDiscoverSession('volvo', initialSessionId)
      .then((res) => {
        setSessionId(res.connect_session_id);
        setVehicles(res.vehicles);
      })
      .catch((err) => {
        const msg = connectErrorMessage(err);
        setError(msg);
        onError(msg);
      })
      .finally(() => setLoading(false));
  }, [initialSessionId, onError]);

  function applyDevPreset() {
    const preset = capabilities?.dev_presets?.volvo;
    if (!preset) return;
    setAccessToken(preset.access_token);
    setRefreshToken(preset.refresh_token);
    setVccApiKey(preset.vcc_api_key);
    setApiBaseUrl(preset.api_base_url);
    setTokenUrl(preset.token_url);
    setPollIntervalSecs(preset.poll_interval_secs);
    setSandboxDemo(false);
    setError('');
  }

  async function handleDiscover(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const payload = {
        provider: 'volvo' as const,
        access_token: accessToken,
        vcc_api_key: vccApiKey,
        sandbox_demo: sandboxDemo,
        ...(refreshToken && !sandboxDemo ? { refresh_token: refreshToken } : {}),
        ...(apiBaseUrl ? { api_base_url: apiBaseUrl } : {}),
        ...(tokenUrl ? { token_url: tokenUrl } : {}),
        ...(pollIntervalSecs ? { poll_interval_secs: pollIntervalSecs } : {}),
      };
      if (refreshVehicleId) {
        const res = await providerClient.updateConnection(refreshVehicleId, payload);
        onSuccess(
          refreshVehicleId,
          refreshProviderVehicleId ?? 'Volvo vehicle',
          res.telemetry_status !== 'connected' ? 'Connection updated.' : null,
        );
        return;
      }
      const res = await providerClient.discover('volvo', payload);
      if (!res.vehicles.length) {
        const msg = 'Volvo sign-in succeeded, but no vehicles were returned.';
        setError(msg);
        onError(msg);
        return;
      }
      setSessionId(res.connect_session_id);
      setVehicles(res.vehicles);
    } catch (err) {
      const msg = connectErrorMessage(err);
      setError(msg);
      onError(msg);
    } finally {
      setLoading(false);
    }
  }

  async function handleConnectVehicle(vehicle: DiscoveredProviderVehicle) {
    setError('');
    setLoading(true);
    try {
      const res = await providerClient.connect('volvo', {
        ...(sessionId ? { connect_session_id: sessionId } : {}),
        provider_vehicle_id: vehicle.provider_vehicle_id,
        display_name: vehicle.display_name,
        vin: vehicle.vin,
        model: vehicle.model,
        trim: vehicle.trim,
        color: vehicle.color,
        vehicle_type: vehicle.vehicle_type,
        powertrain: vehicle.powertrain,
        battery_capacity_kwh: vehicle.battery_capacity_kwh,
      });
      onSuccess(res.vehicle_id, res.display_name, null);
    } catch (err) {
      const msg = connectErrorMessage(err);
      setError(msg);
      onError(msg);
    } finally {
      setLoading(false);
    }
  }

  async function handleOAuth() {
    setError('');
    setLoading(true);
    try {
      const { authorize_url } = await providerClient.startOAuth('volvo', {
        use_dev_emulator: Boolean(capabilities?.oem_dev_api_enabled),
      });
      window.location.assign(authorize_url);
    } catch (err) {
      const msg = connectErrorMessage(err);
      setError(msg);
      onError(msg);
      setLoading(false);
    }
  }

  if (vehicles.length > 0) {
    return (
      <div className="mt-8">
        <p className="text-sm font-medium text-fg">Choose a Volvo vehicle</p>
        <p className="mt-1 text-xs leading-5 text-fg-tertiary">
          Select the vehicle to connect to Odometrix.
        </p>
        <div className="mt-4 grid gap-3">
          {vehicles.map((v) => (
            <button
              key={v.provider_vehicle_id}
              type="button"
              disabled={loading}
              onClick={() => handleConnectVehicle(v)}
              className="flex items-center justify-between rounded-lg border border-border bg-bg-elevated/40 p-4 text-left transition hover:border-accent/50 disabled:cursor-not-allowed disabled:opacity-60"
            >
              <span>
                <span className="flex items-center gap-2 text-sm font-medium text-fg">
                  {v.display_name}
                  <Badge variant="default">{v.powertrain.toUpperCase()}</Badge>
                </span>
                <span className="mt-1 block text-xs text-fg-tertiary">
                  {[v.year, v.model, v.vin].filter(Boolean).join(' • ')}
                </span>
              </span>
              <Car className="h-5 w-5 text-accent" />
            </button>
          ))}
        </div>
        {error && <p className="mt-4 text-xs text-status-danger">{error}</p>}
      </div>
    );
  }

  return (
    <div className="mt-8">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-accent-muted">
            <Zap className="h-4 w-4 text-accent" />
          </div>
          <div>
            <p className="text-sm font-medium text-fg">Volvo Connected Vehicle v2</p>
            <p className="text-xs text-fg-tertiary">
              Supports real Volvo EV/PHEV vehicles and the free Volvo Developer Portal Demo Car.
            </p>
          </div>
        </div>
        {capabilities?.oem_dev_api_enabled && capabilities.dev_presets?.volvo && (
          <Button
            type="button"
            variant="secondary"
            size="sm"
            iconLeft={<Sparkles className="h-3.5 w-3.5" />}
            onClick={applyDevPreset}
          >
            Use Local Dev Emulator
          </Button>
        )}
      </div>

      {capabilities?.volvo_oauth_enabled && !refreshVehicleId && (
        <div className="mt-4">
          <Button
            type="button"
            variant="secondary"
            iconLeft={<ExternalLink className="h-4 w-4" />}
            loading={loading}
            onClick={handleOAuth}
          >
            Sign in with Volvo ID
          </Button>
        </div>
      )}

      <form onSubmit={handleDiscover} className="mt-5 flex flex-col gap-4">
        <div className="flex items-center justify-between rounded-lg border border-border bg-bg-elevated/40 px-3 py-2.5">
          <div>
            <p className="text-xs font-medium text-fg">Volvo Developer Portal Demo Car</p>
            <p className="text-xs text-fg-tertiary">
              Use a temporary test token from developer.volvocars.com (no refresh token required).
            </p>
          </div>
          <Switch
            checked={sandboxDemo}
            onChange={setSandboxDemo}
            aria-label="Volvo Developer Portal Demo Car"
          />
        </div>

        <Input
          label="vcc-api-key"
          type="password"
          value={vccApiKey}
          onChange={(e) => setVccApiKey(e.target.value)}
          placeholder="Your Volvo Developer Portal application key"
          required
        />
        <Input
          label="Bearer Access Token"
          type="password"
          value={accessToken}
          onChange={(e) => setAccessToken(e.target.value)}
          placeholder="Test token or OAuth access token"
          required
        />
        {!sandboxDemo && (
          <Input
            label="Refresh Token (optional)"
            type="password"
            value={refreshToken}
            onChange={(e) => setRefreshToken(e.target.value)}
            placeholder="OAuth refresh token"
          />
        )}
        <Input
          label="Connected Vehicle API Base URL"
          value={apiBaseUrl}
          onChange={(e) => setApiBaseUrl(e.target.value)}
          placeholder={DEFAULT_VOLVO_API_BASE}
        />
        {error && <p className="text-xs text-status-danger">{error}</p>}
        <Button
          type="submit"
          loading={loading}
          iconLeft={<KeyRound className="h-4 w-4" />}
          className="mt-1"
        >
          {refreshVehicleId ? 'Update Volvo Connection' : 'Find Volvo Vehicles'}
        </Button>
      </form>
    </div>
  );
}
