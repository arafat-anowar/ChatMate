export type MessageType = 'TEXT' | 'PHOTO' | 'VIDEO' | 'FILE' | 'VOICE';

export type MessageStatus =
  | 'PENDING'
  | 'UPLOADING'
  | 'SENT'
  | 'DELIVERED'
  | 'SEEN'
  | 'FAILED'
  | 'DELETED';

export interface ReplyReference {
  id: string;
  senderUid: string;
  senderName: string;
  preview: string;
  type: MessageType;
}

export interface StoredMessage {
  id: string;
  senderUid: string;
  type: MessageType;
  timestamp: number;
  status: MessageStatus;
  isDeleted: boolean;
  expiresAt: number;
  text: string;
  fileName?: string;
  mimeType?: string;
  sizeBytes?: number;
  durationMs?: number;
  thumbnailBase64?: string;
  mediaDataUrl?: string; // Stored locally in IndexedDB only when restored/sent on web
  mediaObjectPath?: string;
  uploadProgress?: number; // 0..1 while uploading encrypted media
  replyTo?: ReplyReference;
}

export interface PartnerPresence {
  online: boolean;
  lastSeen: number;
  typing: boolean;
  typingAt: number;
  displayName?: string;
  photoBase64?: string;
  publicKey?: string;
  ecdhPublicKey?: string;
  webEcdhPublicKey?: string;
  webDevices?: Record<string, { pubKey: string; updatedAt: number }>;
}

export interface MyProfile {
  uid: string;
  email: string;
  displayName: string;
  photoBase64?: string;
}

export interface BackupMetadata {
  lastBackupAt: number;
  lastBackupSizeBytes: number;
  lastBackupMessageCount: number;
}

export interface SyncCheckItem {
  label: string;
  state: 'ok' | 'warn' | 'error';
  detail: string;
}

export interface SyncDiagnostics {
  checkedAt: number;
  items: SyncCheckItem[];
}
