import type { ReactNode } from 'react';
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';

import { palette, spacing } from './theme';

export function Panel({
  children,
  index,
  title,
}: {
  children: ReactNode;
  index: string;
  title: string;
}) {
  return (
    <View style={styles.panel}>
      <View style={styles.panelHeader}>
        <Text style={styles.panelIndex}>{index}</Text>
        <Text accessibilityRole="header" style={styles.panelTitle}>
          {title}
        </Text>
      </View>
      <View style={styles.panelBody}>{children}</View>
    </View>
  );
}

export function Field({
  accessibilityHint,
  label,
  onChangeText,
  placeholder,
  secureTextEntry = false,
  value,
}: {
  accessibilityHint: string;
  label: string;
  onChangeText: (value: string) => void;
  placeholder: string;
  secureTextEntry?: boolean;
  value: string;
}) {
  return (
    <View style={styles.field}>
      <Text style={styles.label}>{label}</Text>
      <TextInput
        accessibilityHint={accessibilityHint}
        accessibilityLabel={label}
        autoCapitalize="none"
        autoCorrect={false}
        onChangeText={onChangeText}
        placeholder={placeholder}
        placeholderTextColor={palette.muted}
        secureTextEntry={secureTextEntry}
        selectionColor={palette.signal}
        style={styles.input}
        value={value}
      />
    </View>
  );
}

export function ActionButton({
  busy = false,
  disabled = false,
  hint,
  label,
  onPress,
  tone = 'secondary',
}: {
  busy?: boolean;
  disabled?: boolean;
  hint: string;
  label: string;
  onPress: () => void;
  tone?: 'primary' | 'secondary' | 'danger';
}) {
  const isDisabled = disabled || busy;
  return (
    <Pressable
      accessibilityHint={hint}
      accessibilityLabel={label}
      accessibilityRole="button"
      accessibilityState={{ busy, disabled: isDisabled }}
      disabled={isDisabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        tone === 'primary' && styles.buttonPrimary,
        tone === 'danger' && styles.buttonDanger,
        pressed && styles.buttonPressed,
        isDisabled && styles.buttonDisabled,
      ]}
    >
      {busy ? (
        <ActivityIndicator color={palette.signalInk} size="small" />
      ) : null}
      <Text
        style={[
          styles.buttonText,
          tone === 'primary' && styles.buttonPrimaryText,
        ]}
      >
        {busy ? 'Running' : label}
      </Text>
    </Pressable>
  );
}

export function Note({ children }: { children: ReactNode }) {
  return <Text style={styles.note}>{children}</Text>;
}

const styles = StyleSheet.create({
  button: {
    alignItems: 'center',
    backgroundColor: palette.panelRaised,
    borderColor: palette.line,
    borderRadius: 2,
    borderWidth: 1,
    flexDirection: 'row',
    gap: spacing.sm,
    justifyContent: 'center',
    minHeight: 46,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
  },
  buttonDanger: { borderColor: palette.danger },
  buttonDisabled: { opacity: 0.42 },
  buttonPressed: { opacity: 0.72 },
  buttonPrimary: {
    backgroundColor: palette.signal,
    borderColor: palette.signal,
  },
  buttonPrimaryText: { color: palette.signalInk },
  buttonText: {
    color: palette.text,
    fontSize: 13,
    fontWeight: '700',
    letterSpacing: 0.6,
  },
  field: { gap: spacing.xs },
  input: {
    backgroundColor: palette.canvas,
    borderColor: palette.line,
    borderRadius: 2,
    borderWidth: 1,
    color: palette.text,
    fontFamily: 'monospace',
    fontSize: 14,
    minHeight: 48,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.sm,
  },
  label: {
    color: palette.muted,
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 1.4,
    textTransform: 'uppercase',
  },
  note: { color: palette.muted, fontSize: 13, lineHeight: 19 },
  panel: {
    backgroundColor: palette.panel,
    borderColor: palette.line,
    borderRadius: 3,
    borderWidth: 1,
    overflow: 'hidden',
  },
  panelBody: { gap: spacing.md, padding: spacing.md },
  panelHeader: {
    alignItems: 'center',
    borderBottomColor: palette.line,
    borderBottomWidth: 1,
    flexDirection: 'row',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
  },
  panelIndex: {
    color: palette.signal,
    fontFamily: 'monospace',
    fontSize: 12,
    fontWeight: '700',
  },
  panelTitle: {
    color: palette.text,
    fontSize: 15,
    fontWeight: '800',
    letterSpacing: 0.5,
    textTransform: 'uppercase',
  },
});
