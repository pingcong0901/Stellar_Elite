import type { OrderStatus } from "./types";

// 与数据库函数 public.se_order_transition_allowed 保持一致（测试里逐对比对）
export const ORDER_TRANSITIONS: ReadonlyArray<readonly [OrderStatus, OrderStatus]> = [
  ["pending", "assigned"],
  ["assigned", "pending"],
  ["assigned", "en_route"],
  ["en_route", "arrived"],
  ["arrived", "in_progress"],
  ["in_progress", "completed"],
  ["pending", "cancelled"],
  ["assigned", "cancelled"],
  ["en_route", "cancelled"],
  ["arrived", "cancelled"],
  ["in_progress", "cancelled"],
];

export function canTransition(from: OrderStatus, to: OrderStatus): boolean {
  return ORDER_TRANSITIONS.some(([f, t]) => f === from && t === to);
}

export const TERMINAL_STATUSES: readonly OrderStatus[] = ["completed", "cancelled"];
export function isTerminal(s: OrderStatus): boolean {
  return TERMINAL_STATUSES.includes(s);
}

/** 司机端主流程 */
export const DRIVER_FLOW: readonly OrderStatus[] = ["assigned", "en_route", "arrived", "in_progress", "completed"];

/** 司机在当前状态下的下一步；没有下一步时返回 null */
export function nextDriverStatus(s: OrderStatus): OrderStatus | null {
  const i = DRIVER_FLOW.indexOf(s);
  if (i < 0 || i === DRIVER_FLOW.length - 1) return null;
  return DRIVER_FLOW[i + 1];
}

/** 司机端「进行中」的订单（当前行程卡片） */
export function isActiveTrip(s: OrderStatus): boolean {
  return s === "en_route" || s === "arrived" || s === "in_progress";
}

/** 后台可以派单 / 改派 */
export function canAssign(s: OrderStatus): boolean {
  return s === "pending" || s === "assigned";
}

/** 后台可以取消 */
export function canCancel(s: OrderStatus): boolean {
  return canTransition(s, "cancelled");
}
