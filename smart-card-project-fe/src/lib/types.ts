export type CardStatus = "ACTIVE" | "LOCKED" | "DISABLED";
export type AuditActorType = "ADMIN_WEB" | "USER_MOBILE" | "SYSTEM";
export type AuditResultStatus = "SUCCESS" | "FAILED";
export type BookStatus = "AVAILABLE" | "OUT_OF_STOCK" | "MAINTENANCE" | "ARCHIVED";
export type BorrowStatus = "BORROWED" | "RETURNED" | "OVERDUE_RETURNED";
export type FineStatus = "NONE" | "UNPAID" | "PAID" | "WAIVED";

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
  disabled?: boolean;
  responseData: string | null;
}

export interface SignatureApduResponse {
  appletAid: string;
  requestApduHex: string;
  responseApduHex: string;
  statusWord: number;
  success: boolean;
  signatureBase64: string | null;
}

export interface CardPublicKeyResponse {
  cardUid: string;
  algorithm: string;
  publicKeyBase64: string | null;
  fingerprint: string | null;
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

export interface BookResponse {
  id: string;
  bookCode: string;
  title: string;
  author: string;
  category: string;
  totalQuantity: number;
  availableQuantity: number;
  status: BookStatus;
  createdAt: string;
  updatedAt: string;
}

export interface BookRequest {
  bookCode: string;
  title: string;
  author: string;
  category: string;
  totalQuantity: number;
  status?: BookStatus;
}

export interface BorrowRecordResponse {
  id: string;
  cardUid: string;
  bookCode: string;
  bookTitle: string;
  bookAuthor: string;
  status: BorrowStatus;
  borrowedAt: string;
  dueDate: string;
  returnedAt: string | null;
  renewalCount: number;
  maxRenewals: number;
  overdueDays: number;
  fineAmount: number;
  fineStatus: FineStatus;
  borrowPayload: string;
  borrowSignatureB64: string;
  returnPayload: string | null;
  returnSignatureB64: string | null;
  signatureVerified: boolean;
}

export interface LoanChallengeResponse {
  challengeId: string;
  action: string;
  cardUid: string;
  targetRef: string;
  nonce: string;
  canonicalPayload: string;
  expiresAt: string;
  publicKeyFingerprint: string | null;
}

export interface LoanTransactionResponse {
  loan: BorrowRecordResponse;
  rsaAlgorithm: string;
  publicKeyFingerprint: string | null;
  canonicalPayload: string;
  signatureBase64: string;
  signatureVerified: boolean;
  verifyPinApdu: SimulatorStatusResponse | null;
  signApdu: SignatureApduResponse | null;
}

export interface CardStatusResponse {
  cardUid: string;
  status: CardStatus;
  pinAttemptsRemaining: number;
  maxPinAttempts: number;
  usable: boolean;
  lockedAt: string | null;
}

export interface VerifyPinResponse {
  cardUid: string;
  status: CardStatus;
  pinAttemptsRemaining: number;
  maxPinAttempts: number;
  profile: CardProfilePayload;
  avatarBase64: string | null;
  avatarContentType: string | null;
  updatedAt: string;
}

export interface UpdateProfileByUserRequest {
  pin: string;
  fullName: string;
  dateOfBirth: string;
  studentId: string;
  email: string;
  avatarBase64?: string | null;
  avatarContentType?: string | null;
  removeAvatar: boolean;
}
