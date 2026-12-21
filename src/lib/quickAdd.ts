// Discover's one-step "add to library": the movie goes to Radarr or the show to Sonarr with the
// last-used quality profile (else the first) and the first normal root folder, no picker. Shared by
// the phone's Discover search results (app/discover.tsx) and the Android TV app's Discover detail
// page, so an add from either behaves the same. Throws with a user-facing message on failure.
//
// `mode` 'stream' sends it to the Streaming root folder with the `stream` tag instead (see
// src/lib/streaming.ts), at the highest quality profile - streaming costs no disk space. Callers only
// offer it when loadStreamSetup() found a setup. A 'keep' add never uses the Streaming folder, even
// if it's first in the list, and only keep adds update the remembered quality profile.
import { radarrApi } from '../api/radarr';
import { sonarrApi } from '../api/sonarr';
import { tmdbApi } from '../api/tmdb';
import { ArrTag, ServiceConfig } from '../api/types';
import { deletedLibrary } from './deletedLibrary';
import { MediaKind } from './discoverCategories';
import { getLastQualityProfileId, setLastQualityProfileId } from './preferences';
import { addTarget, highestQualityProfileId, keepFolders, StorageMode, streamSetupFrom } from './streaming';

export async function quickAddToLibrary(
  configs: { tmdb?: ServiceConfig; radarr?: ServiceConfig; sonarr?: ServiceConfig },
  tmdbId: number,
  mediaType: MediaKind,
  mode: StorageMode = 'keep'
): Promise<void> {
  if (mediaType === 'movie') {
    if (!configs.radarr) throw new Error('Radarr isn’t connected.');
    const [profiles, folders, matches, tags] = await Promise.all([
      radarrApi.getQualityProfiles(configs.radarr),
      radarrApi.getRootFolders(configs.radarr),
      radarrApi.searchMovies(configs.radarr, `tmdb:${tmdbId}`),
      mode === 'stream' ? radarrApi.getTags(configs.radarr) : Promise.resolve([]),
    ]);
    const match = matches[0];
    const target = resolveTarget(mode, tags, folders);
    if (!match || !profiles[0] || !target.rootFolderPath) throw new Error('Could not resolve defaults for this movie.');
    const remembered = await getLastQualityProfileId('radarr');
    const qualityProfileId =
      (mode === 'stream' ? highestQualityProfileId(profiles) : undefined) ?? profiles.find((p) => p.id === remembered)?.id ?? profiles[0].id;
    await radarrApi.addMovie(configs.radarr, {
      title: match.title,
      tmdbId: match.tmdbId,
      qualityProfileId,
      rootFolderPath: target.rootFolderPath,
      tags: target.tags,
    });
    await deletedLibrary.unmarkMovieDeleted(tmdbId);
    if (mode === 'keep') await setLastQualityProfileId('radarr', qualityProfileId);
  } else {
    if (!configs.sonarr || !configs.tmdb) throw new Error('Sonarr isn’t connected.');
    const ids = await tmdbApi.tvExternalIds(configs.tmdb, tmdbId);
    if (!ids.tvdb_id) throw new Error("This show couldn't be matched to TheTVDB.");
    const [profiles, folders, matches, tags] = await Promise.all([
      sonarrApi.getQualityProfiles(configs.sonarr),
      sonarrApi.getRootFolders(configs.sonarr),
      sonarrApi.searchSeries(configs.sonarr, `tvdb:${ids.tvdb_id}`),
      mode === 'stream' ? sonarrApi.getTags(configs.sonarr) : Promise.resolve([]),
    ]);
    const match = matches[0];
    const target = resolveTarget(mode, tags, folders);
    if (!match || !profiles[0] || !target.rootFolderPath) throw new Error('Could not resolve defaults for this show.');
    const remembered = await getLastQualityProfileId('sonarr');
    const qualityProfileId =
      (mode === 'stream' ? highestQualityProfileId(profiles) : undefined) ?? profiles.find((p) => p.id === remembered)?.id ?? profiles[0].id;
    await sonarrApi.addSeries(configs.sonarr, {
      title: match.title,
      tvdbId: ids.tvdb_id,
      qualityProfileId,
      rootFolderPath: target.rootFolderPath,
      tags: target.tags,
    });
    await deletedLibrary.unmarkSeriesDeleted(ids.tvdb_id);
    await deletedLibrary.unmarkSeriesDeletedByTmdbId(tmdbId);
    if (mode === 'keep') await setLastQualityProfileId('sonarr', qualityProfileId);
  }
}

// The folder + tags for this add. A stream add with no stream setup is refused rather than quietly
// downloading a copy instead.
function resolveTarget(mode: StorageMode, tags: ArrTag[], folders: { path: string }[]): { rootFolderPath: string | null; tags: number[] } {
  if (mode === 'stream') {
    const setup = streamSetupFrom(tags, folders);
    if (!setup) throw new Error('Streaming isn’t set up here: it needs a `stream` tag and a Streaming root folder.');
    return addTarget('stream', setup, null);
  }
  return addTarget('keep', null, keepFolders(folders)[0]?.path ?? null);
}
