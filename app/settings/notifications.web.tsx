// Web-only push notifications settings - real push delivery (VAPID +
// service worker), since this build *is* server/'s own frontend, already
// hosted and reachable. Native has its own separate screen
// (notifications.tsx) using local polling instead - the two share almost
// nothing now (no server URL/login concept on web at all, no push/webhook
// concept on native), so this is a genuine platform split, not a shared
// file with branches.
import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Text, View } from 'react-native';
import { lidarrApi } from '../../src/api/lidarr';
import { overseerrApi } from '../../src/api/overseerr';
import { radarrApi } from '../../src/api/radarr';
import { sonarrApi } from '../../src/api/sonarr';
import { ServiceName } from '../../src/api/types';
import { ActionButton, ButtonRow, CardBlock, Field, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useProfiles } from '../../src/context/ProfilesContext';
import { useServers } from '../../src/context/ServersContext';
import { alert } from '../../src/lib/alert';
import {
  disableNotifications,
  getConnection,
  getPrefs,
  getSessionRole,
  getWebhookCallback,
  isPushSupported,
  NotificationConnection,
  registerForPushNotificationsAsync,
  sendTest,
  setPrefs,
  setWebhookCallback,
  WebhookCallback,
} from '../../src/lib/notificationsApi.web';
import { SERVICE_META } from '../../src/lib/serviceMeta';
import { colors } from '../../src/theme/colors';

const NOTIFIABLE_SERVICES: ServiceName[] = ['sonarr', 'radarr', 'lidarr', 'overseerr'];

// Accepts a bare "host:port" or a full "http(s)://host[:port]" and returns
// the parsed authority, or null if it doesn't look like a usable address.
function parseAddress(input: string): WebhookCallback | null {
  const trimmed = input.trim();
  if (!trimmed) return null;
  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `http://${trimmed}`;
  try {
    const url = new URL(withScheme);
    if (!url.hostname) return null;
    const scheme: 'http' | 'https' = url.protocol === 'https:' ? 'https' : 'http';
    const port = url.port ? Number(url.port) : scheme === 'https' ? 443 : 80;
    return { scheme, host: url.hostname, port };
  } catch {
    return null;
  }
}

function formatAddress(cb: WebhookCallback): string {
  return `${cb.scheme}://${cb.host}:${cb.port}`;
}

