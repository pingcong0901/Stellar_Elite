import * as Location from "expo-location";
import { useEffect, useRef, useState } from "react";
import { supabase } from "./supabase";

/**
 * 上班期间（App 在前台）上报在岗位置：位置变化超过 100 米或每 60 秒一次。
 * M1 只做前台上报；后台持续定位需要 Background Location 权限与审核说明，留到后续里程碑。
 */
export function useDutyLocation(onDuty: boolean, activeOrderId: string | null) {
  const [denied, setDenied] = useState(false);
  const orderRef = useRef(activeOrderId);
  orderRef.current = activeOrderId;

  useEffect(() => {
    if (!onDuty) return;
    let sub: Location.LocationSubscription | null = null;
    let cancelled = false;
    let last = 0;

    (async () => {
      const { status } = await Location.requestForegroundPermissionsAsync();
      if (status !== "granted") {
        setDenied(true);
        return;
      }
      setDenied(false);
      sub = await Location.watchPositionAsync(
        { accuracy: Location.Accuracy.Balanced, distanceInterval: 100, timeInterval: 60_000 },
        (pos) => {
          const now = Date.now();
          if (cancelled || now - last < 15_000) return;
          last = now;
          supabase
            .rpc("se_report_location", {
              p_lat: pos.coords.latitude,
              p_lng: pos.coords.longitude,
              p_accuracy_m: pos.coords.accuracy,
              p_heading: pos.coords.heading,
              p_speed_mps: pos.coords.speed,
              p_order_id: orderRef.current,
            })
            .then(() => undefined);
        },
      );
      if (cancelled) sub.remove();
    })();

    return () => {
      cancelled = true;
      sub?.remove();
    };
  }, [onDuty]);

  return { denied };
}

/** 状态推进时附带当前位置（拿不到就不带） */
export async function currentPosition(): Promise<{ lat: number; lng: number } | null> {
  try {
    const { status } = await Location.getForegroundPermissionsAsync();
    if (status !== "granted") return null;
    const p = await Location.getLastKnownPositionAsync({ maxAge: 120_000 }) ?? await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.Balanced });
    return p ? { lat: p.coords.latitude, lng: p.coords.longitude } : null;
  } catch {
    return null;
  }
}
