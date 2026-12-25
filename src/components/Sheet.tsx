// Every pop-up in the app: a sheet from the bottom of the screen with rows. Menus, questions, prompts
// and sort pickers all sit in one of these. Tapping outside or Escape closes it.
import { Ionicons } from '@expo/vector-icons';
import React, { useEffect, useState } from 'react';
import { ActivityIndicator, Modal, Platform, Pressable, ScrollView, StyleSheet, Text, TextInput, TextInputProps, useWindowDimensions, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { ignoreLeftoverClick } from '../lib/webHold';
import { colors } from '../theme/colors';

// Phone browsers lay the keyboard over the page, so the sheet has to move up by its height itself.
function useKeyboardHeight(on: boolean) {
  const [height, setHeight] = useState(0);
  useEffect(() => {
    const vv = Platform.OS === 'web' && typeof window !== 'undefined' ? window.visualViewport : null;
    if (!on || !vv) return;
    const read = () => setHeight(Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop)));
    read();
    vv.addEventListener('resize', read);
    vv.addEventListener('scroll', read);
    return () => {
      vv.removeEventListener('resize', read);
      vv.removeEventListener('scroll', read);
      setHeight(0);
    };
  }, [on]);
  return height;
}

export function Sheet({
  visible,
  title,
  onClose,
  cancel = 'Cancel',
  children,
}: {
  visible: boolean;
  /** The small grey heading over a menu. */
  title?: string;
  onClose: () => void;
  /** The last row's label; null leaves it out. */
  cancel?: string | null;
  children: React.ReactNode;
}) {
  const insets = useSafeAreaInsets();
  const { height } = useWindowDimensions();
  const keyboard = useKeyboardHeight(visible);
  useEffect(() => (visible ? ignoreLeftoverClick() : undefined), [visible]);
  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={onClose}>
      <Pressable style={[styles.backdrop, { paddingBottom: keyboard }]} onPress={onClose} accessible={false}>
        <Pressable
          style={[styles.sheet, { maxHeight: (height - keyboard) * (keyboard ? 0.96 : 0.8), paddingBottom: 8 + (keyboard ? 0 : insets.bottom) }]}
          onPress={(e) => e.stopPropagation()}
          accessible={false}
        >
          {title ? <Text style={styles.title}>{title}</Text> : null}
          <ScrollView style={styles.body} keyboardShouldPersistTaps="handled">
            {children}
          </ScrollView>
          {cancel ? <SheetRow label={cancel} onPress={onClose} /> : null}
        </Pressable>
      </Pressable>
    </Modal>
  );
}

export function SheetRow({
  label,
  detail,
  icon,
  tint = colors.textSecondary,
  selected,
  danger,
  onPress,
}: {
  label: string;
  detail?: string;
  icon?: keyof typeof Ionicons.glyphMap;
  tint?: string;
  selected?: boolean;
  danger?: boolean;
  onPress: () => void;
}) {
  return (
    <Pressable
      style={(st) => [styles.row, ((st as { hovered?: boolean }).hovered || st.pressed) && styles.rowOn]}
      onPress={onPress}
      accessibilityRole="button"
    >
      {icon ? <Ionicons name={icon} size={18} color={danger ? colors.danger : tint} /> : null}
      <View style={styles.rowText}>
        <Text style={[styles.label, selected && { color: colors.brand }, danger && { color: colors.danger }]}>{label}</Text>
        {detail ? <Text style={styles.detail}>{detail}</Text> : null}
      </View>
      {selected ? <Ionicons name="checkmark" size={18} color={colors.brand} /> : null}
    </Pressable>
  );
}

/** A question's heading and explanation. */
export function SheetMessage({ title, message }: { title: string; message?: string }) {
  return (
    <View style={styles.message}>
      <Text style={styles.heading}>{title}</Text>
      {message ? <Text style={styles.messageText}>{message}</Text> : null}
    </View>
  );
}

/** The padded part of a sheet that asks for something to be typed. */
export function SheetForm({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <View style={styles.form}>
      <Text style={styles.heading}>{title}</Text>
      {children}
    </View>
  );
}

export function SheetInput({ style, ...props }: TextInputProps) {
  return <TextInput style={[styles.input, style]} placeholderTextColor={colors.textMuted} {...props} />;
}

export function SheetButton({ label, busy, onPress }: { label: string; busy?: boolean; onPress: () => void }) {
  return (
    <Pressable style={(st) => [styles.button, st.pressed && { opacity: 0.8 }]} onPress={onPress} disabled={busy} accessibilityRole="button">
      {busy ? <ActivityIndicator color="#fff" /> : <Text style={styles.buttonText}>{label}</Text>}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.5)', justifyContent: 'flex-end', alignItems: 'center' },
  sheet: { width: '100%', maxWidth: 640, backgroundColor: colors.surface, borderTopLeftRadius: 16, borderTopRightRadius: 16, paddingHorizontal: 8, paddingTop: 8, cursor: 'auto' as never },
  title: { color: colors.textSecondary, fontSize: 13, fontWeight: '700', padding: 14, letterSpacing: 0.5 },
  body: { flexGrow: 0, flexShrink: 1 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 14, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  rowOn: { backgroundColor: colors.surfaceAlt },
  // flexShrink/minWidth let a long name wrap instead of running off the side
  rowText: { flex: 1, minWidth: 0 },
  label: { color: colors.textPrimary, fontSize: 16, fontWeight: '600' },
  detail: { color: colors.textSecondary, fontSize: 12, lineHeight: 16, marginTop: 2 },
  message: { paddingHorizontal: 14, paddingTop: 12, paddingBottom: 14, gap: 12 },
  heading: { color: colors.textPrimary, fontSize: 18, fontWeight: '800' },
  messageText: { color: colors.textSecondary, fontSize: 14, lineHeight: 20 },
  form: { padding: 14, gap: 12 },
  // 16px keeps iOS Safari from zooming in on the field
  input: { borderRadius: 10, paddingHorizontal: 14, paddingVertical: 12, backgroundColor: colors.surfaceAlt, color: colors.textPrimary, fontSize: 16 },
  button: { alignItems: 'center', justifyContent: 'center', minHeight: 48, borderRadius: 10, backgroundColor: colors.brand },
  buttonText: { color: '#fff', fontSize: 16, fontWeight: '800' },
});
