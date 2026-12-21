import { useCallback, useEffect, useState } from "react";
import { RefreshControl, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { driverIncome, formatMYR, type Order, type TripExpense } from "@se/shared";
import { Card, colors, s } from "../components/ui";
import { fmtTime } from "../lib/format";
import { useI18n } from "../lib/i18n";
import { supabase } from "../lib/supabase";

export function HistoryScreen() {
  const { t, locale } = useI18n();
  const [orders, setOrders] = useState<Order[]>([]);
  const [expenses, setExpenses] = useState<TripExpense[]>([]);
  const [loading, setLoading] = useState(false);

  const reload = useCallback(async () => {
    setLoading(true);
    const since = new Date(Date.now() - 90 * 86_400_000).toISOString();
    const [o, e] = await Promise.all([
      supabase.from("se_orders").select("*").eq("status", "completed").gte("pickup_at", since).order("pickup_at", { ascending: false }),
      supabase.from("se_trip_expenses").select("*").eq("status", "approved").gte("incurred_at", since),
    ]);
    setLoading(false);
    setOrders((o.data ?? []) as Order[]);
    setExpenses((e.data ?? []) as TripExpense[]);
  }, []);
  useEffect(() => { reload(); }, [reload]);

  const months = driverIncome(orders, expenses);

  return (
    <SafeAreaView style={{ flex: 1 }} edges={["top"]}>
      <ScrollView contentContainerStyle={{ padding: 16 }} refreshControl={<RefreshControl refreshing={loading} onRefresh={reload} />}>
        <Text style={[s.h1, { marginBottom: 12 }]}>{t("driver.history")}</Text>
        <Text style={s.h2}>{t("driver.income")}</Text>
        {months.length === 0 && <Text style={s.muted}>{t("common.empty")}</Text>}
        {months.map((m) => (
          <Card key={m.month}>
            <Text style={{ fontWeight: "700", color: colors.text, marginBottom: 6 }}>{m.month}</Text>
            <View style={{ flexDirection: "row", justifyContent: "space-between" }}>
              <Stat label={t("driver.trips_completed")} value={String(m.trips)} />
              <Stat label={t("driver.trip_revenue")} value={formatMYR(m.trip_amount_myr, locale)} />
              <Stat label={t("driver.expenses_approved")} value={formatMYR(m.approved_expenses_myr, locale)} />
            </View>
          </Card>
        ))}
        <Text style={[s.h2, { marginTop: 8 }]}>{t("driver.trips_completed")}</Text>
        {orders.map((o) => (
          <Card key={o.id}>
            <Text style={{ fontWeight: "600", color: colors.text }}>{fmtTime(o.pickup_at, locale)} · {o.order_no}</Text>
            <Text style={s.muted}>{o.pickup_address} → {o.dropoff_address}</Text>
          </Card>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <View style={{ flex: 1 }}>
      <Text style={[s.muted, { fontSize: 11 }]}>{label}</Text>
      <Text style={{ fontWeight: "700", color: colors.text }}>{value}</Text>
    </View>
  );
}
