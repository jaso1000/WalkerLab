// InfiniDysk on the TV, as the phone's app/infinidysk.tsx: Now (live streams, polled every 3s),
// Recent (streams played in the last 24 hours), Health (file health and anything needing action),
// Server (version, mount, providers and totals). Rows are focusable so the D-pad can scroll them.
import { useState } from 'react';
import { FlatList } from 'react-native';
import { infinidyskApi, InfiniDyskItemHealth, releaseFromPath, titleFromPath } from '../../src/api/infinidysk';
import { useSectionNames } from '../../src/context/SectionNamesContext';
import { formatBitrate, formatBytes, formatRelativeTime } from '../../src/lib/format';
import { colors } from '../../src/theme/colors';
import { listStyles } from '../components/DownloadClientView';
import { Shell } from '../components/Shell';
import { ListFrame, ListRow, Loading, Message, NotConfigured, ScreenHeader, StatTiles, TV_LIST, useLoad, usePoll } from '../components/ui';
import { useEnabledServers } from '../lib/useEnabledServers';

const TABS = ['Now', 'Recent', 'Health', 'Server'] as const;
const ago = (ms: number) => formatRelativeTime(new Date(ms).toISOString());

const HEALTH: Record<InfiniDyskItemHealth, { label: string; color: string }> = {
  healthy: { label: 'Healthy', color: colors.success },
  unchecked: { label: 'Not checked yet', color: colors.textMuted },
  degraded: { label: 'Degraded', color: colors.accent },
  suspect: { label: 'Suspect', color: colors.accent },
  repairing: { label: 'Repairing', color: colors.info },
  hidden: { label: 'Hidden', color: colors.textMuted },
  action_needed: { label: 'Needs action', color: colors.danger },
  ignored: { label: 'Ignored', color: colors.textMuted },
};

interface Line {
  key: string;
  title: string;
  subtitle?: string;
  meta?: string;
  metaColor?: string;
  icon: 'play-circle' | 'time-outline' | 'medkit-outline' | 'server-outline' | 'globe-outline' | 'stats-chart-outline';
  progress?: number;
}

