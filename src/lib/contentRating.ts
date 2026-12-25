// The content rating to show after a title's year (M, PG-13, TV-MA...): your region's, else the US one.
import type { TmdbMovieDetail, TmdbTvDetail } from '../api/tmdb';

/** A rating worth showing, or undefined. */
export function rated(s?: string | null): string | undefined {
  const x = s?.trim();
  return x && x !== 'N/A' && !/^(NR|UR|not rated|unrated)$/i.test(x) ? x : undefined;
}

export function contentRating(detail: TmdbMovieDetail | TmdbTvDetail, region: string): string | undefined {
  const movies = (detail as TmdbMovieDetail).release_dates?.results ?? [];
  const shows = (detail as TmdbTvDetail).content_ratings?.results ?? [];
  for (const c of [region, 'US']) {
    // A movie has one per release there, and some are left blank.
    const all = [...movies.filter((x) => x.iso_3166_1 === c).flatMap((x) => x.release_dates.map((d) => d.certification)), ...shows.filter((x) => x.iso_3166_1 === c).map((x) => x.rating)];
    const found = all.map(rated).find(Boolean);
    if (found) return found;
  }
  return undefined;
}