export default function NotificationsSettingsScreen() {
  const { activeProfileId } = useProfiles();
  const { servers } = useServers();

  const [loading, setLoading] = useState(true);
  const [role, setRole] = useState<'admin' | 'user' | undefined>();
  const isAdmin = role === 'admin';

  const [webhookCallback, setWebhookCallbackState] = useState<WebhookCallback | null>(null);
  const [editingAddress, setEditingAddress] = useState(false);
  const [addressInput, setAddressInput] = useState('');
  const [savingAddress, setSavingAddress] = useState(false);

  const [connection, setConnection] = useState<NotificationConnection | null>(null);
  const [connecting, setConnecting] = useState(false);

  const [prefs, setPrefsState] = useState<Partial<Record<ServiceName, boolean>>>({});
  const [webhookUrls, setWebhookUrls] = useState<Partial<Record<ServiceName, string>>>({});
  const [loadingPrefs, setLoadingPrefs] = useState(false);
  const [busyService, setBusyService] = useState<ServiceName | null>(null);
  const [autoSetupBusy, setAutoSetupBusy] = useState<ServiceName | null>(null);
  const [testing, setTesting] = useState(false);

  const loadPrefs = useCallback(async () => {
    setLoadingPrefs(true);
    try {
      const res = await getPrefs(activeProfileId);
      setPrefsState(res.prefs);
      setWebhookUrls(res.webhookUrls);
    } catch (e) {
      alert('Failed to load notification settings', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setLoadingPrefs(false);
    }
  }, [activeProfileId]);

  useFocusEffect(
    useCallback(() => {
      setLoading(true);
      Promise.all([getSessionRole(), getWebhookCallback().catch(() => null), getConnection()]).then(([r, cb, c]) => {
        setRole(r);
        setWebhookCallbackState(cb);
        setConnection(c);
        setLoading(false);
        if (cb && c) loadPrefs();
      });
    }, [loadPrefs])
  );

  const handleSaveAddress = async () => {
    const parsed = parseAddress(addressInput);
    if (!parsed) {
      alert('Invalid address', 'Enter a valid address, e.g. 192.168.1.50:3300 or https://your-domain.com');
      return;
    }
    setSavingAddress(true);
    try {
      const saved = await setWebhookCallback(parsed);
      setWebhookCallbackState(saved);
      setEditingAddress(false);
      if (connection) loadPrefs();
    } catch (e) {
      alert('Failed to save', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setSavingAddress(false);
    }
  };

  const startEditingAddress = () => {
    setAddressInput(webhookCallback ? formatAddress(webhookCallback) : '');
    setEditingAddress(true);
  };

  const handleEnable = async () => {
    setConnecting(true);
    try {
      const result = await registerForPushNotificationsAsync(activeProfileId);
      if (result === 'permission-denied') {
        alert('Notifications blocked', 'Notification permission was denied - enable it in your browser’s site settings to receive pushes.');
        return;
      }
      if (result === 'not-connected') {
        alert('Not supported', 'This browser doesn’t support push notifications.');
        return;
      }
      const c = await getConnection();
      setConnection(c);
      loadPrefs();
    } catch (e) {
      alert('Failed to enable notifications', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setConnecting(false);
    }
  };

  const handleDisable = () => {
    alert('Disable', 'Stop receiving push notifications in this browser?', [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Disable',
        style: 'destructive',
        onPress: async () => {
          await disableNotifications();
          setConnection(null);
          setPrefsState({});
          setWebhookUrls({});
        },
      },
    ]);
  };

  const toggleService = async (service: ServiceName, value: boolean) => {
    setBusyService(service);
    try {
      const res = await setPrefs(activeProfileId, { ...prefs, [service]: value });
      setPrefsState(res.prefs);
      setWebhookUrls(res.webhookUrls);
    } catch (e) {
      alert('Failed to update', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setBusyService(null);
    }
  };

  const handleAutoSetup = async (service: ServiceName, url: string) => {
    const config = servers[service];
    if (!config) return;
    const label = SERVICE_META.find((s) => s.name === service)?.label ?? service;
    setAutoSetupBusy(service);
    try {
      if (service === 'overseerr') {
        const conflict = await overseerrApi.hasConflictingWebhook(config, url);
        if (conflict) {
          const proceed = await new Promise<boolean>((resolve) => {
            alert('Replace existing webhook?', 'Overseerr already has a webhook notification configured pointing somewhere else. Replace it with WalkerLab’s?', [
              { text: 'Cancel', style: 'cancel', onPress: () => resolve(false) },
              { text: 'Replace', style: 'destructive', onPress: () => resolve(true) },
            ]);
          });
          if (!proceed) return;
        }
        await overseerrApi.setupWebhookNotification(config, url);
      } else if (service === 'sonarr') {
        await sonarrApi.setupWebhookNotification(config, url);
      } else if (service === 'radarr') {
        await radarrApi.setupWebhookNotification(config, url);
      } else if (service === 'lidarr') {
        await lidarrApi.setupWebhookNotification(config, url);
      }
      alert('Done', `${label} is now configured to send WalkerLab notifications.`);
    } catch (e) {
      alert('Auto setup failed', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setAutoSetupBusy(null);
    }
  };

  const handleTest = async () => {
    setTesting(true);
    try {
      const { devices, sent, errors } = await sendTest(activeProfileId);
      if (sent === devices) {
        alert('Sent', 'Test notification sent - it should arrive shortly.');
      } else if (sent > 0) {
        alert('Partly sent', `Sent to ${sent} of your ${devices} devices.\n\n${errors.join('\n')}`);
      } else {
        alert('Test notification failed', errors.join('\n'));
      }
    } catch (e) {
      alert('Failed to send test', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setTesting(false);
      // A failed send can make the server drop this browser's expired
      // subscription - show the Enable button again if it did.
      setConnection(await getConnection());
    }
  };

  const addressForm = (
    <>
      <Hint>
        Sonarr, Radarr, Lidarr and Overseerr send their news straight to this WalkerLab server, so they need the address they can reach it
        at, not the one your browser uses: its LAN address if they&apos;re on the same network, or a public domain if you use a tunnel.
      </Hint>
      <Field label="This server's address" value={addressInput} onChangeText={setAddressInput} placeholder="192.168.1.50:3300 or https://your-domain.com" />
      <ButtonRow>
        <ActionButton label="Save" icon="checkmark" primary busy={savingAddress} disabled={!addressInput.trim()} onPress={() => void handleSaveAddress()} />
        {webhookCallback ? <ActionButton label="Cancel" onPress={() => setEditingAddress(false)} /> : null}
      </ButtonRow>
    </>
  );

  return (
    <SettingsPage title="Push Notifications">
      {loading ? (
        <ActivityIndicator color={colors.brand} />
      ) : !webhookCallback || editingAddress ? (
        isAdmin ? (
          addressForm
        ) : (
          <Hint>Notifications aren&apos;t set up on this server yet. Ask your admin to enter its address in Settings &gt; Push Notifications.</Hint>
        )
      ) : (
        <>
          <CardBlock>
            <ListRow
              label={formatAddress(webhookCallback)}
              detail="Where your services reach this server"
              icon="server-outline"
              value={isAdmin ? 'Edit' : undefined}
              chevron={isAdmin}
              onPress={isAdmin ? startEditingAddress : () => undefined}
            />
            {connection ? <ListRow label="On in this browser" detail="Choose to turn off" icon="checkmark-circle" tint={colors.success} onPress={handleDisable} /> : null}
          </CardBlock>

          {!connection ? (
            <>
              <Hint>Get a notification in this browser when there&apos;s a new episode, movie, album or request. Your browser will ask to confirm.</Hint>
              <ActionButton label="Turn on notifications" icon="notifications-outline" primary busy={connecting} onPress={() => void handleEnable()} />
              {!isPushSupported() ? <Hint>This browser doesn&apos;t support push notifications.</Hint> : null}
            </>
          ) : loadingPrefs ? (
            <ActivityIndicator color={colors.brand} style={{ marginTop: 24 }} />
          ) : (
            <>
              <GroupLabel>NOTIFY ME ABOUT</GroupLabel>
              <CardBlock>
                {NOTIFIABLE_SERVICES.map((service) => {
                  const meta = SERVICE_META.find((m) => m.name === service)!;
                  const on = !!prefs[service];
                  return (
                    <ListRow
                      key={service}
                      label={meta.label}
                      detail={busyService === service ? 'Saving…' : undefined}
                      icon={meta.icon}
                      tint={meta.tint}
                      toggle={on}
                      onPress={() => (busyService ? undefined : void toggleService(service, !on))}
                    />
                  );
                })}
              </CardBlock>
              {NOTIFIABLE_SERVICES.map((service) => {
                const meta = SERVICE_META.find((m) => m.name === service)!;
                const url = webhookUrls[service];
                if (!prefs[service] || !url) return null;
                return (
                  <View key={service} style={{ gap: 10 }}>
                    <GroupLabel>{meta.label.toUpperCase()}</GroupLabel>
                    <ActionButton
                      label={servers[service] ? `Set up in ${meta.label} for me` : `Add ${meta.label} in Settings first`}
                      icon="construct-outline"
                      busy={autoSetupBusy === service}
                      disabled={!servers[service]}
                      onPress={() => void handleAutoSetup(service, url)}
                    />
                    <Hint>{`Or paste this into ${meta.label}'s own webhook settings:`}</Hint>
                    <Text selectable style={{ color: colors.textPrimary, fontSize: 13, backgroundColor: colors.surface, borderRadius: 10, padding: 12 }}>
                      {url}
                    </Text>
                  </View>
                );
              })}
              <ActionButton label="Send a test" icon="paper-plane-outline" busy={testing} onPress={() => void handleTest()} />
            </>
          )}
        </>
      )}
    </SettingsPage>
  );
}
