// Settings: one row per service (`SERVICE_META`) - tap for its own page, or switch it on and off here -
// then navigation, notifications, the server connection and the account.
import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { Platform } from 'react-native';
import { ChangePasswordModal } from '../src/components/ChangePasswordModal';
import { CardBlock, GroupLabel, Hint, ListRow, SettingsPage } from '../src/components/SettingsKit';
import { useAuth } from '../src/context/AuthContext';
import { useProfiles } from '../src/context/ProfilesContext';
import { useSectionNames } from '../src/context/SectionNamesContext';
import { useServiceEnabled } from '../src/context/ServiceEnabledContext';
import { isPushSupported } from '../src/lib/notificationsApi';
import { SECTION_META } from '../src/lib/sectionMeta';
import { SERVICE_META } from '../src/lib/serviceMeta';
import { getServerSession, usesServer } from '../src/lib/serverMode';
import { DEFAULT_STARTUP_SCREEN, getStartupScreen, StartupSectionId } from '../src/lib/startupScreen';
import { colors } from '../src/theme/colors';

export default function SettingsScreen() {
  const { names } = useSectionNames();
  const { activeProfile, activeProfileId } = useProfiles();
  const { role } = useAuth();
  const { isEnabled, setEnabled } = useServiceEnabled();
  const [startupId, setStartupId] = useState<StartupSectionId>(DEFAULT_STARTUP_SCREEN);
  const [passwordOpen, setPasswordOpen] = useState(false);

  // Re-read on every visit: a service's own page can change the startup screen.
  useFocusEffect(
    useCallback(() => {
      getStartupScreen(activeProfileId).then(setStartupId).catch((e) => console.error('Failed to load startup screen', e));
    }, [activeProfileId])
  );

  return (
    <SettingsPage title={names.settings} icon={SECTION_META.settings.icon}>
      <GroupLabel>SERVICES</GroupLabel>
      <CardBlock>
        {SERVICE_META.map((s) => {
          const on = isEnabled(s.name);
          return (
            <ListRow
              key={s.name}
              label={s.label}
              detail={s.sectionId && s.sectionId === startupId ? 'Opens when the app starts' : undefined}
              icon={s.icon}
              tint={on ? s.tint : colors.textMuted}
              labelColor={on ? colors.textPrimary : colors.textMuted}
              toggle={on}
              onToggle={(v) => setEnabled(s.name, v)}
              onPress={() => router.push(`/settings/${s.name}`)}
            />
          );
        })}
      </CardBlock>
      <Hint>Turning a service off hides its section from navigation.</Hint>

      <GroupLabel>APP</GroupLabel>
      <CardBlock>
        <ListRow label="Profiles" detail="Rename, back up and restore" value={activeProfile.name} icon="people-circle-outline" tint={colors.brand} onPress={() => router.push('/profiles')} />
        <ListRow label="Section Order" detail="What shows in the nav bar" icon="swap-vertical-outline" tint={colors.brand} onPress={() => router.push('/settings/navigation')} />
        {isPushSupported() ? <ListRow label="Push Notifications" icon="notifications-outline" tint={colors.brand} onPress={() => router.push('/settings/notifications')} /> : null}
        {Platform.OS !== 'web' ? (
          <ListRow label="WalkerLab Server" value={getServerSession() ? 'Connected' : 'Standalone'} icon="cloud-outline" tint={colors.brand} onPress={() => router.push('/settings/server')} />
        ) : null}
      </CardBlock>

      {usesServer() ? (
        <>
          <GroupLabel>ACCOUNT</GroupLabel>
          <CardBlock>
            <ListRow label="Change Password" icon="key-outline" tint={colors.brand} onPress={() => setPasswordOpen(true)} />
            {role === 'admin' ? <ListRow label="Manage Users" detail="Separate sign-ins, each with their own profiles" icon="people-outline" tint={colors.brand} onPress={() => router.push('/settings/users')} /> : null}
          </CardBlock>
          <ChangePasswordModal visible={passwordOpen} onClose={() => setPasswordOpen(false)} />
        </>
      ) : null}
    </SettingsPage>
  );
}
