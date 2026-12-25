// Web-only "change your own password" dialog, reached from Settings -
// changes whichever account is currently logged in, admin or not. Three fields,
// so it's its own form rather than a PromptModal.
import { useState } from 'react';
import { apiFetch } from '../lib/backendApi';
import { alert } from '../lib/alert';
import { Sheet, SheetButton, SheetForm, SheetInput } from './Sheet';

export function ChangePasswordModal({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const reset = () => {
    setCurrentPassword('');
    setNewPassword('');
    setConfirmPassword('');
  };

  const close = () => {
    if (submitting) return;
    reset();
    onClose();
  };

  const submit = async () => {
    if (!currentPassword || newPassword.length < 8) {
      alert('Missing info', 'Enter your current password and a new password of at least 8 characters.');
      return;
    }
    if (newPassword !== confirmPassword) {
      alert("Passwords don't match", 'Re-enter the new password to confirm it.');
      return;
    }
    setSubmitting(true);
    try {
      await apiFetch('/api/auth/change-password', { method: 'POST', body: { currentPassword, newPassword } });
      reset();
      onClose();
      alert('Password changed', 'Your password has been updated.');
    } catch (e) {
      alert('Failed to change password', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Sheet visible={visible} onClose={close}>
      <SheetForm title="Change password">
        <SheetInput value={currentPassword} onChangeText={setCurrentPassword} placeholder="Current password" secureTextEntry autoCapitalize="none" autoComplete="off" autoFocus />
        <SheetInput value={newPassword} onChangeText={setNewPassword} placeholder="New password (min. 8 characters)" secureTextEntry autoCapitalize="none" autoComplete="off" />
        <SheetInput value={confirmPassword} onChangeText={setConfirmPassword} placeholder="Confirm new password" secureTextEntry autoCapitalize="none" autoComplete="off" onSubmitEditing={submit} />
        <SheetButton label="Save" busy={submitting} onPress={() => void submit()} />
      </SheetForm>
    </Sheet>
  );
}
