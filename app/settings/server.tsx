// Settings > WalkerLab Server (native only): standalone (the default - service URLs and keys saved on
// this device, services called directly) or server mode (log into the user's own WalkerLab Docker
// server; every call goes through it, so API keys never reach the device). See src/lib/serverMode.ts.
import { ServerConnectForm } from '../../src/components/ServerConnectForm';
import { CardBlock, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useAuth } from '../../src/context/AuthContext';
import { alert } from '../../src/lib/alert';
import { disconnectServer, getServerSession, logoutServer } from '../../src/lib/serverMode';
import { colors } from '../../src/theme/colors';

export default function ServerSettingsScreen() {
  const { username } = useAuth();
  const server = getServerSession();

  const useStandalone = () =>
    alert(
      'Use this device standalone?',
      'Logs this device out of the server and goes back to the servers saved on this device. Nothing on the server changes.',
      [
        { text: 'Cancel', style: 'cancel' },
        { text: 'Use standalone', style: 'destructive', onPress: () => disconnectServer() },
      ]
    );

  return (
    <SettingsPage title="WalkerLab Server">
      {server ? (
        <>
          <GroupLabel>CONNECTED</GroupLabel>
          <CardBlock>
            <ListRow label={server.url} detail={`Logged in as ${username ?? server.username}`} icon="cloud-done-outline" tint={colors.success} chevron={false} onPress={() => undefined} />
          </CardBlock>
          <Hint>Profiles, services and settings come from the server, and API keys stay there.</Hint>
          <CardBlock>
            <ListRow label="Log Out" icon="log-out-outline" onPress={() => void logoutServer()} />
            <ListRow label="Use this device standalone" icon="phone-portrait-outline" tint={colors.danger} labelColor={colors.danger} onPress={useStandalone} />
          </CardBlock>
        </>
      ) : (
        <>
          <Hint>
            This device is standalone: it keeps its own service addresses and API keys and talks to each service directly. Connect to your
            WalkerLab Docker server to use the profiles and services set up there instead. What&apos;s saved on this device stays, and comes
            back if you switch to standalone again.
          </Hint>
          <Hint>Use the server&apos;s LAN address at home, or its public (tunnel) address to use the app from anywhere.</Hint>
          <ServerConnectForm />
        </>
      )}
    </SettingsPage>
  );
}
