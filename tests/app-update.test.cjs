'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const test = require('node:test');
const { LATEST_ANDROID_RELEASE } = require('../packages/shared/src/appReleases.ts');
const { startApp } = require('./helpers/app-fixture.cjs');

test('Android latest release API serves verified APK metadata, sha256, and ETag revalidation', async () => {
  const app = await startApp('sytime-app-update-');
  try {
    const res = await app.api('/api/app/android/latest');
    assert.equal(res.status, 200);
    assert.equal(res.headers.get('cache-control'), 'private, no-cache');
    const etag = res.headers.get('etag');
    assert.ok(etag, 'response includes ETag header');

    const info = res.data;
    assert.equal(info.platform, 'android');
    assert.equal(info.version_code, LATEST_ANDROID_RELEASE.versionCode);
    assert.equal(info.version_name, LATEST_ANDROID_RELEASE.versionName);
    assert.equal(info.tag, LATEST_ANDROID_RELEASE.version);
    assert.equal(info.download_path, LATEST_ANDROID_RELEASE.href);
    assert.equal(info.file_name, LATEST_ANDROID_RELEASE.downloadName);
    assert.equal(info.min_sdk, LATEST_ANDROID_RELEASE.minSdk);
    assert.equal(typeof info.force_update, 'boolean');
    assert.ok(Number.isInteger(info.size_bytes) && info.size_bytes > 0);
    assert.match(info.sha256, /^[0-9a-f]{64}$/);

    // Conditional request with matching ETag returns 304 Not Modified
    const cachedRes = await fetch(app.base + '/api/app/android/latest', {
      headers: { 'If-None-Match': etag },
    });
    assert.equal(cachedRes.status, 304);

    // Downloading the advertised APK matches size_bytes and sha256 exactly
    const apkRes = await fetch(app.base + info.download_path);
    assert.equal(apkRes.status, 200);
    assert.equal(apkRes.headers.get('content-type'), 'application/vnd.android.package-archive');
    const bytes = Buffer.from(await apkRes.arrayBuffer());
    assert.equal(bytes.length, info.size_bytes);
    const actualSha = crypto.createHash('sha256').update(bytes).digest('hex');
    assert.equal(actualSha, info.sha256);
  } finally {
    await app.stop();
  }
});
