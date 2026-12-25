// The alphabet down the right of TV Shows, Movies and Music: tap a letter, or slide along, to jump there.
import { RefObject, useMemo, useRef, useState } from 'react';
import { SectionList, StyleSheet, Text, View, ViewStyle } from 'react-native';
import { colors } from '../theme/colors';

export const LETTERS = ['#', ...'ABCDEFGHIJKLMNOPQRSTUVWXYZ'];
export const STRIP_WIDTH = 26;

/** The letter a title is filed under; # for numbers and symbols. */
export const titleLetter = (t: string) => {
  const c = t.trim().normalize('NFD').charAt(0).toUpperCase();
  return c >= 'A' && c <= 'Z' ? c : '#';
};

/** Too short a list doesn't need it. */
export const STRIP_FROM = 30;

/** The strip for a list of rows (several titles in each) under section headers. */
export function ListLetters<T>({ list, sections, nameOf, bottom }: { list: RefObject<SectionList<T[], any> | null>; sections: { data: T[][] }[]; nameOf: (item: T) => string; bottom: number }) {
  const places = useMemo(() => {
    const m = new Map<string, { sectionIndex: number; itemIndex: number }>();
    sections.forEach((s, sectionIndex) =>
      s.data.forEach((row, itemIndex) =>
        row.forEach((item) => {
          const l = titleLetter(nameOf(item));
          if (!m.has(l)) m.set(l, { sectionIndex, itemIndex });
        })
      )
    );
    return m;
  }, [sections, nameOf]);
  const letters = useMemo(() => new Set(places.keys()), [places]);
  const jump = (letter: string) => {
    // A letter nothing starts with goes to the next one that has something.
    const l = LETTERS.slice(LETTERS.indexOf(letter)).find((x) => places.has(x)) ?? [...LETTERS].reverse().find((x) => places.has(x));
    const at = l ? places.get(l) : undefined;
    if (at) list.current?.scrollToLocation({ ...at, itemIndex: at.itemIndex + (at.itemIndex ? 1 : 0), animated: false });
  };
  return <LetterStrip letters={letters} bottom={bottom} onLetter={jump} />;
}

/**
 * For the list's `onScrollToIndexFailed`: rows that haven't been drawn yet have no known place, so go
 * near where it should be, let them draw, and try again.
 */
export function scrollNear(list: RefObject<SectionList<any, any> | null>) {
  let tries = 0;
  return (info: { index: number; averageItemLength: number }) => {
    const inner = (list.current as unknown as { _wrapperListRef?: { getListRef: () => { scrollToOffset: (o: object) => void; scrollToIndex: (o: object) => void } | null } } | null)?._wrapperListRef?.getListRef();
    if (!inner) return;
    inner.scrollToOffset({ offset: info.index * info.averageItemLength, animated: false });
    if (++tries > 12) return void (tries = 0);
    setTimeout(() => inner.scrollToIndex({ index: info.index, animated: false }), 60);
  };
}

export function LetterStrip({ letters, here, bottom, onLetter }: { letters: Set<string>; here?: string; bottom: number; onLetter: (letter: string) => void }) {
  const view = useRef<View>(null);
  const box = useRef({ top: 0, height: 1 });
  const [held, setHeld] = useState<string | null>(null);
  const last = useRef<string | null>(null);
  const measure = () => view.current?.measureInWindow((_x, y, _w, h) => (box.current = { top: y, height: h || 1 }));
  const go = (pageY: number) => {
    const i = Math.floor(((pageY - box.current.top) / box.current.height) * LETTERS.length);
    const l = LETTERS[Math.max(0, Math.min(LETTERS.length - 1, i))];
    if (l === last.current) return;
    last.current = l;
    setHeld(l);
    onLetter(l);
  };
  const end = () => {
    last.current = null;
    setHeld(null);
  };
  return (
    <>
      <View
        ref={view}
        testID="letters"
        onLayout={measure}
        style={[styles.strip, { bottom }, { touchAction: 'none', userSelect: 'none', cursor: 'pointer' } as unknown as ViewStyle]}
        onStartShouldSetResponder={() => true}
        onMoveShouldSetResponder={() => true}
        onResponderTerminationRequest={() => false}
        onResponderGrant={(e) => go(e.nativeEvent.pageY)}
        onResponderMove={(e) => go(e.nativeEvent.pageY)}
        onResponderRelease={end}
        onResponderTerminate={end}
      >
        {LETTERS.map((l) => {
          const on = l === (held ?? here);
          return (
            <View key={l} style={styles.cell} pointerEvents="none">
              <Text style={[styles.letter, !letters.has(l) && styles.none, on && styles.on]}>{l}</Text>
            </View>
          );
        })}
      </View>
      {/* Big enough to read past your thumb. */}
      {held ? (
        <View style={styles.bubbleWrap} pointerEvents="none">
          <View style={styles.bubble}>
            <Text style={styles.bubbleText}>{held}</Text>
          </View>
        </View>
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  strip: { position: 'absolute', top: 0, right: 0, width: STRIP_WIDTH },
  cell: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  letter: { color: colors.textSecondary, fontSize: 10, lineHeight: 11, fontWeight: '600' },
  none: { color: colors.textMuted, opacity: 0.45 },
  on: { color: colors.brand, opacity: 1, fontWeight: '800' },
  bubbleWrap: { position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, alignItems: 'center', justifyContent: 'center' },
  bubble: { width: 72, height: 72, borderRadius: 16, backgroundColor: colors.surfaceAlt, alignItems: 'center', justifyContent: 'center' },
  bubbleText: { color: '#fff', fontSize: 34, fontWeight: '800' },
});
