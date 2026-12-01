export type CardStatus = "ACTIVE" | "LOCKED" | "DISABLED";
export type AuditActorType = "ADMIN_WEB" | "USER_MOBILE" | "SYSTEM";
export type AuditResultStatus = "SUCCESS" | "FAILED";

export interface AdminLoginResponse {
  accessToken: string;
  tokenType: string;
  expiresInMs: number;
  username: string;
  fullName: string;
  role: string;
}

export interface AdminStatsResponse {
  totalCards: number;
  activeCards: number;
  lockedCards: number;
  disabledCards: number;
}

export interface CardProfilePayload {
  readerCode: string;
  fullName: string;
  dateOfBirth: string;
  studentId: string;
  email: string;
}

export interface AdminCardSummaryResponse {
  id: string;
  cardUid: string;
  status: CardStatus;
  pinAttemptsRemaining: number;
  maxPinAttempts: number;
  hasAvatar: boolean;
  lockedAt: string | null;
  deletedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AdminCardDetailResponse {
  id: string;
  cardUid: string;
  status: CardStatus;
  pinAttemptsRemaining: number;
  maxPinAttempts: number;
  profile: CardProfilePayload;
  avatarBase64: string | null;
  avatarContentType: string | null;
  lockedAt: string | null;
  deletedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AuditLogResponse {
  id: string;
  cardId: string | null;
  cardUid: string | null;
  actorType: AuditActorType;
  actorId: string | null;
  action: string;
  resultStatus: AuditResultStatus;
  detail: string | null;
  clientIp: string | null;
  createdAt: string;
}

export interface PagedResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface SimulatorStatusResponse {
  operation: string;
  appletAid: string;
  installedOnSimulator: boolean;
  requestApduHex: string;
  responseApduHex: string;
  statusWord: number;
  triesRemaining: number;
  success: boolean;
  blocked: boolean;
  responseData: string | null;
}

export interface CreateCardRequest {
  cardUid: string;
  pin: string;
  readerCode: string;
  fullName: string;
  dateOfBirth: string;
  studentId: string;
  email: string;
  avatarBase64?: string | null;
  avatarContentType?: string | null;
}

export interface UpdateCardByAdminRequest {
  readerCode: string;
  fullName: string;
  dateOfBirth: string;
  studentId: string;
  email: string;
  avatarBase64?: string | null;
  avatarContentType?: string | null;
  removeAvatar: boolean;
}
