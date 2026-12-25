import { useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useEffect, useRef, useState } from 'react';
import { Linking } from 'react-native';
import { getCertificateInfo } from '../../modules/tls-trust';
import { lastfmApi } from '../../src/api/lastfm';
import { lidarrApi } from '../../src/api/lidarr';
import { nzbgetApi } from '../../src/api/nzbget';
import { overseerrApi } from '../../src/api/overseerr';
import { qbittorrentApi } from '../../src/api/qbittorrent';
import { radarrApi } from '../../src/api/radarr';
import { transmissionApi } from '../../src/api/transmission';
import { sabnzbdApi } from '../../src/api/sabnzbd';
import { sonarrApi } from '../../src/api/sonarr';
import { omdbApi } from '../../src/api/omdb';
import { portainerApi } from '../../src/api/portainer';
import { tautulliApi } from '../../src/api/tautulli';
import { infinidyskApi } from '../../src/api/infinidysk';
import { tmdbApi, TmdbWatchRegion } from '../../src/api/tmdb';
import { ServiceConfig, ServiceName } from '../../src/api/types';
import { ActionSheet } from '../../src/components/ActionSheet';
import { PromptModal } from '../../src/components/PromptModal';
import { ActionButton, ButtonRow, CardBlock, Field, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useProfiles } from '../../src/context/ProfilesContext';
import { useSectionNames } from '../../src/context/SectionNamesContext';
import { useServers } from '../../src/context/ServersContext';
import { useServiceEnabled } from '../../src/context/ServiceEnabledContext';
import { alert } from '../../src/lib/alert';
import { FALLBACK_WATCH_REGION, getDefaultRegion, setDefaultRegion } from '../../src/lib/preferences';
import { DEFAULT_SECTION_NAMES } from '../../src/lib/sectionNames';
import { SERVICE_META } from '../../src/lib/serviceMeta';
import { DEFAULT_STARTUP_SCREEN, getStartupScreen, setStartupScreen, StartupSectionId } from '../../src/lib/startupScreen';
import { colors } from '../../src/theme/colors';

// Per-service config page: connection fields, an optional drawer-rename +
// startup-screen control (for services that own a nav section), and a Test
// Connection / Save pair. One dynamic route handles every service via
// `SERVICE_META`, rather than a separate screen per service.

// Dispatch table so "Test Connection" can call the right service's own
// `testConnection` without a big switch statement.
const TEST_CONNECTION: Record<ServiceName, (config: ServiceConfig) => Promise<unknown>> = {
  sonarr: sonarrApi.testConnection,
  radarr: radarrApi.testConnection,
  lidarr: lidarrApi.testConnection,
  sabnzbd: sabnzbdApi.testConnection,
  nzbget: nzbgetApi.testConnection,
  tmdb: tmdbApi.testConnection,
  omdb: omdbApi.testConnection,
  lastfm: lastfmApi.testConnection,
  overseerr: overseerrApi.testConnection,
  qbittorrent: qbittorrentApi.testConnection,
  transmission: transmissionApi.testConnection,
  tautulli: tautulliApi.testConnection,
  portainer: portainerApi.testConnection,
  infinidysk: infinidyskApi.testConnection,
};

// Trims whitespace and strips a trailing slash from the URL before saving/
// testing, and normalizes empty optional fields to `undefined` rather than
// storing empty strings. Carries `profileId` straight through untouched -
// on web, the low-level fetch helpers (arrFetch/qbittorrent/portainer) need
// it to know which profile's stored config to proxy a request through (see
// arrFetch.ts); harmless and unused on native.
function normalize(config: ServiceConfig): ServiceConfig {
  return {
    baseUrl: config.baseUrl.trim().replace(/\/+$/, ''),
    apiKey: config.apiKey.trim(),
    username: config.username?.trim() || undefined,
    password: config.password || undefined,
    trustedCertFingerprint: config.trustedCertFingerprint || undefined,
    profileId: config.profileId,
  };
}