export default function TvInfiniDysk() {
  const { names } = useSectionNames();
  const { servers, ready } = useEnabledServers();
  const config = servers.infinidysk;
  const tint = colors.infinidysk;
  const [tab, setTab] = useState(0);

  const live = useLoad(() => infinidyskApi.getLive(config!), [config], !!config && (tab === 0 || tab === 3));
  const overview = useLoad(() => infinidyskApi.getOverview(config!, '24h'), [config], !!config && (tab === 1 || tab === 3));
  const health = useLoad(
    () => Promise.all([infinidyskApi.getHealthSummary(config!), infinidyskApi.getActionNeeded(config!)]),
    [config],
    !!config && tab === 2
  );
  const server = useLoad(
    () => Promise.all([infinidyskApi.getStatus(config!), infinidyskApi.getProviderStatus(config!)]),
    [config],
    !!config && tab === 3
  );
  usePoll(live.reload, 3000, !!config && tab === 0);

  if (ready && !config) {
    return (
      <Shell active="infinidysk">
        <NotConfigured service="InfiniDysk" />
      </Shell>
    );
  }

  const providers = live.data?.providers ?? [];
  const reads = live.data?.reads ?? [];
  let lines: Line[] = [];
  let loading = false;
  let error: string | null = null;
  let empty = '';
  if (tab === 0) {
    loading = live.loading;
    error = live.error;
    empty = 'Nothing streaming right now.';
    lines = reads.map((r) => ({
      key: `r-${r.id}`,
      title: titleFromPath(r.path),
      subtitle: [releaseFromPath(r.path), r.stalls ? `${r.stalls} stutter${r.stalls === 1 ? '' : 's'}` : ''].filter(Boolean).join('  ·  '),
      meta: formatBitrate(r.bps),
      metaColor: colors.info,
      icon: 'play-circle',
      progress: r.size ? r.position / r.size : 0,
    }));
  } else if (tab === 1) {
    loading = overview.loading;
    error = overview.error;
    empty = 'Nothing streamed in the last 24 hours.';
    lines = [...(overview.data?.reads ?? [])]
      .sort((a, b) => b.opened_at - a.opened_at)
      .map((r, i) => ({
        key: `p-${r.opened_at}-${i}`,
        title: titleFromPath(r.path),
        subtitle: `${formatBytes(r.served)} streamed${r.stalls ? `  ·  ${r.stalls} stutter${r.stalls === 1 ? '' : 's'}` : ''}`,
        meta: ago(r.opened_at),
        icon: 'time-outline',
      }));
  } else if (tab === 2) {
    loading = health.loading;
    error = health.error;
    const [summary, action] = health.data ?? [[], { files: [], total: 0, in_progress: 0 }];
    empty = 'No streamed files yet.';
    lines = [
      ...summary.map((h) => ({
        key: `h-${h.state}`,
        title: HEALTH[h.state]?.label ?? h.state,
        meta: `${h.files} file${h.files === 1 ? '' : 's'}`,
        metaColor: HEALTH[h.state]?.color,
        icon: 'medkit-outline' as const,
      })),
      ...action.files.map((f) => ({
        key: `a-${f.item_id}`,
        title: titleFromPath(f.name || f.path),
        subtitle: f.reason ?? undefined,
        meta: 'Needs action',
        metaColor: colors.danger,
        icon: 'medkit-outline' as const,
      })),
    ];
  } else {
    loading = server.loading || live.loading;
    error = server.error ?? live.error;
    const [status, provStatus] = server.data ?? [null, []];
    const totals = overview.data?.totals;
    const lifetime = overview.data?.lifetime;
    lines = [
      ...(status
        ? [
            {
              key: 's-version',
              title: `InfiniDysk ${status.version}`,
              subtitle: `Running for ${ago(status.started_ms).replace(/ ago$/, '')}`,
              meta: status.mount.mounted ? 'Mounted' : 'Not mounted',
              metaColor: status.mount.mounted ? colors.success : colors.danger,
              icon: 'server-outline' as const,
            },
          ]
        : []),
      ...providers.map((p) => {
        const st = provStatus.find((s) => s.id === p.key);
        const ok = !st || st.state === 'connected';
        return {
          key: `pv-${p.key}`,
          title: p.name,
          subtitle: `${p.live} of ${p.max_connections} connections open  ·  ${formatBitrate(p.bps)}${st?.error ? `  ·  ${st.error}` : ''}`,
          meta: ok ? 'Connected' : st!.state.replace('_', ' '),
          metaColor: ok ? colors.success : colors.danger,
          icon: 'globe-outline' as const,
        };
      }),
      ...(totals
        ? [
            {
              key: 't-24h',
              title: 'Last 24 hours',
              subtitle: `${totals.reads} plays  ·  ${formatBytes(totals.served)} streamed  ·  ${totals.stalls} stutters`,
              icon: 'stats-chart-outline' as const,
            },
          ]
        : []),
      ...(lifetime
        ? [
            {
              key: 't-all',
              title: 'All time',
              subtitle: `${lifetime.reads} plays  ·  ${formatBytes(lifetime.served)} streamed  ·  peak ${formatBitrate(lifetime.peak_fetch_bps)}`,
              icon: 'stats-chart-outline' as const,
            },
          ]
        : []),
    ];
  }

  const connectionsLive = providers.reduce((n, p) => n + p.live, 0);
  const connectionsMax = providers.reduce((n, p) => n + p.max_connections, 0);

  return (
    <Shell active="infinidysk">
      <ScreenHeader
        title={names.infinidysk}
        tint={tint}
        subtitle={tab === 0 && live.data ? `${reads.length} streaming` : undefined}
        tabs={TABS}
        active={tab}
        onTab={setTab}
      />
      {loading ? (
        <Loading tint={tint} />
      ) : error && lines.length === 0 ? (
        <Message text={error} error />
      ) : (
        <ListFrame>
          <FlatList
            {...TV_LIST}
            data={lines}
            keyExtractor={(l) => l.key}
            contentContainerStyle={listStyles.list}
            ListHeaderComponent={
              tab === 0 && live.data ? (
                <StatTiles
                  tint={tint}
                  stats={[
                    { label: 'Streaming now', value: String(reads.length) },
                    { label: 'From Usenet', value: formatBitrate(live.data.fetch_bps) },
                    { label: 'Connections', value: connectionsMax ? `${connectionsLive}/${connectionsMax}` : '—' },
                  ]}
                />
              ) : null
            }
            ListEmptyComponent={<Message text={empty} />}
            renderItem={({ item: l }) => (
              <ListRow title={l.title} subtitle={l.subtitle} meta={l.meta} metaColor={l.metaColor} icon={l.icon} tint={l.metaColor ?? tint} progress={l.progress} />
            )}
          />
        </ListFrame>
      )}
    </Shell>
  );
}
