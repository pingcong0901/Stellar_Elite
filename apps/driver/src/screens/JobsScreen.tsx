import { useCallback, useEffect, useState } from "react";
import { Alert, Linking, Modal, Pressable, RefreshControl, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import {
  appleMapsUrl, googleMapsUrl, isActiveTrip, nextDriverStatus, telUrl, wazeUrl, whatsappUrl,
  type NavTarget, type Order, type Vehicle,
} from "@se/shared";
import { Btn, Card, colors, Pill, Row, s, STATUS_COLOR } from "../components/ui";
import { currentPosition } from "../lib/location";
import { useI18n } from "../lib/i18n";
import { errorText, supabase } from "../lib/supabase";
import { fmtTime } from "../lib/format";

const OPEN_STATUSES = ["assigned", "en_route", "arrived", "in_progress"];

export function useMyOpenOrders() {
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const reload = useCallback(async () => {
    setLoading(true);
    const { data, error: err } = await supabase.from("se_orders").select("*").in("status", OPEN_STATUSES).order("pickup_at");
    setLoading(false);
    if (err) setError(errorText(err));
    else { setError(null); setOrders((data ?? []) as Order[]); }
  }, []);
  useEffect(() => {
    reload();
    const id = setInterval(reload, 30_000);
    return () => clearInterval(id);
  }, [reload]);
  return { orders, loading, error, reload };
}

export function JobsScreen({ open }: { open: ReturnType<typeof useMyOpenOrders> }) {
  const { t, locale } = useI18n();
  const [selected, setSelected] = useState<Order | null>(null);
  const current = open.orders.find((o) => isActiveTrip(o.status)) ?? null;
  const upcoming = open.orders.filter((o) => o.id !== current?.id);

  return (
    <SafeAreaView style={{ flex: 1 }} edges={["top"]}>
      <ScrollView contentContainerStyle={{ padding: 16 }} refreshControl={<RefreshControl refreshing={open.loading} onRefresh={open.reload} />}>
        <Text style={[s.h1, { marginBottom: 12 }]}>{t("driver.my_orders")}</Text>
        {open.error && <Text style={s.error}>{t("common.error", { message: open.error })}</Text>}

        {current && (
          <>
            <Text style={s.h2}>{t("driver.current_trip")}</Text>
            <TripCard order={current} highlight onChanged={open.reload} />
          </>
        )}

        <Text style={[s.h2, { marginTop: 8 }]}>{t("driver.upcoming")}</Text>
        {upcoming.length === 0 && !current && <Text style={s.muted}>{t("driver.no_orders")}</Text>}
        {upcoming.map((o) => (
          <Pressable key={o.id} onPress={() => setSelected(o)} accessibilityRole="button">
            <Card>
              <View style={{ flexDirection: "row", justifyContent: "space-between", marginBottom: 6 }}>
                <Text style={{ fontWeight: "700", color: colors.text }}>{fmtTime(o.pickup_at, locale)}</Text>
                <Pill text={t(`status.${o.status}`)} color={STATUS_COLOR[o.status]} />
              </View>
              <Text style={{ color: colors.text }}>{o.pickup_address}</Text>
              <Text style={s.muted}>→ {o.dropoff_address}</Text>
              <Text style={[s.muted, { marginTop: 4 }]}>{o.customer_name} · {t(`vehicle_type.${o.vehicle_type}`)}{o.flight_no ? ` · ✈ ${o.flight_no}` : ""}</Text>
            </Card>
          </Pressable>
        ))}
      </ScrollView>

      <Modal visible={!!selected} animationType="slide" presentationStyle="pageSheet" onRequestClose={() => setSelected(null)}>
        {selected && (
          <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }}>
            <ScrollView contentContainerStyle={{ padding: 16 }}>
              <TripCard order={selected} onChanged={() => { setSelected(null); open.reload(); }} />
              <Btn title={t("common.close")} variant="secondary" onPress={() => setSelected(null)} />
            </ScrollView>
          </SafeAreaView>
        )}
      </Modal>
    </SafeAreaView>
  );
}

function openUrl(url: string) {
  Linking.openURL(url).catch(() => Alert.alert(url));
}

