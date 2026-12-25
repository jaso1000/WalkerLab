// The phone app's "connect to a WalkerLab server" form (server address, username, password) - used by
// Settings > WalkerLab Server to switch into server mode, and by AuthGate's login screen when a
// server-mode session has expired or the user logged out. See src/lib/serverMode.ts.
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { alert } from '../lib/alert';
import { connectServer, getLastServer, getServerSession } from '../lib/serverMode';
import { ActionButton, Field } from './SettingsKit';

export function ServerConnectForm({ submitLabel = 'Connect' }: { submitLabel?: string }) {
  const [url, setUrl] = useState(getServerSession()?.url ?? '');
  const [username, setUsername] = useState(getServerSession()?.username ?? '');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (getServerSession()) return;
    getLastServer().then((last) => {
      if (!last) return;
      setUrl((u) => u || last.url);
      setUsername((n) => n || last.username);
    });
  }, []);

  const submit = async () => {
    if (!url.trim() || !username.trim() || !password) {
      alert('Missing info', 'Enter the server address, your username and your password.');
      return;
    }
    setSubmitting(true);
    try {
      // On success serverMode notifies AuthGate, which reloads the whole app from the server -
      // this form unmounts with it, so there's nothing more to do here.
      await connectServer(url, username, password);
    } catch (e) {
      alert("Couldn't connect", e instanceof Error ? e.message : 'Unknown error');
      setSubmitting(false);
    }
  };

  return (
    <View style={{ gap: 12 }}>
      <Field label="Server address" value={url} onChangeText={setUrl} placeholder="http://192.168.1.10:3000 or https://walkerlab.example.com" keyboardType="url" />
      <Field label="Username" value={username} onChangeText={setUsername} placeholder="Your WalkerLab username" />
      <Field label="Password" value={password} onChangeText={setPassword} placeholder="Password" secureTextEntry onSubmitEditing={submit} />
      <ActionButton label={submitLabel} primary busy={submitting} onPress={() => void submit()} />
    </View>
  );
}
