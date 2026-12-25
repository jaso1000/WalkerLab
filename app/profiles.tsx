import { router } from 'expo-router';
import { useState } from 'react';
import { Platform, Share, StyleSheet } from 'react-native';
import { PromptModal } from '../src/components/PromptModal';
import { ActionButton, CardBlock, Field, GroupLabel, Hint, ListRow, SettingsPage } from '../src/components/SettingsKit';
import { useProfiles } from '../src/context/ProfilesContext';
import { alert, menu } from '../src/lib/alert';
import { Profile } from '../src/lib/profiles';
import { exportProfile, importProfileInto } from '../src/lib/profileBackup';
import { getServerSession, isNativeServerMode } from '../src/lib/serverMode';
import { colors } from '../src/theme/colors';

// Profile management screen ("Manage Profiles…" from ProfileSwitcher's
// sheet) - create/rename/delete profiles, plus passphrase-encrypted Backup
// (current profile -> shareable code) and Restore (code + passphrase ->
// always a brand-new profile, never overwriting an existing one).
// Passphrases are collected via a second `PromptModal` step rather than a
// single combined form, so the same modal component handles both flows.
export default function ProfilesScreen() {
  const { profiles, activeProfile, switchProfile, addProfile, renameProfile, deleteProfile } = useProfiles();
  const serverMode = isNativeServerMode();

  const [renameTarget, setRenameTarget] = useState<Profile | null>(null);
  const [addOpen, setAddOpen] = useState(false);

  const [backupPromptOpen, setBackupPromptOpen] = useState(false);
  const [backingUp, setBackingUp] = useState(false);

  const [restoreCode, setRestoreCode] = useState('');
  const [restorePassphraseOpen, setRestorePassphraseOpen] = useState(false);
  const [restoring, setRestoring] = useState(false);

  // Deleting a profile removes everything stored under it - worth an
  // explicit confirm since (unlike most deletes in this app) there's no
  // keep-the-files-or-not middle ground.
  const confirmDelete = (profile: Profile) => {
    alert('Delete Profile', `Remove "${profile.name}" and everything configured under it? This can't be undone.`, [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Delete',
        style: 'destructive',
        onPress: () => deleteProfile(profile.id).catch((e) => alert('Failed to delete profile', e instanceof Error ? e.message : 'Unknown error')),
      },
    ]);
  };

  // Encrypts the active profile's full config and hands the result to RN's
  // core `Share.share()` - see `backupCrypto.ts`/`profileBackup.ts` for the
  // encryption itself and why `Share` was chosen over a file-based library.
  const runBackup = async (passphrase: string) => {
    setBackupPromptOpen(false);
    if (!passphrase) return;
    setBackingUp(true);
    try {
      const code = await exportProfile(activeProfile.id, activeProfile.name, passphrase);
      await Share.share({ message: code, title: `WalkerLab Backup — ${activeProfile.name}` });
    } catch (e) {
      alert('Backup failed', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setBackingUp(false);
    }
  };

  // Creates a placeholder profile first (so `addProfile`/`renameProfile`'s
  // functional-setState pattern applies here too - see the stale-closure
  // note in `ProfilesContext`), then decrypts the backup code into it and
  // renames it to the backup's saved name. If decryption fails (wrong
  // passphrase or corrupted code), switches back to the original profile and
  // deletes the half-created placeholder rather than leaving an empty
  // "Restoring…" profile behind.
  const runRestore = async (passphrase: string) => {
    setRestorePassphraseOpen(false);
    if (!passphrase || !restoreCode.trim()) return;
    const previousProfileId = activeProfile.id;
    setRestoring(true);
    try {
      const newId = await addProfile('Restoring…');
      try {
        const savedName = await importProfileInto(newId, restoreCode.trim(), passphrase);
        await renameProfile(newId, savedName);
        setRestoreCode('');
        alert('Restored', `"${savedName}" is ready and now active.`);
      } catch (e) {
        await switchProfile(previousProfileId);
        await deleteProfile(newId);
        throw e;
      }
    } catch (e) {
      alert('Restore failed', e instanceof Error ? e.message : 'Unknown error');
    } finally {
      setRestoring(false);
    }
  };

  const switchTo = (p: Profile) => switchProfile(p.id).catch((e) => alert('Failed to switch profile', e instanceof Error ? e.message : 'Unknown error'));
  const open = (p: Profile) =>
    menu(p.name, [
      ...(p.id === activeProfile.id ? [] : [{ text: 'Use this profile', icon: 'checkmark-circle-outline' as const, onPress: () => void switchTo(p) }]),
      { text: 'Rename', icon: 'create-outline', onPress: () => setRenameTarget(p) },
      ...(profiles.length > 1 ? [{ text: 'Delete', icon: 'trash-outline' as const, style: 'destructive' as const, onPress: () => confirmDelete(p) }] : []),
    ]);

  return (
    <SettingsPage title="Profiles">
      <CardBlock>
        {profiles.map((p) => (
          <ListRow
            key={p.id}
            label={p.name}
            detail={p.id === activeProfile.id ? 'In use' : undefined}
            icon={p.id === activeProfile.id ? 'checkmark-circle' : 'server-outline'}
            tint={p.id === activeProfile.id ? colors.brand : colors.textSecondary}
            onPress={() => open(p)}
          />
        ))}
      </CardBlock>
      <ActionButton label="Add profile" icon="add" onPress={() => setAddOpen(true)} />

      {Platform.OS !== 'web' ? (
        <>
          <GroupLabel>WALKERLAB SERVER</GroupLabel>
          <CardBlock>
            <ListRow
              label={serverMode ? 'Server connection' : 'Connect to a WalkerLab server'}
              detail={serverMode ? `These profiles come from ${getServerSession()?.url}` : 'These profiles are saved on this device'}
              icon="cloud-outline"
              tint={colors.brand}
              onPress={() => router.push('/settings/server')}
            />
          </CardBlock>
        </>
      ) : null}

      <GroupLabel>BACKUP</GroupLabel>
      {serverMode ? (
        // API keys stay on the server in server mode, and a backup would have to bring them to the device.
        <Hint>Connected to a WalkerLab server, API keys never come to this device, so backups are made from the WalkerLab web app.</Hint>
      ) : (
        <>
          <Hint>{`Locks everything set up under "${activeProfile.name}" (services, section names and startup screen) behind a passphrase, as a code you can save or send anywhere.`}</Hint>
          <ActionButton label={`Back up "${activeProfile.name}"`} icon="download-outline" busy={backingUp} onPress={() => setBackupPromptOpen(true)} />
        </>
      )}

      <GroupLabel>RESTORE</GroupLabel>
      <Hint>Restoring always makes a new profile. It never overwrites one you have.</Hint>
      <Field label="Backup code" value={restoreCode} onChangeText={setRestoreCode} placeholder="Paste backup code here" multiline style={styles.code} />
      <ActionButton label="Restore" icon="refresh" busy={restoring} disabled={!restoreCode.trim()} onPress={() => setRestorePassphraseOpen(true)} />

      <PromptModal
        visible={addOpen}
        title="New Profile"
        placeholder="e.g. Uncle Paul"
        confirmLabel="Create"
        onCancel={() => setAddOpen(false)}
        onConfirm={(name) => {
          setAddOpen(false);
          if (name.trim()) addProfile(name.trim()).catch((e) => alert('Failed to create profile', e instanceof Error ? e.message : 'Unknown error'));
        }}
      />
      <PromptModal
        visible={!!renameTarget}
        title="Rename Profile"
        placeholder="Profile name"
        initialValue={renameTarget?.name ?? ''}
        confirmLabel="Save"
        onCancel={() => setRenameTarget(null)}
        onConfirm={(name) => {
          if (renameTarget && name.trim()) {
            renameProfile(renameTarget.id, name.trim()).catch((e) =>
              alert('Failed to rename profile', e instanceof Error ? e.message : 'Unknown error')
            );
          }
          setRenameTarget(null);
        }}
      />
      <PromptModal
        visible={backupPromptOpen}
        title="Backup Passphrase"
        placeholder="Choose a passphrase (8+ characters)"
        confirmLabel="Continue"
        secureTextEntry
        onCancel={() => setBackupPromptOpen(false)}
        onConfirm={runBackup}
      />
      <PromptModal
        visible={restorePassphraseOpen}
        title="Backup Passphrase"
        placeholder="Enter the backup's passphrase"
        confirmLabel="Restore"
        secureTextEntry
        onCancel={() => setRestorePassphraseOpen(false)}
        onConfirm={runRestore}
      />
    </SettingsPage>
  );
}

const styles = StyleSheet.create({
  code: { borderRadius: 10, padding: 14, backgroundColor: colors.surface, color: colors.textPrimary, fontSize: 16, minHeight: 90, textAlignVertical: 'top' },
});