function NavButtons({ target, label }: { target: NavTarget; label: string }) {
  const { t } = useI18n();
  return (
    <View style={{ marginTop: 8 }}>
      <Text style={[s.muted, { marginBottom: 6 }]}>{label}</Text>
      <View style={{ flexDirection: "row", gap: 8 }}>
        <Btn style={{ flex: 1, paddingHorizontal: 4 }} variant="secondary" title="Google" onPress={() => openUrl(googleMapsUrl(target))} />
        <Btn style={{ flex: 1, paddingHorizontal: 4 }} variant="secondary" title="Apple" onPress={() => openUrl(appleMapsUrl(target))} />
        <Btn style={{ flex: 1, paddingHorizontal: 4 }} variant="secondary" title="Waze" onPress={() => openUrl(wazeUrl(target))} />
      </View>
      <Text style={[s.muted, { fontSize: 11, marginTop: 2 }]}>{t("driver.navigate")}</Text>
    </View>
  );
}

export function TripCard({ order, highlight, onChanged }: { order: Order; highlight?: boolean; onChanged: () => void }) {
  const { t, locale } = useI18n();
  const [busy, setBusy] = useState(false);
  const [vehicle, setVehicle] = useState<Vehicle | null>(null);
  const next = nextDriverStatus(order.status);

  useEffect(() => {
    if (!order.vehicle_id) return;
    supabase.from("se_vehicles").select("*").eq("id", order.vehicle_id).maybeSingle().then(({ data }) => setVehicle(data as Vehicle | null));
  }, [order.vehicle_id]);

  // 出发前 / 到达前导航到上车点；客人上车后导航到下车点
  const toDropoff = order.status === "in_progress" || order.status === "arrived";
  const pickup: NavTarget = { address: order.pickup_address, lat: order.pickup_lat, lng: order.pickup_lng };
  const dropoff: NavTarget = { address: order.dropoff_address, lat: order.dropoff_lat, lng: order.dropoff_lng };

  function advance() {
    if (!next) return;
    Alert.alert(t(`action.${next}` as "action.en_route"), t("action.slide_hint"), [
      { text: t("common.cancel"), style: "cancel" },
      {
        text: t("common.confirm"),
        onPress: async () => {
          setBusy(true);
          const pos = await currentPosition();
          const { error } = await supabase.rpc("se_advance_order_status", {
            p_order_id: order.id, p_to_status: next, p_lat: pos?.lat ?? null, p_lng: pos?.lng ?? null, p_note: null,
          });
          setBusy(false);
          if (error) Alert.alert(t("common.error", { message: errorText(error) }));
          else onChanged();
        },
      },
    ]);
  }

  const whatsapp = order.customer_whatsapp || order.customer_phone;
  return (
    <Card style={highlight ? { borderWidth: 2, borderColor: colors.primary } : undefined}>
      <View style={{ flexDirection: "row", justifyContent: "space-between", marginBottom: 8 }}>
        <Text style={{ fontWeight: "700", fontSize: 16, color: colors.text }}>{fmtTime(order.pickup_at, locale)}</Text>
        <Pill text={t(`status.${order.status}`)} color={STATUS_COLOR[order.status]} />
      </View>
      <Row label={t("order.no")} value={order.order_no} />
      <Row label={t("order.customer")} value={`${order.customer_name} · ${order.customer_phone}`} />
      <Row label={t("order.pickup")} value={order.pickup_address} />
      <Row label={t("order.dropoff")} value={order.dropoff_address} />
      <Row label={t("order.vehicle_type")} value={t(`vehicle_type.${order.vehicle_type}`)} />
      <Row label={t("order.vehicle")} value={vehicle ? `${vehicle.plate_no} · ${vehicle.model}` : null} />
      <Row label={`${t("order.passengers")}/${t("order.luggage")}`} value={`${order.passengers} / ${order.luggage}`} />
      <Row label={t("order.flight_no")} value={order.flight_no} />
      <Row label={t("order.notes")} value={order.notes} />

      <View style={{ flexDirection: "row", gap: 8, marginTop: 12 }}>
        <Btn style={{ flex: 1 }} title={`📞 ${t("driver.call")}`} variant="secondary" onPress={() => openUrl(telUrl(order.customer_phone))} />
        <Btn style={{ flex: 1 }} title={`💬 ${t("driver.whatsapp")}`} variant="secondary"
          onPress={() => openUrl(whatsappUrl(whatsapp, `${t("app.name")} ${order.order_no}`))} />
      </View>
      {toDropoff
        ? <NavButtons target={dropoff} label={t("driver.nav_to_dropoff")} />
        : <NavButtons target={pickup} label={t("driver.nav_to_pickup")} />}

      {next && (
        <Btn style={{ marginTop: 14 }} variant={next === "completed" ? "success" : "primary"}
          title={t(`action.${next}` as "action.en_route")} onPress={advance} loading={busy} />
      )}
    </Card>
  );
}
