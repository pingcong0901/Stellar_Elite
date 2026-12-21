import { useEffect, useState } from "react";
import { Alert, ScrollView, Switch, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { LanguagePicker } from "../components/LanguagePicker";
import { Btn, Card, colors, Row, s } from "../components/ui";
import { useAuth } from "../lib/auth";
import { fmtTime } from "../lib/format";
import { useI18n } from "../lib/i18n";
import { errorText, supabase } from "../lib/supabase";

export function DutyToggle({ locationDenied }: { locationDenied: boolean }) {
  const { t, locale } = useI18n();
  const { driver, refreshDriver } = useAuth();
  const [busy, setBusy] = useState(false);
  const [on, setOn] = useState(!!driver?.on_duty);
  useEffect(() => setOn(!!driver?.on_duty), [driver?.on_duty]);

  async function toggle(v: boolean) {
    setBusy(true);
    setOn(v);
    const { error } = await supabase.rpc(v ? "se_clock_in" : "se_clock_out");
    setBusy(false);
    if (error) {
      setOn(!v);
      Alert.alert(t("common.error", { message: errorText(error) }));
    }
    refreshDriver();
  }

  return (
    <Card>
      <View style={{ flexDirection: "row", alignItems: "center", justifyContent: "space-between" }}>
        <View>
          <Text style={{ fontSize: 17, fontWeight: "700", color: on ? colors.green : colors.muted }}>
            {on ? t("driver.on_duty") : t("driver.off_duty")}
          </Text>
          {on && driver?.on_duty_since && <Text style={s.muted}>{fmtTime(driver.on_duty_since, locale)}</Text>}
        </View>
        <Switch accessibilityLabel={on ? t("driver.clock_out") : t("driver.clock_in")} value={on} onValueChange={toggle} disabled={busy} />
      </View>
      {on && locationDenied && <Text style={[s.error, { marginTop: 8 }]}>{t("driver.location_denied")}</Text>}
    </Card>
  );
}

export function MeScreen({ locationDenied }: { locationDenied: boolean }) {
  const { t } = useI18n();
  const { profile, driver, signOut, session } = useAuth();
  return (
    <SafeAreaView style={{ flex: 1 }} edges={["top"]}>
      <ScrollView contentContainerStyle={{ padding: 16 }}>
        <Text style={[s.h1, { marginBottom: 12 }]}>{t("driver.profile")}</Text>
        <DutyToggle locationDenied={locationDenied} />
        <Card>
          <Row label={t("admin.full_name")} value={profile?.full_name} />
          <Row label={t("auth.email")} value={session?.user.email ?? profile?.email} />
          <Row label={t("admin.phone")} value={profile?.phone} />
          <Row label={t("admin.license_expiry")} value={driver?.license_expiry} />
          <Row label={t("admin.psv_expiry")} value={driver?.psv_license_expiry} />
        </Card>
        <Card>
          <Text style={s.h2}>{t("common.language")}</Text>
          <LanguagePicker saveToProfile />
        </Card>
        <Btn title={t("auth.logout")} variant="danger" onPress={signOut} />
      </ScrollView>
    </SafeAreaView>
  );
}
