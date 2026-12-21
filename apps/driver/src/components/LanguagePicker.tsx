import { Pressable, Text, View } from "react-native";
import { LOCALE_LABELS, LOCALES } from "@se/shared";
import { useI18n } from "../lib/i18n";
import { supabase } from "../lib/supabase";
import { colors } from "./ui";

export function LanguagePicker({ saveToProfile = false }: { saveToProfile?: boolean }) {
  const { locale, setLocale } = useI18n();
  return (
    <View style={{ flexDirection: "row", gap: 8, justifyContent: "center", marginTop: 12 }}>
      {LOCALES.map((l) => (
        <Pressable
          key={l}
          accessibilityRole="button"
          onPress={() => {
            setLocale(l);
            if (saveToProfile) supabase.rpc("se_set_my_locale", { p_locale: l }).then(() => undefined);
          }}
          style={{ paddingHorizontal: 12, paddingVertical: 8, borderRadius: 999, backgroundColor: l === locale ? colors.primary : "#e2e8f0" }}
        >
          <Text style={{ color: l === locale ? "#fff" : colors.text, fontWeight: "600" }}>{LOCALE_LABELS[l]}</Text>
        </Pressable>
      ))}
    </View>
  );
}