export default function ServiceSettingsScreen() {
  const { service } = useLocalSearchParams<{ service: string }>();
  const meta = SERVICE_META.find((s) => s.name === service);
  const { activeProfileId } = useProfiles();
  const { servers, updateServer, refresh, loadedProfileId } = useServers();
  const { names, setName, resetName } = useSectionNames();

  const existing = meta ? servers[meta.name] : undefined;
  const [baseUrl, setBaseUrl] = useState(existing?.baseUrl ?? '');
  const [apiKey, setApiKey] = useState(existing?.apiKey ?? '');
  const [username, setUsername] = useState(existing?.username ?? '');
  const [password, setPassword] = useState(existing?.password ?? '');
  const [trustedCertFingerprint, setTrustedCertFingerprint] = useState(existing?.trustedCertFingerprint ?? '');
  // `ProfilesContext` can update `activeProfileId` in a render before
  // `ServersContext`'s own effect (which depends on that same value) has
  // re-run its `refresh()` for it - during that window `servers`/`loading`
  // still reflect the *previous* profile, making "loading is false" alone
  // an unsafe signal that this screen's data is fresh (confirmed via
  // console tracing: a render existed with the new activeProfileId, loading
  // already false, but `existing` still carrying the old profile's data).
  // `loadedProfileId` (see ServersContext.tsx) is the fix - it only updates
  // once a load has actually completed *for* a specific profile, so gating
  // on `loadedProfileId === activeProfileId` (rather than just `!loading`)
  // guarantees `existing` really belongs to the profile we're about to sync
  // for. `syncedProfileIdRef` then makes sure that sync happens exactly
  // once per real profile change, not on every later `existing` update
  // (e.g. this screen's own post-Save `refresh()` call, which doesn't
  // change `activeProfileId`) - so it never clobbers whatever the user's
  // since typed.
  const syncedProfileIdRef = useRef<string | null>(null);
  useEffect(() => {
    if (loadedProfileId !== activeProfileId || syncedProfileIdRef.current === activeProfileId) return;
    syncedProfileIdRef.current = activeProfileId;
    setBaseUrl(existing?.baseUrl ?? '');
    setApiKey(existing?.apiKey ?? '');
    setUsername(existing?.username ?? '');
    setPassword(existing?.password ?? '');
    setTrustedCertFingerprint(existing?.trustedCertFingerprint ?? '');
  }, [loadedProfileId, activeProfileId, existing]);
  const [testing, setTesting] = useState(false);
  const [renaming, setRenaming] = useState(false);
  const { isEnabled, setEnabled } = useServiceEnabled();
  const [startupId, setStartupId] = useState<StartupSectionId>(DEFAULT_STARTUP_SCREEN);

  // TMDB-only: Discover's "Default Region" (Streaming Service row + the
  // filter panel's watch-provider search both fall back to this whenever
  // the user hasn't picked a one-off region for that particular screen).
  const [defaultRegionCode, setDefaultRegionCode] = useState(FALLBACK_WATCH_REGION);
  const [regionOptions, setRegionOptions] = useState<TmdbWatchRegion[]>([]);
  const [regionSheetOpen, setRegionSheetOpen] = useState(false);
  useEffect(() => {
    getDefaultRegion().then(setDefaultRegionCode).catch((e) => console.error('Failed to load default region', e));
  }, []);
  const regionName = regionOptions.find((r) => r.iso_3166_1 === defaultRegionCode)?.english_name ?? defaultRegionCode;
  // The region list comes from TMDB itself, so it needs a real saved
  // connection - lazily fetched the first time the picker actually opens,
  // not on every visit to this screen.
  const openRegionPicker = () => {
    if (!existing?.apiKey && !existing?.hasApiKey) {
      alert('Save your TMDB connection first', 'The region list is looked up from TMDB itself.');
      return;
    }
    if (regionOptions.length === 0) tmdbApi.watchProviderRegions(existing!).then(setRegionOptions).catch(() => {});
    setRegionSheetOpen(true);
  };

  useFocusEffect(
    useCallback(() => {
      getStartupScreen(activeProfileId).then(setStartupId).catch((e) => console.error('Failed to load startup screen', e));
    }, [activeProfileId])
  );

  if (!meta) return null;

  const isStartup = meta.sectionId === startupId;
  // A service with no URL requirement (TMDB/OMDb) or an optional API key
  // (qBittorrent, when using username/password instead) has a correspondingly
  // relaxed validity check. On web, an already-configured secret shows as a
  // blank field (the real value lives server-side, never sent to the
  // browser - see storage.ts) - `existing?.hasApiKey` lets Save stay enabled
  // in that case instead of demanding the user retype a key they can't see.
  const canSubmit =
    (!meta.requiresUrl || baseUrl.trim().length > 0) &&
    (meta.apiKeyOptional || apiKey.trim().length > 0 || existing?.hasApiKey === true);

  const saveConnection = async () => {
    await updateServer(meta.name, normalize({ baseUrl, apiKey, username, password, trustedCertFingerprint, profileId: activeProfileId }));
    // Re-fetches from storage rather than trusting the just-saved local
    // object - on web, a blank apiKey/password field means "keep whatever's
    // already stored" (see storage.ts), so `existing.hasApiKey`/`hasPassword`
    // need the backend's real post-save state to show the right placeholder,
    // not the blank values that were actually submitted.
    await refresh();
    alert('Saved', `${meta.label} settings saved.`);
  };

  // Fetches the server's actual certificate (Android only - see
  // `modules/tls-trust`) and, if it's reachable at all, shows an explicit
  // confirm dialog with the real subject/issuer/fingerprint before trusting
  // it - the "prompt before bypassing any TLS check" this needs, showing
  // what's actually being trusted rather than a blind checkbox. Returns
  // whether a cert was found and the dialog shown, so the caller can skip
  // its own generic failure alert in that case (this dialog is now handling
  // the user-facing response instead).
  const tryOfferCertTrust = async (): Promise<boolean> => {
    let host: string;
    let port: number;
    try {
      const parsed = new URL(baseUrl.trim());
      host = parsed.hostname;
      port = Number(parsed.port) || 443;
    } catch {
      return false;
    }

    const certInfo = await getCertificateInfo(host, port);
    if (!certInfo) return false;

    alert(
      'Certificate Not Trusted',
      `${meta.label} is reachable, but its certificate isn't automatically trusted (most likely self-signed):\n\n` +
        `Subject: ${certInfo.subject}\nIssuer: ${certInfo.issuer}\nValid: ${certInfo.notBefore} – ${certInfo.notAfter}\nFingerprint: ${certInfo.sha256}\n\n` +
        `Only trust this if you recognize this server.`,
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Trust This Certificate',
          onPress: () => {
            setTrustedCertFingerprint(certInfo.sha256);
            runTestConnection(certInfo.sha256);
          },
        },
      ]
    );
    return true;
  };

  // Tests with the currently-typed field values, not the already-saved
  // config - lets the user verify before committing to Save. `fingerprint`
  // is threaded through explicitly (rather than read from state) so the
  // retry `tryOfferCertTrust` triggers after the user accepts a certificate
  // can use the just-accepted value immediately, without waiting on a
  // state update to land first.
  const runTestConnection = async (fingerprint: string) => {
    try {
      await TEST_CONNECTION[meta.name](
        normalize({ baseUrl, apiKey, username, password, trustedCertFingerprint: fingerprint, profileId: activeProfileId })
      );
      alert('Success', `Connected to ${meta.label}.`);
    } catch (e) {
      if (meta.supportsCertTrust && !fingerprint && baseUrl.trim().toLowerCase().startsWith('https://')) {
        if (await tryOfferCertTrust()) return;
      }
      alert('Connection failed', e instanceof Error ? e.message : 'Unknown error');
    }
  };

  const testConnection = async () => {
    setTesting(true);
    try {
      await runTestConnection(trustedCertFingerprint);
    } finally {
      setTesting(false);
    }
  };

  // Turning this service's startup toggle off falls back to the app-wide
  // default rather than leaving no startup screen selected at all.
  const toggleStartup = (value: boolean) => {
    if (!meta.sectionId) return;
    const next = value ? meta.sectionId : DEFAULT_STARTUP_SCREEN;
    setStartupId(next);
    setStartupScreen(activeProfileId, next);
  };

  return (
    <SettingsPage title={meta.label}>
      <Hint>{meta.description}</Hint>
      <CardBlock>
        <ListRow label={`Use ${meta.label}`} detail="In this profile" toggle={isEnabled(meta.name)} onPress={() => setEnabled(meta.name, !isEnabled(meta.name))} />
      </CardBlock>

      <GroupLabel>CONNECTION</GroupLabel>
      {meta.requiresUrl ? <Field label="Server URL" value={baseUrl} onChangeText={setBaseUrl} placeholder={meta.placeholder} keyboardType="url" /> : null}
      {meta.urlExamples?.length ? <Hint>{[meta.urlTemplate, `For example: ${meta.urlExamples.join(', ')}`].filter(Boolean).join('\n')}</Hint> : null}
      {meta.usesCredentials ? (
        <>
          <Field label="Username" value={username} onChangeText={setUsername} placeholder="Username" />
          <Field label="Password" value={password} onChangeText={setPassword} placeholder={existing?.hasPassword ? 'Currently set — leave blank to keep' : 'Password'} secureTextEntry />
        </>
      ) : null}
      <Field
        label={meta.usesCredentials ? 'API key (optional)' : 'API key'}
        value={apiKey}
        onChangeText={setApiKey}
        placeholder={existing?.hasApiKey ? 'Currently set — leave blank to keep' : 'API key'}
        secureTextEntry
      />
      {meta.usesCredentials ? (
        <Hint>{`Only needed if ${meta.label} sits behind a reverse proxy that takes a bearer token instead. Leave blank to use the username and password.`}</Hint>
      ) : null}
      {meta.signupUrl ? <ActionButton label="Get a free key" icon="open-outline" onPress={() => void Linking.openURL(meta.signupUrl!)} /> : null}
      {meta.supportsCertTrust && trustedCertFingerprint ? (
        <CardBlock>
          <ListRow label="Trusting this server's certificate" detail={trustedCertFingerprint} value="Forget" icon="shield-checkmark-outline" tint={colors.success} chevron={false} onPress={() => setTrustedCertFingerprint('')} />
        </CardBlock>
      ) : null}
      <ButtonRow>
        <ActionButton label="Test" icon="pulse-outline" busy={testing} disabled={!canSubmit} onPress={() => void testConnection()} />
        <ActionButton label="Save" icon="checkmark" primary disabled={!canSubmit} onPress={() => void saveConnection()} />
      </ButtonRow>

      {meta.name === 'tmdb' ? (
        <>
          <GroupLabel>REGION</GroupLabel>
          <CardBlock>
            <ListRow label="Your region" detail="For Discover's streaming services" value={regionName} onPress={openRegionPicker} />
          </CardBlock>
        </>
      ) : null}

      {meta.sectionId ? (
        <>
          <GroupLabel>SECTION</GroupLabel>
          <CardBlock>
            <ListRow label="Name in the nav bar" value={names[meta.sectionId]} onPress={() => setRenaming(true)} />
            <ListRow label="Open when the app starts" toggle={isStartup} onPress={() => toggleStartup(!isStartup)} />
          </CardBlock>
          <PromptModal
            visible={renaming}
            title={`Rename ${DEFAULT_SECTION_NAMES[meta.sectionId]}`}
            initialValue={names[meta.sectionId]}
            placeholder={DEFAULT_SECTION_NAMES[meta.sectionId]}
            confirmLabel="Save"
            onCancel={() => setRenaming(false)}
            onConfirm={(name) => {
              if (name.trim()) setName(meta.sectionId!, name.trim());
              else resetName(meta.sectionId!);
              setRenaming(false);
            }}
          />
        </>
      ) : null}

      <ActionSheet
        visible={regionSheetOpen}
        title="Your region"
        onClose={() => setRegionSheetOpen(false)}
        options={[...regionOptions]
          .sort((a, b) => a.english_name.localeCompare(b.english_name))
          .map((r) => ({
            label: r.english_name,
            selected: r.iso_3166_1 === defaultRegionCode,
            onPress: () => {
              setDefaultRegionCode(r.iso_3166_1);
              setDefaultRegion(r.iso_3166_1);
            },
          }))}
      />
    </SettingsPage>
  );
}
