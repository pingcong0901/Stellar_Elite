// 司机端 Expo 配置。签名与包名可用环境变量覆盖；不含任何密钥。
import fs from "node:fs";
import path from "node:path";
import type { ConfigContext, ExpoConfig } from "expo/config";
// @expo/plist 随 expo 一起安装，用来读取仓库里的 PrivacyInfo.xcprivacy（唯一来源）
// eslint-disable-next-line @typescript-eslint/no-require-imports
const plist = require("@expo/plist");

const APPLE_TEAM_ID = process.env.SE_IOS_TEAM_ID ?? "77LZWATM28";
const BUNDLE_ID = process.env.SE_IOS_BUNDLE_ID ?? "com.stellartechstudio.stellarelite.driver";
const ANDROID_PACKAGE = process.env.SE_ANDROID_PACKAGE ?? "com.stellartechstudio.stellarelite.driver";
const BUILD_NUMBER = process.env.SE_IOS_BUILD_NUMBER ?? "1";

const privacyManifest = plist.default
  ? plist.default.parse(fs.readFileSync(path.join(__dirname, "ios-support/PrivacyInfo.xcprivacy"), "utf8"))
  : plist.parse(fs.readFileSync(path.join(__dirname, "ios-support/PrivacyInfo.xcprivacy"), "utf8"));

export default ({ config }: ConfigContext): ExpoConfig => ({
  ...config,
  name: "Stellar Elite Driver",
  slug: "stellar-elite-driver",
  scheme: "stellarelitedriver",
  version: "1.0.0",
  orientation: "portrait",
  userInterfaceStyle: "light",
  ios: {
    bundleIdentifier: BUNDLE_ID,
    buildNumber: BUILD_NUMBER,
    appleTeamId: APPLE_TEAM_ID,
    supportsTablet: false,
    infoPlist: {
      ITSAppUsesNonExemptEncryption: false,
      CFBundleDisplayName: "星域臻旅司机",
      NSLocationWhenInUseUsageDescription:
        "上班期间上报在岗位置，便于调度派单 / Your location is shared with dispatch while you are on duty.",
      NSCameraUsageDescription: "拍摄费用凭证 / Take photos of expense receipts.",
      NSPhotoLibraryUsageDescription: "选择费用凭证照片 / Choose receipt photos.",
      CFBundleLocalizations: ["zh-Hans", "en", "ms"],
    },
    privacyManifests: privacyManifest,
  },
  android: {
    package: ANDROID_PACKAGE,
    versionCode: Number(BUILD_NUMBER) || 1,
    permissions: ["ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "CAMERA"],
  },
  plugins: [
    [
      "expo-location",
      { locationWhenInUsePermission: "上班期间上报在岗位置 / Location is shared with dispatch while on duty." },
    ],
    [
      "expo-image-picker",
      {
        photosPermission: "选择费用凭证照片 / Choose receipt photos.",
        cameraPermission: "拍摄费用凭证 / Take photos of expense receipts.",
      },
    ],
    "expo-localization",
  ],
  extra: {
    // 构建时由 EXPO_PUBLIC_SUPABASE_URL / EXPO_PUBLIC_SUPABASE_ANON_KEY 注入（见 .env.example）
  },
});
