export type ConnectionType = 'internet' | 'wifi-local';

export type AppLockStatus = 'UNLOCKED' | 'LOCK_PENDING' | 'LOCKED_CONFIRMED' | 'LOCK_FAILED';

export type AppLockMode = 'NONE' | 'ACCESSIBILITY_OVERLAY' | 'DEVICE_OWNER_SUSPEND';

export interface TargetAppInfo {
  packageName: string;
  name: string;
  category: string;
  version: string;
  isSystemCritical: boolean;
  locked: boolean;
  lockStatus: AppLockStatus;
  lockMode: AppLockMode | null;
  lockError: string | null;
  lockedAt: string | null;
  lockedBy: string | null;
  iconKey: string;
}

export interface TelemetryHistoryPoint {
  timestamp: number;
  batteryLevel: number;
  isCharging: boolean;
  storageUsedGb: number;
  storageTotalGb: number;
  storagePercent?: number;
  ramUsedMb: number;
  ramTotalMb: number;
  ramPercent?: number;
  online: boolean;
  networkType: string;
}

export interface CommandFeedback {
  action: string;
  success: boolean;
  message: string;
  timestamp: number;
}

export interface DeviceLocationInfo {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  altitude: number | null;
  speedMps: number | null;
  bearing: number | null;
  provider: string | null;
  updatedAt: string;
}

export interface LocationHistoryPoint {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  timestamp: string;
}

export interface GeofenceZone {
  id: string;
  deviceId: string;
  name: string;
  latitude: number;
  longitude: number;
  radiusMeters: number;
  enabled: boolean;
  alertOnEnter: boolean;
  alertOnExit: boolean;
  lastStatus: 'INSIDE' | 'OUTSIDE' | 'UNKNOWN';
  lastTriggeredAt: string | null;
  createdAt: string;
}

export interface DeviceTelemetry {
  id: string;
  name: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  sdkVersion: number;
  uptimeMs: number;
  agentVersion: string;
  online: boolean;
  connectionType: ConnectionType;
  batteryLevel: number;
  isCharging: boolean;
  batteryHealth: string;
  batteryTempC: number | null;
  chargingSource: string;
  networkType: string;
  networkName: string;
  wifiConnected: boolean;
  mobileDataActive: boolean;
  signalStrengthLevel: number | null;
  networkAvailable: boolean;
  storageUsedGb: number;
  storageAvailableGb: number;
  storageTotalGb: number;
  ramTotalMb: number;
  ramAvailableMb: number;
  ramUsedMb: number;
  flashlightOn: boolean;
  volumeLevel: number;
  isMuted: boolean;
  screenLocked: boolean;
  isDeviceOwner: boolean;
  hasAccessibilityPermission: boolean;
  hasOverlayPermission: boolean;
  hasAdminPermission: boolean;
  hasLocationPermission?: boolean;
  hasBackgroundLocationPermission?: boolean;
  gpsEnabled?: boolean;
  location?: DeviceLocationInfo | null;
  locationHistory?: LocationHistoryPoint[];
  geofences?: GeofenceZone[];
  appLockerActive: boolean;
  enforcementMode: AppLockMode;
  accessibilityStatusReason: string | null;
  activeForegroundApp: string | null;
  emergencyPinConfigured: boolean;
  pinFailedAttempts: number;
  pinLockoutUntil: number | null;
  pairedAt: string;
  lastSeenAt: string;
  lastConnectedAt: string | null;
  lastSyncAt: string | null;
  lastHeartbeatAt: string | null;
  ownerUserId?: string | null;
  ownerName?: string | null;
  monitoringHistory: TelemetryHistoryPoint[];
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
  status: 'success' | 'blocked' | 'denied' | 'pending' | 'failed';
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

export interface UserAccountInfo {
  id: string;
  name: string;
  role: 'admin' | 'operator' | 'member';
  createdAt: string;
  lastLoginAt: string | null;
  registeredVia?: 'admin' | 'apk';
  deviceCount?: number;
  activityCount?: number;
  activeSessions?: number;
  onlineNow?: boolean;
}

export interface ProjectTreeNode {
  name: string;
  path: string;
  type: 'dir' | 'file';
  size?: number;
  children?: ProjectTreeNode[];
}

export interface BackendUpdateStatus {
  mode: 'workspace' | 'wispbyte-runtime';
  needsUpdate: boolean;
  reason: 'local_changes' | 'never_exported' | 'remote_release' | 'up_to_date';
  message: string;
  currentVersion: string;
  currentHash: string;
  lastExportedAt: string | null;
  changedFiles: string[];
  wispbyteArtifactsToReplace: string[];
  remoteVersion: string | null;
  remoteUpdatedAt: string | null;
  remoteNotes: string | null;
  checkedAt: string;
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
  | 'UNLOCK_APPS'
  | 'REQUEST_TELEMETRY'
  | 'REQUEST_GPS_LOCATION'
  | 'OPEN_LOCATION_SETTINGS';
