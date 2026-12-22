// The pure rules behind src/lib/streaming.ts's Keep/Stream choice - no React,
// no API calls - so they can be tested on their own. See streaming.ts's header
// for what the `stream` tag and Streaming root folder are for.
import { ArrQuality, ArrQualityProfileItem, ArrTag } from '../api/types';

export type StorageMode = 'keep' | 'stream';

export const STREAM_TAG_LABEL = 'stream';

// The whole Keep/Stream feature is opt-in: it only works while the InfiniDysk
// section is switched on (ServiceEnabledProvider keeps this in step with that
// toggle). Off, every rule below acts as if streaming didn't exist - so a
// library that happens to sit in a folder called "Streaming", or a `stream`
// tag used for something else, can't trigger it. Starts off, matching the
// section's default.
let streamingEnabled = false;
const streamingListeners = new Set<() => void>();

export function setStreamingEnabled(on: boolean): void {
  if (on === streamingEnabled) return;
  streamingEnabled = on;
  streamingListeners.forEach((l) => l());
}

export function isStreamingEnabled(): boolean {
  return streamingEnabled;
}

export function subscribeStreamingEnabled(listener: () => void): () => void {
  streamingListeners.add(listener);
  return () => {
    streamingListeners.delete(listener);
  };
}

export interface StreamSetup {
  tagId: number;
  folder: string;
}

// A "Stream" or "Streaming" path segment, e.g. /media_data/Streaming/Movies.
export function isStreamingFolder(path: string): boolean {
  return streamingEnabled && /(^|[\\/])stream(ing)?([\\/]|$)/i.test(path);
}

export function keepFolders<T extends { path: string }>(folders: T[]): T[] {
  return folders.filter((f) => !isStreamingFolder(f.path));
}

export function streamTagId(tags: ArrTag[]): number | undefined {
  return tags.find((t) => t.label.toLowerCase() === STREAM_TAG_LABEL)?.id;
}

export function streamSetupFrom(tags: ArrTag[], folders: { path: string }[]): StreamSetup | null {
  const tagId = streamTagId(tags);
  const folder = folders.find((f) => isStreamingFolder(f.path))?.path;
  return tagId !== undefined && folder ? { tagId, folder } : null;
}

// True when an item in the library is tagged to stream.
export function isStreamedItem(itemTags: number[] | undefined, tags: ArrTag[]): boolean {
  if (!streamingEnabled) return false;
  const id = streamTagId(tags);
  return id !== undefined && !!itemTags?.includes(id);
}

// What an add should send for the chosen mode: the folder (the chosen keep
// folder, or the Streaming one) and the tags.
export function addTarget(mode: StorageMode, setup: StreamSetup | null, keepFolder: string | null): { rootFolderPath: string | null; tags: number[] } {
  if (mode === 'stream' && setup) return { rootFolderPath: setup.folder, tags: [setup.tagId] };
  return { rootFolderPath: keepFolder, tags: [] };
}

export const STORAGE_LABELS: Record<StorageMode, string> = {
  keep: 'Keep (download a copy)',
  stream: 'Stream (play from Usenet)',
};

// --- Default quality for streamed adds ---------------------------------------
// Streaming has no disk cost, so a stream add defaults to the best quality
// profile (the user can still change it before adding). "Best" = the profile
// whose best allowed quality ranks highest, ties broken by its cutoff (the
// quality it settles on) - so a catch-all "Any" profile that merely *allows*
// remux doesn't beat one that targets it - and then by how many qualities it
// allows, so a profile that falls back to 1080p/720p when there's no 4K
// release beats an otherwise identical 4K-only one (a 4K-only stream add
// would never grab anything for a title with no 4K release). Full-disc BR-DISK and Raw-HD never
// count: they don't play as normal files.

const SOURCE_RANK: Record<string, number> = {
  blurayraw: 6, // Sonarr's name for remux
  bluray: 5,
  web: 4,
  webrip: 3,
  television: 2,
  televisionraw: 2,
  tv: 2,
  dvd: 1,
};

function qualityScore(q: ArrQuality | undefined): number {
  if (!q) return -1;
  const modifier = (q.modifier ?? '').toLowerCase();
  if (modifier === 'brdisk' || modifier === 'rawhd') return -1;
  const source = (q.source ?? '').toLowerCase();
  const rank = modifier === 'remux' ? 6 : SOURCE_RANK[source] ?? 0;
  return (q.resolution ?? 0) * 10 + rank;
}

function qualitiesOf(item: ArrQualityProfileItem): ArrQuality[] {
  return item.quality ? [item.quality] : (item.items ?? []).flatMap(qualitiesOf);
}

function profileScore(profile: { cutoff?: number; items?: ArrQualityProfileItem[] }): [number, number, number] {
  const items = profile.items ?? [];
  const allowed = items.filter((i) => i.allowed).flatMap(qualitiesOf).filter((q) => qualityScore(q) >= 0);
  const best = Math.max(-1, ...allowed.map(qualityScore));
  const cutoffItem = items.find((i) => (i.quality ? i.quality.id === profile.cutoff : i.id === profile.cutoff));
  const cutoff = cutoffItem ? Math.max(-1, ...qualitiesOf(cutoffItem).map(qualityScore)) : -1;
  return [best, cutoff, allowed.length];
}

export function highestQualityProfileId(profiles: { id: number; cutoff?: number; items?: ArrQualityProfileItem[] }[]): number | undefined {
  let bestId: number | undefined;
  let bestScore: [number, number, number] = [-2, -2, -1];
  for (const p of profiles) {
    const score = profileScore(p);
    const better =
      score[0] > bestScore[0] ||
      (score[0] === bestScore[0] && (score[1] > bestScore[1] || (score[1] === bestScore[1] && score[2] > bestScore[2])));
    if (better) {
      bestId = p.id;
      bestScore = score;
    }
  }
  return bestId;
}

// Is this library title streamed? Every list and page decides it the same way:
// its files live in a Streaming root folder (what WalkerLab's Stream add sets,
// and the only thing most lists have to hand), or - where the tags list is
// loaded - it carries the `stream` tag.
export function isStreamedTitle(item: { path?: string; rootFolderPath?: string; tags?: number[] } | undefined | null, tags?: ArrTag[]): boolean {
  if (!item) return false;
  if (item.path && isStreamingFolder(item.path)) return true;
  if (item.rootFolderPath && isStreamingFolder(item.rootFolderPath)) return true;
  return !!tags && isStreamedItem(item.tags, tags);
}
