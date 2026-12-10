export type ConnectionType = 'internet' | 'wifi-local';

export interface TargetAppInfo {
  packageName: string;
  name: string;
  category: string;
  version: string;
  isSystemCritical: boolean;
  locked: boolean;
  lockedAt: string | null;
  lockedBy: string | null;
  iconKey: string;
}

export interface DeviceTelemetry {
  id: string;
  name: string;
  model: string;
  androidVersion: string;
  online: boolean;
  connectionType: ConnectionType;
  batteryLevel: number;
  isCharging: boolean;
  networkType: 'Wi-Fi' | '5G' | 'LTE' | 'Offline';
  networkName: string;
  storageUsedGb: number;
  storageTotalGb: number;
  flashlightOn: boolean;
  volumeLevel: number;
  isMuted: boolean;
  screenLocked: boolean;
  isDeviceOwner: boolean;
  hasAccessibilityPermission: boolean;
  hasOverlayPermission: boolean;
  emergencyPinConfigured: boolean;
  pinFailedAttempts: number;
  pinLockoutUntil: number | null;
  activeForegroundApp: string | null;
  pairedAt: string;
  lastSeenAt: string;
  apps: TargetAppInfo[];
}

export interface PairingSession {
  id: string;
  pin: string;
  qrPayload: string;
  qrDataUrl: string;
  status: 'waiting_agent' | 'pending_approval' | 'approved' | 'rejected' | 'expired';
  deviceName?: string;
  model?: string;
  androidVersion?: string;
  connectionType?: ConnectionType;
  createdAt: string;
  expiresAt: string;
}

export interface AuditLogEntry {
  id: string;
  timestamp: string;
  actorType: 'controller' | 'agent' | 'owner_pin' | 'system';
  actorLabel: string;
  deviceId: string | null;
  deviceName: string | null;
  action: string;
  target: string;
  status: 'success' | 'blocked' | 'denied';
  details: string;
}

export interface ActiveSessionInfo {
  id: string;
  role: 'controller' | 'agent';
  label: string;
  deviceId: string | null;
  ip: string;
  createdAt: string;
  lastSeenAt: string;
  activeWs: boolean;
  revoked: boolean;
}

export interface ProjectTreeNode {
  name: string;
  path: string;
  type: 'dir' | 'file';
  size?: number;
  children?: ProjectTreeNode[];
}

export type CommandAction =
  | 'FLASHLIGHT_ON'
  | 'FLASHLIGHT_OFF'
  | 'LOCK_SCREEN'
  | 'RESTART_DEVICE'
  | 'SHUTDOWN_DEVICE'
  | 'VOLUME_UP'
  | 'VOLUME_DOWN'
  | 'VOLUME_MUTE'
  | 'LAUNCH_APP'
  | 'LOCK_APPS'
  | 'UNLOCK_APPS';
