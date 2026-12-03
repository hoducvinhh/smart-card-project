"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { Banknote, CheckCircle2, RefreshCw, Search, ShieldCheck, X } from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { BorrowStatusBadge, FineStatusBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError, cardTerminalApi } from "@/lib/api";
import type { BorrowRecordResponse, BorrowStatus, FineStatus } from "@/lib/types";

export default function LoansPage() {
  const [loans, setLoans] = useState<BorrowRecordResponse[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [cardUidFilter, setCardUidFilter] = useState("");
  const [bookCodeFilter, setBookCodeFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState<BorrowStatus | "">("");
  const [fineFilter, setFineFilter] = useState<FineStatus | "">("");

  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);

  // Modal: Signature Inspector & PIN Prompt for Return/Renew
  const [selectedSigLoan, setSelectedSigLoan] = useState<BorrowRecordResponse | null>(null);
  const [pinActionModal, setPinActionModal] = useState<{
    loan: BorrowRecordResponse;
    action: "RETURN" | "RENEW";
  } | null>(null);
  const [pinInput, setPinInput] = useState("");

  const fetchLoans = useCallback(async () => {
    return adminApi.listLoans({
      cardUid: cardUidFilter,
      bookCode: bookCodeFilter,
      status: statusFilter,
      fineStatus: fineFilter,
      page,
      size: 15,
    });
  }, [cardUidFilter, bookCodeFilter, statusFilter, fineFilter, page]);

  useEffect(() => {
    let cancelled = false;
    fetchLoans()
      .then((res) => {
        if (cancelled) return;
        setLoans(res.items);
        setTotalPages(res.totalPages);
        setTotalElements(res.totalElements);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(err instanceof ApiClientError ? err.message : "Không thể tải danh sách mượn trả.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchLoans, refreshKey]);

  const handleRefresh = () => {
    setLoading(true);
    setRefreshKey((k) => k + 1);
  };

  const handleMarkFinePaid = async (loanId: string) => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await adminApi.markFinePaid(loanId);
      setNotice("Đã xác nhận thu tiền phí phạt quá hạn.");
      handleRefresh();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Không thể cập nhật trạng thái phạt.");
    } finally {
      setBusy(false);
    }
  };

  const handleExecutePinAction = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!pinActionModal) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    const { loan, action } = pinActionModal;
    try {
      const challenge = await cardTerminalApi.createChallenge(loan.cardUid, action, loan.id);
      const res =
        action === "RETURN"
          ? await cardTerminalApi.returnBook(loan.id, loan.cardUid, pinInput.trim(), challenge.challengeId)
          : await cardTerminalApi.renewLoan(loan.id, loan.cardUid, pinInput.trim(), challenge.challengeId);
      setNotice(
        `${action === "RETURN" ? "Trả sách" : "Gia hạn"} thành công! Chữ ký RSA-2048 xác thực: ${
          res.signatureVerified ? "HỢP LỆ" : "KHÔNG HỢP LỆ"
        }` +
          (res.loan.fineAmount > 0 ? ` — Phí phạt quá hạn: ${res.loan.fineAmount.toLocaleString("vi-VN")}đ` : "")
      );
      setPinActionModal(null);
      setPinInput("");
      handleRefresh();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Giao dịch thẻ ảo thất bại.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <AdminShell>
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Quản lý Mượn / Trả / Gia hạn & Phí phạt</h1>
          <p className="text-sm text-slate-500 mt-0.5">
            Theo dõi giao dịch mượn trả, xác thực chữ ký số RSA-2048 từ thẻ ảo và thu phí phạt quá hạn
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleRefresh}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            <RefreshCw className="h-4 w-4" />
            Làm mới
          </button>
          <Link
            href="/terminal"
            className="inline-flex items-center gap-1.5 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white shadow-sm hover:bg-teal-800"
          >
            Mở Trạm Demo Mượn/Trả
          </Link>
        </div>
      </div>

      {/* Filters */}
      <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm mb-6 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={cardUidFilter}
            onChange={(e) => {
              setPage(0);
              setCardUidFilter(e.target.value);
            }}
            placeholder="Lọc theo Card UID..."
            className="w-full rounded-xl border border-slate-200 pl-10 pr-3 py-2 text-sm focus:border-teal-600 focus:outline-none"
          />
        </div>
        <input
          type="text"
          value={bookCodeFilter}
          onChange={(e) => {
            setPage(0);
            setBookCodeFilter(e.target.value);
          }}
          placeholder="Lọc theo Mã sách..."
          className="w-full rounded-xl border border-slate-200 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
        />
        <select
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value as BorrowStatus | "");
          }}
          className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
        >
          <option value="">Tất cả trạng thái mượn</option>
          <option value="BORROWED">Đang mượn (BORROWED)</option>
          <option value="RETURNED">Đã trả đúng hạn</option>
          <option value="OVERDUE_RETURNED">Đã trả quá hạn</option>
        </select>
        <select
          value={fineFilter}
          onChange={(e) => {
            setPage(0);
            setFineFilter(e.target.value as FineStatus | "");
          }}
          className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
        >
          <option value="">Tất cả trạng thái phạt</option>
          <option value="UNPAID">Chưa đóng phạt (UNPAID)</option>
          <option value="PAID">Đã đóng phạt (PAID)</option>
          <option value="NONE">Không có phạt</option>
        </select>
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      )}
      {notice && (
        <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
          {notice}
        </div>
      )}

      {/* Table */}
      <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-xs">
            <thead className="bg-slate-50 text-left font-semibold uppercase text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Card UID</th>
                <th className="px-4 py-3.5">Sách</th>
                <th className="px-4 py-3.5">Trạng thái</th>
                <th className="px-4 py-3.5">Hạn trả & Gia hạn</th>
                <th className="px-4 py-3.5">Phí phạt quá hạn</th>
                <th className="px-4 py-3.5">Chữ ký RSA</th>
                <th className="px-4 py-3.5 text-right">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={7} className="px-4 py-10 text-center text-slate-500">
                    Đang tải dữ liệu...
                  </td>
                </tr>
              ) : loans.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-10 text-center text-slate-500">
                    Chưa có phiếu mượn nào.
                  </td>
                </tr>
              ) : (
                loans.map((loan) => (
                  <tr key={loan.id} className="hover:bg-slate-50">
                    <td className="px-4 py-3 font-mono font-semibold text-slate-900">
                      <Link href={`/cards/${encodeURIComponent(loan.cardUid)}`} className="hover:text-teal-700">
                        {loan.cardUid}
                      </Link>
                    </td>
                    <td className="px-4 py-3">
                      <div className="font-semibold text-slate-900">{loan.bookTitle}</div>
                      <div className="font-mono text-slate-500">{loan.bookCode}</div>
                    </td>
                    <td className="px-4 py-3">
                      <BorrowStatusBadge status={loan.status} />
                    </td>
                    <td className="px-4 py-3 text-slate-700">
                      <div>Hạn: {new Date(loan.dueDate).toLocaleDateString("vi-VN")}</div>
                      <div className="text-slate-500">
                        Gia hạn: {loan.renewalCount}/{loan.maxRenewals}
                      </div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="font-semibold text-slate-900">
                        {loan.fineAmount > 0 ? `${loan.fineAmount.toLocaleString("vi-VN")} đ (${loan.overdueDays} ngày)` : "0 đ"}
                      </div>
                      <div className="mt-1">
                        <FineStatusBadge status={loan.fineStatus} />
                      </div>
                    </td>
                    <td className="px-4 py-3">
                      <button
                        type="button"
                        onClick={() => setSelectedSigLoan(loan)}
                        className="inline-flex items-center gap-1 rounded-lg bg-teal-50 px-2.5 py-1 font-medium text-teal-800 hover:bg-teal-100 cursor-pointer"
                      >
                        <ShieldCheck className="h-3.5 w-3.5" />
                        {loan.signatureVerified ? "RSA Verified" : "Kiểm tra"}
                      </button>
                    </td>
                    <td className="px-4 py-3 text-right">
                      <div className="inline-flex items-center gap-1.5">
                        {loan.status === "BORROWED" && (
                          <>
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => {
                                setPinInput("");
                                setPinActionModal({ loan, action: "RENEW" });
                              }}
                              className="rounded-lg border border-sky-200 bg-sky-50 px-2.5 py-1.5 font-medium text-sky-800 hover:bg-sky-100 cursor-pointer"
                            >
                              Gia hạn
                            </button>
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => {
                                setPinInput("");
                                setPinActionModal({ loan, action: "RETURN" });
                              }}
                              className="rounded-lg border border-emerald-200 bg-emerald-50 px-2.5 py-1.5 font-medium text-emerald-800 hover:bg-emerald-100 cursor-pointer"
                            >
                              Trả sách
                            </button>
                          </>
                        )}
                        {loan.fineStatus === "UNPAID" && (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() => handleMarkFinePaid(loan.id)}
                            className="inline-flex items-center gap-1 rounded-lg border border-amber-200 bg-amber-50 px-2.5 py-1.5 font-medium text-amber-800 hover:bg-amber-100 cursor-pointer"
                          >
                            <Banknote className="h-3.5 w-3.5" />
                            Thu phạt
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between border-t border-slate-200 bg-slate-50 px-5 py-3 text-xs text-slate-600">
          <span>
            Tổng cộng <strong>{totalElements}</strong> phiếu (Trang {totalPages === 0 ? 0 : page + 1}/{totalPages})
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="rounded-lg border border-slate-200 bg-white px-3 py-1 font-medium disabled:opacity-40 cursor-pointer"
            >
              Trước
            </button>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
              className="rounded-lg border border-slate-200 bg-white px-3 py-1 font-medium disabled:opacity-40 cursor-pointer"
            >
              Sau
            </button>
          </div>
        </div>
      </div>

      {/* Modal: Verify PIN to Sign Return/Renew on Virtual Card */}
      {pinActionModal && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-2xl border border-slate-200">
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 mb-4">
              <h2 className="text-base font-bold text-slate-900">
                {pinActionModal.action === "RETURN" ? "Xác thực PIN & Ký RSA Trả sách" : "Xác thực PIN & Ký RSA Gia hạn"}
              </h2>
              <button
                type="button"
                onClick={() => setPinActionModal(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <form onSubmit={handleExecutePinAction} className="space-y-4">
              <div className="text-xs text-slate-600 space-y-1 bg-slate-50 p-3 rounded-xl">
                <div>
                  Thẻ: <strong className="font-mono text-slate-900">{pinActionModal.loan.cardUid}</strong>
                </div>
                <div>
                  Sách: <strong>{pinActionModal.loan.bookTitle}</strong> ({pinActionModal.loan.bookCode})
                </div>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">Nhập mã PIN thẻ (6 số)</label>
                <input
                  type="password"
                  required
                  pattern="\d{6}"
                  maxLength={6}
                  value={pinInput}
                  onChange={(e) => setPinInput(e.target.value)}
                  placeholder="123456"
                  className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none"
                />
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setPinActionModal(null)}
                  className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 cursor-pointer"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={busy}
                  className="rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 cursor-pointer"
                >
                  {busy ? "Đang ký trên thẻ..." : "Xác thực & Ký RSA"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: RSA Signature Proof */}
      {selectedSigLoan && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="w-full max-w-2xl rounded-2xl bg-white p-6 shadow-2xl border border-slate-200 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between pb-3 border-b border-slate-100 mb-4">
              <div className="flex items-center gap-2 font-bold text-slate-900">
                <CheckCircle2 className="h-5 w-5 text-emerald-600" />
                Bằng chứng Chữ ký số RSA-2048 (SHA256withRSA)
              </div>
              <button
                type="button"
                onClick={() => setSelectedSigLoan(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 cursor-pointer"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <div className="space-y-4 text-xs">
              <div>
                <div className="font-semibold text-slate-700 mb-1">Payload Mượn sách (Borrow Canonical Payload)</div>
                <pre className="rounded-xl bg-slate-900 text-emerald-300 p-3 overflow-x-auto font-mono">
                  {selectedSigLoan.borrowPayload}
                </pre>
              </div>
              <div>
                <div className="font-semibold text-slate-700 mb-1">Chữ ký RSA-2048 Mượn sách (Base64)</div>
                <pre className="rounded-xl bg-slate-100 text-slate-800 p-3 break-all whitespace-pre-wrap font-mono">
                  {selectedSigLoan.borrowSignatureB64}
                </pre>
              </div>
              {selectedSigLoan.returnPayload && (
                <>
                  <div>
                    <div className="font-semibold text-slate-700 mb-1">Payload Trả sách (Return Canonical Payload)</div>
                    <pre className="rounded-xl bg-slate-900 text-sky-300 p-3 overflow-x-auto font-mono">
                      {selectedSigLoan.returnPayload}
                    </pre>
                  </div>
                  <div>
                    <div className="font-semibold text-slate-700 mb-1">Chữ ký RSA-2048 Trả sách (Base64)</div>
                    <pre className="rounded-xl bg-slate-100 text-slate-800 p-3 break-all whitespace-pre-wrap font-mono">
                      {selectedSigLoan.returnSignatureB64}
                    </pre>
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      )}
    </AdminShell>
  );
}
