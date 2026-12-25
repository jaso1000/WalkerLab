// Shows whatever `alert()` (src/lib/alert.ts) asks for, as a bottom sheet like every other pop-up.
// Mounted once near the app root (app/_layout.tsx); there should only ever be one.
import { useEffect, useState } from 'react';
import { AppAlertState, registerAlertListener } from '../lib/alert';
import { Sheet, SheetMessage, SheetRow } from './Sheet';

export function AlertHost() {
  const [state, setState] = useState<AppAlertState | null>(null);
  useEffect(() => {
    registerAlertListener(setState);
    return () => registerAlertListener(null);
  }, []);
  if (!state) return null;

  const close = () => setState(null);
  const cancel = state.buttons.find((b) => b.style === 'cancel');
  const choices = state.buttons.filter((b) => b !== cancel);
  const press = (onPress?: () => void) => () => {
    close();
    onPress?.();
  };
  return (
    <Sheet visible title={state.menu ? state.title : undefined} cancel={cancel?.text ?? null} onClose={press(cancel?.onPress)}>
      {state.menu ? null : <SheetMessage title={state.title} message={state.message} />}
      {choices.map((b) => (
        <SheetRow key={b.text} label={b.text} detail={b.detail} icon={b.icon} selected={b.selected} danger={b.style === 'destructive'} onPress={press(b.onPress)} />
      ))}
    </Sheet>
  );
}
