import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator } from 'react-native';
import { ActionButton, ButtonRow, CardBlock, Field, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useAuth } from '../../src/context/AuthContext';
import { alert, menu } from '../../src/lib/alert';
import { AppUser, createUser, deleteUser, listUsers } from '../../src/lib/users';
import { colors } from '../../src/theme/colors';

// Admin-only "Manage Users" screen (web only) - each account gets its own
// independent set of Server Profiles, same as if it were a separate
// install. Only reachable from Settings' ACCOUNT section, which is itself
// only shown to the admin - the role check below is defense-in-depth
// against someone directly navigating to /settings/users, not the primary
// gate (the server enforces this too, on every request, via requireAdmin).
export default function ManageUsersScreen() {
  const { role } = useAuth();

  const [users, setUsers] = useState<AppUser[]>([]);
  const [loading, setLoading] = useState(true);

  const [addOpen, setAddOpen] = useState(false);
  const [newUsername, setNewUsername] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newPasswordConfirm, setNewPasswordConfirm] = useState('');
  const [creating, setCreating] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setUsers(await listUsers());
    } catch (e) {
      alert('Failed to load users', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setLoading(false);
    }
  }, []);

  useFocusEffect(
    useCallback(() => {
      load();
    }, [load])
  );

  const submitNewUser = async () => {
    if (!newUsername.trim() || newPassword.length < 8) {
      alert('Missing info', 'Enter a username and a password of at least 8 characters.');
      return;
    }
    if (newPassword !== newPasswordConfirm) {
      alert("Passwords don't match", 'Re-enter the password to confirm it.');
      return;
    }
    setCreating(true);
    try {
      await createUser(newUsername.trim(), newPassword);
      setNewUsername('');
      setNewPassword('');
      setNewPasswordConfirm('');
      setAddOpen(false);
      await load();
    } catch (e) {
      alert('Failed to create user', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setCreating(false);
    }
  };

  const confirmDelete = (user: AppUser) => {
    alert('Delete User', `Remove "${user.username}" and everything under their profiles? This can't be undone.`, [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Delete',
        style: 'destructive',
        onPress: async () => {
          try {
            await deleteUser(user.id);
            await load();
          } catch (e) {
            alert('Failed to delete user', e instanceof Error ? e.message : 'Unknown error');
          }
        },
      },
    ]);
  };

  if (role !== 'admin') {
    return (
      <SettingsPage title="Manage Users">
        <Hint>Only the admin account can manage users.</Hint>
      </SettingsPage>
    );
  }

  const closeForm = () => {
    setAddOpen(false);
    setNewUsername('');
    setNewPassword('');
    setNewPasswordConfirm('');
  };

  return (
    <SettingsPage title="Manage Users">
      <Hint>Each user signs in with their own password and has their own profiles. Nothing is shared between accounts.</Hint>
      {loading ? (
        <ActivityIndicator color={colors.brand} />
      ) : (
        <CardBlock>
          {users.map((u) =>
            u.role === 'admin' ? (
              <ListRow key={u.id} label={u.username} detail="Admin" icon="shield-checkmark-outline" tint={colors.brand} chevron={false} onPress={() => undefined} />
            ) : (
              <ListRow key={u.id} label={u.username} icon="person-outline" onPress={() => menu(u.username, [{ text: 'Delete user', icon: 'trash-outline', style: 'destructive', onPress: () => confirmDelete(u) }])} />
            )
          )}
        </CardBlock>
      )}
      {addOpen ? (
        <>
          <GroupLabel>NEW USER</GroupLabel>
          <Field label="Username" value={newUsername} onChangeText={setNewUsername} />
          <Field label="Password (at least 8 characters)" value={newPassword} onChangeText={setNewPassword} secureTextEntry autoComplete="new-password" />
          <Field label="Password again" value={newPasswordConfirm} onChangeText={setNewPasswordConfirm} secureTextEntry autoComplete="new-password" onSubmitEditing={submitNewUser} />
          <ButtonRow>
            <ActionButton label="Create user" primary busy={creating} onPress={() => void submitNewUser()} />
            <ActionButton label="Cancel" onPress={closeForm} />
          </ButtonRow>
        </>
      ) : (
        <ActionButton label="Add user" icon="person-add-outline" onPress={() => setAddOpen(true)} />
      )}
    </SettingsPage>
  );
}
