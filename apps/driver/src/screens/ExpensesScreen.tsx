import * as ImagePicker from "expo-image-picker";
import { useCallback, useEffect, useState } from "react";
import { Alert, Image, Pressable, RefreshControl, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { EXPENSE_TYPES, formatMYR, type ExpenseType, type Order, type TripExpense } from "@se/shared";
import { Btn, Card, colors, Field, Pill, s, STATUS_COLOR } from "../components/ui";
import { useAuth } from "../lib/auth";
import { fmtTime } from "../lib/format";
import { useI18n } from "../lib/i18n";
import { errorText, supabase } from "../lib/supabase";

export function ExpensesScreen() {
  const { t, locale } = useI18n();
  const { session } = useAuth();
  const uid = session!.user.id;
  const [list, setList] = useState<TripExpense[]>([]);
  const [orders, setOrders] = useState<Pick<Order, "id" | "order_no" | "pickup_at">[]>([]);
  const [loading, setLoading] = useState(false);

  const [type, setType] = useState<ExpenseType>("toll");
  const [amount, setAmount] = useState("");
  const [mileage, setMileage] = useState("");
  const [note, setNote] = useState("");
  const [orderId, setOrderId] = useState<string | null>(null);
  const [photo, setPhoto] = useState<ImagePicker.ImagePickerAsset | null>(null);
  const [busy, setBusy] = useState(false);

  const reload = useCallback(async () => {
    setLoading(true);
    const since = new Date(Date.now() - 14 * 86_400_000).toISOString();
    const [e, o] = await Promise.all([
      supabase.from("se_trip_expenses").select("*").order("incurred_at", { ascending: false }).limit(100),
      supabase.from("se_orders").select("id,order_no,pickup_at").gte("pickup_at", since).neq("status", "cancelled").order("pickup_at", { ascending: false }).limit(20),
    ]);
    setLoading(false);
    setList((e.data ?? []) as TripExpense[]);
    setOrders((o.data ?? []) as typeof orders);
  }, []);
  useEffect(() => { reload(); }, [reload]);

  async function pick(camera: boolean) {
    const perm = camera ? await ImagePicker.requestCameraPermissionsAsync() : await ImagePicker.requestMediaLibraryPermissionsAsync();
    if (!perm.granted) return;
    const opts: ImagePicker.ImagePickerOptions = { mediaTypes: ["images"], quality: 0.6, allowsEditing: false };
    const res = camera ? await ImagePicker.launchCameraAsync(opts) : await ImagePicker.launchImageLibraryAsync(opts);
    if (!res.canceled && res.assets[0]) setPhoto(res.assets[0]);
  }

  async function submit() {
    const amt = Number(amount || 0);
    if (!Number.isFinite(amt) || amt < 0 || (type !== "mileage" && amt <= 0)) {
      Alert.alert(t("common.required"), t("driver.expense_amount"));
      return;
    }
    setBusy(true);
    try {
      let receipt_path: string | null = null;
      if (photo) {
        const ext = photo.mimeType === "image/png" ? "png" : "jpg";
        receipt_path = `${uid}/${Date.now()}.${ext}`;
        const body = await (await fetch(photo.uri)).arrayBuffer();
        const up = await supabase.storage.from("se_receipts").upload(receipt_path, body, {
          contentType: photo.mimeType ?? "image/jpeg",
          upsert: false,
        });
        if (up.error) throw up.error;
      }
      const { error } = await supabase.from("se_trip_expenses").insert({
        driver_id: uid,
        order_id: orderId,
        expense_type: type,
        amount_myr: amt,
        mileage_km: mileage ? Number(mileage) : null,
        note: note.trim() || null,
        receipt_path,
      });
      if (error) throw error;
      setAmount(""); setMileage(""); setNote(""); setPhoto(null); setOrderId(null);
      Alert.alert(t("common.saved"));
      reload();
    } catch (e) {
      Alert.alert(t("common.error", { message: errorText(e) }));
    } finally {
      setBusy(false);
    }
  }

  const chip = (active: boolean) => ({
    paddingHorizontal: 12, paddingVertical: 7, borderRadius: 999, backgroundColor: active ? colors.primary : "#e2e8f0",
  });

  return (
    <SafeAreaView style={{ flex: 1 }} edges={["top"]}>
      <ScrollView contentContainerStyle={{ padding: 16 }} keyboardShouldPersistTaps="handled"
        refreshControl={<RefreshControl refreshing={loading} onRefresh={reload} />}>
        <Text style={[s.h1, { marginBottom: 12 }]}>{t("driver.expenses")}</Text>
        <Card>
          <Text style={s.h2}>{t("driver.new_expense")}</Text>
          <Text style={s.label}>{t("driver.expense_type")}</Text>
          <View style={{ flexDirection: "row", flexWrap: "wrap", gap: 8, marginBottom: 12 }}>
            {EXPENSE_TYPES.map((x) => (
              <Pressable key={x} onPress={() => setType(x)} style={chip(type === x)} accessibilityRole="button">
                <Text style={{ color: type === x ? "#fff" : colors.text }}>{t(`expense.${x}`)}</Text>
              </Pressable>
            ))}
          </View>
          <Field label={t("driver.expense_amount")} value={amount} onChangeText={setAmount} keyboardType="decimal-pad" />
          {(type === "mileage" || type === "fuel") && (
            <Field label={t("driver.mileage_km")} value={mileage} onChangeText={setMileage} keyboardType="decimal-pad" />
          )}
          <Text style={s.label}>{t("driver.related_order")}</Text>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} style={{ marginBottom: 12 }}>
            <Pressable onPress={() => setOrderId(null)} style={[chip(orderId === null), { marginRight: 8 }]}>
              <Text style={{ color: orderId === null ? "#fff" : colors.text }}>{t("common.none")}</Text>
            </Pressable>
            {orders.map((o) => (
              <Pressable key={o.id} onPress={() => setOrderId(o.id)} style={[chip(orderId === o.id), { marginRight: 8 }]}>
                <Text style={{ color: orderId === o.id ? "#fff" : colors.text }}>{o.order_no} · {fmtTime(o.pickup_at, locale)}</Text>
              </Pressable>
            ))}
          </ScrollView>
          <Field label={t("common.note")} value={note} onChangeText={setNote} />
          <Text style={s.label}>{t("driver.receipt")}</Text>
          <View style={{ flexDirection: "row", gap: 8, marginBottom: 12 }}>
            <Btn style={{ flex: 1 }} variant="secondary" title={`📷 ${t("driver.take_photo")}`} onPress={() => pick(true)} />
            <Btn style={{ flex: 1 }} variant="secondary" title={`🖼 ${t("driver.pick_photo")}`} onPress={() => pick(false)} />
          </View>
          {photo && <Image source={{ uri: photo.uri }} style={{ width: "100%", height: 160, borderRadius: 10, marginBottom: 12 }} resizeMode="cover" />}
          <Btn title={t("driver.submit")} onPress={submit} loading={busy} />
        </Card>

        {list.map((e) => (
          <Card key={e.id}>
            <View style={{ flexDirection: "row", justifyContent: "space-between" }}>
              <Text style={{ fontWeight: "700", color: colors.text }}>{t(`expense.${e.expense_type}`)} · {formatMYR(e.amount_myr, locale)}</Text>
              <Pill text={t(`expense_status.${e.status}`)} color={STATUS_COLOR[e.status] ?? colors.muted} />
            </View>
            <Text style={s.muted}>{fmtTime(e.incurred_at, locale)}{e.mileage_km != null ? ` · ${e.mileage_km} km` : ""}{e.receipt_path ? " · 🧾" : ""}</Text>
            {e.note && <Text style={{ color: colors.text, marginTop: 4 }}>{e.note}</Text>}
            {e.review_note && <Text style={[s.muted, { marginTop: 4 }]}>{e.review_note}</Text>}
          </Card>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}
