// "Stream or keep" when adding a movie or show. For setups that stream Usenet
// releases on demand (InfiniDysk, NzbDAV, AltMount) instead of downloading
// them: Radarr/Sonarr route a title to the streaming download client by a
// `stream` tag, and its stand-in file has to land in a separate Streaming
// root folder so the media server's streaming library (with its whole-file
// jobs - preview thumbnails, intro detection - switched off) picks it up.
//
// Both must be set together. A tag without the Streaming folder puts the
// stand-in file in the normal library, where those jobs would quietly pull
// the whole release; the folder without the tag just downloads a real copy
// into the wrong place. So the add screens offer one choice that sets both,
// and only when the server is set up for it: a tag named `stream` AND a root
// folder with a "Stream"/"Streaming" path segment. Anyone without that never
// sees the choice, and the normal ("keep") folder list never includes the
// Streaming folder - so a plain add can't land there by accident.
//
// All of it also needs the InfiniDysk section switched on (see
// setStreamingEnabled in streamingRules.ts).
import { useEffect, useState, useSyncExternalStore } from 'react';
import { radarrApi } from '../api/radarr';
import { sonarrApi } from '../api/sonarr';
import { ArrTag, ServiceConfig } from '../api/types';
import { alert } from './alert';
import { MediaKind } from './discoverCategories';
import { isStreamingEnabled, StorageMode, StreamSetup, streamSetupFrom, subscribeStreamingEnabled } from './streamingRules';

export * from './streamingRules';

// Re-renders the caller when the streaming switch flips. Call it in any
// component that shows Streaming badges, and put the result in the deps of
// anything that works badges out ahead of time.
export function useStreamingEnabled(): boolean {
  return useSyncExternalStore(subscribeStreamingEnabled, isStreamingEnabled, isStreamingEnabled);
}

function arrFor(kind: MediaKind) {
  return kind === 'movie' ? radarrApi : sonarrApi;
}

// One-shot lookup for flows without a form (quick add). Null when this
// Radarr/Sonarr isn't set up to stream, or the lookup fails.
export async function loadStreamSetup(kind: MediaKind, config: ServiceConfig): Promise<StreamSetup | null> {
  const api = arrFor(kind);
  try {
    const [tags, folders] = await Promise.all([api.getTags(config), api.getRootFolders(config)]);
    return streamSetupFrom(tags, folders);
  } catch {
    return null;
  }
}

// The tags list for one service, refetched when the server changes. Empty
// (never streaming) until it loads or if it fails - so the add form always
// works, it just won't offer Stream.
export function useArrTags(kind: MediaKind, config: ServiceConfig | undefined): ArrTag[] {
  useStreamingEnabled();
  const [tags, setTags] = useState<ArrTag[]>([]);
  const baseUrl = config?.baseUrl;
  const profileId = config?.profileId;
  useEffect(() => {
    if (!config) {
      setTags([]);
      return;
    }
    let cancelled = false;
    arrFor(kind)
      .getTags(config)
      .then((list) => !cancelled && setTags(list))
      .catch(() => !cancelled && setTags([]));
    return () => {
      cancelled = true;
    };
    // Keyed on what identifies the server, not the config object (a new object each render).
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [kind, baseUrl, profileId]);
  return tags;
}

// State for an add form's Keep/Stream choice. `setup` is null when the server
// can't stream; then `mode` is always 'keep'.
export function useStorageChoice(kind: MediaKind, config: ServiceConfig | undefined, folders: { path: string }[]) {
  const tags = useArrTags(kind, config);
  const [mode, setMode] = useState<StorageMode>('keep');
  const setup = streamSetupFrom(tags, folders);
  return { setup, mode: setup ? mode : ('keep' as StorageMode), setMode };
}


// For one-step adds (quick add): asks Keep or Stream when this server can
// stream, else resolves 'keep' straight away. null = the user cancelled.
export async function askStorageMode(kind: MediaKind, config: ServiceConfig | undefined): Promise<StorageMode | null> {
  const setup = config ? await loadStreamSetup(kind, config) : null;
  if (!setup) return 'keep';
  return new Promise((resolve) =>
    alert('Add to library', 'Keep a downloaded copy, or stream it from Usenet?', [
      { text: 'Keep', onPress: () => resolve('keep') },
      { text: 'Stream', onPress: () => resolve('stream') },
      { text: 'Cancel', style: 'cancel', onPress: () => resolve(null) },
    ])
  );
}
