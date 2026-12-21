// 与 supabase/migrations 里的枚举、表结构保持一致

export type SeRole = "admin" | "dispatcher" | "finance" | "driver";
export type OrderStatus =
  | "pending"
  | "assigned"
  | "en_route"
  | "arrived"
  | "in_progress"
  | "completed"
  | "cancelled";
export type PaymentStatus = "unpaid" | "partial" | "paid";
export type DriverStatus = "active" | "suspended";
export type VehicleStatus = "active" | "maintenance" | "inactive";
export type VehicleType = "sedan" | "mpv" | "van" | "coach" | "luxury";
export type ExpenseType = "toll" | "fuel" | "parking" | "mileage" | "other";
export type ExpenseStatus = "pending" | "approved" | "rejected";
export type Locale = "zh" | "en" | "ms";

export const ORDER_STATUSES: readonly OrderStatus[] = [
  "pending", "assigned", "en_route", "arrived", "in_progress", "completed", "cancelled",
];
export const VEHICLE_TYPES: readonly VehicleType[] = ["sedan", "mpv", "van", "coach", "luxury"];
export const EXPENSE_TYPES: readonly ExpenseType[] = ["toll", "fuel", "parking", "mileage", "other"];
export const ROLES: readonly SeRole[] = ["admin", "dispatcher", "finance", "driver"];
export const LOCALES: readonly Locale[] = ["zh", "en", "ms"];

export interface Profile {
  id: string;
  full_name: string;
  phone: string | null;
  email: string | null;
  role: SeRole;
  locale: Locale;
  is_active: boolean;
  created_at: string;
}

export interface Driver {
  id: string;
  status: DriverStatus;
  license_no: string | null;
  license_expiry: string | null;
  psv_license_no: string | null;
  psv_license_expiry: string | null;
  id_doc_no: string | null;
  default_vehicle_id: string | null;
  on_duty: boolean;
  on_duty_since: string | null;
  last_lat: number | null;
  last_lng: number | null;
  last_located_at: string | null;
  notes: string | null;
}

export interface Vehicle {
  id: string;
  plate_no: string;
  model: string;
  vehicle_type: VehicleType;
  seats: number;
  color: string | null;
  insurance_expiry: string | null;
  inspection_expiry: string | null;
  road_tax_expiry: string | null;
  status: VehicleStatus;
  notes: string | null;
}

export interface Order {
  id: string;
  order_no: string;
  customer_name: string;
  customer_phone: string;
  customer_whatsapp: string | null;
  pickup_address: string;
  pickup_lat: number | null;
  pickup_lng: number | null;
  dropoff_address: string;
  dropoff_lat: number | null;
  dropoff_lng: number | null;
  pickup_at: string;
  vehicle_type: VehicleType;
  passengers: number;
  luggage: number;
  flight_no: string | null;
  notes: string | null;
  pricing_rule_id: string | null;
  amount_myr: number;
  paid_myr: number;
  payment_status: PaymentStatus;
  status: OrderStatus;
  driver_id: string | null;
  vehicle_id: string | null;
  cancel_reason: string | null;
  completed_at: string | null;
  cancelled_at: string | null;
  created_at: string;
}

export interface OrderStatusLog {
  id: number;
  order_id: string;
  from_status: OrderStatus | null;
  to_status: OrderStatus;
  changed_by: string | null;
  changed_at: string;
  note: string | null;
  lat: number | null;
  lng: number | null;
}

export interface TripExpense {
  id: string;
  driver_id: string;
  order_id: string | null;
  expense_type: ExpenseType;
  amount_myr: number;
  mileage_km: number | null;
  receipt_path: string | null;
  note: string | null;
  incurred_at: string;
  status: ExpenseStatus;
  reviewed_by: string | null;
  reviewed_at: string | null;
  review_note: string | null;
}

export interface PricingRule {
  id: string;
  name: string;
  vehicle_type: VehicleType;
  base_fare_myr: number;
  per_km_myr: number;
  per_hour_myr: number;
  airport_surcharge_myr: number;
  night_surcharge_pct: number;
  min_fare_myr: number;
  is_active: boolean;
  valid_from: string | null;
  valid_to: string | null;
}

export interface DriverSchedule {
  id: string;
  driver_id: string;
  work_date: string;
  start_time: string;
  end_time: string;
  note: string | null;
}
