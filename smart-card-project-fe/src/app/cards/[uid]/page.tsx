"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import {
  ArrowLeft,
  Cpu,
  KeyRound,
  Lock,
  RotateCcw,
  Save,
  Trash2,
  Unlock,
  Upload,
  X,
} from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { AuditResultBadge, CardStatusBadge } from "@/components/StatusBadge";
import { adminApi, ApiClientError } from "@/lib/api";
import { readImageFileAsBase64 } from "@/lib/image";
import type { AdminCardDetailResponse, AuditLogResponse, CardPublicKeyResponse, SimulatorStatusResponse } from "@/lib/types";

export default function CardDetailPage() {
  const params = useParams<{ uid: string }>();
  const cardUid = decodeURIComponent(params.uid);

  const [detail, setDetail] = useState<AdminCardDetailResponse | null>(null);
  const [simStatus, setSimStatus] = useState<SimulatorStatusResponse | null>(null);
  const [publicKeyInfo, setPublicKeyInfo] = useState<CardPublicKeyResponse | null>(null);
  const [logs, setLogs] = useState<AuditLogResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // Edit profile form state
  const [readerCode, setReaderCode] = useState("");
  const [fullName, setFullName] = useState("");
  const [dateOfBirth, setDateOfBirth] = useState("");
  const [studentId, setStudentId] = useState("");
  const [email, setEmail] = useState("");
  const [newAvatarBase64, setNewAvatarBase64] = useState<string | null>(null);
  const [newAvatarType, setNewAvatarType] = useState<string | null>(null);
  const [removeAvatar, setRemoveAvatar] = useState(false);

  // Reset PIN state
  const [resetPinValue, setResetPinValue] = useState("");
  const [refreshKey, setRefreshKey] = useState(0);

  const loadAll = useCallback(async () => {
    const [cardRes, simRes, pubRes, logsRes] = await Promise.all([
      adminApi.getCardDetail(cardUid),
      adminApi.getSimulatorStatus(cardUid),
      adminApi.getCardPublicKey(cardUid),
      adminApi.listAuditLogs({ cardUid, page: 0, size: 15 }),
    ]);
    return { cardRes, simRes, pubRes, logsRes };
  }, [cardUid]);

  useEffect(() => {
    let cancelled = false;
    loadAll()
      .then(({ cardRes, simRes, pubRes, logsRes }) => {
        if (cancelled) return;
        setDetail(cardRes);
        setSimStatus(simRes);
        setPublicKeyInfo(pubRes);
        setLogs(logsRes.items);

        setReaderCode(cardRes.profile.readerCode);
        setFullName(cardRes.profile.fullName);
        setDateOfBirth(cardRes.profile.dateOfBirth);
        setStudentId(cardRes.profile.studentId);
        setEmail(cardRes.profile.email);
        setNewAvatarBase64(null);
        setNewAvatarType(null);
        setRemoveAvatar(false);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setError(err instanceof ApiClientError ? err.message : "Không thể tải thông tin thẻ.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [loadAll, refreshKey]);

  const runAction = async (msg: string, fn: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await fn();
      setNotice(msg);
      setRefreshKey((k) => k + 1);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Thao tác thất bại.");
    } finally {
      setBusy(false);
    }
  };

  const handleAvatarUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setError(null);
    try {
      const img = await readImageFileAsBase64(file);
      setNewAvatarBase64(img.base64);
      setNewAvatarType(img.contentType);
      setRemoveAvatar(false);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ảnh không hợp lệ.");
    }
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    await runAction("Đã cập nhật và mã hóa lại thông tin chủ thẻ.", () =>
      adminApi.updateCard(cardUid, {
        readerCode: readerCode.trim(),
        fullName: fullName.trim(),
        dateOfBirth,
        studentId: studentId.trim(),
        email: email.trim(),
        avatarBase64: newAvatarBase64,
        avatarContentType: newAvatarType,
        removeAvatar,
      })
    );
  };

  const handleResetPin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!/^\d{6}$/.test(resetPinValue.trim())) {
      setError("Mã PIN mới phải gồm đúng 6 chữ số.");
      return;
    }
    await runAction("Đã cấp lại PIN mới và khôi phục trạng thái ACTIVE (giữ nguyên 100% dữ liệu cũ).", async () => {
      await adminApi.resetPin(cardUid, resetPinValue.trim());
      setResetPinValue("");
    });
  };

  const currentAvatarUrl = removeAvatar
    ? null
    : newAvatarBase64 && newAvatarType
      ? `data:${newAvatarType};base64,${newAvatarBase64}`
      : detail?.avatarBase64 && detail?.avatarContentType
        ? `data:${detail.avatarContentType};base64,${detail.avatarBase64}`
        : null;

  return (
    <AdminShell>
      <div className="mb-6 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <Link href="/" className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900">
            <ArrowLeft className="h-4 w-4" />
            Quay lại Dashboard
          </Link>
          <div className="flex items-center gap-3 mt-2">
            <h1 className="text-2xl font-bold font-mono text-slate-900">{cardUid}</h1>
            {detail && <CardStatusBadge status={detail.status} />}
          </div>
        </div>

        {detail && (
          <div className="flex flex-wrap items-center gap-2">
            {detail.status === "ACTIVE" && !detail.deletedAt && (
              <button
                type="button"
                disabled={busy}
                onClick={() => runAction("Đã khóa thẻ.", () => adminApi.lockCard(cardUid))}
                className="inline-flex items-center gap-1.5 rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2 text-sm font-medium text-amber-800 hover:bg-amber-100 cursor-pointer"
              >
                <Lock className="h-4 w-4" />
                Khóa thẻ
              </button>
            )}
            {detail.status === "LOCKED" && !detail.deletedAt && (
              <button
                type="button"
                disabled={busy}
                onClick={() => runAction("Đã mở khóa thẻ và đặt lại lượt nhập PIN.", () => adminApi.unblockCard(cardUid))}
                className="inline-flex items-center gap-1.5 rounded-xl border border-emerald-200 bg-emerald-50 px-3.5 py-2 text-sm font-medium text-emerald-800 hover:bg-emerald-100 cursor-pointer"
              >
                <Unlock className="h-4 w-4" />
                Mở khóa thẻ
              </button>
            )}
            {!detail.deletedAt ? (
              <button
                type="button"
                disabled={busy}
                onClick={() =>
                  runAction("Đã đóng / xóa mềm thẻ (dữ liệu mã hóa vẫn được giữ nguyên).", () =>
                    adminApi.softDeleteCard(cardUid)
                  )
                }
                className="inline-flex items-center gap-1.5 rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2 text-sm font-medium text-rose-700 hover:bg-rose-100 cursor-pointer"
              >
                <Trash2 className="h-4 w-4" />
                Xóa mềm
              </button>
            ) : (
              <button
                type="button"
                disabled={busy}
                onClick={() =>
                  runAction("Đã khôi phục thẻ về trạng thái ACTIVE.", () => adminApi.restoreCard(cardUid))
                }
                className="inline-flex items-center gap-1.5 rounded-xl border border-teal-200 bg-teal-50 px-3.5 py-2 text-sm font-medium text-teal-800 hover:bg-teal-100 cursor-pointer"
              >
                <RotateCcw className="h-4 w-4" />
                Khôi phục thẻ
              </button>
            )}
          </div>
        )}
      </div>

      {error && (
        <div className="mb-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      )}
      {notice && (
        <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
          {notice}
        </div>
      )}

      {loading || !detail ? (
        <div className="rounded-2xl border border-slate-200 bg-white p-10 text-center text-slate-500 text-sm">
          Đang giải mã thông tin thẻ...
        </div>
      ) : (
        <div className="space-y-6">
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* Edit Profile Form */}
            <form
              onSubmit={handleSaveProfile}
              className="lg:col-span-2 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4"
            >
              <div className="flex items-center justify-between border-b border-slate-100 pb-3">
                <h2 className="text-base font-semibold text-slate-900">Thông tin chủ thẻ (Giải mã AES)</h2>
                <span className="text-xs text-slate-500">
                  Lượt PIN còn lại:{" "}
                  <strong className="text-slate-900">
                    {detail.pinAttemptsRemaining}/{detail.maxPinAttempts}
                  </strong>
                </span>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Mã độc giả</label>
                  <input
                    type="text"
                    required
                    value={readerCode}
                    onChange={(e) => setReaderCode(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Mã sinh viên</label>
                  <input
                    type="text"
                    required
                    value={studentId}
                    onChange={(e) => setStudentId(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
              </div>

              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">Họ và tên</label>
                <input
                  type="text"
                  required
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Ngày sinh</label>
                  <input
                    type="date"
                    required
                    value={dateOfBirth}
                    onChange={(e) => setDateOfBirth(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">Email</label>
                  <input
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
                  />
                </div>
              </div>

              <div className="pt-2 flex justify-end">
                <button
                  type="submit"
                  disabled={busy}
                  className="inline-flex items-center gap-2 rounded-xl bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-60 cursor-pointer"
                >
                  <Save className="h-4 w-4" />
                  Lưu thay đổi
                </button>
              </div>
            </form>

            {/* Right column: Avatar + Reset PIN + jCardSim */}
            <div className="space-y-6">
              {/* Avatar */}
              <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm flex flex-col items-center">
                <h2 className="text-sm font-semibold text-slate-900">Ảnh chân dung</h2>
                <div className="mt-4 h-44 w-36 rounded-xl border border-slate-200 bg-slate-50 overflow-hidden flex items-center justify-center relative">
                  {currentAvatarUrl ? (
                    <>
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img src={currentAvatarUrl} alt="Portrait" className="h-full w-full object-cover" />
                      <button
                        type="button"
                        onClick={() => {
                          setNewAvatarBase64(null);
                          setNewAvatarType(null);
                          setRemoveAvatar(true);
                        }}
                        className="absolute top-1.5 right-1.5 rounded-full bg-slate-900/75 p-1 text-white hover:bg-slate-900 cursor-pointer"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </>
                  ) : (
                    <span className="text-xs text-slate-400">Không có ảnh</span>
                  )}
                </div>
                <label className="mt-4 w-full inline-flex items-center justify-center gap-2 rounded-xl border border-slate-300 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 cursor-pointer">
                  <Upload className="h-3.5 w-3.5" />
                  Thay đổi ảnh
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    onChange={handleAvatarUpload}
                    className="hidden"
                  />
                </label>
              </div>

              {/* Reset PIN */}
              <form onSubmit={handleResetPin} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm space-y-3">
                <div className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                  <KeyRound className="h-4 w-4 text-teal-700" />
                  Cấp lại PIN mới (Reset PIN)
                </div>
                <p className="text-xs text-slate-500">
                  Bọc lại DEK bằng PIN mới, tự động mở khóa và giữ nguyên toàn bộ thông tin & ảnh cũ.
                </p>
                <div className="flex gap-2">
                  <input
                    type="password"
                    required
                    pattern="\d{6}"
                    maxLength={6}
                    value={resetPinValue}
                    onChange={(e) => setResetPinValue(e.target.value)}
                    placeholder="6 chữ số"
                    className="flex-1 rounded-xl border border-slate-300 px-3 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-60 cursor-pointer"
                  >
                    Reset PIN
                  </button>
                </div>
              </form>
            </div>
          </div>

          {/* jCardSim Virtual Card Status */}
          {simStatus && (
            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <div className="flex items-center gap-2 text-sm font-semibold text-slate-900 mb-3">
                <Cpu className="h-4 w-4 text-teal-700" />
                Trạng thái Applet thẻ ảo jCardSim
              </div>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-4 text-xs">
                <div>
                  <span className="text-slate-500 block">Applet AID</span>
                  <span className="font-mono font-semibold text-slate-900">{simStatus.appletAid}</span>
                </div>
                <div>
                  <span className="text-slate-500 block">Cài trên Simulator</span>
                  <span className="font-semibold text-slate-900">
                    {simStatus.installedOnSimulator ? "Đã cài (Active)" : "Chưa nạp trong phiên"}
                  </span>
                </div>
                <div>
                  <span className="text-slate-500 block">APDU Request</span>
                  <span className="font-mono text-slate-800">{simStatus.requestApduHex}</span>
                </div>
                <div>
                  <span className="text-slate-500 block">APDU Response</span>
                  <span className="font-mono text-slate-800">{simStatus.responseApduHex}</span>
                </div>
                {publicKeyInfo && (
                  <div className="col-span-2 md:col-span-4 border-t border-slate-100 pt-3 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <span className="text-slate-500">Khóa công khai: </span>
                      <span className="font-mono font-semibold text-teal-800">
                        {publicKeyInfo.algorithm} | Fingerprint: {publicKeyInfo.fingerprint || "N/A"}
                      </span>
                    </div>
                    <Link
                      href={`/terminal?cardUid=${encodeURIComponent(cardUid)}`}
                      className="rounded-lg bg-teal-700 px-3 py-1.5 text-xs font-semibold text-white hover:bg-teal-800"
                    >
                      Mở trên Trạm Demo Thẻ ảo
                    </Link>
                  </div>
                )}
              </div>
            </div>
          )}

          {/* Card Audit Logs */}
          <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
            <div className="border-b border-slate-200 px-5 py-4 flex items-center justify-between">
              <h2 className="text-sm font-semibold text-slate-900">Lịch sử thao tác của thẻ</h2>
              <Link href={`/audit-logs?cardUid=${encodeURIComponent(cardUid)}`} className="text-xs font-medium text-teal-700 hover:underline">
                Xem tất cả
              </Link>
            </div>
            <div className="overflow-x-auto">
              <table className="min-w-full divide-y divide-slate-200 text-xs">
                <thead className="bg-slate-50 text-left font-semibold uppercase text-slate-500">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Tác nhân</th>
                    <th className="px-4 py-3">Hành động</th>
                    <th className="px-4 py-3">Kết quả</th>
                    <th className="px-4 py-3">Chi tiết</th>
                    <th className="px-4 py-3">IP</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {logs.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="px-4 py-6 text-center text-slate-500">
                        Chưa có nhật ký nào.
                      </td>
                    </tr>
                  ) : (
                    logs.map((log) => (
                      <tr key={log.id} className="hover:bg-slate-50">
                        <td className="px-4 py-2.5 text-slate-500 whitespace-nowrap">
                          {new Date(log.createdAt).toLocaleString("vi-VN")}
                        </td>
                        <td className="px-4 py-2.5 font-medium text-slate-800">
                          {log.actorType} ({log.actorId || "-"})
                        </td>
                        <td className="px-4 py-2.5 font-mono text-slate-900">{log.action}</td>
                        <td className="px-4 py-2.5">
                          <AuditResultBadge status={log.resultStatus} />
                        </td>
                        <td className="px-4 py-2.5 text-slate-600">{log.detail}</td>
                        <td className="px-4 py-2.5 font-mono text-slate-500">{log.clientIp || "-"}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </AdminShell>
  );
}
