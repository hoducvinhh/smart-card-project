import { clearAdminSession, getAdminToken } from "./auth";
import type {
  AdminCardDetailResponse,
  AdminCardSummaryResponse,
  AdminLoginResponse,
  AdminStatsResponse,
  AuditActorType,
  AuditLogResponse,
  AuditResultStatus,
  BookRequest,
  BookResponse,
  BookStatus,
  BorrowRecordResponse,
  BorrowStatus,
  CardPublicKeyResponse,
  CardStatus,
  CardStatusResponse,
  CreateCardRequest,
  FineStatus,
  LoanChallengeResponse,
  LoanTransactionResponse,
  PagedResponse,
  SimulatorStatusResponse,
  UpdateCardByAdminRequest,
  UpdateProfileByUserRequest,
  VerifyPinResponse,
} from "./types";

const BASE_URL = (process.env.NEXT_PUBLIC_API_URL || "").replace(/\/$/, "");

export class ApiClientError extends Error {
  status: number;
  code: string;
  remainingAttempts?: number | null;
  fieldErrors?: Record<string, string>;

  constructor(
    status: number,
    code: string,
    message: string,
    fieldErrors?: Record<string, string>,
    remainingAttempts?: number | null
  ) {
    super(message);
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
    this.remainingAttempts = remainingAttempts;
  }
}

async function apiFetch<T>(path: string, options: RequestInit = {}, requireAuth = true): Promise<T> {
  const headers = new Headers(options.headers);
  if (options.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (requireAuth) {
    const token = getAdminToken();
    if (token) {
      headers.set("Authorization", `Bearer ${token}`);
    }
  }

  const res = await fetch(`${BASE_URL}${path}`, {
    ...options,
    headers,
    cache: "no-store",
  });

  if (res.status === 401 && requireAuth) {
    clearAdminSession();
    if (typeof window !== "undefined") {
      window.dispatchEvent(new Event("smartcard:unauthorized"));
    }
  }

  const text = await res.text();
  const data = text ? JSON.parse(text) : null;

  if (!res.ok) {
    throw new ApiClientError(
      res.status,
      data?.code || "API_ERROR",
      data?.message || `Request failed with status ${res.status}`,
      data?.fieldErrors,
      data?.remainingAttempts
    );
  }

  return data as T;
}

export const adminApi = {
  login(username: string, password: string) {
    return apiFetch<AdminLoginResponse>(
      "/api/v1/admin/auth/login",
      {
        method: "POST",
        body: JSON.stringify({ username, password }),
      },
      false
    );
  },

  getStats() {
    return apiFetch<AdminStatsResponse>("/api/v1/admin/cards/stats");
  },

  listCards(params: {
    keyword?: string;
    status?: CardStatus | "";
    includeDeleted?: boolean;
    page?: number;
    size?: number;
  }) {
    const q = new URLSearchParams();
    if (params.keyword?.trim()) q.set("keyword", params.keyword.trim());
    if (params.status) q.set("status", params.status);
    if (params.includeDeleted) q.set("includeDeleted", "true");
    q.set("page", String(params.page ?? 0));
    q.set("size", String(params.size ?? 10));
    return apiFetch<PagedResponse<AdminCardSummaryResponse>>(`/api/v1/admin/cards?${q.toString()}`);
  },

  createCard(payload: CreateCardRequest) {
    return apiFetch<AdminCardDetailResponse>("/api/v1/admin/cards", {
      method: "POST",
      body: JSON.stringify(payload),
    });
  },

  getCardDetail(cardUid: string) {
    return apiFetch<AdminCardDetailResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}`);
  },

  updateCard(cardUid: string, payload: UpdateCardByAdminRequest) {
    return apiFetch<AdminCardDetailResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}`, {
      method: "PUT",
      body: JSON.stringify(payload),
    });
  },

  softDeleteCard(cardUid: string) {
    return apiFetch<AdminCardSummaryResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}`, {
      method: "DELETE",
    });
  },

  restoreCard(cardUid: string) {
    return apiFetch<AdminCardSummaryResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/restore`, {
      method: "POST",
    });
  },

  lockCard(cardUid: string) {
    return apiFetch<AdminCardSummaryResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/lock`, {
      method: "POST",
    });
  },

  unblockCard(cardUid: string) {
    return apiFetch<AdminCardSummaryResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/unblock`, {
      method: "POST",
    });
  },

  resetPin(cardUid: string, newPin: string) {
    return apiFetch<AdminCardSummaryResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/reset-pin`, {
      method: "POST",
      body: JSON.stringify({ newPin }),
    });
  },

  getSimulatorStatus(cardUid: string) {
    return apiFetch<SimulatorStatusResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/simulator`);
  },

  getCardPublicKey(cardUid: string) {
    return apiFetch<CardPublicKeyResponse>(`/api/v1/admin/cards/${encodeURIComponent(cardUid)}/public-key`);
  },

  listBooks(params: { keyword?: string; category?: string; status?: BookStatus | ""; page?: number; size?: number }) {
    const q = new URLSearchParams();
    if (params.keyword?.trim()) q.set("keyword", params.keyword.trim());
    if (params.category?.trim()) q.set("category", params.category.trim());
    if (params.status) q.set("status", params.status);
    q.set("page", String(params.page ?? 0));
    q.set("size", String(params.size ?? 20));
    return apiFetch<PagedResponse<BookResponse>>(`/api/v1/books?${q.toString()}`, {}, false);
  },

  createBook(payload: BookRequest) {
    return apiFetch<BookResponse>("/api/v1/admin/books", {
      method: "POST",
      body: JSON.stringify(payload),
    });
  },

  updateBook(bookCode: string, payload: BookRequest) {
    return apiFetch<BookResponse>(`/api/v1/admin/books/${encodeURIComponent(bookCode)}`, {
      method: "PUT",
      body: JSON.stringify(payload),
    });
  },

  archiveBook(bookCode: string) {
    return apiFetch<void>(`/api/v1/admin/books/${encodeURIComponent(bookCode)}`, {
      method: "DELETE",
    });
  },

  listLoans(params: {
    cardUid?: string;
    bookCode?: string;
    status?: BorrowStatus | "";
    fineStatus?: FineStatus | "";
    page?: number;
    size?: number;
  }) {
    const q = new URLSearchParams();
    if (params.cardUid?.trim()) q.set("cardUid", params.cardUid.trim());
    if (params.bookCode?.trim()) q.set("bookCode", params.bookCode.trim());
    if (params.status) q.set("status", params.status);
    if (params.fineStatus) q.set("fineStatus", params.fineStatus);
    q.set("page", String(params.page ?? 0));
    q.set("size", String(params.size ?? 20));
    return apiFetch<PagedResponse<BorrowRecordResponse>>(`/api/v1/admin/loans?${q.toString()}`);
  },

  markFinePaid(loanId: string) {
    return apiFetch<BorrowRecordResponse>(`/api/v1/admin/loans/${encodeURIComponent(loanId)}/pay-fine`, {
      method: "POST",
    });
  },

  listAuditLogs(params: {
    cardUid?: string;
    action?: string;
    actorType?: AuditActorType | "";
    resultStatus?: AuditResultStatus | "";
    page?: number;
    size?: number;
  }) {
    const q = new URLSearchParams();
    if (params.cardUid?.trim()) q.set("cardUid", params.cardUid.trim());
    if (params.action?.trim()) q.set("action", params.action.trim());
    if (params.actorType) q.set("actorType", params.actorType);
    if (params.resultStatus) q.set("resultStatus", params.resultStatus);
    q.set("page", String(params.page ?? 0));
    q.set("size", String(params.size ?? 20));
    return apiFetch<PagedResponse<AuditLogResponse>>(`/api/v1/admin/audit-logs?${q.toString()}`);
  },
};

