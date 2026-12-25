// Parses Meta / Instagram JSON export folders (message_1.json, message_2.json, ...)
// Automatically fixes Meta's Latin-1 encoded UTF-8 strings (Bangla text & emojis render properly).

import { StoredMessage } from '../types';

export interface ParsedInstagramBundle {
  participants: string[];
  rawMessages: Array<{
    senderName: string;
    timestampMs: number;
    text: string;
    type: StoredMessage['type'];
    fileName?: string;
  }>;
}

/** Fixes Instagram's mojibake where UTF-8 bytes are stored as Latin-1 chars inside JSON strings. */
export function decodeInstagramText(value?: string): string {
  if (!value) return '';
  try {
    const bytes = new Uint8Array(value.length);
    for (let i = 0; i < value.length; i++) {
      const code = value.charCodeAt(i);
      if (code > 255) return value; // Already real Unicode
      bytes[i] = code;
    }
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return value;
  }
}

function quickHash(input: string): string {
  let h = 2166136261;
  for (let i = 0; i < input.length; i++) {
    h ^= input.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return (h >>> 0).toString(36);
}

export async function parseInstagramExportFiles(files: FileList | File[]): Promise<ParsedInstagramBundle> {
  const arr = Array.from(files).filter((f) => {
    const lower = f.name.toLowerCase();
    return lower.endsWith('.json') && (lower.startsWith('message') || arrLooksLikeMessageFile(f));
  });
  if (arr.length === 0) {
    throw new Error('No message_*.json files found in the selected folder.');
  }

  const participantSet = new Set<string>();
  const rawMessages: ParsedInstagramBundle['rawMessages'] = [];

  for (const file of arr) {
    let parsed: {
      participants?: Array<{ name?: string }>;
      messages?: Array<{
        sender_name?: string;
        timestamp_ms?: number;
        content?: string;
        photos?: Array<{ uri?: string }>;
        videos?: Array<{ uri?: string }>;
        audio_files?: Array<{ uri?: string }>;
        share?: { link?: string; share_text?: string };
      }>;
    };
    try {
      parsed = JSON.parse(await file.text());
    } catch {
      continue;
    }
    if (!Array.isArray(parsed.messages)) continue;

    for (const p of parsed.participants || []) {
      const name = decodeInstagramText(p.name).trim();
      if (name) participantSet.add(name);
    }

    for (const msg of parsed.messages) {
      const senderName = decodeInstagramText(msg.sender_name).trim() || 'Unknown';
      participantSet.add(senderName);
      const timestampMs = Number(msg.timestamp_ms || 0);
      if (!timestampMs) continue;

      const content = decodeInstagramText(msg.content).trim();
      if (content) {
        rawMessages.push({ senderName, timestampMs, text: content, type: 'TEXT' });
      } else if (msg.photos && msg.photos.length > 0) {
        const uri = msg.photos[0].uri || '';
        const fileName = uri.split('/').pop() || 'photo.jpg';
        rawMessages.push({ senderName, timestampMs, text: '📷 Photo', type: 'TEXT', fileName });
      } else if (msg.videos && msg.videos.length > 0) {
        const uri = msg.videos[0].uri || '';
        const fileName = uri.split('/').pop() || 'video.mp4';
        rawMessages.push({ senderName, timestampMs, text: '🎥 Video', type: 'TEXT', fileName });
      } else if (msg.audio_files && msg.audio_files.length > 0) {
        const uri = msg.audio_files[0].uri || '';
        const fileName = uri.split('/').pop() || 'voice.mp4';
        rawMessages.push({ senderName, timestampMs, text: '🎤 Voice message', type: 'TEXT', fileName });
      } else if (msg.share?.share_text || msg.share?.link) {
        const shareTxt = [decodeInstagramText(msg.share.share_text), msg.share.link]
          .filter(Boolean)
          .join('\n');
        rawMessages.push({ senderName, timestampMs, text: shareTxt, type: 'TEXT' });
      }
    }
  }

  rawMessages.sort((a, b) => a.timestampMs - b.timestampMs);
  if (rawMessages.length === 0) {
    throw new Error('No readable messages found inside the selected JSON files.');
  }

  return {
    participants: Array.from(participantSet),
    rawMessages,
  };
}

function arrLooksLikeMessageFile(file: File): boolean {
  const path = ((file as File & { webkitRelativePath?: string }).webkitRelativePath || file.name).toLowerCase();
  return path.includes('inbox') && path.endsWith('.json');
}

export function convertInstagramBundleToMessages(
  bundle: ParsedInstagramBundle,
  myInstagramName: string,
  myUid: string,
  partnerUid: string
): StoredMessage[] {
  const seen = new Set<string>();
  const out: StoredMessage[] = [];
  const expiresAt = Date.now() + 7 * 24 * 60 * 60 * 1000;

  for (let i = 0; i < bundle.rawMessages.length; i++) {
    const m = bundle.rawMessages[i];
    const senderUid = m.senderName === myInstagramName ? myUid : partnerUid;
    const baseKey = `${m.timestampMs}_${m.senderName}_${m.text.slice(0, 48)}`;
    let id = `ig_${m.timestampMs}_${quickHash(baseKey)}`;
    let suffix = 1;
    while (seen.has(id)) {
      id = `ig_${m.timestampMs}_${quickHash(baseKey)}_${suffix++}`;
    }
    seen.add(id);

    out.push({
      id,
      senderUid,
      type: 'TEXT',
      timestamp: m.timestampMs,
      status: 'SEEN',
      isDeleted: false,
      expiresAt,
      text: m.text,
      fileName: m.fileName,
    });
  }
  return out;
}
