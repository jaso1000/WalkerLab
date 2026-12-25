// The buttons on a title's page, one tidy row of them. On a phone the icon goes above a short label so
// they all fit; anything used less often goes under More, not in the row.
import { Ionicons } from '@expo/vector-icons';
import { ActivityIndicator, StyleSheet, Text, TouchableOpacity, useWindowDimensions, View } from 'react-native';
import { colors } from '../theme/colors';

export function PageButton({ label, full = label, icon, tint, busy, onPress }: { label: string; /** What it's called where there's room, and what's read aloud. */ full?: string; icon: keyof typeof Ionicons.glyphMap; tint?: string; busy?: boolean; onPress: () => void }) {
  const { width } = useWindowDimensions();
  const roomy = width >= 680;
  return (
    <TouchableOpacity style={[styles.button, width < 1000 && styles.stacked]} accessibilityRole="button" accessibilityLabel={full} disabled={busy} onPress={onPress}>
      {busy ? <ActivityIndicator size={18} color={colors.textPrimary} /> : <Ionicons name={icon} size={18} color={tint ?? colors.textPrimary} />}
      <Text style={[styles.text, !roomy && styles.small]} numberOfLines={1}>
        {roomy ? full : label}
      </Text>
    </TouchableOpacity>
  );
}

export const PageButtons = ({ children }: { children: React.ReactNode }) => <View style={styles.row}>{children}</View>;

const styles = StyleSheet.create({
  row: { flexDirection: 'row', gap: 8, paddingHorizontal: 16, marginTop: 14, width: '100%', maxWidth: 900 },
  button: { flex: 1, minWidth: 0, flexDirection: 'row', gap: 6, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.surface, borderRadius: 10, paddingVertical: 11, paddingHorizontal: 6 },
  stacked: { flexDirection: 'column', gap: 5, paddingVertical: 9, paddingHorizontal: 2 },
  text: { color: colors.textPrimary, fontWeight: '600', fontSize: 13 },
  small: { fontSize: 11 },
});
