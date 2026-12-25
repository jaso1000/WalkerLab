// Settings > Section Order: which sections are in the phone's nav bar and which sit under More, and the
// order of the sidebar on wider screens (see src/lib/tabOrder.ts). Choosing one opens a menu to move it.
import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { CardBlock, GroupLabel, Hint, ListRow, SettingsPage } from '../../src/components/SettingsKit';
import { useProfiles } from '../../src/context/ProfilesContext';
import { useSectionNames } from '../../src/context/SectionNamesContext';
import { useServiceEnabled } from '../../src/context/ServiceEnabledContext';
import { menu } from '../../src/lib/alert';
import { SECTION_META } from '../../src/lib/sectionMeta';
import { sectionEnabled } from '../../src/lib/serviceMeta';
import { StartupSectionId } from '../../src/lib/startupScreen';
import { DEFAULT_TAB_ORDER, getTabOrder, PRIMARY_TAB_COUNT, setTabOrder } from '../../src/lib/tabOrder';
import { colors } from '../../src/theme/colors';

export default function NavigationSettingsScreen() {
  const { activeProfileId } = useProfiles();
  const { isEnabled } = useServiceEnabled();
  const { names } = useSectionNames();
  const [order, setOrder] = useState<StartupSectionId[]>(DEFAULT_TAB_ORDER);

  useFocusEffect(
    useCallback(() => {
      getTabOrder(activeProfileId).then(setOrder).catch((e) => console.error('Failed to load tab order', e));
    }, [activeProfileId])
  );

  const move = (from: number, to: number) => {
    const next = [...order];
    next.splice(to, 0, ...next.splice(from, 1));
    setOrder(next);
    setTabOrder(activeProfileId, next);
  };
  const open = (id: StartupSectionId, i: number) =>
    menu(names[id], [
      ...(i > 0 ? [{ text: 'Move up', icon: 'arrow-up' as const, onPress: () => move(i, i - 1) }] : []),
      ...(i < order.length - 1 ? [{ text: 'Move down', icon: 'arrow-down' as const, onPress: () => move(i, i + 1) }] : []),
      ...(i > 0 ? [{ text: 'Move to the top', icon: 'chevron-up-circle-outline' as const, onPress: () => move(i, 0) }] : []),
    ]);

  const rows = (from: number, to: number) => (
    <CardBlock>
      {order.slice(from, to).map((id, n) => {
        const on = sectionEnabled(id, isEnabled);
        return (
          <ListRow
            key={id}
            label={names[id]}
            detail={on ? undefined : 'Switched off'}
            icon={SECTION_META[id].icon}
            tint={on ? SECTION_META[id].tint : colors.textMuted}
            labelColor={on ? colors.textPrimary : colors.textMuted}
            onPress={() => open(id, from + n)}
          />
        );
      })}
    </CardBlock>
  );

  return (
    <SettingsPage title="Section Order">
      <Hint>Choose a section to move it. Wider screens show them all in a sidebar, in this order.</Hint>
      <GroupLabel>NAV BAR</GroupLabel>
      {rows(0, PRIMARY_TAB_COUNT)}
      <GroupLabel>UNDER MORE</GroupLabel>
      {rows(PRIMARY_TAB_COUNT, order.length)}
    </SettingsPage>
  );
}
