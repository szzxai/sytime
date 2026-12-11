const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { setPublicRevalidateHeaders } = require('../http-cache');
const { LATEST_ANDROID_RELEASE } = require('../../../../packages/shared/src/appReleases.ts');

function resolveDownloadFile(root, downloadPath) {
  if (typeof downloadPath !== 'string' || !downloadPath.startsWith('/downloads/')) return null;
  const rel = downloadPath.slice('/downloads/'.length);
  if (!rel || rel.includes('..') || rel.includes('\\') || rel.includes('\0')) return null;
  const candidates = [
    path.join(root, 'apps/web/dist/downloads'),
    path.join(root, 'apps/web/public/downloads'),
  ];
  for (const baseDir of candidates) {
    const resolvedBase = path.resolve(baseDir);
    const prefix = resolvedBase.endsWith(path.sep) ? resolvedBase : resolvedBase + path.sep;
    const target = path.resolve(resolvedBase, rel);
    if (!target.startsWith(prefix)) continue;
    try {
      const stat = fs.statSync(target);
      if (stat.isFile()) return { filePath: target, stat };
    } catch {
      // Try next candidate directory.
    }
  }
  return null;
}

module.exports = function mountAppUpdateRoutes(app, services) {
  const { root } = services;
  const fileHashCache = new Map();

  async function readApkMetadata(release) {
    const found = resolveDownloadFile(root, release.href);
    if (!found) {
      return {
        sizeBytes: null,
        sha256: release.sha256 || null,
      };
    }
    const { filePath, stat } = found;
    const cached = fileHashCache.get(filePath);
    if (cached && cached.mtimeMs === stat.mtimeMs && cached.size === stat.size) {
      return {
        sizeBytes: cached.size,
        sha256: release.sha256 || cached.sha256,
      };
    }
    const sha256 =
      release.sha256 ||
      (await new Promise((resolve, reject) => {
        const hash = crypto.createHash('sha256');
        const stream = fs.createReadStream(filePath);
        stream.on('data', (chunk) => hash.update(chunk));
        stream.on('end', () => resolve(hash.digest('hex')));
        stream.on('error', reject);
      }));
    fileHashCache.set(filePath, { mtimeMs: stat.mtimeMs, size: stat.size, sha256 });
    return { sizeBytes: stat.size, sha256 };
  }

  app.get('/api/app/android/latest', async (c) => {
    setPublicRevalidateHeaders(c, false);
    const release = LATEST_ANDROID_RELEASE;
    const meta = await readApkMetadata(release);
    return c.json({
      platform: 'android',
      version_code: release.versionCode,
      version_name: release.versionName,
      tag: release.version,
      published_at: release.date,
      notes: release.notes,
      requirement: release.requirement,
      min_sdk: release.minSdk,
      download_path: release.href,
      file_name: release.downloadName || path.basename(release.href),
      size_label: release.size || '',
      size_bytes: meta.sizeBytes,
      sha256: meta.sha256,
      min_supported_version_code: release.minSupportedVersionCode ?? 1,
      force_update: Boolean(release.forceUpdate),
    });
  });
};