export const cardTerminalApi = {
  getCardStatus(cardUid: string) {
    return apiFetch<CardStatusResponse>(`/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/status`, {}, false);
  },

  getPublicKey(cardUid: string) {
    return apiFetch<CardPublicKeyResponse>(`/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/public-key`, {}, false);
  },

  verifyPin(cardUid: string, pin: string) {
    return apiFetch<VerifyPinResponse>(
      `/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/verify-pin`,
      { method: "POST", body: JSON.stringify({ pin }) },
      false
    );
  },

  updateProfile(cardUid: string, payload: UpdateProfileByUserRequest) {
    return apiFetch<VerifyPinResponse>(
      `/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/profile`,
      { method: "PUT", body: JSON.stringify(payload) },
      false
    );
  },

  changePin(cardUid: string, oldPin: string, newPin: string) {
    return apiFetch<CardStatusResponse>(
      `/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/change-pin`,
      { method: "PUT", body: JSON.stringify({ oldPin, newPin }) },
      false
    );
  },

  getCardLoans(cardUid: string) {
    return apiFetch<BorrowRecordResponse[]>(`/api/v1/mobile/cards/${encodeURIComponent(cardUid)}/loans`, {}, false);
  },

  createChallenge(cardUid: string, action: "BORROW" | "RETURN" | "RENEW", targetRef: string) {
    return apiFetch<LoanChallengeResponse>(
      "/api/v1/loans/challenge",
      { method: "POST", body: JSON.stringify({ cardUid, action, targetRef }) },
      false
    );
  },

  borrowBook(cardUid: string, bookCode: string, pin: string, challengeId?: string) {
    return apiFetch<LoanTransactionResponse>(
      "/api/v1/loans/borrow",
      { method: "POST", body: JSON.stringify({ cardUid, bookCode, pin, challengeId }) },
      false
    );
  },

  returnBook(loanId: string, cardUid: string, pin: string, challengeId?: string) {
    return apiFetch<LoanTransactionResponse>(
      `/api/v1/loans/${encodeURIComponent(loanId)}/return`,
      { method: "POST", body: JSON.stringify({ cardUid, pin, challengeId }) },
      false
    );
  },

  renewLoan(loanId: string, cardUid: string, pin: string, challengeId?: string) {
    return apiFetch<LoanTransactionResponse>(
      `/api/v1/loans/${encodeURIComponent(loanId)}/renew`,
      { method: "POST", body: JSON.stringify({ cardUid, pin, challengeId }) },
      false
    );
  },
};
