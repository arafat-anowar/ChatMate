// Daily client-side debug counter for Firestore Spark free-tier usage (resets at UTC midnight).
// Free quotas: 50,000 reads/day, 20,000 writes/day, 20,000 deletes/day. Warns at >= 70%.

const STORAGE_KEY = 'chatmate_firestore_quota_v1';

export const FREE_READS_PER_DAY = 50_000;
export const FREE_WRITES_PER_DAY = 20_000;
export const FREE_DELETES_PER_DAY = 20_000;
export const QUOTA_WARN_PCT = 70;

export interface QuotaSnapshot {
  dayKey: string;
  reads: number;
  writes: number;
  deletes: number;
  readsPct: number;
  writesPct: number;
  deletesPct: number;
  isWarning: boolean;
  summaryLine: string;
}

function todayUtcKey(): string {
  return new Date().toISOString().slice(0, 10);
}

function buildSnapshot(dayKey: string, reads: number, writes: number, deletes: number): QuotaSnapshot {
  const readsPct = (reads / FREE_READS_PER_DAY) * 100;
  const writesPct = (writes / FREE_WRITES_PER_DAY) * 100;
  const deletesPct = (deletes / FREE_DELETES_PER_DAY) * 100;
  return {
    dayKey,
    reads,
    writes,
    deletes,
    readsPct,
    writesPct,
    deletesPct,
    isWarning: readsPct >= QUOTA_WARN_PCT || writesPct >= QUOTA_WARN_PCT || deletesPct >= QUOTA_WARN_PCT,
    summaryLine: `R: ${reads}/50k (${readsPct.toFixed(1)}%) · W: ${writes}/20k (${writesPct.toFixed(1)}%) · D: ${deletes}/20k (${deletesPct.toFixed(1)}%)`,
  };
}

export function getQuotaSnapshot(): QuotaSnapshot {
  const today = todayUtcKey();
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as { dayKey?: string; reads?: number; writes?: number; deletes?: number };
      if (parsed.dayKey === today) {
        return buildSnapshot(today, parsed.reads || 0, parsed.writes || 0, parsed.deletes || 0);
      }
    }
  } catch {
    // Ignore storage errors
  }
  return buildSnapshot(today, 0, 0, 0);
}

function increment(field: 'reads' | 'writes' | 'deletes', count: number): QuotaSnapshot {
  if (count <= 0) return getQuotaSnapshot();
  const cur = getQuotaSnapshot();
  const next = {
    dayKey: cur.dayKey,
    reads: cur.reads + (field === 'reads' ? count : 0),
    writes: cur.writes + (field === 'writes' ? count : 0),
    deletes: cur.deletes + (field === 'deletes' ? count : 0),
  };
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  } catch {
    // Ignore storage errors
  }
  return buildSnapshot(next.dayKey, next.reads, next.writes, next.deletes);
}

export function recordFirestoreReads(count = 1): QuotaSnapshot {
  return increment('reads', count);
}

export function recordFirestoreWrites(count = 1): QuotaSnapshot {
  return increment('writes', count);
}

export function recordFirestoreDeletes(count = 1): QuotaSnapshot {
  return increment('deletes', count);
}

export function resetQuotaToday(): QuotaSnapshot {
  const today = todayUtcKey();
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ dayKey: today, reads: 0, writes: 0, deletes: 0 }));
  } catch {
    // Ignore
  }
  return buildSnapshot(today, 0, 0, 0);
}
