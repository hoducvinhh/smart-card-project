"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ArrowLeft, CreditCard, Upload, X } from "lucide-react";
import { AdminShell } from "@/components/AdminShell";
import { adminApi, ApiClientError } from "@/lib/api";
import { readImageFileAsBase64 } from "@/lib/image";

export default function NewCardPage() {
  const router = useRouter();
  const [cardUid, setCardUid] = useState("");
  const [pin, setPin] = useState("");
  const [readerCode, setReaderCode] = useState("");
  const [fullName, setFullName] = useState("");
  const [dateOfBirth, setDateOfBirth] = useState("");
  const [studentId, setStudentId] = useState("");
  const [email, setEmail] = useState("");

  const [avatarBase64, setAvatarBase64] = useState<string | null>(null);
  const [avatarContentType, setAvatarContentType] = useState<string | null>(null);
  const [avatarPreview, setAvatarPreview] = useState<string | null>(null);

  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setError(null);
    try {
      const result = await readImageFileAsBase64(file);
      setAvatarBase64(result.base64);
      setAvatarContentType(result.contentType);
      setAvatarPreview(result.previewDataUrl);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Ảnh không hợp lệ.");
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const created = await adminApi.createCard({
        cardUid: cardUid.trim(),
        pin: pin.trim(),
        readerCode: readerCode.trim(),
        fullName: fullName.trim(),
        dateOfBirth,
        studentId: studentId.trim(),
        email: email.trim(),
        avatarBase64,
        avatarContentType,
      });
      router.push(`/cards/${encodeURIComponent(created.cardUid)}`);
    } catch (err) {
      if (err instanceof ApiClientError) {
        const details = err.fieldErrors
          ? " (" + Object.entries(err.fieldErrors).map(([k, v]) => `${k}: ${v}`).join("; ") + ")"
          : "";
        setError(err.message + details);
      } else {
        setError("Không thể phát hành thẻ mới.");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <AdminShell>
      <div className="mb-6">
        <Link href="/" className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900">
          <ArrowLeft className="h-4 w-4" />
          Quay lại Dashboard
        </Link>
        <h1 className="text-2xl font-bold text-slate-900 mt-2">Phát hành thẻ thư viện mới</h1>
        <p className="text-sm text-slate-500 mt-0.5">
          Tạo thẻ mới, cài đặt Applet lên thẻ ảo jCardSim và mã hóa hồ sơ bằng AES-256-GCM từ mã PIN
        </p>
      </div>

      {error && (
        <div className="mb-5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      <form onSubmit={handleSubmit} className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Card UID *</label>
              <input
                type="text"
                required
                value={cardUid}
                onChange={(e) => setCardUid(e.target.value)}
                placeholder="CARD-2026-001"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Mã PIN ban đầu (6 số) *</label>
              <input
                type="password"
                required
                pattern="\d{6}"
                maxLength={6}
                value={pin}
                onChange={(e) => setPin(e.target.value)}
                placeholder="123456"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm font-mono focus:border-teal-600 focus:outline-none"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Mã độc giả *</label>
              <input
                type="text"
                required
                value={readerCode}
                onChange={(e) => setReaderCode(e.target.value)}
                placeholder="RD001"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Mã sinh viên *</label>
              <input
                type="text"
                required
                value={studentId}
                onChange={(e) => setStudentId(e.target.value)}
                placeholder="SV2024001"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
              />
            </div>
          </div>

          <div>
            <label className="block text-sm font-medium text-slate-700 mb-1">Họ và tên *</label>
            <input
              type="text"
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              placeholder="Nguyễn Văn A"
              className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Ngày sinh *</label>
              <input
                type="date"
                required
                value={dateOfBirth}
                onChange={(e) => setDateOfBirth(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-700 mb-1">Email *</label>
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="sinhvien@university.edu.vn"
                className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-teal-600 focus:outline-none"
              />
            </div>
          </div>

          <div className="pt-2 flex justify-end">
            <button
              type="submit"
              disabled={submitting}
              className="inline-flex items-center gap-2 rounded-xl bg-teal-700 px-5 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-teal-800 disabled:opacity-60 cursor-pointer"
            >
              <CreditCard className="h-4 w-4" />
              {submitting ? "Đang phát hành thẻ..." : "Phát hành thẻ"}
            </button>
          </div>
        </div>

        {/* Portrait Upload */}
        <div className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm flex flex-col items-center justify-between">
          <div className="w-full text-center">
            <h2 className="text-sm font-semibold text-slate-900">Ảnh chân dung chủ thẻ</h2>
            <p className="text-xs text-slate-500 mt-1">PNG / JPEG / WEBP, tối đa 500 KB (mã hóa AES-256-GCM)</p>

            <div className="mt-5 mx-auto h-48 w-40 rounded-xl border-2 border-dashed border-slate-300 bg-slate-50 flex items-center justify-center overflow-hidden relative">
              {avatarPreview ? (
                <>
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img src={avatarPreview} alt="Avatar preview" className="h-full w-full object-cover" />
                  <button
                    type="button"
                    onClick={() => {
                      setAvatarBase64(null);
                      setAvatarContentType(null);
                      setAvatarPreview(null);
                    }}
                    className="absolute top-1.5 right-1.5 rounded-full bg-slate-900/70 p-1 text-white hover:bg-slate-900 cursor-pointer"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                </>
              ) : (
                <span className="text-xs text-slate-400 px-3">Chưa chọn ảnh</span>
              )}
            </div>
          </div>

          <label className="mt-5 w-full inline-flex items-center justify-center gap-2 rounded-xl border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer">
            <Upload className="h-4 w-4" />
            Chọn ảnh chân dung
            <input type="file" accept="image/png,image/jpeg,image/webp" onChange={handleFileChange} className="hidden" />
          </label>
        </div>
      </form>
    </AdminShell>
  );
}
