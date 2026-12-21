import { useState } from "react";
import { KeyboardAvoidingView, Platform, Text, View } from "react-native";
import { Btn, Card, Field, s } from "../components/ui";
import { LanguagePicker } from "../components/LanguagePicker";
import { useAuth } from "../lib/auth";
import { useI18n } from "../lib/i18n";
import { configMissing } from "../lib/supabase";

export function LoginScreen() {
  const { t } = useI18n();
  const { signIn } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setBusy(true);
    setError(null);
    const ok = await signIn(email.trim(), password);
    if (!ok) setError(t("auth.failed"));
    setBusy(false);
  }

  return (
    <KeyboardAvoidingView behavior={Platform.OS === "ios" ? "padding" : undefined} style={{ flex: 1, justifyContent: "center", padding: 20 }}>
      <View style={{ marginBottom: 24 }}>
        <Text style={[s.h1, { fontSize: 28 }]}>{t("app.name")}</Text>
        <Text style={s.muted}>{t("app.driver")} · {t("auth.login_hint")}</Text>
      </View>
      <Card>
        {configMissing && <Text style={s.error}>EXPO_PUBLIC_SUPABASE_URL / EXPO_PUBLIC_SUPABASE_ANON_KEY missing</Text>}
        {error && <Text style={s.error}>{error}</Text>}
        <Field label={t("auth.email")} value={email} onChangeText={setEmail} autoCapitalize="none" autoComplete="email" keyboardType="email-address" textContentType="username" />
        <Field label={t("auth.password")} value={password} onChangeText={setPassword} secureTextEntry textContentType="password" />
        <Btn title={t("auth.login")} onPress={submit} loading={busy} disabled={!email || !password} />
      </Card>
      <LanguagePicker />
    </KeyboardAvoidingView>
  );
}
