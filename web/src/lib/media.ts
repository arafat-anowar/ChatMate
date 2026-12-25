import { appConfig } from '../config';
import { MessageType } from '../types';

export interface PreparedWebMedia {
  type: MessageType;
  bytes: Uint8Array;
  dataUrl: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  durationMs: number;
  thumbnailBase64?: string;
}

export function formatFileSize(bytes?: number): string {
  if (!bytes || bytes <= 0) return 'File';
  const kb = bytes / 1024;
  const mb = kb / 1024;
  return mb >= 1 ? `${mb.toFixed(1)} MB` : `${Math.max(1, Math.round(kb))} KB`;
}

export function formatDuration(ms?: number): string {
  const totalSec = Math.max(0, Math.round((ms || 0) / 1000));
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function fileToDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

export const MAX_IMAGE_TARGET_BYTES = 1_048_576; // ~1 MB budget
export const MAX_VOICE_DURATION_SEC = 300; // 5-minute cap

export async function prepareImageFile(file: File): Promise<PreparedWebMedia> {
  if (file.size > appConfig.maxMediaBytes * 2) {
    throw new Error('Image is too large (max 25 MB after compression).');
  }
  const srcUrl = URL.createObjectURL(file);
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error('Could not decode image.'));
      el.src = srcUrl;
    });

    const maxDim = 1600;
    const scale = Math.min(1, maxDim / Math.max(img.naturalWidth, img.naturalHeight));
    let w = Math.max(1, Math.round(img.naturalWidth * scale));
    let h = Math.max(1, Math.round(img.naturalHeight * scale));

    let canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    let ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('Canvas unavailable.');
    ctx.drawImage(img, 0, 0, w, h);

    // Iteratively compress quality + dimensions toward ~1 MB budget
    let quality = 0.82;
    let compressedBlob: Blob;
    while (true) {
      compressedBlob = await new Promise<Blob>((resolve, reject) => {
        canvas.toBlob(
          (b) => (b ? resolve(b) : reject(new Error('Image compression failed.'))),
          'image/jpeg',
          quality
        );
      });
      if (compressedBlob.size <= MAX_IMAGE_TARGET_BYTES || (quality <= 0.42 && Math.max(w, h) <= 960)) {
        break;
      }
      if (quality > 0.42) {
        quality = Math.max(0.42, Number((quality - 0.1).toFixed(2)));
      } else {
        w = Math.max(320, Math.round(w * 0.8));
        h = Math.max(320, Math.round(h * 0.8));
        const nextCanvas = document.createElement('canvas');
        nextCanvas.width = w;
        nextCanvas.height = h;
        const nextCtx = nextCanvas.getContext('2d');
        if (!nextCtx) break;
        nextCtx.drawImage(canvas, 0, 0, w, h);
        canvas = nextCanvas;
        ctx = nextCtx;
      }
    }
    if (compressedBlob.size > appConfig.maxMediaBytes) {
      throw new Error('Compressed image exceeds the 25 MB limit.');
    }

    // Small thumbnail for relay previews
    const tSize = 140;
    const tScale = Math.min(1, tSize / Math.max(w, h));
    const tc = document.createElement('canvas');
    tc.width = Math.max(1, Math.round(w * tScale));
    tc.height = Math.max(1, Math.round(h * tScale));
    tc.getContext('2d')?.drawImage(canvas, 0, 0, tc.width, tc.height);
    const thumbB64 = tc.toDataURL('image/jpeg', 0.6).split(',')[1];

    const bytes = new Uint8Array(await compressedBlob.arrayBuffer());
    const dataUrl = await fileToDataUrl(compressedBlob);

    return {
      type: 'PHOTO',
      bytes,
      dataUrl,
      fileName: file.name || `photo_${Date.now()}.jpg`,
      mimeType: 'image/jpeg',
      sizeBytes: bytes.length,
      durationMs: 0,
      thumbnailBase64: thumbB64,
    };
  } finally {
    URL.revokeObjectURL(srcUrl);
  }
}

