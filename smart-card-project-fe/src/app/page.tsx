"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import {
  CheckCircle2,
  CreditCard,
  Eye,
  Lock,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Search,
  Trash2,
  Unlock,
} from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { CardStatusBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError } from "@/lib/api";
import type { AdminCardSummaryResponse, AdminStatsResponse, CardStatus } from "@/lib/types";

export default function AdminDashboardPage() {
  const [stats, setStats] = useState<AdminStatsResponse | null>(null);
  const [cards, setCards] = useState<AdminCardSummaryResponse[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [keyword, setKeyword] = useState("");
  const [statusFilter, setStatusFilter] = useState<CardStatus | "">("");
  const [includeDeleted, setIncludeDeleted] = useState(false);

  const [loading, setLoading] = useState(true);
  const [busyUid, setBusyUid] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);

  const loadData = useCallback(async () => {
    const [statsRes, listRes] = await Promise.all([
      adminApi.getStats(),
      adminApi.listCards({
        keyword,
        status: statusFilter,
        includeDeleted,
        page,
        size: 10,
      }),
    ]);
    return { statsRes, listRes };
  }, [keyword, statusFilter, includeDeleted, page]);

  useEffect(() => {
    let cancelled = false;
    loadData()
      .then(({ statsRes, listRes }) => {
        if (cancelled) return;
        setStats(statsRes);
        setCards(listRes.items);
        setTotalPages(listRes.totalPages);
        setTotalElements(listRes.totalElements);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(err instanceof ApiClientError ? err.message : "Không thể tải danh sách thẻ.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [loadData, refreshKey]);

  const handleRefresh = () => {
    setLoading(true);
    setRefreshKey((k) => k + 1);
  };

  const handleQuickAction = async (
    cardUid: string,
    action: () => Promise<unknown>
  ) => {
    setBusyUid(cardUid);
    setError(null);
    try {
      await action();
      handleRefresh();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Thao tác thất bại.");
    } finally {
      setBusyUid(null);
    }
  };

  return (
    <AdminShell>
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 mb-6">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Quản lý Thẻ Thư Viện</h1>
          <p className="text-sm text-slate-500 mt-0.5">
            Theo dõi trạng thái thẻ thông minh, khóa/mở khóa, xóa mềm và khôi phục dữ liệu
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
            href="/cards/new"
            className="inline-flex items-center gap-1.5 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white shadow-sm hover:bg-teal-800"
          >
            <PlusCircle className="h-4 w-4" />
            Phát hành thẻ mới
          </Link>
        </div>
      </div>

      {/* Stat Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-6">
        <StatCard
          label="Tổng số thẻ"
          value={stats?.totalCards ?? 0}
          icon={<CreditCard className="h-5 w-5 text-slate-700" />}
          accent="bg-slate-100"
        />
        <StatCard
          label="Đang hoạt động (ACTIVE)"
          value={stats?.activeCards ?? 0}
          icon={<CheckCircle2 className="h-5 w-5 text-emerald-700" />}
          accent="bg-emerald-50"
        />
        <StatCard
          label="Đang khóa (LOCKED)"
          value={stats?.lockedCards ?? 0}
          icon={<Lock className="h-5 w-5 text-amber-700" />}
          accent="bg-amber-50"
        />
        <StatCard
          label="Đã xóa mềm (DISABLED)"
          value={stats?.disabledCards ?? 0}
          icon={<Trash2 className="h-5 w-5 text-rose-700" />}
          accent="bg-rose-50"
        />
      </div>

      {/* Filters */}
      <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm mb-6">
        <div className="flex flex-col md:flex-row gap-3 items-stretch md:items-center">
          <div className="relative flex-1">
            <Search className="h-4 w-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => {
                setPage(0);
                setKeyword(e.target.value);
              }}
              placeholder="Tìm theo mã UID thẻ (VD: CARD-001)..."
              className="w-full rounded-xl border border-slate-200 pl-10 pr-4 py-2 text-sm focus:border-teal-600 focus:outline-none"
            />
          </div>

          <select
            value={statusFilter}
            onChange={(e) => {
              setPage(0);
              setStatusFilter(e.target.value as CardStatus | "");
            }}
            className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-sm text-slate-700 focus:border-teal-600 focus:outline-none"
          >
            <option value="">Tất cả trạng thái</option>
            <option value="ACTIVE">Hoạt động (ACTIVE)</option>
            <option value="LOCKED">Đã khóa (LOCKED)</option>
            <option value="DISABLED">Đã đóng (DISABLED)</option>
          </select>

          <label className="inline-flex items-center gap-2 text-sm text-slate-700 select-none px-2 cursor-pointer">
            <input
              type="checkbox"
              checked={includeDeleted}
              onChange={(e) => {
                setPage(0);
                setIncludeDeleted(e.target.checked);
              }}
              className="rounded border-slate-300 text-teal-700 focus:ring-teal-600"
            />
            Hiển thị thẻ đã xóa mềm
          </label>
        </div>
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {/* Cards Table */}
      <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <thead className="bg-slate-50 text-left text-xs font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-5 py-3.5">Card UID</th>
                <th className="px-5 py-3.5">Trạng thái</th>
                <th className="px-5 py-3.5">Lượt thử PIN</th>
                <th className="px-5 py-3.5">Ảnh chân dung</th>
                <th className="px-5 py-3.5">Cập nhật lúc</th>
                <th className="px-5 py-3.5 text-right">Thao tác nhanh</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {loading ? (
                <tr>
                  <td colSpan={6} className="px-5 py-10 text-center text-slate-500">
                    Đang tải dữ liệu...
                  </td>
                </tr>
              ) : cards.length === 0 ? (
                <tr>
                  <td colSpan={6} className="px-5 py-10 text-center text-slate-500">
                    Chưa có thẻ nào phù hợp bộ lọc.
                  </td>
                </tr>
              ) : (
                cards.map((card) => {
                  const isBusy = busyUid === card.cardUid;
                  return (
                    <tr key={card.id} className="hover:bg-slate-50/80 transition-colors">
                      <td className="px-5 py-3.5 font-mono font-semibold text-slate-900">
                        <Link href={`/cards/${encodeURIComponent(card.cardUid)}`} className="hover:text-teal-700">
                          {card.cardUid}
                        </Link>
                      </td>
                      <td className="px-5 py-3.5">
                        <CardStatusBadge status={card.status} />
                      </td>
                      <td className="px-5 py-3.5 text-slate-700">
                        {card.pinAttemptsRemaining} / {card.maxPinAttempts}
                      </td>
                      <td className="px-5 py-3.5 text-slate-600">
                        {card.hasAvatar ? "Đã lưu (AES)" : "Chưa có"}
                      </td>
                      <td className="px-5 py-3.5 text-slate-500 text-xs">
                        {new Date(card.updatedAt).toLocaleString("vi-VN")}
                      </td>
                      <td className="px-5 py-3.5 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <Link
                            href={`/cards/${encodeURIComponent(card.cardUid)}`}
                            className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100"
                          >
                            <Eye className="h-3.5 w-3.5" />
                            Chi tiết
                          </Link>

                          {card.status === "ACTIVE" && !card.deletedAt && (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() => handleQuickAction(card.cardUid, () => adminApi.lockCard(card.cardUid))}
                              className="inline-flex items-center gap-1 rounded-lg border border-amber-200 bg-amber-50 px-2.5 py-1.5 text-xs font-medium text-amber-800 hover:bg-amber-100 disabled:opacity-50 cursor-pointer"
                            >
                              <Lock className="h-3.5 w-3.5" />
                              Khóa
                            </button>
                          )}

                          {card.status === "LOCKED" && !card.deletedAt && (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() =>
                                handleQuickAction(card.cardUid, () => adminApi.unblockCard(card.cardUid))
                              }
                              className="inline-flex items-center gap-1 rounded-lg border border-emerald-200 bg-emerald-50 px-2.5 py-1.5 text-xs font-medium text-emerald-800 hover:bg-emerald-100 disabled:opacity-50 cursor-pointer"
                            >
                              <Unlock className="h-3.5 w-3.5" />
                              Mở khóa
                            </button>
                          )}

                          {!card.deletedAt ? (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() =>
                                handleQuickAction(card.cardUid, () => adminApi.softDeleteCard(card.cardUid))
                              }
                              className="inline-flex items-center gap-1 rounded-lg border border-rose-200 bg-rose-50 px-2.5 py-1.5 text-xs font-medium text-rose-700 hover:bg-rose-100 disabled:opacity-50 cursor-pointer"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                              Xóa mềm
                            </button>
                          ) : (
                            <button
                              type="button"
                              disabled={isBusy}
                              onClick={() =>
                                handleQuickAction(card.cardUid, () => adminApi.restoreCard(card.cardUid))
                              }
                              className="inline-flex items-center gap-1 rounded-lg border border-teal-200 bg-teal-50 px-2.5 py-1.5 text-xs font-medium text-teal-800 hover:bg-teal-100 disabled:opacity-50 cursor-pointer"
                            >
                              <RotateCcw className="h-3.5 w-3.5" />
                              Khôi phục
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination */}
        <div className="flex items-center justify-between border-t border-slate-200 bg-slate-50 px-5 py-3 text-xs text-slate-600">
          <span>
            Tổng cộng <strong>{totalElements}</strong> thẻ (Trang {totalPages === 0 ? 0 : page + 1}/{totalPages})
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

function StatCard({
  label,
  value,
  icon,
  accent,
}: {
  label: string;
  value: number;
  icon: React.ReactNode;
  accent: string;
}) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm flex items-center gap-4">
      <div className={`h-11 w-11 rounded-xl flex items-center justify-center ${accent}`}>{icon}</div>
      <div>
        <div className="text-xs font-medium text-slate-500">{label}</div>
        <div className="text-2xl font-bold text-slate-900 mt-0.5">{value}</div>
      </div>
    </div>
  );
}
