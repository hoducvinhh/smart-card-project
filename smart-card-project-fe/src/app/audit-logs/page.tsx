"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useState } from "react";
import { RefreshCw, Search } from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { AuditResultBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError } from "@/lib/api";
import type { AuditActorType, AuditLogResponse, AuditResultStatus } from "@/lib/types";

function AuditLogsContent() {
  const searchParams = useSearchParams();
  const [logs, setLogs] = useState<AuditLogResponse[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [cardUid, setCardUid] = useState(() => searchParams.get("cardUid") ?? "");
  const [action, setAction] = useState("");
  const [actorType, setActorType] = useState<AuditActorType | "">("");
  const [resultStatus, setResultStatus] = useState<AuditResultStatus | "">("");

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);

  const fetchLogs = useCallback(async () => {
    return adminApi.listAuditLogs({
      cardUid,
      action,
      actorType,
      resultStatus,
      page,
      size: 20,
    });
  }, [cardUid, action, actorType, resultStatus, page]);

  useEffect(() => {
    let cancelled = false;
    fetchLogs()
      .then((res) => {
        if (cancelled) return;
        setLogs(res.items);
        setTotalPages(res.totalPages);
        setTotalElements(res.totalElements);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(err instanceof ApiClientError ? err.message : "Không thể tải nhật ký hệ thống.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [fetchLogs, refreshKey]);

  const handleRefresh = () => {
    setLoading(true);
    setRefreshKey((k) => k + 1);
  };

  return (
    <AdminShell>
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Nhật ký hệ thống (Audit Logs)</h1>
          <p className="text-sm text-slate-500 mt-0.5">
            Theo dõi toàn bộ thao tác giữa Admin Web và Mobile User (không lưu plaintext PIN)
          </p>
        </div>
        <button
          type="button"
          onClick={handleRefresh}
          className="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer self-start"
        >
          <RefreshCw className="h-4 w-4" />
          Làm mới
        </button>
      </div>

      {/* Filters */}
      <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm mb-6 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={cardUid}
            onChange={(e) => {
              setPage(0);
              setCardUid(e.target.value);
            }}
            placeholder="Lọc theo Card UID..."
            className="w-full rounded-xl border border-slate-200 pl-10 pr-3 py-2 text-sm focus:border-teal-600 focus:outline-none"
          />
        </div>

        <input
          type="text"
          value={action}
          onChange={(e) => {
            setPage(0);
            setAction(e.target.value);
          }}
          placeholder="Hành động (VD: PIN_VERIFY_FAILED)"
          className="w-full rounded-xl border border-slate-200 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
        />

        <select
          value={actorType}
          onChange={(e) => {
            setPage(0);
            setActorType(e.target.value as AuditActorType | "");
          }}
          className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
        >
          <option value="">Tất cả tác nhân</option>
          <option value="ADMIN_WEB">ADMIN_WEB</option>
          <option value="USER_MOBILE">USER_MOBILE</option>
          <option value="SYSTEM">SYSTEM</option>
        </select>

        <select
          value={resultStatus}
          onChange={(e) => {
            setPage(0);
            setResultStatus(e.target.value as AuditResultStatus | "");
          }}
          className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
        >
          <option value="">Tất cả kết quả</option>
          <option value="SUCCESS">SUCCESS</option>
          <option value="FAILED">FAILED</option>
        </select>
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      )}

      <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-xs">
            <thead className="bg-slate-50 text-left font-semibold uppercase text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Thời gian</th>
                <th className="px-4 py-3.5">Card UID</th>
                <th className="px-4 py-3.5">Tác nhân</th>
                <th className="px-4 py-3.5">Hành động</th>
                <th className="px-4 py-3.5">Kết quả</th>
                <th className="px-4 py-3.5">Chi tiết</th>
                <th className="px-4 py-3.5">IP</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={7} className="px-4 py-10 text-center text-slate-500">
                    Đang tải nhật ký...
                  </td>
                </tr>
              ) : logs.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-10 text-center text-slate-500">
                    Không có bản ghi phù hợp.
                  </td>
                </tr>
              ) : (
                logs.map((log) => (
                  <tr key={log.id} className="hover:bg-slate-50">
                    <td className="px-4 py-3 text-slate-500 whitespace-nowrap">
                      {new Date(log.createdAt).toLocaleString("vi-VN")}
                    </td>
                    <td className="px-4 py-3 font-mono font-semibold text-slate-900">
                      {log.cardUid ? (
                        <Link href={`/cards/${encodeURIComponent(log.cardUid)}`} className="hover:text-teal-700">
                          {log.cardUid}
                        </Link>
                      ) : (
                        "-"
                      )}
                    </td>
                    <td className="px-4 py-3 text-slate-700">
                      <span className="font-semibold">{log.actorType}</span>{" "}
                      <span className="text-slate-500">({log.actorId || "-"})</span>
                    </td>
                    <td className="px-4 py-3 font-mono text-slate-900">{log.action}</td>
                    <td className="px-4 py-3">
                      <AuditResultBadge status={log.resultStatus} />
                    </td>
                    <td className="px-4 py-3 text-slate-600">{log.detail}</td>
                    <td className="px-4 py-3 font-mono text-slate-500">{log.clientIp || "-"}</td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between border-t border-slate-200 bg-slate-50 px-5 py-3 text-xs text-slate-600">
          <span>
            Tổng cộng <strong>{totalElements}</strong> bản ghi (Trang {totalPages === 0 ? 0 : page + 1}/{totalPages})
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
    </AdminShell>
  );
}

export default function AuditLogsPage() {
  return (
    <Suspense fallback={<div className="min-h-screen flex items-center justify-center bg-slate-50 text-sm text-slate-500">Đang tải...</div>}>
      <AuditLogsContent />
    </Suspense>
  );
}
