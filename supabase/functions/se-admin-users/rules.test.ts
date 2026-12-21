import { describe, expect, it } from "vitest";
import { canManage, emptyToNull, validateCreate, validatePassword } from "./rules";

describe("se-admin-users 权限", () => {
  it("管理员管所有角色；调度只能开通 / 停用司机；财务、司机无权", () => {
    expect(canManage("admin", "finance", "create")).toBe(true);
    expect(canManage("admin", "driver", "reset_password")).toBe(true);
    expect(canManage("dispatcher", "driver", "create")).toBe(true);
    expect(canManage("dispatcher", "driver", "set_active")).toBe(true);
    expect(canManage("dispatcher", "driver", "reset_password")).toBe(false);
    expect(canManage("dispatcher", "admin", "create")).toBe(false);
    expect(canManage("finance", "driver", "create")).toBe(false);
    expect(canManage("driver", "driver", "create")).toBe(false);
    expect(canManage(null, "driver", "create")).toBe(false);
  });
});

describe("se-admin-users 参数校验", () => {
  const ok = { email: "d1@example.com", password: "abc12345", full_name: "Driver One", role: "driver" };
  it("合法输入通过", () => {
    expect(validateCreate(ok)).toEqual([]);
    expect(validateCreate({ ...ok, driver: { license_expiry: "2027-01-01", default_vehicle_id: "" } })).toEqual([]);
  });
  it("各种非法输入", () => {
    expect(validateCreate(null)).toEqual(["invalid_body"]);
    expect(validateCreate({ ...ok, email: "x" })).toContain("invalid_email");
    expect(validateCreate({ ...ok, role: "superuser" })).toContain("invalid_role");
    expect(validateCreate({ ...ok, full_name: " " })).toContain("full_name_required");
    expect(validateCreate({ ...ok, role: "finance", driver: {} })).toContain("driver_fields_for_non_driver");
    expect(validateCreate({ ...ok, driver: { license_expiry: "01/01/2027" } })).toContain("invalid_license_expiry");
    expect(validateCreate({ ...ok, driver: { default_vehicle_id: "abc" } })).toContain("invalid_default_vehicle_id");
  });
  it("密码强度", () => {
    expect(validatePassword("short1")).toBe("password_too_short");
    expect(validatePassword("abcdefgh")).toBe("password_too_weak");
    expect(validatePassword("abcdefg1")).toBeNull();
  });
  it("空字符串转 null", () => {
    expect(emptyToNull({ a: "", b: "x", c: null })).toEqual({ a: null, b: "x", c: null });
  });
});
