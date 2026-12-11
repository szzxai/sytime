import type { AppPlatform } from '@sytime/shared';

export {
  APP_PLATFORMS,
  APP_RELEASE_HISTORY,
  IOS_TESTFLIGHT_URL,
  LATEST_ANDROID_RELEASE,
  LATEST_IOS_RELEASE,
  type AndroidAppRelease,
  type AppPlatform,
  type AppRelease,
} from '@sytime/shared';

interface NavigatorLike {
  userAgent?: string;
  platform?: string;
  maxTouchPoints?: number;
  userAgentData?: { platform?: string };
}

export function detectAppPlatform(nav?: NavigatorLike): AppPlatform {
  const source: NavigatorLike | undefined =
    nav ?? (typeof navigator !== 'undefined' ? (navigator as NavigatorLike) : undefined);
  if (!source) return 'other';
  const chPlatform = source.userAgentData?.platform?.toLowerCase() || '';
  const ua = source.userAgent || '';
  const legacyPlatform = (source.platform || '').toLowerCase();
  const touchPoints = source.maxTouchPoints || 0;

  if (
    chPlatform === 'ios' ||
    /iPhone|iPad|iPod/i.test(ua) ||
    ((chPlatform === 'macos' || legacyPlatform === 'macintel' || /Macintosh/i.test(ua)) &&
      touchPoints > 1)
  ) {
    return 'ios';
  }
  if (chPlatform === 'android' || /Android/i.test(ua)) {
    return 'android';
  }
  return 'other';
}
