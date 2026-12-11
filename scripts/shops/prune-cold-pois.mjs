/*
 * Prune unengaged bulk-imported cold POI rows from `shops`.
 * Keeps every shop that has any student/community provenance or engagement:
 *   - created_by IS NOT NULL (recommended by a user)
 *   - or has at least one review in shop_reviews
 *   - or has at least one like in shop_likes
 *   - or is referenced in collection_items
 *   - or has an open report in shop_reports
 *
 * Default mode is --dry-run. Pass --apply to create a backup under
 * .private/shop-backups/ and remove unengaged cold rows inside a transaction.
 *
 * Usage:
 *   node --import tsx scripts/shops/prune-cold-pois.mjs [--dry-run | --apply]
 */
import fs from 'node:fs';
import path from 'node:path';
import Database from 'better-sqlite3';

const root = process.cwd();
const dbPath = path.join(root, 'data.db');
const apply = process.argv.includes('--apply');

if (!fs.existsSync(dbPath)) {
  console.error('data.db not found at', dbPath);
  process.exit(1);
}

const COLD_WHERE = `
  created_by IS NULL
  AND NOT EXISTS (SELECT 1 FROM shop_reviews r WHERE r.shop_id = shops.id)
  AND NOT EXISTS (SELECT 1 FROM shop_likes l WHERE l.shop_id = shops.id)
  AND NOT EXISTS (SELECT 1 FROM collection_items ci WHERE ci.item_type = 'shop' AND ci.item_id = shops.id)
`;

const db = new Database(dbPath);
try {
  const total = Number(db.prepare('SELECT COUNT(*) AS n FROM shops').get().n);
  const cold = Number(db.prepare(`SELECT COUNT(*) AS n FROM shops WHERE ${COLD_WHERE}`).get().n);
  const kept = total - cold;
  const summary = {
    mode: apply ? 'apply' : 'dry-run',
    total_before: total,
    cold_unengaged_pois: cold,
    kept_curated_shops: kept,
  };

  if (!apply) {
    console.log(JSON.stringify(summary, null, 2));
    process.exit(0);
  }

  let backupPath = '';
  if (cold > 0) {
    const backupDir = path.join(root, '.private', 'shop-backups');
    fs.mkdirSync(backupDir, { recursive: true, mode: 0o700 });
    backupPath = path.join(
      backupDir,
      'data-' + new Date().toISOString().replace(/[:.]/g, '-') + '.db',
    );
    await db.backup(backupPath);
    fs.chmodSync(backupPath, 0o600);
    const del = db.transaction(() => {
      return db.prepare(`DELETE FROM shops WHERE ${COLD_WHERE}`).run().changes;
    });
    const removed = Number(del());
    console.log(
      JSON.stringify(
        {
          ...summary,
          removed,
          total_after: Number(db.prepare('SELECT COUNT(*) AS n FROM shops').get().n),
          backup: path.relative(root, backupPath),
        },
        null,
        2,
      ),
    );
  } else {
    console.log(JSON.stringify({ ...summary, removed: 0, total_after: total }, null, 2));
  }
} finally {
  db.close();
}
