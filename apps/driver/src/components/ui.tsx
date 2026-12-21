import type { ReactNode } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View, type TextInputProps, type ViewStyle } from "react-native";

export const colors = {
  primary: "#4f46e5",
  primaryDark: "#3730a3",
  bg: "#f1f5f9",
  card: "#ffffff",
  text: "#0f172a",
  muted: "#64748b",
  border: "#e2e8f0",
  green: "#059669",
  red: "#e11d48",
  amber: "#d97706",
  blue: "#0284c7",
};

export const STATUS_COLOR: Record<string, string> = {
  pending: colors.muted, assigned: colors.primary, en_route: colors.blue, arrived: colors.blue,
  in_progress: colors.amber, completed: colors.green, cancelled: colors.red,
  approved: colors.green, rejected: colors.red,
};

export function Card({ children, style }: { children: ReactNode; style?: ViewStyle }) {
  return <View style={[s.card, style]}>{children}</View>;
}

export function Btn({ title, onPress, variant = "primary", disabled, loading, style }: {
  title: string; onPress: () => void; variant?: "primary" | "secondary" | "danger" | "success";
  disabled?: boolean; loading?: boolean; style?: ViewStyle;
}) {
  const bg = { primary: colors.primary, secondary: "#fff", danger: colors.red, success: colors.green }[variant];
  const fg = variant === "secondary" ? colors.primary : "#fff";
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      disabled={disabled || loading}
      style={({ pressed }) => [s.btn, { backgroundColor: bg, opacity: disabled ? 0.5 : pressed ? 0.8 : 1 }, variant === "secondary" && s.btnOutline, style]}
    >
      {loading ? <ActivityIndicator color={fg} /> : <Text style={[s.btnText, { color: fg }]}>{title}</Text>}
    </Pressable>
  );
}

export function Field({ label, ...p }: TextInputProps & { label: string }) {
  return (
    <View style={{ marginBottom: 12 }}>
      <Text style={s.label}>{label}</Text>
      <TextInput placeholderTextColor="#94a3b8" {...p} style={[s.input, p.style]} />
    </View>
  );
}

export function Pill({ text, color }: { text: string; color: string }) {
  return (
    <View style={[s.pill, { backgroundColor: color + "22" }]}>
      <Text style={[s.pillText, { color }]}>{text}</Text>
    </View>
  );
}

export function Row({ label, value }: { label: string; value?: string | null }) {
  if (!value) return null;
  return (
    <View style={s.row}>
      <Text style={s.rowLabel}>{label}</Text>
      <Text style={s.rowValue}>{value}</Text>
    </View>
  );
}

export const s = StyleSheet.create({
  card: { backgroundColor: colors.card, borderRadius: 14, padding: 16, marginBottom: 12, shadowColor: "#000", shadowOpacity: 0.05, shadowRadius: 6, shadowOffset: { width: 0, height: 2 }, elevation: 1 },
  btn: { borderRadius: 10, paddingVertical: 12, paddingHorizontal: 16, alignItems: "center", justifyContent: "center", minHeight: 46 },
  btnOutline: { borderWidth: 1, borderColor: colors.primary },
  btnText: { fontSize: 15, fontWeight: "600" },
  label: { fontSize: 13, color: colors.muted, marginBottom: 4 },
  input: { borderWidth: 1, borderColor: colors.border, borderRadius: 10, paddingHorizontal: 12, paddingVertical: 10, fontSize: 16, color: colors.text, backgroundColor: "#fff" },
  pill: { borderRadius: 999, paddingHorizontal: 10, paddingVertical: 3, alignSelf: "flex-start" },
  pillText: { fontSize: 12, fontWeight: "600" },
  row: { flexDirection: "row", paddingVertical: 4 },
  rowLabel: { width: 96, color: colors.muted, fontSize: 14 },
  rowValue: { flex: 1, color: colors.text, fontSize: 14 },
  h1: { fontSize: 22, fontWeight: "700", color: colors.text },
  h2: { fontSize: 17, fontWeight: "700", color: colors.text, marginBottom: 8 },
  muted: { color: colors.muted, fontSize: 13 },
  error: { color: colors.red, fontSize: 14, marginBottom: 8 },
});
