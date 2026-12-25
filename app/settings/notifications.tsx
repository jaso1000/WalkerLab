// Native-only push notifications settings - polling-based, fully local (see
// src/lib/notificationPolling.ts's header comment for why: no server
// connection, no login, nothing to host). Web has its own separate screen
// (notifications.web.tsx) since the two platforms now share almost nothing
// - web keeps real push/webhook delivery (it's always talking to an
// already-hosted server), native just periodically checks Sonarr/Radarr/
// Lidarr/Overseerr's own APIs directly and fires a local notification.
import { useFocusEffect } from 'expo-router';
import * as IntentLauncher from 'expo-intent-launcher';
import { useCallback, useState } from 'react';
import { ActivityIndicator } from 'react-native';
import { ServiceName } from '../../src/api/types';
import { ActionButton, CardBlock, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useProfiles } from '../../src/context/ProfilesContext';
import { useServers } from '../../src/context/ServersContext';
import { alert, menu } from '../../src/lib/alert';
import {
  checkForNewContent,
  hasNotificationPermission,
  registerBackgroundPolling,
  requestNotificationPermission,
  unregisterBackgroundPolling,
} from '../../src/lib/notificationPolling';
import { getPollingPrefs, PollIntervalMinutes, setPollingPrefs } from '../../src/lib/notificationPrefs';
import { SERVICE_META } from '../../src/lib/serviceMeta';
import { colors } from '../../src/theme/colors';

const NOTIFIABLE_SERVICES: ServiceName[] = ['sonarr', 'radarr', 'lidarr', 'overseerr'];
const INTERVAL_OPTIONS: PollIntervalMinutes[] = [15, 30, 60];

export default function NotificationsSettingsScreen() {
  const { activeProfileId } = useProfiles();
  const { servers } = useServers();

  const [loading, setLoading] = useState(true);
  const [services, setServices] = useState<Partial<Record<ServiceName, boolean>>>({});
  const [intervalMinutes, setIntervalMinutes] = useState<PollIntervalMinutes>(30);
  const [permissionGranted, setPermissionGranted] = useState(false);
  const [saving, setSaving] = useState(false);
  const [checkingNow, setCheckingNow] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [prefs, permitted] = await Promise.all([getPollingPrefs(), hasNotificationPermission()]);
      if (prefs) {
        setServices(prefs.services);
        setIntervalMinutes(prefs.intervalMinutes);
      }
      setPermissionGranted(permitted);
    } finally {
      setLoading(false);
    }
  }, []);

  useFocusEffect(
    useCallback(() => {
      load();
    }, [load])
  );

  // Any change (a toggle, the interval) saves immediately and re-registers
  // the background task - simpler than a separate "Save" step, and matches
  // how the per-service switches elsewhere in Settings already behave.
  const persist = async (nextServices: Partial<Record<ServiceName, boolean>>, nextInterval: PollIntervalMinutes) => {
    setSaving(true);
    try {
      await setPollingPrefs({ profileId: activeProfileId, intervalMinutes: nextInterval, services: nextServices });
      const anyEnabled = Object.values(nextServices).some(Boolean);
      if (anyEnabled) {
        if (!permissionGranted) {
          const granted = await requestNotificationPermission();
          setPermissionGranted(granted);
          if (!granted) {
            alert('Notifications blocked', 'Enable notification permission in your device Settings to actually receive these.');
          }
        }
        await registerBackgroundPolling(nextInterval);
      } else {
        await unregisterBackgroundPolling();
      }
    } catch (e) {
      alert('Failed to save', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setSaving(false);
    }
  };

  const toggleService = (service: ServiceName, value: boolean) => {
    const next = { ...services, [service]: value };
    setServices(next);
    persist(next, intervalMinutes);
  };

  const changeInterval = (minutes: PollIntervalMinutes) => {
    setIntervalMinutes(minutes);
    persist(services, minutes);
  };

  const handleCheckNow = async () => {
    setCheckingNow(true);
    try {
      await checkForNewContent();
      alert('Checked', 'Checked Sonarr/Radarr/Lidarr/Overseerr for anything new.');
    } catch (e) {
      alert('Check failed', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setCheckingNow(false);
    }
  };

  const handleBatteryOptimization = () => {
    IntentLauncher.startActivityAsync(IntentLauncher.ActivityAction.IGNORE_BATTERY_OPTIMIZATION_SETTINGS).catch(() => {
      alert('Couldn’t open settings', 'Your device doesn’t support opening this screen directly - look for WalkerLab under Settings > Apps > Battery.');
    });
  };

  return (
    <SettingsPage title="Push Notifications">
      <Hint>
        WalkerLab checks Sonarr, Radarr, Lidarr and Overseerr itself and tells you when something&apos;s new. Nothing is hosted or relayed
        anywhere to make this work.
      </Hint>
      {loading ? (
        <ActivityIndicator color={colors.brand} />
      ) : (
        <>
          <GroupLabel>NOTIFY ME ABOUT</GroupLabel>
          <CardBlock>
            {NOTIFIABLE_SERVICES.map((service) => {
              const meta = SERVICE_META.find((m) => m.name === service)!;
              const ready = !!servers[service];
              const on = !!services[service];
              return (
                <ListRow
                  key={service}
                  label={meta.label}
                  detail={ready ? undefined : `Add ${meta.label} in Settings first`}
                  icon={meta.icon}
                  tint={ready ? meta.tint : colors.textMuted}
                  toggle={on}
                  onPress={() => (ready && !saving ? toggleService(service, !on) : undefined)}
                />
              );
            })}
          </CardBlock>

          <GroupLabel>CHECKING</GroupLabel>
          <CardBlock>
            <ListRow
              label="Check every"
              value={`${intervalMinutes} min`}
              onPress={() => menu('Check every', INTERVAL_OPTIONS.map((m) => ({ text: `${m} minutes`, selected: m === intervalMinutes, onPress: () => changeInterval(m) })))}
            />
            <ListRow label="Make it more reliable" detail="Turn off battery optimisation for WalkerLab" icon="battery-charging-outline" tint={colors.brand} onPress={handleBatteryOptimization} />
          </CardBlock>
          <Hint>Android can still leave longer gaps than this to save battery.</Hint>
          <ActionButton label="Check now" icon="refresh" busy={checkingNow} onPress={() => void handleCheckNow()} />
        </>
      )}
    </SettingsPage>
  );
}
