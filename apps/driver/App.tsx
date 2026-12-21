import { StatusBar } from "expo-status-bar";
import { useState } from "react";
import { ActivityIndicator, Pressable, Text, View } from "react-native";
import { SafeAreaProvider, SafeAreaView } from "react-native-safe-area-context";
import { isActiveTrip, type MessageKey } from "@se/shared";
import { Btn, colors, s } from "./src/components/ui";
import { AuthProvider, useAuth } from "./src/lib/auth";
import { I18nProvider, useI18n } from "./src/lib/i18n";
import { useDutyLocation } from "./src/lib/location";
import { ExpensesScreen } from "./src/screens/ExpensesScreen";
import { HistoryScreen } from "./src/screens/HistoryScreen";
import { JobsScreen, useMyOpenOrders } from "./src/screens/JobsScreen";
import { LoginScreen } from "./src/screens/LoginScreen";
import { DutyToggle, MeScreen } from "./src/screens/MeScreen";

export default function App() {
  return (
    <SafeAreaProvider>
      <I18nProvider>
        <AuthProvider>
          <StatusBar style="dark" />
          <View style={{ flex: 1, backgroundColor: colors.bg }}>
            <Root />
          </View>
        </AuthProvider>
      </I18nProvider>
    </SafeAreaProvider>
  );
}

function Root() {
  const { t } = useI18n();
  const { loading, session, noAccess, signOut } = useAuth();
  if (loading) return <View style={{ flex: 1, justifyContent: "center" }}><ActivityIndicator /></View>;
  if (!session) return <LoginScreen />;
  if (noAccess) {
    return (
      <SafeAreaView style={{ flex: 1, justifyContent: "center", padding: 24 }}>
        <Text style={[s.h2, { textAlign: "center" }]}>{t("auth.no_access")}</Text>
        <Btn title={t("auth.logout")} onPress={signOut} />
      </SafeAreaView>
    );
  }
  return <Main />;
}

type Tab = "jobs" | "expenses" | "history" | "me";
const TABS: { key: Tab; label: MessageKey; icon: string }[] = [
  { key: "jobs", label: "driver.my_orders", icon: "🚘" },
  { key: "expenses", label: "driver.expenses", icon: "🧾" },
  { key: "history", label: "driver.history", icon: "📊" },
  { key: "me", label: "driver.profile", icon: "👤" },
];

function Main() {
  const { t } = useI18n();
  const { driver } = useAuth();
  const [tab, setTab] = useState<Tab>("jobs");
  const open = useMyOpenOrders();
  const active = open.orders.find((o) => isActiveTrip(o.status));
  const { denied } = useDutyLocation(!!driver?.on_duty, active?.id ?? null);

  return (
    <View style={{ flex: 1 }}>
      <View style={{ flex: 1 }}>
        {tab === "jobs" && (
          <View style={{ flex: 1 }}>
            <JobsScreen open={open} />
            <View style={{ paddingHorizontal: 16 }}>
              <DutyToggle locationDenied={denied} />
            </View>
          </View>
        )}
        {tab === "expenses" && <ExpensesScreen />}
        {tab === "history" && <HistoryScreen />}
        {tab === "me" && <MeScreen locationDenied={denied} />}
      </View>
      <SafeAreaView edges={["bottom"]} style={{ backgroundColor: "#fff", borderTopWidth: 1, borderTopColor: colors.border }}>
        <View style={{ flexDirection: "row" }}>
          {TABS.map((x) => (
            <Pressable key={x.key} onPress={() => setTab(x.key)} accessibilityRole="tab" accessibilityState={{ selected: tab === x.key }}
              style={{ flex: 1, alignItems: "center", paddingVertical: 8 }}>
              <Text style={{ fontSize: 20 }}>{x.icon}</Text>
              <Text style={{ fontSize: 11, color: tab === x.key ? colors.primary : colors.muted, fontWeight: tab === x.key ? "700" : "400" }}>{t(x.label)}</Text>
            </Pressable>
          ))}
        </View>
      </SafeAreaView>
    </View>
  );
}