export async function prepareVideoFile(file: File): Promise<PreparedWebMedia> {
  if (file.size > appConfig.maxMediaBytes) {
    throw new Error('Video is larger than the 25 MB limit.');
  }
  const srcUrl = URL.createObjectURL(file);
  let durationMs = 0;
  let thumbnailBase64: string | undefined;
  try {
    const meta = await new Promise<{ durationMs: number; thumb?: string }>((resolve) => {
      const video = document.createElement('video');
      video.preload = 'metadata';
      video.muted = true;
      video.playsInline = true;
      const done = (d: number, thumb?: string) => resolve({ durationMs: d, thumb });
      const timer = window.setTimeout(() => done(0), 2500);
      video.onloadeddata = () => {
        const dur = Number.isFinite(video.duration) ? Math.round(video.duration * 1000) : 0;
        try {
          const w = Math.min(200, video.videoWidth || 200);
          const h = Math.round((w / (video.videoWidth || 1)) * (video.videoHeight || 1)) || 120;
          const canvas = document.createElement('canvas');
          canvas.width = w;
          canvas.height = h;
          canvas.getContext('2d')?.drawImage(video, 0, 0, w, h);
          window.clearTimeout(timer);
          done(dur, canvas.toDataURL('image/jpeg', 0.6).split(',')[1]);
        } catch {
          window.clearTimeout(timer);
          done(dur);
        }
      };
      video.onerror = () => {
        window.clearTimeout(timer);
        done(0);
      };
      video.src = srcUrl;
    });
    durationMs = meta.durationMs;
    thumbnailBase64 = meta.thumb;
  } finally {
    URL.revokeObjectURL(srcUrl);
  }

  const bytes = new Uint8Array(await file.arrayBuffer());
  const dataUrl = await fileToDataUrl(file);
  return {
    type: 'VIDEO',
    bytes,
    dataUrl,
    fileName: file.name || `video_${Date.now()}.mp4`,
    mimeType: file.type || 'video/mp4',
    sizeBytes: bytes.length,
    durationMs,
    thumbnailBase64,
  };
}

export async function prepareGenericFile(file: File): Promise<PreparedWebMedia> {
  if (file.size > appConfig.maxMediaBytes) {
    throw new Error('File is larger than the 25 MB limit.');
  }
  const bytes = new Uint8Array(await file.arrayBuffer());
  const dataUrl = await fileToDataUrl(file);
  return {
    type: 'FILE',
    bytes,
    dataUrl,
    fileName: file.name || `attachment_${Date.now()}`,
    mimeType: file.type || 'application/octet-stream',
    sizeBytes: bytes.length,
    durationMs: 0,
  };
}

export async function prepareVoiceBlob(blob: Blob, durationMs: number): Promise<PreparedWebMedia> {
  if (blob.size > appConfig.maxMediaBytes) {
    throw new Error('Voice message exceeds the 25 MB limit.');
  }
  const bytes = new Uint8Array(await blob.arrayBuffer());
  const mimeType = blob.type || 'audio/webm';
  const ext = mimeType.includes('mp4') ? 'm4a' : mimeType.includes('ogg') ? 'ogg' : 'webm';
  const dataUrl = await fileToDataUrl(blob);
  return {
    type: 'VOICE',
    bytes,
    dataUrl,
    fileName: `voice_${Date.now()}.${ext}`,
    mimeType,
    sizeBytes: bytes.length,
    durationMs: Math.min(MAX_VOICE_DURATION_SEC * 1000, Math.max(400, durationMs)),
  };
}

export async function encryptMediaBytes(
  plainBytes: Uint8Array,
  messageId: string
): Promise<{ encryptedBytes: Uint8Array; mediaKeyBase64: string }> {
  const keyBytes = crypto.getRandomValues(new Uint8Array(32));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await crypto.subtle.importKey('raw', keyBytes.buffer, { name: 'AES-GCM' }, false, ['encrypt']);
  const aad = new TextEncoder().encode(messageId);
  const plainBuf = plainBytes.buffer.slice(plainBytes.byteOffset, plainBytes.byteOffset + plainBytes.byteLength) as ArrayBuffer;
  const ct = new Uint8Array(
    await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData: aad }, key, plainBuf)
  );
  const combined = new Uint8Array(iv.length + ct.length);
  combined.set(iv, 0);
  combined.set(ct, iv.length);
  return { encryptedBytes: combined, mediaKeyBase64: bytesToBase64(keyBytes) };
}

export async function decryptMediaBytes(
  encryptedBytes: Uint8Array,
  mediaKeyBase64: string,
  messageId: string
): Promise<Uint8Array> {
  const binary = atob(mediaKeyBase64);
  const keyBytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) keyBytes[i] = binary.charCodeAt(i);
  const key = await crypto.subtle.importKey('raw', keyBytes.buffer, { name: 'AES-GCM' }, false, ['decrypt']);
  const iv = encryptedBytes.subarray(0, 12);
  const ct = encryptedBytes.subarray(12);
  const aad = new TextEncoder().encode(messageId);
  const ivBuf = iv.buffer.slice(iv.byteOffset, iv.byteOffset + iv.byteLength) as ArrayBuffer;
  const ctBuf = ct.buffer.slice(ct.byteOffset, ct.byteOffset + ct.byteLength) as ArrayBuffer;
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: ivBuf, additionalData: aad },
    key,
    ctBuf
  );
  return new Uint8Array(plain);
}
