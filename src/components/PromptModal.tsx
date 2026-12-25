// Asks for one line of text (or a block of it): renaming a profile, a backup passphrase and so on.
import { useEffect, useState } from 'react';
import { Sheet, SheetButton, SheetForm, SheetInput } from './Sheet';

export function PromptModal({
  visible,
  title,
  placeholder,
  initialValue = '',
  confirmLabel = 'Save',
  secureTextEntry = false,
  multiline = false,
  onCancel,
  onConfirm,
}: {
  visible: boolean;
  title: string;
  placeholder?: string;
  initialValue?: string;
  confirmLabel?: string;
  secureTextEntry?: boolean;
  multiline?: boolean;
  onCancel: () => void;
  onConfirm: (value: string) => void;
}) {
  const [value, setValue] = useState(initialValue);
  // It stays mounted between uses, so start from the right text each time it opens.
  useEffect(() => {
    if (visible) setValue(initialValue);
  }, [visible, initialValue]);
  return (
    <Sheet visible={visible} onClose={onCancel}>
      <SheetForm title={title}>
        <SheetInput
          style={multiline && { minHeight: 100, textAlignVertical: 'top' }}
          value={value}
          onChangeText={setValue}
          placeholder={placeholder}
          secureTextEntry={secureTextEntry}
          autoCapitalize={secureTextEntry ? 'none' : 'words'}
          multiline={multiline}
          autoFocus
          onSubmitEditing={multiline ? undefined : () => onConfirm(value)}
        />
        <SheetButton label={confirmLabel} onPress={() => onConfirm(value)} />
      </SheetForm>
    </Sheet>
  );
}
