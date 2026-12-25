// App-wide themed alert system. React Native's built-in `Alert.alert()` uses
// the OS's native alert UI, which doesn't match this app's dark theme, so
// this module + `AlertHost.tsx` implement a custom in-app alert that any
// screen can trigger without needing its own local modal state.

import type { Ionicons } from '@expo/vector-icons';

export interface AppAlertButton {
  text: string;
  /** A second, smaller line: what it means or what it's set to. */
  detail?: string;
  icon?: keyof typeof Ionicons.glyphMap;
  /** The current choice. */
  selected?: boolean;
  style?: 'default' | 'cancel' | 'destructive';
  onPress?: () => void;
}

export interface AppAlertState {
  title: string;
  message?: string;
  buttons: AppAlertButton[];
  /** A list of things to do rather than a question: shown with a small heading. */
  menu?: boolean;
}

type Listener = (state: AppAlertState | null) => void;

// Single global listener slot - `AlertHost` (mounted once near the app root)
// registers itself here so any call to `alert()` from anywhere in the app
// can reach it, without prop-drilling or context.
let listener: Listener | null = null;

// Called by `AlertHost` on mount/unmount to become the one active renderer
// for alert state. Passing `null` clears it (host unmounted).
export function registerAlertListener(fn: Listener | null) {
  listener = fn;
}

// Show a themed alert. Defaults to a single "OK" button when none are given,
// matching `Alert.alert()`'s own default behavior.
export function alert(title: string, message?: string, buttons?: AppAlertButton[]) {
  const finalButtons = buttons && buttons.length > 0 ? buttons : [{ text: 'OK' }];
  listener?.({ title, message, buttons: finalButtons });
}

// The same, for a menu of choices. Cancel is added.
export function menu(title: string, buttons: AppAlertButton[]) {
  listener?.({ title, menu: true, buttons: [...buttons, { text: 'Cancel', style: 'cancel' }] });
}
