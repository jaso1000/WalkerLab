// Sort picker for the list screens: tapping a field sorts by it, tapping the one in use flips its
// direction (see callers' `onSelect` - this only reports which key was tapped).
import { StyleSheet, Text, View } from 'react-native';
import { colors } from '../theme/colors';
import { Sheet, SheetRow } from './Sheet';
import { ThemedSwitch } from './ThemedSwitch';

export interface SortField {
  key: string;
  label: string;
}

export function SortMenu({
  visible,
  fields,
  activeKey,
  activeAsc,
  defaultKey = null,
  groupHeaders,
  onSelect,
  onSetDefault,
  onToggleGroupHeaders,
  onClose,
}: {
  visible: boolean;
  fields: SortField[];
  activeKey: string;
  activeAsc: boolean;
  defaultKey?: string | null;
  // "Set as default" and "Group headers" are optional, so a simpler screen (Containers) can leave them out.
  groupHeaders?: boolean;
  onSelect: (key: string) => void;
  onSetDefault?: () => void;
  onToggleGroupHeaders?: (value: boolean) => void;
  onClose: () => void;
}) {
  const pick = (run: () => void) => () => {
    onClose();
    run();
  };
  return (
    <Sheet visible={visible} title="Sort By" onClose={onClose}>
      {fields.map((f) => {
        const on = f.key === activeKey;
        const detail = [on ? (activeAsc ? 'Ascending, choose again to flip' : 'Descending, choose again to flip') : '', f.key === defaultKey ? 'Default for this tab' : ''].filter(Boolean).join(' · ');
        return <SheetRow key={f.key} label={f.label} detail={detail || undefined} selected={on} onPress={pick(() => onSelect(f.key))} />;
      })}
      {onSetDefault ? <SheetRow label="Set as default for this tab" icon="bookmark-outline" onPress={pick(onSetDefault)} /> : null}
      {onToggleGroupHeaders ? (
        <View style={styles.toggle}>
          <Text style={styles.label}>Group headers</Text>
          <ThemedSwitch
            value={!!groupHeaders}
            onValueChange={onToggleGroupHeaders}
            trackColor={{ false: colors.surfaceAlt, true: `${colors.brand}55` }}
            activeColor={colors.brand}
            inactiveColor={colors.textMuted}
          />
        </View>
      ) : null}
    </Sheet>
  );
}

const styles = StyleSheet.create({
  toggle: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 14, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  label: { color: colors.textPrimary, fontSize: 16, fontWeight: '600' },
});
