// Discover's Genres row, under Studios. TMDB numbers films' and shows' genres separately and doesn't have
// all of them for both: Horror is films only, Reality shows only. Those open on just that side.
import type { LogoRowItem } from '../components/LogoRow';

interface Genre {
  name: string;
  icon: NonNullable<LogoRowItem['icon']>;
  movie?: number;
  tv?: number;
}

const GENRES: Genre[] = [
  { name: 'Action', icon: 'flash', movie: 28, tv: 10759 },
  { name: 'Adventure', icon: 'compass', movie: 12, tv: 10759 },
  { name: 'Animation', icon: 'color-palette', movie: 16, tv: 16 },
  { name: 'Comedy', icon: 'happy', movie: 35, tv: 35 },
  { name: 'Crime', icon: 'finger-print', movie: 80, tv: 80 },
  { name: 'Documentary', icon: 'earth', movie: 99, tv: 99 },
  { name: 'Drama', icon: 'chatbubbles', movie: 18, tv: 18 },
  { name: 'Family', icon: 'people', movie: 10751, tv: 10751 },
  { name: 'Fantasy', icon: 'sparkles', movie: 14, tv: 10765 },
  { name: 'History', icon: 'hourglass', movie: 36 },
  { name: 'Horror', icon: 'skull', movie: 27 },
  { name: 'Kids', icon: 'balloon', tv: 10762 },
  { name: 'Music', icon: 'musical-notes', movie: 10402 },
  { name: 'Mystery', icon: 'search', movie: 9648, tv: 9648 },
  { name: 'Reality', icon: 'videocam', tv: 10764 },
  { name: 'Romance', icon: 'heart', movie: 10749 },
  { name: 'Sci-Fi', icon: 'planet', movie: 878, tv: 10765 },
  { name: 'Thriller', icon: 'eye', movie: 53 },
  { name: 'War', icon: 'shield', movie: 10752, tv: 10768 },
  { name: 'Western', icon: 'sunny', movie: 37, tv: 37 },
];

/** The row's tiles for one of Discover's tabs. */
export const genreTiles = (kind: 'all' | 'movie' | 'tv'): LogoRowItem[] => GENRES.map((g, id) => ({ id, name: g.name, icon: g.icon })).filter((g) => kind === 'all' || GENRES[g.id][kind]);

export function genreHref(id: number, kind: 'all' | 'movie' | 'tv'): string {
  const g = GENRES[id];
  const side = kind !== 'all' ? kind : !g.tv ? 'movie' : !g.movie ? 'tv' : 'all';
  return `/discover/category/popular?mediaType=${side}&genreName=${encodeURIComponent(g.name)}${g.movie ? `&movieGenre=${g.movie}` : ''}${g.tv ? `&tvGenre=${g.tv}` : ''}`;
}
