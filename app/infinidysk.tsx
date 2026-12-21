// InfiniDysk - the Usenet streaming server (see src/api/infinidysk.ts). Same
// shape as the Stats (Tautulli) screen: SwipeTabBar over a paged ScrollView.
// Now polls every 3s while it's the active tab, like Tautulli's Activity, so
// stream speed and progress update live.
//   Now:    streams being read right now, download speed, connections in use
//   Recent: streams played in the last 24 hours (InfiniDysk's own activity
//           feed - its download history empties once Radarr/Sonarr import)
//   Health: InfiniDysk's file health counts and anything needing action
//   Server: version, mount, providers and totals
import { Ionicons } from '@expo/vector-icons';
import { Stack, useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { NativeScrollEvent, NativeSyntheticEvent, RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';
import Animated, { useAnimatedScrollHandler, useSharedValue } from 'react-native-reanimated';
import {
  infinidyskApi,
  InfiniDyskActionNeeded,
  InfiniDyskHealthCount,
  InfiniDyskItemHealth,
  InfiniDyskLive,
  InfiniDyskOverview,
  InfiniDyskProviderStatus,
  InfiniDyskQueueJob,
  InfiniDyskStatus,
  InfiniDyskTotals,
  releaseFromPath,
  titleFromPath,
} from '../src/api/infinidysk';
import { Badge, BadgeTone } from '../src/components/Badge';
import { HeaderTitle } from '../src/components/HeaderTitle';
import { NotConfigured } from '../src/components/NotConfigured';
import { sectionErrorBoundary } from '../src/components/SectionErrorBoundary';
import { SwipeTabBar } from '../src/components/SwipeTabBar';
import { WebRefreshButton } from '../src/components/WebRefreshButton';
import { useSectionNames } from '../src/context/SectionNamesContext';
import { useServers } from '../src/context/ServersContext';
import { formatBitrate, formatBytes, formatRelativeTime } from '../src/lib/format';
import { SECTION_META } from '../src/lib/sectionMeta';
import { useContentWidth } from '../src/lib/responsive';
import { useTabBarClearance } from '../src/lib/tabBarClearance';
import { colors } from '../src/theme/colors';

export const ErrorBoundary = sectionErrorBoundary('InfiniDysk', colors.infinidysk);

const TABS = ['Now', 'Recent', 'Health', 'Server'] as const;
const TINT = colors.infinidysk;

const errText = (e: unknown) => (e instanceof Error ? e.message : 'Something went wrong');

const ago = (ms: number) => formatRelativeTime(new Date(ms).toISOString());

const HEALTH_LABELS: Record<InfiniDyskItemHealth, { label: string; tone: BadgeTone }> = {
  healthy: { label: 'Healthy', tone: 'success' },
  unchecked: { label: 'Not checked yet', tone: 'muted' },
  degraded: { label: 'Degraded', tone: 'accent' },
  suspect: { label: 'Suspect', tone: 'accent' },
  repairing: { label: 'Repairing', tone: 'info' },
  hidden: { label: 'Hidden', tone: 'muted' },
  action_needed: { label: 'Needs action', tone: 'danger' },
  ignored: { label: 'Ignored', tone: 'muted' },
};

const PROVIDER_STATE: Record<string, { label: string; tone: BadgeTone }> = {
  connected: { label: 'Connected', tone: 'success' },
  waiting: { label: 'Waiting', tone: 'accent' },
  paused: { label: 'Paused', tone: 'muted' },
  failing: { label: 'Failing', tone: 'danger' },
  login_rejected: { label: 'Login rejected', tone: 'danger' },
};

function Tile({ label, value, sub }: { label: string; value: string; sub?: string }) {
  return (
    <View style={styles.tile}>
      <Text style={styles.tileValue} numberOfLines={1}>
        {value}
      </Text>
      <Text style={styles.tileLabel}>{label}</Text>
      {sub ? <Text style={styles.tileSub}>{sub}</Text> : null}
    </View>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <View style={styles.kv}>
      <Text style={styles.kvLabel}>{label}</Text>
      <Text style={styles.kvValue} numberOfLines={1}>
        {value}
      </Text>
    </View>
  );
}

function TotalsCard({ title, totals }: { title: string; totals: InfiniDyskTotals }) {
  return (
    <View style={styles.card}>
      <Text style={styles.cardTitle}>{title}</Text>
      <Row label="Streamed to players" value={formatBytes(totals.served)} />
      <Row label="Fetched from Usenet" value={formatBytes(totals.fetched)} />
      <Row label="Plays" value={String(totals.reads)} />
      <Row label="Stutters" value={totals.stalls ? `${totals.stalls} (${(totals.stall_ms / 1000).toFixed(1)}s)` : 'None'} />
      <Row label="Average start time" value={totals.first_byte_ms_avg ? `${(totals.first_byte_ms_avg / 1000).toFixed(1)}s` : '—'} />
      <Row label="Peak speed" value={totals.peak_fetch_bps ? formatBitrate(totals.peak_fetch_bps) : '—'} />
      <Row label="Imports" value={totals.import_failures ? `${totals.imports} (${totals.import_failures} failed)` : String(totals.imports)} />
    </View>
  );
}

export default function InfiniDyskScreen() {
  const { names } = useSectionNames();
  const { servers } = useServers();
  const config = servers.infinidysk;
  const width = useContentWidth();
  const tabBarClearance = useTabBarClearance();
  const scrollRef = useRef<ScrollView>(null);
  const scrollX = useSharedValue(0);
  const onPagerScroll = useAnimatedScrollHandler((event) => {
    scrollX.value = event.contentOffset.x;
  });
  const [activeTab, setActiveTab] = useState(0);

  const [live, setLive] = useState<InfiniDyskLive | null>(null);
  const [liveError, setLiveError] = useState<string | null>(null);
  const [loadingLive, setLoadingLive] = useState(false);

  const [overview, setOverview] = useState<InfiniDyskOverview | null>(null);
  const [queue, setQueue] = useState<InfiniDyskQueueJob[]>([]);
  const [recentError, setRecentError] = useState<string | null>(null);
  const [loadingRecent, setLoadingRecent] = useState(false);

  const [health, setHealth] = useState<InfiniDyskHealthCount[]>([]);
  const [actionNeeded, setActionNeeded] = useState<InfiniDyskActionNeeded | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [loadingHealth, setLoadingHealth] = useState(false);

  const [status, setStatus] = useState<InfiniDyskStatus | null>(null);
  const [providerStatus, setProviderStatus] = useState<InfiniDyskProviderStatus[]>([]);
  const [serverError, setServerError] = useState<string | null>(null);
  const [loadingServer, setLoadingServer] = useState(false);

  const loadLive = useCallback(
    async (opts: { silent?: boolean } = {}) => {
      if (!config) return;
      if (!opts.silent) setLoadingLive(true);
      try {
        setLive(await infinidyskApi.getLive(config));
        setLiveError(null);
      } catch (e) {
        setLiveError(errText(e));
      } finally {
        if (!opts.silent) setLoadingLive(false);
      }
    },
    [config]
  );

  const loadRecent = useCallback(async () => {
    if (!config) return;
    setLoadingRecent(true);
    try {
      const [o, q] = await Promise.all([infinidyskApi.getOverview(config, '24h'), infinidyskApi.getQueue(config).catch(() => [])]);
      setOverview(o);
      setQueue(q);
      setRecentError(null);
    } catch (e) {
      setRecentError(errText(e));
    } finally {
      setLoadingRecent(false);
    }
  }, [config]);

  const loadHealth = useCallback(async () => {
    if (!config) return;
    setLoadingHealth(true);
    try {
      const [h, a] = await Promise.all([infinidyskApi.getHealthSummary(config), infinidyskApi.getActionNeeded(config)]);
      setHealth(h);
      setActionNeeded(a);
      setHealthError(null);
    } catch (e) {
      setHealthError(errText(e));
    } finally {
      setLoadingHealth(false);
    }
  }, [config]);

  const loadServer = useCallback(async () => {
    if (!config) return;
    setLoadingServer(true);
    try {
      const [s, p, o, l] = await Promise.all([
        infinidyskApi.getStatus(config),
        infinidyskApi.getProviderStatus(config),
        infinidyskApi.getOverview(config, '24h'),
        infinidyskApi.getLive(config),
      ]);
      setStatus(s);
      setProviderStatus(p);
      setOverview(o);
      setLive(l);
      setServerError(null);
    } catch (e) {
      setServerError(errText(e));
    } finally {
      setLoadingServer(false);
    }
  }, [config]);

  const loaders = [() => loadLive(), loadRecent, loadHealth, loadServer];

  useFocusEffect(
    useCallback(() => {
      loaders[activeTab]();
      // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [loadLive, loadRecent, loadHealth, loadServer])
  );

  // Live updates while Now is showing.
  useFocusEffect(
    useCallback(() => {
      if (activeTab !== 0) return;
      const interval = setInterval(() => loadLive({ silent: true }), 3000);
      return () => clearInterval(interval);
    }, [activeTab, loadLive])
  );

  const handleTabChange = (index: number) => {
    if (index === activeTab) return;
    setActiveTab(index);
    loaders[index]();
  };
  const goToTab = (index: number) => {
    handleTabChange(index);
    scrollRef.current?.scrollTo({ x: index * width, animated: true });
  };
  const onMomentumEnd = (e: NativeSyntheticEvent<NativeScrollEvent>) => handleTabChange(Math.round(e.nativeEvent.contentOffset.x / width));

  if (!config) return <NotConfigured service="InfiniDysk" tint={TINT} />;

  const reads = live?.reads ?? [];
  const providers = live?.providers ?? [];
  const connectionsLive = providers.reduce((n, p) => n + p.live, 0);
  const connectionsMax = providers.reduce((n, p) => n + p.max_connections, 0);
  const recent = [...(overview?.reads ?? [])].sort((a, b) => b.opened_at - a.opened_at);
  const healthTotal = health.reduce((n, h) => n + h.files, 0);

  const refresh = (loading: boolean, onRefresh: () => void) => <RefreshControl tintColor={TINT} refreshing={loading} onRefresh={onRefresh} />;

  return (
    <View style={styles.screen}>
      <Stack.Screen
        options={{
          headerShown: true,
          headerBackVisible: false,
          headerLeft: () => null,
          headerStyle: { backgroundColor: colors.background },
          headerShadowVisible: false,
          headerTintColor: colors.textPrimary,
          headerTitleAlign: 'left',
          headerTitle: () => <HeaderTitle icon={SECTION_META.infinidysk.icon} tint={TINT} title={names.infinidysk} />,
        }}
      />
      <View style={styles.tabBarRow}>
        <View style={styles.tabBar}>
          <SwipeTabBar tabs={TABS} activeTab={activeTab} onChange={goToTab} onSettle={handleTabChange} scrollX={scrollX} pageWidth={width} tint={TINT} />
        </View>
        <WebRefreshButton onPress={() => loaders[activeTab]()} tint={TINT} />
      </View>

      <Animated.ScrollView
        ref={scrollRef}
        horizontal
        pagingEnabled
        snapToInterval={width}
        decelerationRate="fast"
        showsHorizontalScrollIndicator={false}
        onMomentumScrollEnd={onMomentumEnd}
        onScroll={onPagerScroll}
        scrollEventThrottle={16}
        style={styles.pager}
      >
        {/* Now */}
        <View style={[styles.page, { width }]}>
          <ScrollView contentContainerStyle={[styles.content, { paddingBottom: tabBarClearance }]} refreshControl={refresh(loadingLive, () => loadLive())}>
            {liveError ? <Text style={styles.error}>{liveError}</Text> : null}
            <View style={styles.tiles}>
              <Tile label="Streaming now" value={String(reads.length)} />
              <Tile label="From Usenet" value={live ? formatBitrate(live.fetch_bps) : '—'} />
              <Tile label="Connections" value={connectionsMax ? `${connectionsLive}/${connectionsMax}` : '—'} />
            </View>
            {reads.length === 0 && !liveError ? <Text style={styles.empty}>Nothing streaming right now.</Text> : null}
            {reads.map((r) => {
              const pct = r.size ? Math.min(100, (r.position / r.size) * 100) : 0;
              return (
                <View key={r.id} style={styles.card}>
                  <View style={styles.cardHead}>
                    <Ionicons name="play-circle" size={20} color={TINT} />
                    <Text style={styles.title} numberOfLines={2}>
                      {titleFromPath(r.path)}
                    </Text>
                  </View>
                  {releaseFromPath(r.path) ? (
                    <Text style={styles.release} numberOfLines={1}>
                      {releaseFromPath(r.path)}
                    </Text>
                  ) : null}
                  <View style={styles.track}>
                    <View style={[styles.fill, { width: `${pct}%` }]} />
                  </View>
                  <View style={styles.badgeRow}>
                    <Badge label={formatBitrate(r.bps)} tone="info" />
                    <Text style={styles.meta}>
                      {Math.round(pct)}% of {formatBytes(r.size)}
                      {r.stalls ? ` · ${r.stalls} stutter${r.stalls === 1 ? '' : 's'}` : ''}
                      {r.seeks ? ` · ${r.seeks} skip${r.seeks === 1 ? '' : 's'}` : ''}
                    </Text>
                  </View>
                </View>
              );
            })}
            {(live?.imports ?? []).map((imp) => (
              <View key={imp.id} style={styles.card}>
                <Text style={styles.title}>Importing a new release</Text>
                <Text style={styles.meta}>
                  {imp.step} · {Math.round(imp.percent)}%
                </Text>
              </View>
            ))}
          </ScrollView>
        </View>

        {/* Recent */}
        <View style={[styles.page, { width }]}>
          <ScrollView contentContainerStyle={[styles.content, { paddingBottom: tabBarClearance }]} refreshControl={refresh(loadingRecent, loadRecent)}>
            {recentError ? <Text style={styles.error}>{recentError}</Text> : null}
            {queue.length > 0 ? <Text style={styles.sectionTitle}>Waiting to import</Text> : null}
            {queue.map((j) => (
              <View key={j.id} style={styles.card}>
                <Text style={styles.title} numberOfLines={2}>
                  {j.name}
                </Text>
                <View style={styles.badgeRow}>
                  <Badge label={j.status === 'importing' ? 'Importing' : j.status === 'paused' ? 'Paused' : 'Queued'} tone={j.last_error ? 'danger' : 'info'} />
                  <Text style={styles.meta}>{formatBytes(j.total_bytes)}</Text>
                </View>
                {j.last_error ? <Text style={styles.errorSmall}>{j.last_error}</Text> : null}
              </View>
            ))}
            <Text style={styles.sectionTitle}>Played in the last 24 hours</Text>
            {recent.length === 0 && !recentError ? <Text style={styles.empty}>Nothing streamed in the last 24 hours.</Text> : null}
            {recent.map((r, i) => (
              <View key={`${r.opened_at}-${i}`} style={styles.card}>
                <Text style={styles.title} numberOfLines={2}>
                  {titleFromPath(r.path)}
                </Text>
                <View style={styles.badgeRow}>
                  <Badge label={ago(r.opened_at)} tone="muted" />
                  <Text style={styles.meta}>
                    {formatBytes(r.served)} streamed
                    {r.stalls ? ` · ${r.stalls} stutter${r.stalls === 1 ? '' : 's'}` : ''}
                    {r.first_byte_ms ? ` · started in ${(r.first_byte_ms / 1000).toFixed(1)}s` : ''}
                  </Text>
                </View>
              </View>
            ))}
          </ScrollView>
        </View>

        {/* Health */}
        <View style={[styles.page, { width }]}>
          <ScrollView contentContainerStyle={[styles.content, { paddingBottom: tabBarClearance }]} refreshControl={refresh(loadingHealth, loadHealth)}>
            {healthError ? <Text style={styles.error}>{healthError}</Text> : null}
            <View style={styles.card}>
              <Text style={styles.cardTitle}>{healthTotal} streamed file{healthTotal === 1 ? '' : 's'}</Text>
              <View style={styles.chipRow}>
                {health.map((h) => (
                  <Badge key={h.state} label={`${HEALTH_LABELS[h.state]?.label ?? h.state}: ${h.files}`} tone={HEALTH_LABELS[h.state]?.tone ?? 'muted'} />
                ))}
              </View>
              <Text style={styles.hint}>InfiniDysk checks streamed files in the background and replaces any that turn out broken.</Text>
            </View>
            <Text style={styles.sectionTitle}>Needs action{actionNeeded?.total ? ` (${actionNeeded.total})` : ''}</Text>
            {actionNeeded && actionNeeded.files.length === 0 ? <Text style={styles.empty}>Nothing needs your attention.</Text> : null}
            {(actionNeeded?.files ?? []).map((f) => (
              <View key={f.item_id} style={styles.card}>
                <Text style={styles.title} numberOfLines={2}>
                  {titleFromPath(f.name || f.path)}
                </Text>
                {f.reason ? <Text style={styles.errorSmall}>{f.reason}</Text> : null}
                <Text style={styles.meta}>
                  {formatBytes(f.size_bytes)} · added {ago(f.added)}
                </Text>
              </View>
            ))}
            {actionNeeded?.in_progress ? <Text style={styles.hint}>{actionNeeded.in_progress} being fixed right now.</Text> : null}
          </ScrollView>
        </View>

        {/* Server */}
        <View style={[styles.page, { width }]}>
          <ScrollView contentContainerStyle={[styles.content, { paddingBottom: tabBarClearance }]} refreshControl={refresh(loadingServer, loadServer)}>
            {serverError ? <Text style={styles.error}>{serverError}</Text> : null}
            {status ? (
              <View style={styles.card}>
                <Text style={styles.cardTitle}>InfiniDysk {status.version}</Text>
                <Row label="Running for" value={ago(status.started_ms).replace(/ ago$/, '')} />
                <Row label="Stream folder" value={status.mount.mounted ? 'Mounted' : `Not mounted${status.mount.reason ? ` - ${status.mount.reason}` : ''}`} />
                <Row label="Disk cache" value={status.disk_cache ? `${formatBytes(status.disk_cache.used_bytes)} of ${formatBytes(status.disk_cache.limit_bytes)}` : 'Off'} />
                {status.update?.version ? <Row label="Update available" value={status.update.version} /> : null}
                {status.backup_warning ? <Text style={styles.errorSmall}>{status.backup_warning}</Text> : null}
              </View>
            ) : null}
            <Text style={styles.sectionTitle}>Usenet providers</Text>
            {providers.map((p) => {
              const st = providerStatus.find((s) => s.id === p.key);
              const state = PROVIDER_STATE[st?.state ?? 'connected'] ?? { label: st?.state ?? '?', tone: 'muted' as BadgeTone };
              return (
                <View key={p.key} style={styles.card}>
                  <View style={styles.badgeRow}>
                    <Text style={[styles.title, styles.flex]} numberOfLines={1}>
                      {p.name}
                    </Text>
                    <Badge label={state.label} tone={state.tone} />
                  </View>
                  <Text style={styles.meta}>
                    {p.live} of {p.max_connections} connections open · {formatBitrate(p.bps)}
                    {p.failures ? ` · ${p.failures} failures` : ''}
                  </Text>
                  {st?.error ? <Text style={styles.errorSmall}>{st.error}</Text> : null}
                </View>
              );
            })}
            {overview ? <TotalsCard title="Last 24 hours" totals={overview.totals} /> : null}
            {overview ? <TotalsCard title="All time" totals={overview.lifetime} /> : null}
          </ScrollView>
        </View>
      </Animated.ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  tabBarRow: { flexDirection: 'row', alignItems: 'center' },
  // Same padding as the Stats (Tautulli) screen's tab bar.
  tabBar: { flex: 1, minWidth: 0, paddingHorizontal: 16, paddingTop: 12, paddingBottom: 6 },
  pager: { flex: 1 },
  page: { flex: 1 },
  content: { padding: 12, gap: 10 },
  tiles: { flexDirection: 'row', gap: 10 },
  tile: { flex: 1, minWidth: 0, backgroundColor: colors.surface, borderRadius: 14, padding: 12 },
  tileValue: { color: TINT, fontSize: 20, fontWeight: '800' },
  tileLabel: { color: colors.textSecondary, fontSize: 12, marginTop: 2 },
  tileSub: { color: colors.textMuted, fontSize: 11, marginTop: 2 },
  card: { backgroundColor: colors.surface, borderRadius: 14, padding: 12, gap: 6, minWidth: 0 },
  cardHead: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  cardTitle: { color: colors.textPrimary, fontSize: 15, fontWeight: '700', marginBottom: 2 },
  title: { flexShrink: 1, color: colors.textPrimary, fontSize: 15, fontWeight: '700' },
  flex: { flex: 1 },
  release: { color: colors.textMuted, fontSize: 11 },
  meta: { flexShrink: 1, color: colors.textSecondary, fontSize: 12 },
  badgeRow: { flexDirection: 'row', alignItems: 'center', gap: 8, flexWrap: 'wrap' },
  chipRow: { flexDirection: 'row', gap: 8, flexWrap: 'wrap', marginVertical: 4 },
  track: { height: 4, borderRadius: 2, backgroundColor: colors.surfaceAlt, overflow: 'hidden' },
  fill: { height: 4, borderRadius: 2, backgroundColor: TINT },
  sectionTitle: { color: colors.textPrimary, fontSize: 16, fontWeight: '700', marginTop: 8 },
  kv: { flexDirection: 'row', justifyContent: 'space-between', gap: 12, paddingVertical: 3 },
  kvLabel: { color: colors.textSecondary, fontSize: 13 },
  kvValue: { flexShrink: 1, color: colors.textPrimary, fontSize: 13, fontWeight: '600', textAlign: 'right' },
  hint: { color: colors.textMuted, fontSize: 12 },
  empty: { textAlign: 'center', color: colors.textSecondary, marginTop: 24 },
  error: { color: colors.danger, fontSize: 13 },
  errorSmall: { color: colors.danger, fontSize: 12 },
});
