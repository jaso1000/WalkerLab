// A menu: a list of choices in a bottom sheet. Tapping outside or Cancel closes it without choosing.
import { Ionicons } from '@expo/vector-icons';
import { Sheet, SheetRow } from './Sheet';

export interface ActionSheetOption {
  label: string;
  /** A second, smaller line: what it means or what it's set to. */
  detail?: string;
  destructive?: boolean;
  /** The current choice. */
  selected?: boolean;
  onPress: () => void;
  icon?: keyof typeof Ionicons.glyphMap;
  tint?: string;
}

export function ActionSheet({ visible, title, options, onClose }: { visible: boolean; title: string; options: ActionSheetOption[]; onClose: () => void }) {
  return (
    <Sheet visible={visible} title={title} onClose={onClose}>
      {options.map((o) => (
        <SheetRow
          key={o.label}
          label={o.label}
          detail={o.detail}
          icon={o.icon}
          tint={o.tint}
          selected={o.selected}
          danger={o.destructive}
          onPress={() => {
            onClose();
            o.onPress();
          }}
        />
      ))}
    </Sheet>
  );
}
