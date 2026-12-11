export type AppPlatform = 'ios' | 'android' | 'other';

export const IOS_TESTFLIGHT_URL = 'https://testflight.apple.com/join/WuJtewjt';

export interface AppRelease {
  id: string;
  platform: 'ios' | 'android';
  platformLabel: string;
  version: string;
  versionName?: string;
  versionCode?: number;
  minSdk?: number;
  minSupportedVersionCode?: number;
  forceUpdate?: boolean;
  sha256?: string;
  date: string;
  size?: string;
  requirement: string;
  notes: string;
  href: string;
  downloadName?: string;
  external?: boolean;
  latest?: boolean;
}

export interface AndroidAppRelease extends AppRelease {
  platform: 'android';
  versionName: string;
  versionCode: number;
  minSdk: number;
  downloadName: string;
}

const FIRST_ANDROID_RELEASE: AndroidAppRelease = {
  id: 'android-1.0.1',
  platform: 'android',
  platformLabel: 'Android',
  version: 'v1.0.1',
  versionName: '1.0.1',
  versionCode: 2,
  minSdk: 26,
  date: '2026-11-28',
  size: '3.8 MB',
  requirement: 'Android 8.0 及以上',
  notes: '首个原生 Android 版本',
  href: '/downloads/sytime-android-1.0.1.apk',
  downloadName: 'sytime-android-1.0.1.apk',
};

const PREVIOUS_ANDROID_RELEASE: AndroidAppRelease = {
  ...FIRST_ANDROID_RELEASE,
  id: 'android-1.0.2',
  version: 'v1.0.2',
  versionName: '1.0.2',
  versionCode: 3,
  size: '3.9 MB',
  notes: '更新关于页面成员姓名与头像，包含当前客户端改进',
  href: '/downloads/sytime-android-1.0.2.apk',
  downloadName: 'sytime-android-1.0.2.apk',
};

const DECEMBER_4_ANDROID_RELEASE: AndroidAppRelease = {
  ...PREVIOUS_ANDROID_RELEASE,
  id: 'android-1.0.3',
  version: 'v1.0.3',
  versionName: '1.0.3',
  versionCode: 4,
  size: '3.9 MB',
  date: '2026-12-04',
  notes: '账号系统更新与客户端改进',
  href: '/downloads/sytime-android-1.0.3.apk',
  downloadName: 'sytime-android-1.0.3.apk',
};

const DECEMBER_6_ANDROID_RELEASE: AndroidAppRelease = {
  ...DECEMBER_4_ANDROID_RELEASE,
  id: 'android-1.0.4',
  version: 'v1.0.4',
  versionName: '1.0.4',
  versionCode: 5,
  minSupportedVersionCode: 1,
  forceUpdate: false,
  date: '2026-12-06',
  notes: '客户端维护更新',
  href: '/downloads/sytime-android-1.0.4.apk',
  downloadName: 'sytime-android-1.0.4.apk',
};

export const LATEST_ANDROID_RELEASE: AndroidAppRelease = {
  ...DECEMBER_6_ANDROID_RELEASE,
  id: 'android-1.0.5',
  version: 'v1.0.5',
  versionName: '1.0.5',
  versionCode: 6,
  date: '2026-12-11',
  size: '4.0 MB',
  notes: '更新校园地图与必吃榜，新增应用内检查更新和安装流程',
  href: '/downloads/sytime-android-1.0.5.apk',
  downloadName: 'sytime-android-1.0.5.apk',
  latest: true,
};

export const LATEST_IOS_RELEASE: AppRelease = {
  id: 'ios-testflight',
  platform: 'ios',
  platformLabel: 'iOS / iPadOS',
  version: 'TestFlight',
  date: '持续更新',
  requirement: 'iOS / iPadOS 18 及以上',
  notes: '通过 Apple TestFlight 加入公测',
  href: IOS_TESTFLIGHT_URL,
  external: true,
  latest: true,
};

export const APP_PLATFORMS: AppRelease[] = [LATEST_IOS_RELEASE, LATEST_ANDROID_RELEASE];

export const APP_RELEASE_HISTORY: AppRelease[] = [
  LATEST_ANDROID_RELEASE,
  DECEMBER_6_ANDROID_RELEASE,
  DECEMBER_4_ANDROID_RELEASE,
  PREVIOUS_ANDROID_RELEASE,
  FIRST_ANDROID_RELEASE,
  LATEST_IOS_RELEASE,
];
